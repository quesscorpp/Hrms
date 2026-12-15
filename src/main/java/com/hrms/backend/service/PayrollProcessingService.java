package com.hrms.backend.service;

import com.hrms.backend.audit.Audit;
import com.hrms.backend.entity.*;
import com.hrms.backend.exception.PayrollValidationException;
import com.hrms.backend.repository.*;
import com.hrms.backend.service.PayrollBulkInsertService.PayrollItemRow;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class PayrollProcessingService {

    private record BreakdownEntry(Map<String, Object> values) {}

    public record PayrollRecordItem(
            Long id,
            Long employeeId,
            String employeeName,
            Double grossSalary,
            Double totalDeductions,
            Double netSalary
    ) {}

    public record PayrollErrorItem(
            Long employeeId,
            String employeeName,
            String errorCode,
            String reason
    ) {}

    public record PayrollProgress(
            String status,
            int total,
            int processed,
            int failed
    ) {}

    private final Map<String, PayrollProgress> progressByMonth = new ConcurrentHashMap<>();

    private final EmployeeRepository employeeRepository;
    private final SalaryStructureRepository structureRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final OtRequestRepository otRequestRepository;
    private final PayrollRepository payrollRepository;
    private final PayrollBatchRepository payrollBatchRepository;
    private final PayrollBatchService payrollBatchService;
    private final SalaryCalculationService salaryCalculationService;
    private final PayrollValidationService payrollValidationService;
    private final PayrollBulkInsertService payrollBulkInsertService;
    private final SalaryRevisionRepository salaryRevisionRepository;
    private final ArrearsCalculationService arrearsCalculationService;
    private final PayrollProcessingErrorRepository payrollProcessingErrorRepository;

    public PayrollProcessingService(
            EmployeeRepository employeeRepository,
            SalaryStructureRepository structureRepository,
            LeaveRequestRepository leaveRequestRepository,
            OtRequestRepository otRequestRepository,
            PayrollRepository payrollRepository,
            PayrollBatchRepository payrollBatchRepository,
            PayrollBatchService payrollBatchService,
            SalaryCalculationService salaryCalculationService,
            PayrollValidationService payrollValidationService,
            PayrollBulkInsertService payrollBulkInsertService,
            SalaryRevisionRepository salaryRevisionRepository,
            ArrearsCalculationService arrearsCalculationService,
            PayrollProcessingErrorRepository payrollProcessingErrorRepository
    ) {
        this.employeeRepository = employeeRepository;
        this.structureRepository = structureRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.otRequestRepository = otRequestRepository;
        this.payrollRepository = payrollRepository;
        this.payrollBatchRepository = payrollBatchRepository;
        this.payrollBatchService = payrollBatchService;
        this.salaryCalculationService = salaryCalculationService;
        this.payrollValidationService = payrollValidationService;
        this.payrollBulkInsertService = payrollBulkInsertService;
        this.salaryRevisionRepository = salaryRevisionRepository;
        this.arrearsCalculationService = arrearsCalculationService;
        this.payrollProcessingErrorRepository = payrollProcessingErrorRepository;
    }

    public PayrollProgress getProcessingStatus(String monthStr) {
        return progressByMonth.getOrDefault(
                monthStr,
                new PayrollProgress("NOT_STARTED", 0, 0, 0)
        );
    }

    @Transactional
    public List<Payroll> processMonthlyPayroll(String monthStr) {
        Map<String, Object> summary = processMonthlyPayrollWithSummary(monthStr);
        Long batchId = (Long) summary.get("batchId");
        return payrollRepository.findByBatchId(batchId);
    }

    @Transactional
    @Audit(entityType = "Payroll")
    public Map<String, Object> processMonthlyPayrollWithSummary(String monthStr) {
        YearMonth ym;
        try {
            ym = YearMonth.parse(monthStr);
        } catch (java.time.format.DateTimeParseException e) {
            throw new IllegalArgumentException("Invalid payroll month. Expected YYYY-MM.");
        }

        // N-31: Assert month is not LOCKED and create a new immutable versioned batch (v1 -> v2 -> v3)
        PayrollBatch batch = payrollBatchService.createNextVersionBatch(monthStr, "SYSTEM");

        LocalDate startOfMonth = ym.atDay(1);
        LocalDate endOfMonth = ym.atEndOfMonth();
        int workingDaysInMonth = 26;

        List<Employee> employees = employeeRepository.findAll();
        int totalEmployees = employees.size();
        int processedCount = 0;
        int failedCount = 0;
        progressByMonth.put(monthStr, new PayrollProgress("PROCESSING", totalEmployees, 0, 0));

        try {
            List<SalaryStructure> allStructures = structureRepository.findAll();
            SalaryStructure fallbackStructure = allStructures.isEmpty() ? null : allStructures.get(0);

            Map<String, SalaryStructure> structureByDesignation = new HashMap<>();
            for (SalaryStructure s : allStructures) {
                if (s.getDesignation() != null && !s.getDesignation().isBlank()) {
                    structureByDesignation.putIfAbsent(s.getDesignation().trim().toLowerCase(), s);
                }
            }

            Map<Long, Double> lopDaysByEmployee = new HashMap<>();
            List<LeaveRequest> approvedLeaves = leaveRequestRepository
                    .findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual("APPROVED", endOfMonth, startOfMonth);
            for (LeaveRequest leave : approvedLeaves) {
                String type = leave.getLeaveType();
                if ("UNPAID".equalsIgnoreCase(type) || "LOP".equalsIgnoreCase(type)) {
                    double days;
                    if (leave.getStartDate() != null && leave.getEndDate() != null) {
                        LocalDate overlapStart = leave.getStartDate().isAfter(startOfMonth) ? leave.getStartDate() : startOfMonth;
                        LocalDate overlapEnd = leave.getEndDate().isBefore(endOfMonth) ? leave.getEndDate() : endOfMonth;
                        double overlapDays = ChronoUnit.DAYS.between(overlapStart, overlapEnd) + 1;
                        double recorded = leave.getTotalDays();
                        days = (recorded > 0 && recorded < overlapDays) ? recorded : overlapDays;
                    } else {
                        days = leave.getTotalDays();
                    }
                    lopDaysByEmployee.merge(leave.getEmployeeId(), days, Double::sum);
                }
            }

            Map<Long, List<SalaryRevision>> revisionsByEmployee = new HashMap<>();
            for (SalaryRevision rev : salaryRevisionRepository
                    .findByEffectiveDateBetweenOrderByEffectiveDateAsc(startOfMonth, endOfMonth)) {
                revisionsByEmployee
                        .computeIfAbsent(rev.getEmployeeId(), k -> new ArrayList<>())
                        .add(rev);
            }

            // Batch-fetch all APPROVED OT requests for the month in a single query (eliminates N+1 per employee)
            Map<Long, Double> approvedOtHoursByEmployee = new HashMap<>();
            for (OtRequest ot : otRequestRepository.findByStatusAndOtDateBetween("APPROVED", startOfMonth, endOfMonth)) {
                if (ot.getEmployee() != null && ot.getEmployee().getId() != null && ot.getOtHours() != null) {
                    approvedOtHoursByEmployee.merge(
                            ot.getEmployee().getId(),
                            ot.getOtHours().doubleValue(),
                            Double::sum
                    );
                }
            }

            List<Payroll> payrollHeaders = new ArrayList<>(employees.size());
            List<BreakdownEntry> breakdowns = new ArrayList<>(employees.size());
            List<PayrollErrorItem> errors = new ArrayList<>();

            double batchTotalGross = 0.0;
            double batchTotalDeductions = 0.0;
            double batchTotalNet = 0.0;

            for (Employee emp : employees) {
                if (emp.getStatus() != null && !"ACTIVE".equalsIgnoreCase(emp.getStatus())) {
                    processedCount++;
                    progressByMonth.put(monthStr, new PayrollProgress("PROCESSING", totalEmployees, processedCount, failedCount));
                    continue;
                }

                int lopDays = (int) Math.round(lopDaysByEmployee.getOrDefault(emp.getId(), 0.0));

                try {
                    payrollValidationService.validateEmployeeForPayroll(
                            emp.getId(),
                            emp.getBankAccountNumber(),
                            emp.getPanNumber(),
                            lopDays,
                            workingDaysInMonth
                    );
                } catch (PayrollValidationException ex) {
                    errors.add(new PayrollErrorItem(
                            emp.getId(),
                            emp.getFullName(),
                            ex.getErrorCode(),
                            ex.getMessage()
                    ));
                    failedCount++;
                    progressByMonth.put(monthStr, new PayrollProgress("PROCESSING", totalEmployees, processedCount, failedCount));
                    continue;
                }

                SalaryStructure matchedStructure = (emp.getDesignation() != null)
                        ? structureByDesignation.getOrDefault(emp.getDesignation().trim().toLowerCase(), fallbackStructure)
                        : fallbackStructure;

                BigDecimal arrearsAmount = BigDecimal.ZERO;
                for (SalaryRevision rev : revisionsByEmployee.getOrDefault(emp.getId(), List.of())) {
                    arrearsAmount = arrearsAmount.add(
                            arrearsCalculationService.calculateMidMonthArrears(
                                    ym, rev.getEffectiveDate(), rev.getOldMonthlyGross(), rev.getNewMonthlyGross()
                            )
                    );
                }
                double arrears = arrearsAmount.setScale(2, RoundingMode.HALF_UP).doubleValue();

                // Only APPROVED OT requests contribute to OT pay; PENDING/REJECTED yield 0 hours ($0 OT pay)
                double approvedOtHours = approvedOtHoursByEmployee.getOrDefault(emp.getId(), 0.0);

                Map<String, Object> calc;
                if (matchedStructure != null && matchedStructure.getComponents() != null
                        && !matchedStructure.getComponents().isEmpty()) {
                    calc = salaryCalculationService.calculateFromStructureWithArrearsAndOt(
                            matchedStructure, arrears, approvedOtHours, lopDays, workingDaysInMonth, 0.0, emp.getState(), endOfMonth);
                } else {
                    calc = salaryCalculationService.calculateSalaryBreakdownWithArrearsAndOt(
                            15000.0, 6000.0, 4000.0, arrears, approvedOtHours, 0.0, lopDays, workingDaysInMonth, emp.getState());
                }

                double gross = round2(((Number) calc.get("grossSalary")).doubleValue());
                double totalDeductions = round2(((Number) calc.get("totalDeductions")).doubleValue());
                double lopDeduction = round2(((Number) calc.get("lopDeduction")).doubleValue());
                double net = round2(((Number) calc.get("netSalary")).doubleValue());

                Payroll payroll = new Payroll();
                payroll.setBatchId(batch.getId());
                payroll.setEmployeeId(emp.getId());
                payroll.setEmployeeName(emp.getFullName());
                payroll.setPayrollMonth(monthStr);
                payroll.setStatus("Draft");
                payroll.setGrossSalary(gross);
                payroll.setLopDeduction(lopDeduction);
                payroll.setTotalDeductions(totalDeductions);
                payroll.setNetSalary(net);

                payrollHeaders.add(payroll);
                breakdowns.add(new BreakdownEntry(calc));

                batchTotalGross += gross;
                batchTotalDeductions += totalDeductions;
                batchTotalNet += net;

                processedCount++;
                progressByMonth.put(monthStr, new PayrollProgress("PROCESSING", totalEmployees, processedCount, failedCount));
            }

            List<Payroll> savedPayrolls = payrollRepository.saveAllAndFlush(payrollHeaders);

            List<PayrollItemRow> itemRows = new ArrayList<>(savedPayrolls.size() * 8);
            for (int i = 0; i < savedPayrolls.size(); i++) {
                Long payrollId = savedPayrolls.get(i).getId();
                Map<String, Object> calc = breakdowns.get(i).values();

                addRowIfPositive(itemRows, payrollId, "Basic", "EARNING", calc.get("basic"));
                addRowIfPositive(itemRows, payrollId, "HRA", "EARNING", calc.get("hra"));
                addRowIfPositive(itemRows, payrollId, "Allowances", "EARNING", calc.get("allowances"));
                addRowIfPositive(itemRows, payrollId, "Arrears", "EARNING", calc.get("arrears"));
                addRowIfPositive(itemRows, payrollId, "Overtime", "EARNING", calc.get("otPay"));
                addRowIfPositive(itemRows, payrollId, "PF", "DEDUCTION", calc.get("pf"));
                addRowIfPositive(itemRows, payrollId, "ESI", "DEDUCTION", calc.get("esi"));
                addRowIfPositive(itemRows, payrollId, "Professional Tax", "DEDUCTION", calc.get("professionalTax"));
                addRowIfPositive(itemRows, payrollId, "Loss of Pay (LOP)", "DEDUCTION", calc.get("lopDeduction"));
            }
            payrollBulkInsertService.batchInsertPayrollItems(itemRows);

            double finalGross = round2(batchTotalGross);
            double finalDeductions = round2(batchTotalDeductions);
            double finalNet = round2(batchTotalNet);

            batch.setTotalEmployees(savedPayrolls.size());
            batch.setTotalGross(finalGross);
            batch.setTotalDeductions(finalDeductions);
            batch.setTotalNet(finalNet);
            payrollBatchRepository.save(batch);

            if (!errors.isEmpty()) {
                List<PayrollProcessingError> errorEntities = new ArrayList<>(errors.size());
                for (PayrollErrorItem err : errors) {
                    errorEntities.add(new PayrollProcessingError(
                            batch.getId(),
                            monthStr,
                            err.employeeId(),
                            err.employeeName(),
                            err.errorCode(),
                            err.reason()
                    ));
                }
                payrollProcessingErrorRepository.saveAll(errorEntities);
            }

            List<PayrollRecordItem> recordSummaries = new ArrayList<>(savedPayrolls.size());
            for (Payroll p : savedPayrolls) {
                recordSummaries.add(new PayrollRecordItem(
                        p.getId(),
                        p.getEmployeeId(),
                        p.getEmployeeName(),
                        p.getGrossSalary(),
                        p.getTotalDeductions(),
                        p.getNetSalary()
                ));
            }

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("message", "Payroll processed");
            response.put("batchId", batch.getId());
            response.put("batchVersion", batch.getVersion());
            response.put("totalEmployeesProcessed", savedPayrolls.size());
            response.put("totalGross", finalGross);
            response.put("totalDeductions", finalDeductions);
            response.put("totalNet", finalNet);
            response.put("records", recordSummaries);
            response.put("errors", errors);

            progressByMonth.put(monthStr, new PayrollProgress("COMPLETED", totalEmployees, processedCount, failedCount));
            return response;
        } catch (RuntimeException ex) {
            progressByMonth.put(monthStr, new PayrollProgress("FAILED", totalEmployees, processedCount, failedCount));
            throw ex;
        }
    }

    @Transactional(readOnly = true)
    public List<PayrollErrorItem> getProcessingErrorsForMonth(String monthStr) {
        return payrollBatchRepository.findTopByPayrollMonthOrderByVersionDesc(monthStr)
                .map(latestBatch -> payrollProcessingErrorRepository.findByBatchIdOrderByIdAsc(latestBatch.getId())
                        .stream()
                        .map(e -> new PayrollErrorItem(
                                e.getEmployeeId(),
                                e.getEmployeeName(),
                                e.getErrorCode(),
                                e.getReason()
                        ))
                        .toList())
                .orElseGet(List::of);
    }

    private void addRowIfPositive(List<PayrollItemRow> rows, Long payrollId, String name, String type, Object rawAmount) {
        if (rawAmount instanceof Number num && num.doubleValue() > 0.0) {
            BigDecimal bd = BigDecimal.valueOf(num.doubleValue()).setScale(2, RoundingMode.HALF_UP);
            rows.add(new PayrollItemRow(payrollId, name, type, bd));
        }
    }

    private double round2(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}