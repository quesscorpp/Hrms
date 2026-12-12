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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class FeatureFlagService {

    public static final List<String> DEFAULT_FLAGS = List.of(
            "ASSETS", "EXPENSES", "OFFBOARDING", "DYNAMIC_REPORTS", "ASYNC_PAYROLL", "DPDP_PII_MASKING"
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
}