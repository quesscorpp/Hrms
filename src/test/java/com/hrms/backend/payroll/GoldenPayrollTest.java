package com.hrms.backend.payroll;

import com.hrms.backend.entity.*;
import com.hrms.backend.repository.*;
import com.hrms.backend.service.PayrollProcessingService;
import com.hrms.backend.service.SalaryCalculationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:golden-payroll-ci-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
class GoldenPayrollTest {

    @Autowired private SalaryCalculationService salaryCalculationService;
    @Autowired private PayrollProcessingService payrollProcessingService;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private EmployeeRepository employeeRepository;
    @Autowired private SalaryStructureRepository salaryStructureRepository;
    @Autowired private LeaveRequestRepository leaveRequestRepository;
    @Autowired private SalaryRevisionRepository salaryRevisionRepository;
    @Autowired private PayrollRepository payrollRepository;

    private Organization ensureOrg() {
        return organizationRepository.findAll().stream().findFirst().orElseGet(() -> {
            Organization org = new Organization();
            org.setName("Quess Corp");
            return organizationRepository.saveAndFlush(org);
        });
    }

    private static BigDecimal money(Object raw) {
        return BigDecimal.valueOf(((Number) raw).doubleValue()).setScale(2, RoundingMode.HALF_UP);
    }

    private static void assertExactAmount(String label, String expected, BigDecimal actual) {
        assertEquals(new BigDecimal(expected), actual,
                "GOLDEN PAYROLL DRIFT DETECTED for " + label + " (0.01+ variance blocks CI merge)");
    }

    @Test
    void goldenPersona1_standardFullMonth_pfCeilingNoEsi() {
        Map<String, Object> res = salaryCalculationService.calculateSalaryBreakdown(
                30000.00, 12000.00, 8000.00, 0.00, 0, 26, "Telangana");

        assertExactAmount("Standard Gross", "50000.00", money(res.get("grossSalary")));
        assertExactAmount("Standard PF (12% capped at 25000)", "3000.00", money(res.get("pf")));
        assertExactAmount("Standard ESI", "0.00", money(res.get("esi")));
        assertExactAmount("Standard PT", "200.00", money(res.get("professionalTax")));
        assertExactAmount("Standard Deductions", "3200.00", money(res.get("totalDeductions")));
        assertExactAmount("Standard Net Pay", "46800.00", money(res.get("netSalary")));
    }

    @Test
    void goldenPersona2_esiEligible_belowThreshold() {
        Map<String, Object> res = salaryCalculationService.calculateSalaryBreakdown(
                12000.00, 4000.00, 2000.00, 0.00, 0, 26, "Telangana");

        assertExactAmount("ESI Gross", "18000.00", money(res.get("grossSalary")));
        assertExactAmount("ESI PF (12%)", "1440.00", money(res.get("pf")));
        assertExactAmount("ESI Contribution (0.75%)", "135.00", money(res.get("esi")));
        assertExactAmount("ESI PT", "150.00", money(res.get("professionalTax")));
        assertExactAmount("ESI Deductions", "1725.00", money(res.get("totalDeductions")));
        assertExactAmount("ESI Net Pay", "16275.00", money(res.get("netSalary")));
    }

    @Test
    void goldenPersona3_midMonthJoiner_proratedHalfMonth() {
        Map<String, Object> res = salaryCalculationService.calculateMidMonthJoinerBreakdown(
                YearMonth.of(2026, 9),
                LocalDate.of(2026, 9, 16),
                24000.00, 10000.00, 6000.00,
                0.00, 0, 26, "Telangana");

        assertExactAmount("Mid-Month Joiner Gross", "20000.00", money(res.get("grossSalary")));
        assertExactAmount("Mid-Month Joiner PF", "1440.00", money(res.get("pf")));
        assertExactAmount("Mid-Month Joiner ESI (0.75%)", "150.00", money(res.get("esi")));
        assertExactAmount("Mid-Month Joiner PT", "150.00", money(res.get("professionalTax")));
        assertExactAmount("Mid-Month Joiner Deductions", "1740.00", money(res.get("totalDeductions")));
        assertExactAmount("Mid-Month Joiner Net Pay", "18260.00", money(res.get("netSalary")));
    }

    @Test
    void goldenPersona4_and_5_endToEndPipeline_lopAndMidMonthArrears() {
        String month = "2026-09";
        Organization org = ensureOrg();

        SalaryStructure lopStruct = new SalaryStructure();
        lopStruct.setDesignation("GOLDEN_LOP_DEV");
        Map<String, Double> lopComps = new LinkedHashMap<>();
        lopComps.put("Basic", 26000.0);
        lopComps.put("HRA", 10400.0);
        lopComps.put("Allowances", 2600.0);
        lopStruct.setComponents(lopComps);
        lopStruct.setTotalEarnings(39000.0);
        salaryStructureRepository.save(lopStruct);

        SalaryStructure arrStruct = new SalaryStructure();
        arrStruct.setDesignation("GOLDEN_ARREARS_DEV");
        Map<String, Double> arrComps = new LinkedHashMap<>();
        arrComps.put("Basic", 20000.0);
        arrComps.put("HRA", 10000.0);
        arrComps.put("Allowances", 10000.0);
        arrStruct.setComponents(arrComps);
        arrStruct.setTotalEarnings(40000.0);
        salaryStructureRepository.save(arrStruct);

        Employee lopEmp = new Employee();
        lopEmp.setOrganization(org);
        lopEmp.setEmployeeCode("GLD001");
        lopEmp.setFirstName("Golden");
        lopEmp.setLastName("Lop");
        lopEmp.setEmail("golden.lop@hrms.test");
        lopEmp.setDesignation("GOLDEN_LOP_DEV");
        lopEmp.setState("Telangana");
        lopEmp.setStatus("ACTIVE");
        lopEmp.setPanNumber("ABCDE1234F");
        lopEmp.setBankAccountNumber("123456789012");
        lopEmp = employeeRepository.save(lopEmp);

        LeaveRequest lopLeave = new LeaveRequest();
        lopLeave.setEmployeeId(lopEmp.getId());
        lopLeave.setLeaveType("UNPAID");
        lopLeave.setStartDate(LocalDate.of(2026, 9, 10));
        lopLeave.setEndDate(LocalDate.of(2026, 9, 11));
        lopLeave.setTotalDays(2.0);
        lopLeave.setStatus("APPROVED");
        leaveRequestRepository.save(lopLeave);

        Employee arrEmp = new Employee();
        arrEmp.setOrganization(org);
        arrEmp.setEmployeeCode("GLD002");
        arrEmp.setFirstName("Golden");
        arrEmp.setLastName("Arrears");
        arrEmp.setEmail("golden.arrears@hrms.test");
        arrEmp.setDesignation("GOLDEN_ARREARS_DEV");
        arrEmp.setState("Telangana");
        arrEmp.setStatus("ACTIVE");
        arrEmp.setPanNumber("FGHIJ5678K");
        arrEmp.setBankAccountNumber("987654321098");
        arrEmp = employeeRepository.save(arrEmp);

        SalaryRevision rev = new SalaryRevision();
        rev.setEmployeeId(arrEmp.getId());
        rev.setEffectiveDate(LocalDate.of(2026, 9, 16));
        rev.setOldMonthlyGross(new BigDecimal("40000.00"));
        rev.setNewMonthlyGross(new BigDecimal("46000.00"));
        salaryRevisionRepository.save(rev);

        Map<String, Object> summary = payrollProcessingService.processMonthlyPayrollWithSummary(month);
        Long batchId = (Long) summary.get("batchId");
        assertNotNull(batchId);

        List<Payroll> payrolls = payrollRepository.findByBatchId(batchId);
        Long lopEmpId = lopEmp.getId();
        Long arrEmpId = arrEmp.getId();

        Payroll lopPayroll = payrolls.stream().filter(p -> lopEmpId.equals(p.getEmployeeId())).findFirst().orElseThrow();
        assertExactAmount("E2E LOP Gross", "39000.00", money(lopPayroll.getGrossSalary()));
        assertExactAmount("E2E LOP Deduction (2/26 days)", "3000.00", money(lopPayroll.getLopDeduction()));
        assertExactAmount("E2E LOP Total Deductions", "6200.00", money(lopPayroll.getTotalDeductions()));
        assertExactAmount("E2E LOP Net Pay", "32800.00", money(lopPayroll.getNetSalary()));

        Payroll arrPayroll = payrolls.stream().filter(p -> arrEmpId.equals(p.getEmployeeId())).findFirst().orElseThrow();
        assertExactAmount("E2E Arrears Gross (40000 + 3000)", "43000.00", money(arrPayroll.getGrossSalary()));
        assertExactAmount("E2E Arrears Deductions", "2600.00", money(arrPayroll.getTotalDeductions()));
        assertExactAmount("E2E Arrears Net Pay", "40400.00", money(arrPayroll.getNetSalary()));
    }
}