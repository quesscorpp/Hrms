package com.hrms.backend.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.repository.AuditLogRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Aspect
@Component
public class AuditMutationAspect {

    private static final Logger log = LoggerFactory.getLogger(AuditMutationAspect.class);

    private static final Set<String> PII_KEYS = Set.of(
            "pannumber", "pan", "aadhaarnumber", "aadhaar",
            "bankaccountnumber", "accountnumber", "phone",
            "mobile", "emergencycontactphone", "password", "temporarypassword"
    );

    private final AuditLogRepository auditLogRepository;
    private final PlatformTransactionManager transactionManager;
    private final ObjectMapper objectMapper;

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired
    public AuditMutationAspect(AuditLogRepository auditLogRepository,
                               ObjectProvider<PlatformTransactionManager> transactionManagerProvider) {
        this(auditLogRepository, transactionManagerProvider != null
                ? transactionManagerProvider.getIfAvailable()
                : null);
    }

    public AuditMutationAspect(AuditLogRepository auditLogRepository) {
        this(auditLogRepository, (PlatformTransactionManager) null);
    }

    AuditMutationAspect(AuditLogRepository auditLogRepository,
                        PlatformTransactionManager transactionManager) {
        this.auditLogRepository = auditLogRepository;
        this.transactionManager = transactionManager;
        this.objectMapper = new ObjectMapper()
                .findAndRegisterModules()
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    @Around("@annotation(audit)")
    public Object aroundAuditedMethod(ProceedingJoinPoint joinPoint, Audit audit) throws Throwable {
        String methodName = joinPoint.getSignature().getName();
        String targetClass = joinPoint.getTarget().getClass().getSimpleName();
        String entityType = (audit.entityType() != null && !audit.entityType().isBlank())
                ? audit.entityType()
                : targetClass;

        // EmployeeServiceImpl already writes granular snapshots directly
        if ("EmployeeServiceImpl".equals(targetClass)) {
            return joinPoint.proceed();
        }

        Long targetId = extractIdFromArgs(joinPoint.getArgs());
        String previousSnapshot = captureBeforeState(entityType, targetId, joinPoint.getArgs());

        Object result = joinPoint.proceed();

        try {
            Long resolvedEntityId = extractIdFromObject(result);
            if (resolvedEntityId == null) {
                resolvedEntityId = (targetId != null) ? targetId : 0L;
            }

            String newSnapshot = sanitizeAndSerialize(result);
            String actor = resolveActor();
            String action = (entityType + "_" + methodName).toUpperCase(Locale.ROOT);

            AuditLog entry = new AuditLog(
                    action,
                    entityType,
                    resolvedEntityId,
                    actor,
                    "AOP mutation captured on " + targetClass + "." + methodName,
                    previousSnapshot,
                    newSnapshot
            );
            entry.setUserId(actor);

            saveAuditEntrySafely(entry);

            // Zero PII in application logs
            log.info("Audit recorded: action={}, entityType={}, entityId={}, userId={}",
                    action, entityType, resolvedEntityId, actor);
        } catch (Exception ex) {
            // Never let audit logging break the primary business transaction (e.g., payroll run)
            log.error("Failed to record audit log for {}.{}: {}", targetClass, methodName, ex.getMessage(), ex);
        }

        return result;
    }

    private void saveAuditEntrySafely(AuditLog entry) {
        if (transactionManager != null) {
            TransactionTemplate requiresNewTx = new TransactionTemplate(transactionManager);
            requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            requiresNewTx.executeWithoutResult(status -> auditLogRepository.save(entry));
        } else {
            auditLogRepository.save(entry);
        }
    }

    private String captureBeforeState(String entityType, Long id, Object[] args) {
        if (id != null && entityManager != null) {
            try {
                Class<?> entityClass = Class.forName("com.hrms.backend.entity." + entityType);
                Object existing = entityManager.find(entityClass, id);
                if (existing != null) {
                    return sanitizeAndSerialize(existing);
                }
            } catch (Exception ignored) {
            }
        }
        return (args != null && args.length > 0) ? sanitizeAndSerialize(args) : null;
    }

    private Long extractIdFromArgs(Object[] args) {
        if (args == null) return null;
        for (Object arg : args) {
            if (arg instanceof Long l) {
                return l;
            }
            Long id = extractIdFromObject(arg);
            if (id != null) return id;
        }
        return null;
    }

    private Long extractIdFromObject(Object obj) {
        if (obj == null) return null;
        if (obj instanceof Map<?, ?> map) {
            if (map.get("id") instanceof Number n) return n.longValue();
            if (map.get("batchId") instanceof Number n) return n.longValue();
        }
        try {
            Method getId = obj.getClass().getMethod("getId");
            Object val = getId.invoke(obj);
            if (val instanceof Number n) {
                return n.longValue();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public String sanitizeAndSerialize(Object value) {
        if (value == null) return null;
        try {
            Object converted = objectMapper.convertValue(value, Object.class);
            Object redacted = redactNode(converted);
            String json = objectMapper.writeValueAsString(redacted);
            return json.length() > 4000 ? json.substring(0, 4000) : json;
        } catch (Exception e) {
            return "[UNSERIALIZABLE:" + value.getClass().getSimpleName() + "]";
        }
    }

    private Object redactNode(Object node) {
        if (node instanceof Map<?, ?> rawMap) {
            Map<String, Object> clean = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : rawMap.entrySet()) {
                String key = String.valueOf(entry.getKey());
                if (PII_KEYS.contains(key.toLowerCase(Locale.ROOT))) {
                    clean.put(key, "***REDACTED***");
                } else {
                    clean.put(key, redactNode(entry.getValue()));
                }
            }
            return clean;
        }
        if (node instanceof Iterable<?> list) {
            List<Object> cleanList = new ArrayList<>();
            for (Object item : list) {
                cleanList.add(redactNode(item));
            }
            return cleanList;
        }
        return node;
    }

    private String resolveActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getName() != null
                && !"anonymousUser".equals(auth.getName())) {
            return auth.getName();
        }
        return "SYSTEM";
    }
}