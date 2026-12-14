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
    @Autowired private OtRequestRepository otRequestRepository;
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
    void goldenPersona4_5_6_endToEndPipeline_lopArrearsApprovedVsUnapprovedOt() {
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

        SalaryStructure otStruct = new SalaryStructure();
        otStruct.setDesignation("GOLDEN_OT_DEV");
        Map<String, Double> otComps = new LinkedHashMap<>();
        otComps.put("Basic", 26000.0);
        otComps.put("HRA", 10000.0);
        otComps.put("Allowances", 4000.0);
        otStruct.setComponents(otComps);
        otStruct.setTotalEarnings(40000.0);
        salaryStructureRepository.save(otStruct);

        // Persona 4: LOP employee (2 unpaid days)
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

        // Persona 5: Mid-month revision arrears employee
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

        // Persona 6A: Approved OT employee (8 approved hrs @ 2x hourly on Basic 26000 = 2000.00 OT pay)
        Employee approvedOtEmp = new Employee();
        approvedOtEmp.setOrganization(org);
        approvedOtEmp.setEmployeeCode("GLD003");
        approvedOtEmp.setFirstName("Golden");
        approvedOtEmp.setLastName("ApprovedOt");
        approvedOtEmp.setEmail("golden.approved.ot@hrms.test");
        approvedOtEmp.setDesignation("GOLDEN_OT_DEV");
        approvedOtEmp.setState("Telangana");
        approvedOtEmp.setStatus("ACTIVE");
        approvedOtEmp.setPanNumber("KLMNO9012P");
        approvedOtEmp.setBankAccountNumber("111222333444");
        approvedOtEmp = employeeRepository.save(approvedOtEmp);

        OtRequest approvedOt = new OtRequest();
        approvedOt.setEmployee(approvedOtEmp);
        approvedOt.setOtDate(LocalDate.of(2026, 9, 12));
        approvedOt.setOtHours(new BigDecimal("8.00"));
        approvedOt.setStatus("APPROVED");
        approvedOt.setReason("Release deployment support");
        otRequestRepository.save(approvedOt);

        // Persona 6B: Unapproved OT employee (PENDING + REJECTED OT must yield $0.00 OT pay)
        Employee unapprovedOtEmp = new Employee();
        unapprovedOtEmp.setOrganization(org);
        unapprovedOtEmp.setEmployeeCode("GLD004");
        unapprovedOtEmp.setFirstName("Golden");
        unapprovedOtEmp.setLastName("UnapprovedOt");
        unapprovedOtEmp.setEmail("golden.unapproved.ot@hrms.test");
        unapprovedOtEmp.setDesignation("GOLDEN_OT_DEV");
        unapprovedOtEmp.setState("Telangana");
        unapprovedOtEmp.setStatus("ACTIVE");
        unapprovedOtEmp.setPanNumber("PQRST3456U");
        unapprovedOtEmp.setBankAccountNumber("555666777888");
        unapprovedOtEmp = employeeRepository.save(unapprovedOtEmp);

        OtRequest pendingOt = new OtRequest();
        pendingOt.setEmployee(unapprovedOtEmp);
        pendingOt.setOtDate(LocalDate.of(2026, 9, 14));
        pendingOt.setOtHours(new BigDecimal("6.00"));
        pendingOt.setStatus("PENDING");
        pendingOt.setReason("Unapproved extra hours");
        otRequestRepository.save(pendingOt);

        OtRequest rejectedOt = new OtRequest();
        rejectedOt.setEmployee(unapprovedOtEmp);
        rejectedOt.setOtDate(LocalDate.of(2026, 9, 18));
        rejectedOt.setOtHours(new BigDecimal("4.00"));
        rejectedOt.setStatus("REJECTED");
        rejectedOt.setReason("Rejected OT claim");
        otRequestRepository.save(rejectedOt);

        Map<String, Object> summary = payrollProcessingService.processMonthlyPayrollWithSummary(month);
        Long batchId = (Long) summary.get("batchId");
        assertNotNull(batchId);

        List<Payroll> payrolls = payrollRepository.findByBatchId(batchId);
        Long lopEmpId = lopEmp.getId();
        Long arrEmpId = arrEmp.getId();
        Long approvedOtEmpId = approvedOtEmp.getId();
        Long unapprovedOtEmpId = unapprovedOtEmp.getId();

        Payroll lopPayroll = payrolls.stream().filter(p -> lopEmpId.equals(p.getEmployeeId())).findFirst().orElseThrow();
        assertExactAmount("E2E LOP Gross", "39000.00", money(lopPayroll.getGrossSalary()));
        assertExactAmount("E2E LOP Deduction (2/26 days)", "3000.00", money(lopPayroll.getLopDeduction()));
        assertExactAmount("E2E LOP Total Deductions", "6200.00", money(lopPayroll.getTotalDeductions()));
        assertExactAmount("E2E LOP Net Pay", "32800.00", money(lopPayroll.getNetSalary()));

        Payroll arrPayroll = payrolls.stream().filter(p -> arrEmpId.equals(p.getEmployeeId())).findFirst().orElseThrow();
        assertExactAmount("E2E Arrears Gross (40000 + 3000)", "43000.00", money(arrPayroll.getGrossSalary()));
        assertExactAmount("E2E Arrears Deductions", "2600.00", money(arrPayroll.getTotalDeductions()));
        assertExactAmount("E2E Arrears Net Pay", "40400.00", money(arrPayroll.getNetSalary()));

        // Approved OT: Base 40000 + 2000 OT = 42000.00 Gross; PF 3000 + PT 200 = 3200.00 Deductions -> 38800.00 Net
        Payroll approvedOtPayroll = payrolls.stream().filter(p -> approvedOtEmpId.equals(p.getEmployeeId())).findFirst().orElseThrow();
        assertExactAmount("E2E Approved OT Gross (40000 + 2000 OT)", "42000.00", money(approvedOtPayroll.getGrossSalary()));
        assertExactAmount("E2E Approved OT Deductions", "3200.00", money(approvedOtPayroll.getTotalDeductions()));
        assertExactAmount("E2E Approved OT Net Pay", "38800.00", money(approvedOtPayroll.getNetSalary()));

        // Unapproved OT (PENDING + REJECTED): $0.00 OT pay -> 40000.00 Gross, 3200.00 Deductions -> 36800.00 Net
        Payroll unapprovedOtPayroll = payrolls.stream().filter(p -> unapprovedOtEmpId.equals(p.getEmployeeId())).findFirst().orElseThrow();
        assertExactAmount("E2E Unapproved OT Gross ($0 OT)", "40000.00", money(unapprovedOtPayroll.getGrossSalary()));
        assertExactAmount("E2E Unapproved OT Deductions", "3200.00", money(unapprovedOtPayroll.getTotalDeductions()));
        assertExactAmount("E2E Unapproved OT Net Pay", "36800.00", money(unapprovedOtPayroll.getNetSalary()));
    }
}