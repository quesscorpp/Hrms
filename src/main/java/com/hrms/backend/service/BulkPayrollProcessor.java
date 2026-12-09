package com.hrms.backend.service;

import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Payroll;
import com.hrms.backend.entity.PayrollBatch;
import com.hrms.backend.entity.PayrollBatch.BatchStatus;
import com.hrms.backend.entity.PayrollItem;
import com.hrms.backend.entity.SalaryStructure;

import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.PayrollRepository;
import com.hrms.backend.repository.PayrollBatchRepository;
import com.hrms.backend.repository.SalaryStructureRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class BulkPayrollProcessor {

    private static final Logger log = LoggerFactory.getLogger(BulkPayrollProcessor.class);

    private final EmployeeRepository employeeRepository;
    private final SalaryStructureRepository structureRepository;
    private final PayrollRepository payrollRepository;
    private final PayrollBatchRepository payrollBatchRepository;
    private final PayrollBatchService payrollBatchService;
    private final SalaryCalculationService salaryCalculationService;
    private final LeaveDataService leaveDataService;

    public BulkPayrollProcessor(
            EmployeeRepository employeeRepository,
            SalaryStructureRepository structureRepository,
            PayrollRepository payrollRepository,
            PayrollBatchRepository payrollBatchRepository,
            PayrollBatchService payrollBatchService,
            SalaryCalculationService salaryCalculationService,
            LeaveDataService leaveDataService) {

        this.employeeRepository = employeeRepository;
        this.structureRepository = structureRepository;
        this.payrollRepository = payrollRepository;
        this.payrollBatchRepository = payrollBatchRepository;
        this.payrollBatchService = payrollBatchService;
        this.salaryCalculationService = salaryCalculationService;
        this.leaveDataService = leaveDataService;
    }

    @Transactional
    public List<Payroll> processMonthlyPayroll(String monthStr) {
        Long batchId = null;

        try {
            // 1. Check whether the payroll month is locked
            payrollBatchService.assertMonthNotLocked(monthStr);

            YearMonth month;

            try {
                month = YearMonth.parse(monthStr);
            } catch (Exception e) {
                throw new IllegalArgumentException(
                        "Invalid payroll month. Use YYYY-MM format.");
            }

            // 2. Get existing batch or create a new one
            PayrollBatch batch = payrollBatchRepository
                    .findByPayrollMonth(monthStr)
                    .orElseGet(() -> {
                        PayrollBatch newBatch = new PayrollBatch();
                        newBatch.setPayrollMonth(monthStr);
                        return newBatch;
                    });

            batch.setStatus(BatchStatus.PROCESSING);
            batch = payrollBatchRepository.save(batch);
            batchId = batch.getId();

            // 3. Fetch all active employees
            List<Employee> employees =
                    employeeRepository.findByStatusIgnoreCase("ACTIVE");

            // 4. Fetch LOP days for all employees
            Map<Long, Double> lopDaysMap =
                    leaveDataService.getLopDaysForAllEmployees(month);

            List<Payroll> processedPayrolls = new ArrayList<>();

            double totalGross = 0.0;
            double totalDeductions = 0.0;
            double totalNet = 0.0;

            int totalWorkingDays = 26;

            // 5. Process each active employee
            for (Employee employee : employees) {

                String designation = employee.getDesignation();

                if (designation == null || designation.isBlank()) {
                    throw new IllegalStateException(
                            "Employee designation is missing for employee: "
                                    + employee.getId());
                }

                // Find the employee's salary structure
                SalaryStructure structure = structureRepository
                        .findByDesignationIgnoreCase(designation)
                        .orElseThrow(() -> new IllegalStateException(
                                "Salary structure not found for designation: "
                                        + designation));

                int lopDays = (int) Math.round(
                        lopDaysMap.getOrDefault(employee.getId(), 0.0));

                // 6. Call Naresh's SalaryCalculationService
                Map<String, Object> breakdown =
                        salaryCalculationService.calculateFromStructure(
                                structure,
                                lopDays,
                                totalWorkingDays,
                                0.0,
                                employee.getState()
                        );

                // 7. Find existing payroll or create a new one
                Payroll payroll = payrollRepository
                        .findByEmployeeIdAndPayrollMonth(
                                employee.getId(), monthStr)
                        .orElse(new Payroll());

                // Clear previous items when reprocessing
                payroll.getItems().clear();

                payroll.setEmployeeId(employee.getId());
                payroll.setEmployeeName(employee.getFullName());
                payroll.setPayrollMonth(monthStr);
                payroll.setBatchId(batch.getId());
                payroll.setStatus("Draft");

                // 8. Read calculated salary values
                double basic =
                        ((Number) breakdown.get("basic")).doubleValue();

                double hra =
                        ((Number) breakdown.get("hra")).doubleValue();

                double allowances =
                        ((Number) breakdown.get("allowances")).doubleValue();

                double gross =
                        ((Number) breakdown.get("grossSalary")).doubleValue();

                double pf =
                        ((Number) breakdown.get("pf")).doubleValue();

                double esi =
                        ((Number) breakdown.get("esi")).doubleValue();

                double professionalTax =
                        ((Number) breakdown.get("professionalTax")).doubleValue();

                double lopDeduction =
                        ((Number) breakdown.get("lopDeduction")).doubleValue();

                double deductions =
                        ((Number) breakdown.get("totalDeductions")).doubleValue();

                double net =
                        ((Number) breakdown.get("netSalary")).doubleValue();

                // 9. Add earnings to payroll_items
                payroll.addItem(
                        new PayrollItem("Basic Salary", "EARNING", basic));

                payroll.addItem(
                        new PayrollItem("HRA", "EARNING", hra));

                if (allowances > 0) {
                    payroll.addItem(
                            new PayrollItem("Allowances", "EARNING", allowances));
                }

                // 10. Add deductions to payroll_items
                payroll.addItem(
                        new PayrollItem("Employee PF", "DEDUCTION", pf));

                if (esi > 0) {
                    payroll.addItem(
                            new PayrollItem("Employee ESI", "DEDUCTION", esi));
                }

                if (professionalTax > 0) {
                    payroll.addItem(
                            new PayrollItem("Professional Tax",
                                    "DEDUCTION", professionalTax));
                }

                if (lopDeduction > 0) {
                    payroll.addItem(
                            new PayrollItem("Loss of Pay (LOP)",
                                    "DEDUCTION", lopDeduction));
                }

                // 11. Set payroll totals
                payroll.setGrossSalary(gross);
                payroll.setLopDeduction(lopDeduction);
                payroll.setTotalDeductions(deductions);
                payroll.setNetSalary(net);

                // 12. Save payroll and associated payroll items
                Payroll savedPayroll = payrollRepository.save(payroll);

                processedPayrolls.add(savedPayroll);

                totalGross += gross;
                totalDeductions += deductions;
                totalNet += net;
            }

            // 13. Update payroll batch totals
            batch.setTotalEmployees(processedPayrolls.size());
            batch.setTotalGross(totalGross);
            batch.setTotalDeductions(totalDeductions);
            batch.setTotalNet(totalNet);

            payrollBatchRepository.save(batch);

            return processedPayrolls;
        } catch (RuntimeException ex) {
            String resolvedBatchId = (batchId != null) ? String.valueOf(batchId) : "N/A";
            String resolvedOrgId = "ALL";
            int failedCount = 1;
            log.error("PAYROLL_JOB_FAILED jobType=BULK_PAYROLL batchId={} orgId={} failedCount={} month={} reason={}",
                    resolvedBatchId, resolvedOrgId, failedCount, monthStr, ex.getMessage(), ex);
            throw ex;
        }
    }
}