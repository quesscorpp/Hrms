package com.hrms.backend.service;

import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.SystemFlag;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.SystemFlagRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class PayrollFreezeService {

    public static final String PAYROLL_FREEZE_KEY = "PAYROLL_FREEZE";

    private final SystemFlagRepository systemFlagRepository;
    private final AuditLogRepository auditLogRepository;

    public PayrollFreezeService(SystemFlagRepository systemFlagRepository,
                                AuditLogRepository auditLogRepository) {
        this.systemFlagRepository = systemFlagRepository;
        this.auditLogRepository = auditLogRepository;
    }

    public boolean isPayrollFrozen() {
        return systemFlagRepository.findByFlagKeyIgnoreCase(PAYROLL_FREEZE_KEY)
                .map(SystemFlag::getEnabled)
                .orElse(false);
    }

    public SystemFlag getPayrollFreezeState() {
        return systemFlagRepository.findByFlagKeyIgnoreCase(PAYROLL_FREEZE_KEY)
                .orElseGet(() -> new SystemFlag(PAYROLL_FREEZE_KEY, false, "Default (unfrozen)", "SYSTEM"));
    }

    @Transactional
    public SystemFlag setPayrollFreeze(boolean enabled, String reason, String actor) {
        SystemFlag flag = systemFlagRepository.findByFlagKeyIgnoreCase(PAYROLL_FREEZE_KEY)
                .orElseGet(() -> new SystemFlag(PAYROLL_FREEZE_KEY, false, null, "SYSTEM"));

        boolean previous = Boolean.TRUE.equals(flag.getEnabled());
        String resolvedActor = (actor == null || actor.isBlank()) ? "SYSTEM" : actor.trim();
        String resolvedReason = (reason == null || reason.isBlank())
                ? (enabled ? "Payroll processing window active" : "Payroll processing window closed")
                : reason.trim();

        flag.setEnabled(enabled);
        flag.setReason(resolvedReason);
        flag.setUpdatedBy(resolvedActor);
        flag.setUpdatedAt(LocalDateTime.now());
        SystemFlag saved = systemFlagRepository.save(flag);

        auditLogRepository.save(new AuditLog(
                enabled ? "PAYROLL_FREEZE_ENABLED" : "PAYROLL_FREEZE_DISABLED",
                "SystemFlag",
                saved.getId() != null ? saved.getId() : 0L,
                resolvedActor,
                resolvedReason,
                "enabled=" + previous,
                "enabled=" + enabled
        ));

        return saved;
    }
}