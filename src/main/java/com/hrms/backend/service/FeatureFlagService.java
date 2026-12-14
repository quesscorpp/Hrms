package com.hrms.backend.service;

import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.OrganizationFeatureFlag;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.OrganizationFeatureFlagRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class FeatureFlagService {

    public static final List<String> DEFAULT_FLAGS = List.of(
            "ASSETS", "EXPENSES", "OFFBOARDING", "DYNAMIC_REPORTS", "ASYNC_PAYROLL", "DPDP_PII_MASKING"
    );

    private static final Map<String, String> DEFAULT_DISPLAY_NAMES = Map.of(
            "ASSETS", "Asset Management",
            "EXPENSES", "Expense Claims",
            "OFFBOARDING", "Offboarding Workflow",
            "DYNAMIC_REPORTS", "Dynamic Reports",
            "ASYNC_PAYROLL", "Async Payroll Queue",
            "DPDP_PII_MASKING", "DPDP PII Masking"
    );

    private static final Map<String, String> DEFAULT_DESCRIPTIONS = Map.of(
            "ASSETS", "Enable company asset inventory, assignment, and handover approvals",
            "EXPENSES", "Enable employee expense claims, receipts, and approval workflows",
            "OFFBOARDING", "Enable exit clearance Kanban and Full & Final settlement",
            "DYNAMIC_REPORTS", "Enable paginated report previews and CSV/XLSX exports",
            "ASYNC_PAYROLL", "Enable asynchronous Redis-backed payroll processing",
            "DPDP_PII_MASKING", "Mask sensitive PII fields according to DPDP compliance"
    );

    private final OrganizationFeatureFlagRepository flagRepository;
    private final AuditLogRepository auditLogRepository;

    public FeatureFlagService(OrganizationFeatureFlagRepository flagRepository,
                              AuditLogRepository auditLogRepository) {
        this.flagRepository = flagRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional(readOnly = true)
    public boolean isEnabled(Long organizationId, String flagKey) {
        if (organizationId == null || flagKey == null || flagKey.isBlank()) {
            return true;
        }
        return flagRepository.findByOrganizationIdAndFlagKeyIgnoreCase(organizationId, flagKey.trim())
                .map(OrganizationFeatureFlag::getEnabled)
                .orElse(true);
    }

    @Transactional(readOnly = true)
    public Map<String, Boolean> getEffectiveFlags(Long organizationId) {
        Map<String, Boolean> effective = new LinkedHashMap<>();
        for (String key : DEFAULT_FLAGS) {
            effective.put(key, true);
        }
        for (OrganizationFeatureFlag flag : flagRepository.findByOrganizationIdOrderByFlagKeyAsc(organizationId)) {
            effective.put(flag.getFlagKey().toUpperCase(Locale.ROOT), Boolean.TRUE.equals(flag.getEnabled()));
        }
        return effective;
    }

    @Transactional(readOnly = true)
    public List<Object> getDetailedFlags(Long organizationId) {
        Map<String, OrganizationFeatureFlag> stored = new LinkedHashMap<>();
        for (OrganizationFeatureFlag flag : flagRepository.findByOrganizationIdOrderByFlagKeyAsc(organizationId)) {
            stored.put(flag.getFlagKey().toUpperCase(Locale.ROOT), flag);
        }

        Map<String, Object> ordered = new LinkedHashMap<>();
        for (String key : DEFAULT_FLAGS) {
            OrganizationFeatureFlag saved = stored.get(key);
            boolean enabled = saved == null || Boolean.TRUE.equals(saved.getEnabled());
            String desc = (saved != null && saved.getDescription() != null && !saved.getDescription().isBlank())
                    ? saved.getDescription()
                    : DEFAULT_DESCRIPTIONS.getOrDefault(key, key);
            ordered.put(key, buildFlagItem(key, enabled, desc));
        }

        for (Map.Entry<String, OrganizationFeatureFlag> entry : stored.entrySet()) {
            if (!ordered.containsKey(entry.getKey())) {
                OrganizationFeatureFlag f = entry.getValue();
                ordered.put(entry.getKey(), buildFlagItem(entry.getKey(), Boolean.TRUE.equals(f.getEnabled()), f.getDescription()));
            }
        }
        return new ArrayList<>(ordered.values());
    }

    public Map<String, Object> toFlagItem(OrganizationFeatureFlag flag) {
        String key = flag.getFlagKey().toUpperCase(Locale.ROOT);
        String desc = (flag.getDescription() != null && !flag.getDescription().isBlank())
                ? flag.getDescription()
                : DEFAULT_DESCRIPTIONS.getOrDefault(key, key);
        Map<String, Object> item = buildFlagItem(key, Boolean.TRUE.equals(flag.getEnabled()), desc);
        item.put("organizationId", flag.getOrganizationId());
        return item;
    }

    @Transactional
    public OrganizationFeatureFlag setFlag(Long organizationId,
                                           String flagKey,
                                           boolean enabled,
                                           String description,
                                           String actor) {
        if (organizationId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "organizationId is required");
        }
        if (flagKey == null || flagKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "flagKey is required");
        }

        String normalizedKey = flagKey.trim().toUpperCase(Locale.ROOT);
        OrganizationFeatureFlag flag = flagRepository
                .findByOrganizationIdAndFlagKeyIgnoreCase(organizationId, normalizedKey)
                .orElseGet(OrganizationFeatureFlag::new);

        boolean previous = flag.getId() == null ? true : Boolean.TRUE.equals(flag.getEnabled());
        String resolvedActor = (actor == null || actor.isBlank()) ? "SYSTEM" : actor.trim();

        flag.setOrganizationId(organizationId);
        flag.setFlagKey(normalizedKey);
        flag.setEnabled(enabled);
        if (description != null && !description.isBlank()) {
            flag.setDescription(description.trim());
        } else if (flag.getDescription() == null) {
            flag.setDescription(DEFAULT_DESCRIPTIONS.getOrDefault(normalizedKey, normalizedKey));
        }
        flag.setUpdatedBy(resolvedActor);
        flag.setUpdatedAt(LocalDateTime.now());

        OrganizationFeatureFlag saved = flagRepository.save(flag);
        auditLogRepository.save(new AuditLog(
                "ORG_FEATURE_FLAG_UPDATED", "OrganizationFeatureFlag", saved.getId(), resolvedActor,
                "orgId=" + organizationId + " flag=" + normalizedKey,
                "enabled=" + previous, "enabled=" + enabled));
        return saved;
    }

    private Map<String, Object> buildFlagItem(String key, boolean enabled, String description) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("flagKey", key);
        item.put("displayName", DEFAULT_DISPLAY_NAMES.getOrDefault(key, toDisplayName(key)));
        item.put("description", description != null ? description : "");
        item.put("enabled", enabled);
        return item;
    }

    private String toDisplayName(String key) {
        String[] parts = key.toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb.toString();
    }
}