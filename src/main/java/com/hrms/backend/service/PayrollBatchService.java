package com.hrms.backend.service;

import com.hrms.backend.entity.PayrollBatch;
import com.hrms.backend.entity.PayrollBatch.BatchStatus;
import com.hrms.backend.repository.PayrollBatchRepository;
import com.hrms.backend.repository.PayrollRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class PayrollBatchService {

    private final PayrollBatchRepository payrollBatchRepository;
    private final AuditTrailService auditTrailService;
    private final PayrollRepository payrollRepository;

    public PayrollBatchService(PayrollBatchRepository payrollBatchRepository,
                               AuditTrailService auditTrailService) {
        this(payrollBatchRepository, auditTrailService, null);
    }

    @Autowired
    public PayrollBatchService(PayrollBatchRepository payrollBatchRepository,
                               AuditTrailService auditTrailService,
                               PayrollRepository payrollRepository) {
        this.payrollBatchRepository = payrollBatchRepository;
        this.auditTrailService = auditTrailService;
        this.payrollRepository = payrollRepository;
    }

    public List<PayrollBatch> getAllBatches() {
        return payrollBatchRepository.findAll();
    }

    public PayrollBatch getBatchByMonth(String payrollMonth) {
        return payrollBatchRepository.findTopByPayrollMonthOrderByVersionDesc(payrollMonth)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "No payroll batch found for month: " + payrollMonth));
    }

    // Task N-23: Fetch full version history for a month
    public List<PayrollBatch> getBatchVersions(String payrollMonth) {
        return payrollBatchRepository.findByPayrollMonthOrderByVersionDesc(payrollMonth);
    }

    public boolean isMonthLocked(String payrollMonth) {
        return payrollMonth != null
                && payrollBatchRepository.existsByPayrollMonthAndStatus(payrollMonth, BatchStatus.LOCKED);
    }

    // Reusable N-19 guard
    public void assertMonthNotLocked(String payrollMonth) {
        if (isMonthLocked(payrollMonth)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Payroll batch for " + payrollMonth + " is LOCKED. Salary and attendance cannot be modified.");
        }
    }

    @Transactional
    public PayrollBatch createBatch(String payrollMonth, String createdBy) {
        validateMonthFormat(payrollMonth);
        if (payrollBatchRepository.findTopByPayrollMonthOrderByVersionDesc(payrollMonth).isPresent()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Payroll batch already exists for month: " + payrollMonth);
        }

        PayrollBatch saved = saveVersionedBatch(payrollMonth, 1, createdBy);

        Map<String, Object> newState = snapshotBatch(saved);
        auditTrailService.recordMutation(
                "PAYROLL_BATCH_CREATED",
                "PayrollBatch",
                saved.getId(),
                null,
                newState,
                "Created payroll batch v" + saved.getVersion() + " for " + payrollMonth
        );

        return saved;
    }

    // Task N-23: Creates an immutable new version (v1 -> v2 -> v3) whenever payroll is re-processed
    @Transactional
    public PayrollBatch createNextVersionBatch(String payrollMonth, String createdBy) {
        validateMonthFormat(payrollMonth);
        assertMonthNotLocked(payrollMonth);

        Optional<PayrollBatch> latest = payrollBatchRepository.findTopByPayrollMonthOrderByVersionDesc(payrollMonth);
        int nextVersion = latest.map(b -> (b.getVersion() != null ? b.getVersion() : 1) + 1).orElse(1);

        PayrollBatch saved = saveVersionedBatch(payrollMonth, nextVersion, createdBy);

        Map<String, Object> newState = snapshotBatch(saved);
        auditTrailService.recordMutation(
                "PAYROLL_BATCH_VERSION_CREATED",
                "PayrollBatch",
                saved.getId(),
                null,
                newState,
                "Created payroll batch v" + saved.getVersion() + " for " + payrollMonth
        );

        return saved;
    }

    private PayrollBatch saveVersionedBatch(String payrollMonth, int version, String createdBy) {
        YearMonth ym = YearMonth.parse(payrollMonth);
        PayrollBatch batch = new PayrollBatch(payrollMonth, createdBy);
        batch.setVersion(version);
        batch.setEffectiveFrom(ym.atDay(1));
        batch.setEffectiveTo(ym.atEndOfMonth());
        return payrollBatchRepository.save(batch);
    }

    private void validateMonthFormat(String payrollMonth) {
        if (payrollMonth == null || !payrollMonth.matches("\\d{4}-(0[1-9]|1[0-2])")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "payrollMonth must be in YYYY-MM format (e.g., 2026-11)");
        }
    }

    private void assertMonthCanBeLocked(String payrollMonth) {
        validateMonthFormat(payrollMonth);
        YearMonth targetMonth = YearMonth.parse(payrollMonth);
        YearMonth currentMonth = YearMonth.now();
        if (!targetMonth.isBefore(currentMonth)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Cannot lock payroll batch for " + payrollMonth
                            + " before the month has ended. Only completed past months (before "
                            + currentMonth + ") can be locked.");
        }
    }

    @Transactional
    public PayrollBatch transitionStatus(Long batchId, BatchStatus targetStatus, String actor) {
        PayrollBatch batch = payrollBatchRepository.findById(batchId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Payroll batch not found with id: " + batchId));

        BatchStatus current = batch.getStatus();

        if (current == BatchStatus.LOCKED) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Payroll batch for " + batch.getPayrollMonth() + " is already LOCKED and cannot be modified.");
        }

        boolean validTransition = switch (current) {
            case DRAFT -> targetStatus == BatchStatus.PROCESSING;
            case PROCESSING -> targetStatus == BatchStatus.APPROVED || targetStatus == BatchStatus.DRAFT;
            case APPROVED -> targetStatus == BatchStatus.LOCKED || targetStatus == BatchStatus.PROCESSING;
            case LOCKED -> false;
        };

        if (!validTransition) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid status transition from " + current + " to " + targetStatus);
        }

        if (targetStatus == BatchStatus.LOCKED) {
            assertMonthCanBeLocked(batch.getPayrollMonth());
        }

        Map<String, Object> oldState = snapshotBatch(batch);

        batch.setStatus(targetStatus);
        String performedBy = (actor == null || actor.isBlank()) ? "SYSTEM_ADMIN" : actor;

        if (targetStatus == BatchStatus.APPROVED) {
            batch.setApprovedBy(performedBy);
            batch.setApprovedAt(LocalDateTime.now());
        } else if (targetStatus == BatchStatus.LOCKED) {
            batch.setLockedBy(performedBy);
            batch.setLockedAt(LocalDateTime.now());
        }

        PayrollBatch saved = payrollBatchRepository.save(batch);
        Map<String, Object> newState = snapshotBatch(saved);

        auditTrailService.recordMutation(
                "PAYROLL_BATCH_STATUS_" + targetStatus.name(),
                "PayrollBatch",
                saved.getId(),
                oldState,
                newState,
                "Batch " + saved.getId() + " (" + saved.getPayrollMonth() + ") transitioned from " + current + " to " + targetStatus
        );

        return saved;
    }

    @Transactional
    public PayrollBatch unlockBatch(Long batchId, String reason, String actor) {
        if (reason == null || reason.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "A non-empty reason is required to unlock a payroll batch.");
        }

        PayrollBatch batch = payrollBatchRepository.findById(batchId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Payroll batch not found with id: " + batchId));

        if (batch.getStatus() != BatchStatus.LOCKED) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Only LOCKED payroll batches can be unlocked (current status: " + batch.getStatus() + ").");
        }

        if (payrollRepository != null) {
            boolean hasPaidPayslips = payrollRepository.findByBatchId(batchId).stream()
                    .anyMatch(p -> p.getStatus() != null && "PAID".equalsIgnoreCase(p.getStatus().trim()));
            if (hasPaidPayslips) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Cannot unlock payroll batch " + batchId + " (" + batch.getPayrollMonth()
                                + ") because finalized PAID payroll records exist for this batch.");
            }
        }

        Map<String, Object> oldState = snapshotBatch(batch);

        batch.setStatus(BatchStatus.DRAFT);
        batch.setLockedBy(null);
        batch.setLockedAt(null);
        batch.setApprovedBy(null);
        batch.setApprovedAt(null);

        PayrollBatch saved = payrollBatchRepository.save(batch);
        Map<String, Object> newState = snapshotBatch(saved);
        String performedBy = (actor == null || actor.isBlank()) ? "SUPER_ADMIN" : actor.trim();
        String safeReason = reason.trim();

        auditTrailService.recordMutation(
                "PAYROLL_BATCH_UNLOCKED",
                "PayrollBatch",
                saved.getId(),
                oldState,
                newState,
                "Batch " + saved.getId() + " (" + saved.getPayrollMonth()
                        + ") unlocked from LOCKED to DRAFT by " + performedBy + " | Reason: " + safeReason
        );

        return saved;
    }

    private Map<String, Object> snapshotBatch(PayrollBatch batch) {
        Map<String, Object> map = new HashMap<>();
        map.put("id", batch.getId());
        map.put("payrollMonth", batch.getPayrollMonth());
        map.put("version", batch.getVersion());
        map.put("status", batch.getStatus());
        map.put("approvedBy", batch.getApprovedBy());
        map.put("lockedBy", batch.getLockedBy());
        return map;
    }
}