package com.hrms.backend.service;

import com.hrms.backend.controller.PayrollController;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.ExpenseClaim;
import com.hrms.backend.entity.Payroll;
import com.hrms.backend.entity.PayrollBatch;
import com.hrms.backend.exception.StrictWorkTimeException;
import com.hrms.backend.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExpenseSelfApprovalAndDraftReviewTest {

    @Mock private ExpenseClaimRepository expenseClaimRepository;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private S3Service s3Service;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private PayrollRepository payrollRepository;
    @Mock private PayrollBatchRepository payrollBatchRepository;
    @Mock private AuditTrailService auditTrailService;

    @Test
    void expenseApproveAndReject_forbidSelfApprovalAndPopulateReviewerName() {
        ExpenseService service = new ExpenseService(
                expenseClaimRepository, employeeRepository, s3Service, auditLogRepository);

        Employee swagtika = new Employee();
        swagtika.setId(7L);
        swagtika.setFirstName("Swagtika");
        swagtika.setLastName("Prusty");
        swagtika.setEmail("swagtika@hrms.test");

        Employee manager = new Employee();
        manager.setId(99L);
        manager.setFirstName("Anita");
        manager.setLastName("Rao");
        manager.setEmail("anita@hrms.test");

        ExpenseClaim claim = new ExpenseClaim();
        claim.setId(50L);
        claim.setEmployeeId(7L);
        claim.setTitle("4 wheeler");
        claim.setAmount(new BigDecimal("3000.00"));
        claim.setStatus("PENDING");

        when(expenseClaimRepository.findById(50L)).thenReturn(Optional.of(claim));
        when(employeeRepository.findById(7L)).thenReturn(Optional.of(swagtika));
        when(employeeRepository.findFirstByEmailIgnoreCase("swagtika@hrms.test")).thenReturn(Optional.of(swagtika));
        when(employeeRepository.findFirstByEmailIgnoreCase("anita@hrms.test")).thenReturn(Optional.of(manager));
        when(expenseClaimRepository.save(any(ExpenseClaim.class))).thenAnswer(inv -> inv.getArgument(0));

        StrictWorkTimeException approveSelf = assertThrows(StrictWorkTimeException.class,
                () -> service.approveClaim(50L, "ok", "swagtika@hrms.test"));
        assertEquals(HttpStatus.FORBIDDEN, approveSelf.getStatus());
        assertEquals("SELF_APPROVAL_FORBIDDEN", approveSelf.getErrorCode());

        StrictWorkTimeException managerSelf = assertThrows(StrictWorkTimeException.class,
                () -> service.managerApprove(50L, "swagtika@hrms.test"));
        assertEquals(HttpStatus.FORBIDDEN, managerSelf.getStatus());
        assertEquals("SELF_APPROVAL_FORBIDDEN", managerSelf.getErrorCode());

        StrictWorkTimeException rejectSelf = assertThrows(StrictWorkTimeException.class,
                () -> service.rejectClaim(50L, "duplicate", "swagtika@hrms.test"));
        assertEquals(HttpStatus.FORBIDDEN, rejectSelf.getStatus());
        assertEquals("SELF_APPROVAL_FORBIDDEN", rejectSelf.getErrorCode());

        ExpenseClaim approved = service.approveClaim(50L, "verified", "anita@hrms.test");
        assertEquals("MANAGER_APPROVED", approved.getStatus());
        assertEquals("Anita Rao", approved.getReviewedBy());
        assertNotNull(approved.getReviewedAt());
    }

    @Test
    void reviewDraftPayroll_enforcesRolesLockConflictAndReason() {
        PayrollController controller = new PayrollController(
                null, null, payrollRepository, payrollBatchRepository, null, auditTrailService,
                null, null, null, null, null, null, null);

        Authentication employeeAuth = new UsernamePasswordAuthenticationToken(
                "emp@hrms.test", "n/a", List.of(new SimpleGrantedAuthority("ROLE_EMPLOYEE")));
        Authentication hrAuth = new UsernamePasswordAuthenticationToken(
                "hr@hrms.test", "n/a", List.of(new SimpleGrantedAuthority("ROLE_HR_ADMIN")));

        assertEquals(HttpStatus.FORBIDDEN,
                controller.reviewDraftPayroll(10L, Map.<String, Object>of("status", "APPROVED"), employeeAuth).getStatusCode());

        Payroll draft = new Payroll();
        draft.setId(10L);
        draft.setBatchId(3L);
        draft.setPayrollMonth("2026-11");
        draft.setEmployeeId(7L);
        draft.setEmployeeName("Swagtika Prusty");
        draft.setStatus("Draft");

        PayrollBatch lockedBatch = new PayrollBatch("2026-11", "hr@hrms.test");
        lockedBatch.setId(3L);
        lockedBatch.setStatus(PayrollBatch.BatchStatus.LOCKED);

        when(payrollRepository.findById(10L)).thenReturn(Optional.of(draft));
        when(payrollBatchRepository.findById(3L)).thenReturn(Optional.of(lockedBatch));

        assertEquals(HttpStatus.CONFLICT,
                controller.reviewDraftPayroll(10L, Map.<String, Object>of("status", "APPROVED"), hrAuth).getStatusCode());

        lockedBatch.setStatus(PayrollBatch.BatchStatus.DRAFT);
        assertEquals(HttpStatus.BAD_REQUEST,
                controller.reviewDraftPayroll(10L, Map.<String, Object>of("status", "REJECTED", "reason", "  "), hrAuth).getStatusCode());

        when(payrollRepository.save(any(Payroll.class))).thenAnswer(inv -> inv.getArgument(0));
        ResponseEntity<?> ok = controller.reviewDraftPayroll(
                10L, Map.<String, Object>of("status", "REJECTED", "reason", "LOP mismatch"), hrAuth);
        assertEquals(HttpStatus.OK, ok.getStatusCode());

        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) ok.getBody();
        assertEquals("REJECTED", body.get("reviewStatus"));
        assertEquals("LOP mismatch", body.get("reviewReason"));
        assertEquals("hr@hrms.test", body.get("reviewedBy"));
        assertNotNull(body.get("reviewedAt"));
    }
}