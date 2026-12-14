package com.hrms.backend.integration;

import com.hrms.backend.entity.*;
import com.hrms.backend.repository.*;
import com.hrms.backend.service.AttendanceRegularizationAndOtService;
import com.hrms.backend.service.PayrollProcessingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:reg-ot-e2e-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
class RegularizationAndOtIntegrationTest {

    @Autowired private AttendanceRegularizationAndOtService regularizationAndOtService;
    @Autowired private PayrollProcessingService payrollProcessingService;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private ShiftRepository shiftRepository;
    @Autowired private EmployeeRepository employeeRepository;
    @Autowired private SalaryStructureRepository salaryStructureRepository;
    @Autowired private PayrollRepository payrollRepository;
    @Autowired private AuditLogRepository auditLogRepository;

    @Test
    void endToEnd_missedPunch_managerApprove_hrRegularize_and_otRequestToPayrollCalc() {
        // 1. Setup Organization, Shift (09:00-18:00, 60m break), SalaryStructure, and Employee
        Organization org = organizationRepository.findAll().stream().findFirst().orElseGet(() -> {
            Organization o = new Organization();
            o.setName("Quess Corp");
            return organizationRepository.saveAndFlush(o);
        });

        Shift dayShift = new Shift();
        dayShift.setName("DAY_SHIFT_E2E");
        dayShift.setStartTime(LocalTime.of(9, 0));
        dayShift.setEndTime(LocalTime.of(18, 0));
        dayShift.setGracePeriodMinutes(15);
        dayShift.setBreakDurationMinutes(60);
        dayShift = shiftRepository.saveAndFlush(dayShift);

        SalaryStructure struct = new SalaryStructure();
        struct.setDesignation("E2E_REG_OT_ENGINEER");
        Map<String, Double> comps = new LinkedHashMap<>();
        comps.put("Basic", 26000.00);
        comps.put("HRA", 10000.00);
        comps.put("Allowances", 4000.00);
        struct.setComponents(comps);
        struct.setTotalEarnings(40000.00);
        salaryStructureRepository.saveAndFlush(struct);

        Employee emp = new Employee();
        emp.setOrganization(org);
        emp.setShift(dayShift);
        emp.setEmployeeCode("E2E101");
        emp.setFirstName("Rohan");
        emp.setLastName("Kumar");
        emp.setEmail("rohan.kumar@hrms.test");
        emp.setDesignation("E2E_REG_OT_ENGINEER");
        emp.setState("Telangana");
        emp.setStatus("ACTIVE");
        emp.setPanNumber("ABCDE1234F");
        emp.setBankAccountNumber("123456789012");
        emp = employeeRepository.saveAndFlush(emp);

        LocalDate workDate = LocalDate.of(2026, 10, 15);

        // 2. Flow A: Missed Punch -> INCOMPLETE
        Attendance missed = regularizationAndOtService.reportMissedPunch(
                emp.getId(), workDate, LocalTime.of(9, 5));
        assertEquals("INCOMPLETE", missed.getStatus());
        assertFalse(Boolean.TRUE.equals(missed.getIsRegularized()));
        assertEquals(0L, missed.getWorkingMinutes());

        // 3. Flow A: Manager Approve -> MANAGER_APPROVED
        Attendance mgrApproved = regularizationAndOtService.managerApproveRegularization(
                missed.getId(), "manager@hrms.test");
        assertEquals("MANAGER_APPROVED", mgrApproved.getStatus());

        // 4. Flow A: HR Regularize -> PRESENT, 480 net mins, isRegularized = true
        Attendance regularized = regularizationAndOtService.hrFinalizeRegularization(
                missed.getId(), LocalTime.of(9, 0), LocalTime.of(18, 0), "hr.admin@hrms.test");
        assertTrue(Boolean.TRUE.equals(regularized.getIsRegularized()));
        assertEquals("PRESENT", regularized.getStatus());
        assertEquals(480L, regularized.getWorkingMinutes());

        // Verify AOP Audit Trail recorded Attendance mutations
        List<AuditLog> attendanceAudits = auditLogRepository
                .findByEntityTypeAndEntityIdOrderByTimestampDesc("Attendance", missed.getId());
        assertTrue(attendanceAudits.size() >= 3, "Expected AOP audit logs for missed punch, manager approve, and HR regularize");

        // 5. Flow B: Submit OT Request (8.00 hrs) -> Approve OT -> Monthly Payroll Calc
        OtRequest pendingOt = regularizationAndOtService.submitOtRequest(
                emp.getId(), workDate, new BigDecimal("8.00"), "Production migration");
        assertEquals("PENDING", pendingOt.getStatus());

        OtRequest approvedOt = regularizationAndOtService.approveOtRequest(
                pendingOt.getId(), "manager@hrms.test");
        assertEquals("APPROVED", approvedOt.getStatus());

        Map<String, Object> summary = payrollProcessingService.processMonthlyPayrollWithSummary("2026-10");
        Long batchId = (Long) summary.get("batchId");
        assertNotNull(batchId);

        Long targetEmpId = emp.getId();
        Payroll empPayroll = payrollRepository.findByBatchId(batchId).stream()
                .filter(p -> targetEmpId.equals(p.getEmployeeId()))
                .findFirst()
                .orElseThrow();

        // Base Gross = 40000.00 + OT (26000 / 208 * 2 * 8 = 2000.00) = 42000.00
        // Deductions = PF (3000.00) + PT (200.00) = 3200.00 -> Net Pay = 38800.00
        assertEquals(new BigDecimal("42000.00"),
                BigDecimal.valueOf(empPayroll.getGrossSalary()).setScale(2, RoundingMode.HALF_UP));
        assertEquals(new BigDecimal("3200.00"),
                BigDecimal.valueOf(empPayroll.getTotalDeductions()).setScale(2, RoundingMode.HALF_UP));
        assertEquals(new BigDecimal("38800.00"),
                BigDecimal.valueOf(empPayroll.getNetSalary()).setScale(2, RoundingMode.HALF_UP));
    }
}