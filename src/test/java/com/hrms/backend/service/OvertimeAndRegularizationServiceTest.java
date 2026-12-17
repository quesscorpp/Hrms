package com.hrms.backend.service;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.hrms.backend.entity.Attendance;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.entity.OtRequest;
import com.hrms.backend.entity.TimeRegularizationRequest;
import com.hrms.backend.exception.StrictWorkTimeException;
import com.hrms.backend.repository.AttendanceRepository;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OtRequestRepository;
import com.hrms.backend.repository.TimeRegularizationRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OvertimeAndRegularizationServiceTest {

    @Mock private OtRequestRepository otRepository;
    @Mock private TimeRegularizationRequestRepository regRepository;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private AttendanceRepository attendanceRepository;
    @Mock private AttendanceCalculationService calculationService;
    @Mock private AuditLogRepository auditLogRepository;

    private OvertimeService overtimeService;
    private TimeRegularizationService regularizationService;

    private Employee emp;
    private Employee mgr;
    private Authentication empAuth;
    private Authentication mgrAuth;
    private Authentication hrAuth;

    @BeforeEach
    void setUp() {
        overtimeService = new OvertimeService(otRepository, employeeRepository, auditLogRepository);
        regularizationService = new TimeRegularizationService(
                regRepository, employeeRepository, attendanceRepository, calculationService, auditLogRepository);

        Organization org = new Organization();
        org.setId(1L);

        mgr = new Employee();
        mgr.setId(10L);
        mgr.setEmail("mgr@hrms.test");
        mgr.setFirstName("Manager");
        mgr.setLastName("One");
        mgr.setEmployeeCode("EMP010");

        emp = new Employee();
        emp.setId(20L);
        emp.setEmail("emp@hrms.test");
        emp.setFirstName("Dev");
        emp.setLastName("User");
        emp.setOrganization(org);
        emp.setReportingManager("mgr@hrms.test");

        empAuth = new UsernamePasswordAuthenticationToken("emp@hrms.test", "N/A",
                List.of(new SimpleGrantedAuthority("ROLE_EMPLOYEE")));
        mgrAuth = new UsernamePasswordAuthenticationToken("mgr@hrms.test", "N/A",
                List.of(new SimpleGrantedAuthority("ROLE_MANAGER")));
        hrAuth = new UsernamePasswordAuthenticationToken("hr@hrms.test", "N/A",
                List.of(new SimpleGrantedAuthority("ROLE_HR_ADMIN")));
    }

    // ==================== OVERTIME SERVICE TESTS ====================

    @Test
    void submitOvertime_validationsAndSuccess() {
        OtRequest bad = new OtRequest();
        assertThrows(ResponseStatusException.class, () -> overtimeService.submitRequest(bad, null));

        bad.setEmployeeId(20L);
        assertThrows(ResponseStatusException.class, () -> overtimeService.submitRequest(bad, empAuth));

        bad.setOtDate(LocalDate.now().minusDays(1));
        assertThrows(ResponseStatusException.class, () -> overtimeService.submitRequest(bad, empAuth));

        bad.setOtDate(LocalDate.now().plusDays(1));
        bad.setOtHours(new BigDecimal("5.00"));
        assertThrows(ResponseStatusException.class, () -> overtimeService.submitRequest(bad, empAuth));

        bad.setOtHours(new BigDecimal("2.50"));
        assertThrows(ResponseStatusException.class, () -> overtimeService.submitRequest(bad, empAuth));

        bad.setReason("Release deployment");
        when(employeeRepository.findById(20L)).thenReturn(Optional.of(emp));
        when(otRepository.existsByEmployee_IdAndOtDateAndStatusIn(eq(20L), any(), any())).thenReturn(true);
        assertThrows(ResponseStatusException.class, () -> overtimeService.submitRequest(bad, empAuth));

        when(otRepository.existsByEmployee_IdAndOtDateAndStatusIn(eq(20L), any(), any())).thenReturn(false);
        when(otRepository.save(any())).thenAnswer(inv -> {
            OtRequest r = inv.getArgument(0);
            r.setId(101L);
            return r;
        });

        OtRequest saved = overtimeService.submitRequest(bad, empAuth);
        assertEquals("PENDING", saved.getStatus());
        assertEquals(new BigDecimal("2.50"), saved.getOtHours());
        verify(auditLogRepository).save(any());
    }

    @Test
    void overtimeApproveRejectBulkAndSplit() {
        OtRequest pending = new OtRequest();
        pending.setId(101L);
        pending.setEmployee(emp);
        pending.setOtDate(LocalDate.now().plusDays(1));
        pending.setOtHours(new BigDecimal("3.00"));
        pending.setStatus("PENDING");

        when(otRepository.findById(101L)).thenReturn(Optional.of(pending));
        when(employeeRepository.findFirstByEmailIgnoreCase("emp@hrms.test")).thenReturn(Optional.of(emp));
        when(employeeRepository.findFirstByEmailIgnoreCase("mgr@hrms.test")).thenReturn(Optional.of(mgr));
        when(otRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // Self-approval blocked
        assertThrows(StrictWorkTimeException.class,
                () -> overtimeService.approveRequest(101L, new BigDecimal("2.00"), "ok", empAuth));

        // Approve capped at requested hours
        OtRequest approved = overtimeService.approveRequest(101L, new BigDecimal("2.00"), "Approved", mgrAuth);
        assertEquals("APPROVED", approved.getStatus());
        assertEquals(new BigDecimal("2.00"), approved.getApprovedHours());

        // Cannot approve again
        assertThrows(ResponseStatusException.class,
                () -> overtimeService.approveRequest(101L, null, "again", mgrAuth));

        // Reject flow
        pending.setStatus("PENDING");
        assertThrows(ResponseStatusException.class, () -> overtimeService.rejectRequest(101L, " ", mgrAuth));
        OtRequest rejected = overtimeService.rejectRequest(101L, "Not needed", mgrAuth);
        assertEquals("REJECTED", rejected.getStatus());

        // Bulk action
        pending.setStatus("PENDING");
        assertThrows(ResponseStatusException.class, () -> overtimeService.bulkAction(List.of(), "APPROVE", "ok", mgrAuth));
        assertThrows(ResponseStatusException.class, () -> overtimeService.bulkAction(List.of(101L), "INVALID", "ok", mgrAuth));
        List<OtRequest> bulk = overtimeService.bulkAction(List.of(101L), "APPROVE", "Batch ok", mgrAuth);
        assertEquals(1, bulk.size());

        // Pending approvals & listing
        pending.setStatus("PENDING");
        when(otRepository.findByStatusIgnoreCaseOrderByCreatedAtDesc("PENDING")).thenReturn(List.of(pending));
        assertEquals(1, overtimeService.getPendingApprovalsForManager(mgrAuth).size());
        assertEquals(1, overtimeService.getPendingApprovalsForManager(hrAuth).size());

        when(otRepository.findByEmployee_IdOrderByOtDateDesc(20L)).thenReturn(List.of(pending));
        assertEquals(1, overtimeService.listRequests("PENDING", 20L).size());
        assertEquals(1, overtimeService.listRequests("PENDING", null).size());

        // Paid vs Comp-Off split
        approved.setStatus("APPROVED");
        approved.setApprovedHours(new BigDecimal("2.00"));
        when(otRepository.findByEmployee_IdAndStatusIgnoreCaseAndOtDateBetween(eq(20L), eq("APPROVED"), any(), any()))
                .thenReturn(List.of(approved));

        OvertimeService.OvertimeSplit split = overtimeService.resolvePaidVsCompOff(
                20L, LocalDate.now().minusDays(7), LocalDate.now(), new BigDecimal("3.50"));
        assertEquals(new BigDecimal("2.00"), split.paidOvertimeHours());
        assertEquals(new BigDecimal("1.50"), split.compOffHours());
    }

    @Test
    void listRequests_scopesEmployeeRoleToOwnRows_andReturnsEmptyIfUnmapped() {
        OtRequest ownOt = new OtRequest();
        ownOt.setId(101L);
        ownOt.setEmployee(emp);
        ownOt.setStatus("PENDING");

        TimeRegularizationRequest ownReg = new TimeRegularizationRequest();
        ownReg.setId(201L);
        ownReg.setEmployeeId(20L);
        ownReg.setStatus("PENDING_MANAGER");

        when(employeeRepository.findFirstByEmailIgnoreCase("emp@hrms.test")).thenReturn(Optional.of(emp));
        when(otRepository.findByEmployee_IdOrderByOtDateDesc(20L)).thenReturn(List.of(ownOt));
        when(regRepository.findByEmployeeIdOrderByAttendanceDateDesc(20L)).thenReturn(List.of(ownReg));
        when(employeeRepository.findAllById(any())).thenReturn(List.of(emp));

        // EMPLOYEE is always scoped to own ID even if another employeeId or null is passed
        List<OtRequest> scopedOt = overtimeService.listRequests(null, 999L, empAuth);
        assertEquals(1, scopedOt.size());
        assertEquals(20L, scopedOt.get(0).getEmployeeId());

        List<TimeRegularizationRequest> scopedReg = regularizationService.listRequests(null, 999L, empAuth);
        assertEquals(1, scopedReg.size());
        assertEquals(20L, scopedReg.get(0).getEmployeeId());

        // Unmapped employee login returns empty list (200), not error
        when(employeeRepository.findFirstByEmailIgnoreCase("emp@hrms.test")).thenReturn(Optional.empty());
        assertTrue(overtimeService.listRequests(null, null, empAuth).isEmpty());
        assertTrue(regularizationService.listRequests(null, null, empAuth).isEmpty());
    }

    @Test
    void otRequest_ignoresLazyEntityFieldsInJson_andExposesFlatEmployeeFields() throws Exception {
        assertTrue(OtRequest.class.getDeclaredField("employee").isAnnotationPresent(JsonIgnore.class));
        assertTrue(OtRequest.class.getDeclaredField("attendance").isAnnotationPresent(JsonIgnore.class));

        Organization lazyOrg = mock(Organization.class);
        Employee detachedEmp = new Employee();
        detachedEmp.setId(20L);
        detachedEmp.setFirstName("Dev");
        detachedEmp.setLastName("User");
        detachedEmp.setOrganization(lazyOrg);

        OtRequest req = new OtRequest();
        req.setId(102L);
        req.setEmployee(detachedEmp);
        req.setStatus("PENDING");

        assertEquals(20L, req.getEmployeeId());
        assertEquals("Dev User", req.getEmployeeName());
        verifyNoInteractions(lazyOrg);
    }

    // ==================== TIME REGULARIZATION TESTS ====================

    @Test
    void regularizationSubmitApproveHrRegularizeAndReject() {
        TimeRegularizationRequest req = new TimeRegularizationRequest();
        req.setEmployeeId(20L);
        req.setAttendanceDate(LocalDate.now().minusDays(1));
        req.setMissedType("BOTH");
        req.setRequestedCheckIn(LocalTime.of(9, 0));
        req.setRequestedCheckOut(LocalTime.of(18, 0));
        req.setReason("Biometric failure");

        when(employeeRepository.findById(20L)).thenReturn(Optional.of(emp));
        when(regRepository.existsByEmployeeIdAndAttendanceDateAndStatusIn(eq(20L), any(), any())).thenReturn(false);
        when(attendanceRepository.findByEmployeeIdAndAttendanceDate(eq(20L), any())).thenReturn(Optional.empty());
        when(regRepository.save(any())).thenAnswer(inv -> {
            TimeRegularizationRequest r = inv.getArgument(0);
            r.setId(201L);
            return r;
        });

        TimeRegularizationRequest submitted = regularizationService.submitRequest(req, empAuth);
        assertEquals("PENDING_MANAGER", submitted.getStatus());

        when(regRepository.findById(201L)).thenReturn(Optional.of(submitted));
        when(employeeRepository.findFirstByEmailIgnoreCase("emp@hrms.test")).thenReturn(Optional.of(emp));
        when(employeeRepository.findFirstByEmailIgnoreCase("mgr@hrms.test")).thenReturn(Optional.of(mgr));
        when(employeeRepository.findFirstByEmailIgnoreCase("hr@hrms.test")).thenReturn(Optional.empty());

        // Self-approval blocked
        assertThrows(StrictWorkTimeException.class,
                () -> regularizationService.managerApprove(201L, "ok", empAuth));

        // HR cannot regularize before manager approval
        assertThrows(ResponseStatusException.class,
                () -> regularizationService.hrRegularize(201L, "early", hrAuth));

        // Manager approves
        TimeRegularizationRequest mgrApproved = regularizationService.managerApprove(201L, "Verified", mgrAuth);
        assertEquals("MANAGER_APPROVED", mgrApproved.getStatus());

        // HR regularizes
        when(attendanceRepository.save(any())).thenAnswer(inv -> {
            Attendance a = inv.getArgument(0);
            a.setId(501L);
            return a;
        });
        TimeRegularizationRequest regularized = regularizationService.hrRegularize(201L, "Applied", hrAuth);
        assertEquals("REGULARIZED", regularized.getStatus());
        verify(calculationService).calculateStrictCheckoutMetrics(any(), any());

        // Cannot reject already regularized request
        assertThrows(ResponseStatusException.class,
                () -> regularizationService.rejectRequest(201L, "Too late", mgrAuth));

        // Manager pending list & listing
        submitted.setStatus("PENDING_MANAGER");
        when(regRepository.findByStatusIgnoreCaseOrderByCreatedAtDesc("PENDING_MANAGER")).thenReturn(List.of(submitted));
        when(employeeRepository.findAllById(any())).thenReturn(List.of(emp));
        assertEquals(1, regularizationService.getPendingApprovalsForManager(mgrAuth).size());
        assertEquals(1, regularizationService.getPendingApprovalsForManager(hrAuth).size());
        assertEquals(1, regularizationService.listRequests("PENDING_MANAGER", null).size());
    }
}