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
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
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
    private final AuditLogRepository auditLogRepository;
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
                             AuditLogRepository auditLogRepository,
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
        this.auditLogRepository = auditLogRepository;
        this.payrollService = payrollService;
        this.payrollAuditService = payrollAuditService;
        this.payrollAuditLogRepository = payrollAuditLogRepository;
        this.payrollReconciliationService = payrollReconciliationService;
        this.dynamicFormulaEngine = dynamicFormulaEngine;
        this.arrearsCalculationService = arrearsCalculationService;
        this.salaryRevisionRepository = salaryRevisionRepository;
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
        return ResponseEntity.status(HttpStatus.CREATED).body(componentRepository.save(component));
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
            existing.setDesignation(trimmedDesignation);
            existing.setComponents(new LinkedHashMap<>(structure.getComponents()));
            existing.setTotalEarnings(calculatedSum);
            return ResponseEntity.ok(structureRepository.save(existing));
        }

        structure.setDesignation(trimmedDesignation);
        structure.setTotalEarnings(calculatedSum);
        return ResponseEntity.status(HttpStatus.CREATED).body(structureRepository.save(structure));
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

        existing.setDesignation(trimmedDesignation);
        existing.setComponents(new LinkedHashMap<>(structure.getComponents()));
        existing.setTotalEarnings(calculateComponentsSum(structure.getComponents()));
        return ResponseEntity.ok(structureRepository.save(existing));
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

    // N-31: Returns payroll records for the latest batch version of the month
    @GetMapping("/draft/{month}")
    public ResponseEntity<?> getDraftPayrolls(@PathVariable String month) {
        return payrollBatchRepository.findTopByPayrollMonthOrderByVersionDesc(month)
                .map(latest -> ResponseEntity.ok(payrollRepository.findByBatchId(latest.getId())))
                .orElseGet(() -> ResponseEntity.ok(List.of()));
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

        payroll.setGrossSalary(newGross);
        payroll.setTotalDeductions(newDeductions);
        payroll.setNetSalary(newNet);
        Payroll updated = payrollRepository.save(payroll);

        String actor = (auth != null && auth.getName() != null && !auth.getName().isBlank())
                ? auth.getName()
                : "FINANCE_ADMIN";

        String prevSnapshot = String.format("gross=%.2f, deductions=%.2f, net=%.2f", oldGross, oldDeductions, oldNet);
        String newSnapshot = String.format("gross=%.2f, deductions=%.2f, net=%.2f", newGross, newDeductions, newNet);

        auditLogRepository.save(new AuditLog(
                "PAYROLL_MANUAL_ADJUSTMENT",
                "Payroll",
                payroll.getId(),
                actor,
                reason + " (" + prevSnapshot + " -> " + newSnapshot + ")",
                prevSnapshot,
                newSnapshot
        ));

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
        return ResponseEntity.status(HttpStatus.CREATED).body(salaryRevisionRepository.save(revision));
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