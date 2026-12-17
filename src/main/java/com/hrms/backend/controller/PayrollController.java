package com.hrms.backend.controller;

import com.hrms.backend.dto.ReconciliationReportDto;
import com.hrms.backend.entity.*;
import com.hrms.backend.repository.*;
import com.hrms.backend.service.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/payroll")
@CrossOrigin(originPatterns = "*")
public class PayrollController {

    private final SalaryComponentRepository componentRepository;
    private final SalaryStructureRepository structureRepository;
    private final PayrollRepository payrollRepository;
    private final PayrollBatchRepository payrollBatchRepository;
    private final PayrollBatchService payrollBatchService;
    private final AuditTrailService auditTrailService;
    private final PayrollProcessingService payrollService;
    private final PayrollAuditService payrollAuditService;
    private final PayrollAuditLogRepository payrollAuditLogRepository;
    private final PayrollReconciliationService payrollReconciliationService;
    private final DynamicFormulaEngine dynamicFormulaEngine;
    private final ArrearsCalculationService arrearsCalculationService;
    private final SalaryRevisionRepository salaryRevisionRepository;

    public PayrollController(SalaryComponentRepository componentRepository,
                             SalaryStructureRepository structureRepository,
                             PayrollRepository payrollRepository,
                             PayrollBatchRepository payrollBatchRepository,
                             PayrollBatchService payrollBatchService,
                             AuditTrailService auditTrailService,
                             PayrollProcessingService payrollService,
                             PayrollAuditService payrollAuditService,
                             PayrollAuditLogRepository payrollAuditLogRepository,
                             PayrollReconciliationService payrollReconciliationService,
                             DynamicFormulaEngine dynamicFormulaEngine,
                             ArrearsCalculationService arrearsCalculationService,
                             SalaryRevisionRepository salaryRevisionRepository) {
        this.componentRepository = componentRepository;
        this.structureRepository = structureRepository;
        this.payrollRepository = payrollRepository;
        this.payrollBatchRepository = payrollBatchRepository;
        this.payrollBatchService = payrollBatchService;
        this.auditTrailService = auditTrailService;
        this.payrollService = payrollService;
        this.payrollAuditService = payrollAuditService;
        this.payrollAuditLogRepository = payrollAuditLogRepository;
        this.payrollReconciliationService = payrollReconciliationService;
        this.dynamicFormulaEngine = dynamicFormulaEngine;
        this.arrearsCalculationService = arrearsCalculationService;
        this.salaryRevisionRepository = salaryRevisionRepository;
    }

    private Map<String, Object> snapshotStructure(SalaryStructure s) {
        Map<String, Object> map = new HashMap<>();
        map.put("id", s.getId());
        map.put("designation", s.getDesignation());
        map.put("components", s.getComponents() != null ? new LinkedHashMap<>(s.getComponents()) : Map.of());
        map.put("totalEarnings", s.getTotalEarnings());
        return map;
    }

    private Map<String, Object> snapshotComponent(SalaryComponent c) {
        Map<String, Object> map = new HashMap<>();
        map.put("id", c.getId());
        map.put("name", c.getName());
        map.put("type", c.getType());
        map.put("calculationType", c.getCalculationType());
        map.put("defaultValue", c.getDefaultValue());
        return map;
    }

    private Map<String, Object> snapshotRevision(SalaryRevision r) {
        Map<String, Object> map = new HashMap<>();
        map.put("id", r.getId());
        map.put("employeeId", r.getEmployeeId());
        map.put("effectiveDate", r.getEffectiveDate() != null ? r.getEffectiveDate().toString() : null);
        map.put("oldMonthlyGross", r.getOldMonthlyGross());
        map.put("newMonthlyGross", r.getNewMonthlyGross());
        return map;
    }

    @PostMapping("/components")
    public ResponseEntity<?> createComponent(@RequestBody SalaryComponent component) {
        if (component.getName() == null || component.getName().trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("message", "Component name is required"));
        }
        if (componentRepository.existsByNameIgnoreCase(component.getName().trim())) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Salary component already exists"));
        }
        component.setName(component.getName().trim());
        SalaryComponent saved = componentRepository.save(component);

        auditTrailService.recordMutation(
                "SALARY_COMPONENT_CREATED",
                "SalaryComponent",
                saved.getId(),
                null,
                snapshotComponent(saved),
                "Created salary component '" + saved.getName() + "'"
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/components")
    public ResponseEntity<?> getAllComponents() {
        List<SalaryComponent> components = componentRepository.findAll();
        return ResponseEntity.ok(components);
    }

    @PostMapping("/structure")
    public ResponseEntity<?> saveSalaryStructure(@RequestBody SalaryStructure structure) {
        ResponseEntity<?> validationError = validateSalaryStructure(structure);
        if (validationError != null) {
            return validationError;
        }

        String trimmedDesignation = structure.getDesignation().trim();
        double calculatedSum = calculateComponentsSum(structure.getComponents());

        Optional<SalaryStructure> existingOpt = structureRepository.findByDesignationIgnoreCase(trimmedDesignation);
        if (existingOpt.isPresent()) {
            SalaryStructure existing = existingOpt.get();
            Map<String, Object> oldSnapshot = snapshotStructure(existing);

            existing.setDesignation(trimmedDesignation);
            existing.setComponents(new LinkedHashMap<>(structure.getComponents()));
            existing.setTotalEarnings(calculatedSum);
            SalaryStructure updated = structureRepository.save(existing);

            auditTrailService.recordMutation(
                    "SALARY_STRUCTURE_UPDATED",
                    "SalaryStructure",
                    updated.getId(),
                    oldSnapshot,
                    snapshotStructure(updated),
                    "Updated salary structure for designation '" + trimmedDesignation + "'"
            );

            return ResponseEntity.ok(updated);
        }

        structure.setDesignation(trimmedDesignation);
        structure.setTotalEarnings(calculatedSum);
        SalaryStructure saved = structureRepository.save(structure);

        auditTrailService.recordMutation(
                "SALARY_STRUCTURE_CREATED",
                "SalaryStructure",
                saved.getId(),
                null,
                snapshotStructure(saved),
                "Created salary structure for designation '" + trimmedDesignation + "'"
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/structure")
    public ResponseEntity<?> getAllStructures() {
        List<SalaryStructure> structures = structureRepository.findAll();
        return ResponseEntity.ok(structures);
    }

    @GetMapping("/structure/{designation}")
    public ResponseEntity<?> getStructureByDesignation(@PathVariable String designation) {
        return structureRepository.findByDesignationIgnoreCase(designation.trim())
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("message", "Salary structure not found for designation: " + designation)));
    }

    @PutMapping("/structure/{id}")
    public ResponseEntity<?> updateSalaryStructure(@PathVariable Long id, @RequestBody SalaryStructure structure) {
        SalaryStructure existing = structureRepository.findById(id).orElse(null);
        if (existing == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Salary structure not found with id: " + id));
        }

        ResponseEntity<?> validationError = validateSalaryStructure(structure);
        if (validationError != null) {
            return validationError;
        }

        String trimmedDesignation = structure.getDesignation().trim();
        Optional<SalaryStructure> duplicate = structureRepository.findByDesignationIgnoreCase(trimmedDesignation);
        if (duplicate.isPresent() && !duplicate.get().getId().equals(id)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Another salary structure already exists for designation: " + trimmedDesignation));
        }

        Map<String, Object> oldSnapshot = snapshotStructure(existing);

        existing.setDesignation(trimmedDesignation);
        existing.setComponents(new LinkedHashMap<>(structure.getComponents()));
        existing.setTotalEarnings(calculateComponentsSum(structure.getComponents()));
        SalaryStructure updated = structureRepository.save(existing);

        auditTrailService.recordMutation(
                "SALARY_STRUCTURE_UPDATED",
                "SalaryStructure",
                updated.getId(),
                oldSnapshot,
                snapshotStructure(updated),
                "Updated salary structure #" + updated.getId() + " (" + trimmedDesignation + ")"
        );

        return ResponseEntity.ok(updated);
    }

    @PostMapping("/process/{month}")
    public ResponseEntity<?> processPayroll(@PathVariable String month) {
        return ResponseEntity.ok(payrollService.processMonthlyPayrollWithSummary(month));
    }

    @GetMapping("/process/{month}/status")
    public ResponseEntity<PayrollProcessingService.PayrollProgress> getPayrollProcessStatus(@PathVariable String month) {
        return ResponseEntity.ok(payrollService.getProcessingStatus(month));
    }

    @GetMapping("/process/{month}/errors")
    public ResponseEntity<List<PayrollProcessingService.PayrollErrorItem>> getPayrollProcessErrors(@PathVariable String month) {
        return ResponseEntity.ok(payrollService.getProcessingErrorsForMonth(month));
    }

    // N-31: Returns payroll records (including reviewStatus & reviewReason) for the latest batch version
    @GetMapping("/draft/{month}")
    public ResponseEntity<?> getDraftPayrolls(@PathVariable String month) {
        return payrollBatchRepository.findTopByPayrollMonthOrderByVersionDesc(month)
                .map(latest -> ResponseEntity.ok(payrollRepository.findByBatchId(latest.getId())))
                .orElseGet(() -> ResponseEntity.ok(List.of()));
    }

    // Per-employee Approve / Reject Selected review on a payroll draft row
    @PutMapping("/draft/{payrollId}/review")
    public ResponseEntity<?> reviewDraftPayroll(@PathVariable Long payrollId,
                                                @RequestBody(required = false) Map<String, Object> body,
                                                Authentication auth) {
        if (auth == null || auth.getAuthorities() == null || auth.getAuthorities().stream().noneMatch(a -> {
            String role = a.getAuthority();
            return "ROLE_HR_ADMIN".equals(role)
                    || "ROLE_FINANCE_ADMIN".equals(role)
                    || "ROLE_SUPER_ADMIN".equals(role);
        })) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "Only HR_ADMIN, FINANCE_ADMIN, or SUPER_ADMIN can review draft payrolls"));
        }

        Payroll payroll = payrollRepository.findById(payrollId).orElse(null);
        if (payroll == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Payroll draft record not found"));
        }

        boolean batchLocked = payroll.getBatchId() != null
                ? payrollBatchRepository.findById(payroll.getBatchId())
                        .map(b -> b.getStatus() == PayrollBatch.BatchStatus.LOCKED)
                        .orElse(false)
                : payrollBatchRepository.existsByPayrollMonthAndStatus(
                        payroll.getPayrollMonth(), PayrollBatch.BatchStatus.LOCKED);

        if (batchLocked || "Locked".equalsIgnoreCase(payroll.getStatus())) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Cannot review payroll draft because the month is already LOCKED"));
        }

        String rawStatus = (body != null && body.get("status") != null)
                ? body.get("status").toString().trim().toUpperCase(Locale.ROOT)
                : "";
        if (!"APPROVED".equals(rawStatus) && !"REJECTED".equals(rawStatus)) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "status must be APPROVED or REJECTED"));
        }

        String reason = (body != null && body.get("reason") != null)
                ? body.get("reason").toString().trim()
                : "";
        if ("REJECTED".equals(rawStatus) && reason.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "reason is required when status is REJECTED"));
        }

        String actor = (auth.getName() != null && !auth.getName().isBlank()) ? auth.getName().trim() : "ADMIN";
        LocalDateTime now = LocalDateTime.now();

        Map<String, Object> prevSnapshot = new LinkedHashMap<>();
        prevSnapshot.put("reviewStatus", payroll.getReviewStatus());
        prevSnapshot.put("reviewReason", payroll.getReviewReason());

        payroll.setReviewStatus(rawStatus);
        payroll.setReviewReason(reason.isEmpty() ? null : reason);
        payroll.setReviewedBy(actor);
        payroll.setReviewedAt(now);

        Payroll saved = payrollRepository.save(payroll);

        Map<String, Object> newSnapshot = new LinkedHashMap<>();
        newSnapshot.put("reviewStatus", saved.getReviewStatus());
        newSnapshot.put("reviewReason", saved.getReviewReason());
        newSnapshot.put("reviewedBy", saved.getReviewedBy());

        auditTrailService.recordMutation(
                "PAYROLL_DRAFT_" + rawStatus,
                "Payroll",
                saved.getId(),
                prevSnapshot,
                newSnapshot,
                reason.isEmpty() ? ("Marked draft row " + rawStatus) : reason
        );

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("id", saved.getId());
        response.put("batchId", saved.getBatchId());
        response.put("payrollMonth", saved.getPayrollMonth());
        response.put("employeeId", saved.getEmployeeId());
        response.put("employeeName", saved.getEmployeeName());
        response.put("grossSalary", saved.getGrossSalary());
        response.put("totalDeductions", saved.getTotalDeductions());
        response.put("netSalary", saved.getNetSalary());
        response.put("status", saved.getStatus());
        response.put("reviewStatus", saved.getReviewStatus());
        response.put("reviewReason", saved.getReviewReason());
        response.put("reviewedBy", saved.getReviewedBy());
        response.put("reviewedAt", saved.getReviewedAt());
        return ResponseEntity.ok(response);
    }

    // N-31: Fetch payroll records for any specific historical batch version
    @GetMapping("/batches/{batchId}/records")
    public ResponseEntity<?> getPayrollsByBatch(@PathVariable Long batchId) {
        return ResponseEntity.ok(payrollRepository.findByBatchId(batchId));
    }

    // N-34: Manual payroll override guarded by lock check and logged with previous_value / new_value
    @PutMapping("/{id}/adjust")
    public ResponseEntity<?> manualAdjustment(@PathVariable Long id,
                                              @RequestBody Map<String, Object> adjustments,
                                              Authentication auth) {
        Payroll payroll = payrollRepository.findById(id).orElse(null);
        if (payroll == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", "Payroll record not found"));
        }

        payrollBatchService.assertMonthNotLocked(payroll.getPayrollMonth());

        double oldGross = payroll.getGrossSalary() != null ? payroll.getGrossSalary() : 0.0;
        double oldDeductions = payroll.getTotalDeductions() != null ? payroll.getTotalDeductions() : 0.0;
        double oldNet = payroll.getNetSalary() != null ? payroll.getNetSalary() : 0.0;

        double newGross = round2(parseDoubleOrDefault(adjustments.get("grossSalary"), oldGross));
        double newDeductions = round2(parseDoubleOrDefault(adjustments.get("totalDeductions"), oldDeductions));
        if (newGross < 0.0 || newDeductions < 0.0) {
            return ResponseEntity.badRequest().body(Map.of("message", "grossSalary and totalDeductions cannot be negative"));
        }
        double newNet = round2(Math.max(0.0, newGross - newDeductions));

        String reason = adjustments.get("reason") != null && !adjustments.get("reason").toString().isBlank()
                ? adjustments.get("reason").toString().trim()
                : "Manual payroll adjustment";

        Map<String, Object> prevSnapshot = Map.of(
                "grossSalary", BigDecimal.valueOf(oldGross).setScale(2, RoundingMode.HALF_UP),
                "totalDeductions", BigDecimal.valueOf(oldDeductions).setScale(2, RoundingMode.HALF_UP),
                "netSalary", BigDecimal.valueOf(oldNet).setScale(2, RoundingMode.HALF_UP)
        );

        payroll.setGrossSalary(newGross);
        payroll.setTotalDeductions(newDeductions);
        payroll.setNetSalary(newNet);
        Payroll updated = payrollRepository.save(payroll);

        Map<String, Object> newSnapshot = Map.of(
                "grossSalary", BigDecimal.valueOf(newGross).setScale(2, RoundingMode.HALF_UP),
                "totalDeductions", BigDecimal.valueOf(newDeductions).setScale(2, RoundingMode.HALF_UP),
                "netSalary", BigDecimal.valueOf(newNet).setScale(2, RoundingMode.HALF_UP)
        );

        String actor = (auth != null && auth.getName() != null && !auth.getName().isBlank())
                ? auth.getName()
                : "FINANCE_ADMIN";

        auditTrailService.recordMutation(
                "PAYROLL_MANUAL_ADJUSTMENT",
                "Payroll",
                payroll.getId(),
                prevSnapshot,
                newSnapshot,
                reason
        );

        payrollAuditService.logChange(payroll.getId(), null, payroll.getEmployeeId(),
                payroll.getPayrollMonth(), "grossSalary", oldGross, newGross, actor, reason);
        payrollAuditService.logChange(payroll.getId(), null, payroll.getEmployeeId(),
                payroll.getPayrollMonth(), "totalDeductions", oldDeductions, newDeductions, actor, reason);
        payrollAuditService.logChange(payroll.getId(), null, payroll.getEmployeeId(),
                payroll.getPayrollMonth(), "netSalary", oldNet, newNet, actor, reason);

        return ResponseEntity.ok(updated);
    }

    @GetMapping("/audit-logs/{month}")
    public ResponseEntity<?> getPayrollAuditLogs(@PathVariable String month) {
        List<PayrollAuditLog> logs = payrollAuditLogRepository.findByPayrollMonthOrderByChangedAtDesc(month);
        return ResponseEntity.ok(logs);
    }

    @GetMapping("/{id}/audit-log")
    public ResponseEntity<?> getPayrollRowAuditLog(@PathVariable Long id) {
        if (!payrollRepository.existsById(id)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Payroll record not found"));
        }
        List<PayrollAuditLog> logs = payrollAuditLogRepository.findByPayrollIdOrderByChangedAtDesc(id);
        return ResponseEntity.ok(logs);
    }

    @GetMapping("/reconcile/{month}")
    public ResponseEntity<ReconciliationReportDto> reconcilePayroll(@PathVariable String month) {
        return ResponseEntity.ok(payrollReconciliationService.reconcileMonth(month));
    }

    @PostMapping("/evaluate-formula")
    public ResponseEntity<?> evaluateFormula(@RequestBody Map<String, Object> body) {
        String formula = body.get("formula") != null ? body.get("formula").toString() : null;
        BigDecimal fixedAmount = body.get("fixedAmount") != null
                ? new BigDecimal(body.get("fixedAmount").toString())
                : BigDecimal.ZERO;

        Map<String, BigDecimal> vars = new LinkedHashMap<>();
        if (body.get("variables") instanceof Map<?, ?> rawVars) {
            rawVars.forEach((k, v) -> {
                if (k != null && v != null) {
                    vars.put(k.toString(), new BigDecimal(v.toString()));
                }
            });
        }

        BigDecimal result = dynamicFormulaEngine.evaluate(formula, fixedAmount, vars);
        return ResponseEntity.ok(Map.of("formula", formula != null ? formula : "", "result", result));
    }

    @PostMapping("/calculate-arrears")
    public ResponseEntity<?> calculateArrears(@RequestBody Map<String, Object> body) {
        YearMonth month = YearMonth.parse(body.get("payrollMonth").toString());
        LocalDate effectiveDate = LocalDate.parse(body.get("revisionEffectiveDate").toString());
        BigDecimal oldGross = new BigDecimal(body.get("oldMonthlyGross").toString());
        BigDecimal newGross = new BigDecimal(body.get("newMonthlyGross").toString());

        BigDecimal arrears = arrearsCalculationService.calculateMidMonthArrears(month, effectiveDate, oldGross, newGross);
        return ResponseEntity.ok(Map.of(
                "payrollMonth", month.toString(),
                "revisionEffectiveDate", effectiveDate.toString(),
                "arrearsAmount", arrears
        ));
    }

    @PostMapping("/revisions")
    public ResponseEntity<?> createSalaryRevision(@RequestBody SalaryRevision revision) {
        if (revision.getEmployeeId() == null || revision.getEffectiveDate() == null
                || revision.getOldMonthlyGross() == null || revision.getNewMonthlyGross() == null) {
            return ResponseEntity.badRequest().body(Map.of(
                    "message", "employeeId, effectiveDate, oldMonthlyGross, and newMonthlyGross are required"));
        }
        SalaryRevision saved = salaryRevisionRepository.save(revision);

        auditTrailService.recordMutation(
                "SALARY_REVISION_CREATED",
                "SalaryRevision",
                saved.getId(),
                Map.of("employeeId", saved.getEmployeeId(), "oldMonthlyGross", saved.getOldMonthlyGross()),
                snapshotRevision(saved),
                "Created salary revision for employeeId=" + saved.getEmployeeId() + " effective " + saved.getEffectiveDate()
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/revisions/{employeeId}")
    public ResponseEntity<List<SalaryRevision>> getEmployeeRevisions(@PathVariable Long employeeId) {
        return ResponseEntity.ok(salaryRevisionRepository.findByEmployeeIdOrderByEffectiveDateDesc(employeeId));
    }

    private ResponseEntity<?> validateSalaryStructure(SalaryStructure structure) {
        if (structure.getDesignation() == null || structure.getDesignation().trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("message", "Designation is required"));
        }
        if (structure.getComponents() == null || structure.getComponents().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("message", "At least one salary component is required"));
        }
        double calculatedSum = calculateComponentsSum(structure.getComponents());
        if (structure.getTotalEarnings() != null && Math.abs(structure.getTotalEarnings() - calculatedSum) > 0.01) {
            return ResponseEntity.badRequest().body(Map.of(
                    "message", "Validation failed: totalEarnings (" + structure.getTotalEarnings() +
                            ") does not equal sum of components (" + calculatedSum + ")"
            ));
        }
        return null;
    }

    private double calculateComponentsSum(Map<String, Double> components) {
        return components.values().stream()
                .mapToDouble(Double::doubleValue)
                .sum();
    }

    private double parseDoubleOrDefault(Object raw, double fallback) {
        if (raw == null) return fallback;
        if (raw instanceof Number num) return num.doubleValue();
        try {
            return Double.parseDouble(raw.toString().trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid numeric value: " + raw);
        }
    }

    private double round2(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}