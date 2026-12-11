package com.hrms.backend.payroll;

import com.hrms.backend.controller.PayrollJobController;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.entity.PayrollJob;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OrganizationRepository;
import com.hrms.backend.security.PayrollLockFilter;
import com.hrms.backend.service.AsyncPayrollQueueService;
import com.hrms.backend.service.PayrollFreezeService;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:stage4-safeguards-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
class Stage4PayrollSafeguardsTest {

    @Autowired private PayrollFreezeService payrollFreezeService;
    @Autowired private PayrollLockFilter payrollLockFilter;
    @Autowired private PayrollJobController payrollJobController;
    @Autowired private AsyncPayrollQueueService asyncPayrollQueueService;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private EmployeeRepository employeeRepository;
    @Autowired private AuditLogRepository auditLogRepository;

    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
        payrollFreezeService.setPayrollFreeze(false, "Test cleanup", "TEST");
    }

    private Authentication authAs(String email, String role) {
        return new UsernamePasswordAuthenticationToken(
                email, "pw", List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }

    private Organization ensureOrg() {
        return organizationRepository.findAll().stream().findFirst().orElseGet(() -> {
            Organization org = new Organization();
            org.setName("Quess Corp");
            return organizationRepository.saveAndFlush(org);
        });
    }

    @Test
    void taskN41_payrollFreezeBlocksRoutineAttendanceEdit_andAllowsSuperAdminOverrideWithAudit() throws Exception {
        payrollFreezeService.setPayrollFreeze(true, "Monthly payroll cutoff", "hr@hrms.test");
        assertTrue(payrollFreezeService.isPayrollFrozen());

        SecurityContextHolder.getContext().setAuthentication(authAs("emp@hrms.test", "EMPLOYEE"));
        MockHttpServletRequest empReq = new MockHttpServletRequest("POST", "/api/v1/attendance/check-in");
        empReq.setContentType("application/json");
        empReq.setContent("{\"employeeId\":1}".getBytes());
        MockHttpServletResponse empRes = new MockHttpServletResponse();
        AtomicBoolean empProceeded = new AtomicBoolean(false);
        FilterChain empChain = (req, res) -> empProceeded.set(true);

        payrollLockFilter.doFilter(empReq, empRes, empChain);
        assertEquals(403, empRes.getStatus());
        assertFalse(empProceeded.get());
        assertTrue(empRes.getContentAsString().contains("PAYROLL_FREEZE_ACTIVE"));

        SecurityContextHolder.getContext().setAuthentication(authAs("hr@hrms.test", "HR_ADMIN"));
        MockHttpServletRequest hrReq = new MockHttpServletRequest("PUT", "/api/v1/payroll/structure/1");
        hrReq.addHeader(PayrollLockFilter.ADMIN_OVERRIDE_HEADER, "true");
        MockHttpServletResponse hrRes = new MockHttpServletResponse();
        AtomicBoolean hrProceeded = new AtomicBoolean(false);

        payrollLockFilter.doFilter(hrReq, hrRes, (req, res) -> hrProceeded.set(true));
        assertEquals(403, hrRes.getStatus());
        assertFalse(hrProceeded.get());

        long auditBefore = auditLogRepository.count();
        SecurityContextHolder.getContext().setAuthentication(authAs("super@hrms.test", "SUPER_ADMIN"));
        MockHttpServletRequest superReq = new MockHttpServletRequest("POST", "/api/v1/attendance/check-in");
        superReq.addHeader(PayrollLockFilter.ADMIN_OVERRIDE_HEADER, "true");
        superReq.addHeader(PayrollLockFilter.OVERRIDE_REASON_HEADER, "Emergency hotfix");
        superReq.setContentType("application/json");
        superReq.setContent("{\"employeeId\":1}".getBytes());
        MockHttpServletResponse superRes = new MockHttpServletResponse();
        AtomicBoolean superProceeded = new AtomicBoolean(false);

        payrollLockFilter.doFilter(superReq, superRes, (req, res) -> superProceeded.set(true));
        assertTrue(superProceeded.get());
        assertTrue(auditLogRepository.count() > auditBefore);
    }

    @Test
    void taskN42_asyncPayrollReturns202Immediately_andCompletesInBackgroundWorker() throws Exception {
        Employee emp = new Employee();
        emp.setOrganization(ensureOrg());
        emp.setEmployeeCode("ASY001");
        emp.setFirstName("Async");
        emp.setLastName("Worker");
        emp.setEmail("async.worker@hrms.test");
        emp.setState("Telangana");
        emp.setStatus("ACTIVE");
        emp.setPanNumber("ABCDE1234F");
        emp.setBankAccountNumber("123456789012");
        employeeRepository.saveAndFlush(emp);

        Authentication adminAuth = authAs("finance@hrms.test", "FINANCE_ADMIN");
        SecurityContextHolder.getContext().setAuthentication(adminAuth);

        ResponseEntity<?> accepted =
                payrollJobController.enqueueByPath("2026-10", null, adminAuth);

        assertEquals(HttpStatus.ACCEPTED, accepted.getStatusCode());
        assertNotNull(accepted.getBody());
        Map<?, ?> acceptedBody = (Map<?, ?>) accepted.getBody();
        String jobId = (String) acceptedBody.get("jobId");
        assertNotNull(jobId);

        PayrollJob completed = null;
        for (int i = 0; i < 100; i++) {
            PayrollJob current = asyncPayrollQueueService.getJob(jobId).orElseThrow();
            if ("COMPLETED".equals(current.getStatus()) || "FAILED".equals(current.getStatus()) || "DLQ".equals(current.getStatus())) {
                completed = current;
                break;
            }
            Thread.sleep(100);
        }

        assertNotNull(completed, "Async payroll worker did not finish within timeout");
        assertEquals("COMPLETED", completed.getStatus(), "Job failed with error: " + completed.getErrorMessage());
        assertNotNull(completed.getBatchId());
        assertTrue(completed.getProcessedEmployees() >= 1);
    }
}