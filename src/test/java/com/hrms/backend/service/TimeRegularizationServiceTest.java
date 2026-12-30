package com.hrms.backend.service;

import com.hrms.backend.entity.Attendance;
import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.TimeRegularizationRequest;
import com.hrms.backend.exception.StrictWorkTimeException;
import com.hrms.backend.repository.AttendanceRepository;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.TimeRegularizationRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TimeRegularizationServiceTest {

    @Mock private TimeRegularizationRequestRepository regRepository;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private AttendanceRepository attendanceRepository;
    @Mock private AttendanceCalculationService calculationService;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private PayrollBatchService payrollBatchService;

    private TimeRegularizationService service;
    private Authentication empAuth;
    private Authentication mgrAuth;
    private Authentication hrAuth;

    @BeforeEach
    void setUp() {
        service = new TimeRegularizationService(
                regRepository, employeeRepository, attendanceRepository,
                calculationService, auditLogRepository, payrollBatchService);
        empAuth = new UsernamePasswordAuthenticationToken("emp@hrms.test", "pw", List.of());
        mgrAuth = new UsernamePasswordAuthenticationToken("mgr@hrms.test", "pw", List.of());
        hrAuth = new UsernamePasswordAuthenticationToken(
                "hr@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_HR_ADMIN")));
    }

    private Employee emp(Long id, String email, String code, String manager) {
        Employee e = new Employee();
        e.setId(id);
        e.setEmail(email);
        e.setEmployeeCode(code);
        e.setFirstName("First");
        e.setLastName("Last");
        e.setReportingManager(manager);
        return e;
    }

    @Test
    void submitApproveRegularizeAndRejectFlows() {
        TimeRegularizationRequest futureReq = new TimeRegularizationRequest();
        futureReq.setEmployeeId(1L);
        futureReq.setAttendanceDate(LocalDate.now().plusDays(1));
        futureReq.setReason("Forgot");
        assertThrows(ResponseStatusException.class, () -> service.submitRequest(futureReq, empAuth));

        Employee employee = emp(1L, "emp@hrms.test", "EMP001", "mgr@hrms.test");
        Employee manager = emp(2L, "mgr@hrms.test", "EMP002", null);
        Employee hr = emp(3L, "hr@hrms.test", "EMP003", null);

        LocalDate yesterday = LocalDate.now().minusDays(1);
        TimeRegularizationRequest valid = new TimeRegularizationRequest();
        valid.setEmployeeId(1L);
        valid.setAttendanceDate(yesterday);
        valid.setMissedType("BOTH");
        valid.setRequestedCheckIn(LocalTime.of(9, 30));
        valid.setRequestedCheckOut(LocalTime.of(18, 30));
        valid.setReason("Biometric issue");

        when(employeeRepository.findById(1L)).thenReturn(Optional.of(employee));
        when(regRepository.existsByEmployeeIdAndAttendanceDateAndStatusIn(eq(1L), eq(yesterday), anyList()))
                .thenReturn(false);
        when(attendanceRepository.findByEmployeeIdAndAttendanceDate(1L, yesterday)).thenReturn(Optional.empty());
        when(regRepository.save(any(TimeRegularizationRequest.class))).thenAnswer(inv -> {
            TimeRegularizationRequest r = inv.getArgument(0);
            if (r.getId() == null) r.setId(10L);
            return r;
        });

        TimeRegularizationRequest submitted = service.submitRequest(valid, empAuth);
        assertEquals("PENDING_MANAGER", submitted.getStatus());

        when(regRepository.findById(10L)).thenReturn(Optional.of(submitted));
        when(employeeRepository.findFirstByEmailIgnoreCase("emp@hrms.test")).thenReturn(Optional.of(employee));
        assertThrows(StrictWorkTimeException.class, () -> service.managerApprove(10L, "self", empAuth));

        when(employeeRepository.findFirstByEmailIgnoreCase("mgr@hrms.test")).thenReturn(Optional.of(manager));
        TimeRegularizationRequest approved = service.managerApprove(10L, "Verified", mgrAuth);
        assertEquals("MANAGER_APPROVED", approved.getStatus());

        when(employeeRepository.findFirstByEmailIgnoreCase("hr@hrms.test")).thenReturn(Optional.of(hr));
        when(attendanceRepository.save(any(Attendance.class))).thenAnswer(inv -> {
            Attendance a = inv.getArgument(0);
            a.setId(55L);
            return a;
        });

        TimeRegularizationRequest regularized = service.hrRegularize(10L, "Updated", hrAuth);
        assertEquals("REGULARIZED", regularized.getStatus());
        verify(calculationService).calculateStrictCheckoutMetrics(any(Attendance.class), any());
        verify(auditLogRepository, atLeast(3)).save(any(AuditLog.class));

        TimeRegularizationRequest toReject = new TimeRegularizationRequest();
        toReject.setId(11L);
        toReject.setEmployeeId(1L);
        toReject.setStatus("PENDING_MANAGER");
        when(regRepository.findById(11L)).thenReturn(Optional.of(toReject));

        assertThrows(ResponseStatusException.class, () -> service.rejectRequest(11L, " ", mgrAuth));
        List<TimeRegularizationRequest> bulkRejected = service.bulkAction(List.of(11L), "REJECT", "No proof", mgrAuth);
        assertEquals("REJECTED", bulkRejected.get(0).getStatus());
    }

    @Test
    void pendingApprovalsAndListRequests_filtering() {
        Employee manager = emp(2L, "mgr@hrms.test", "EMP002", null);
        Employee directReport = emp(1L, "emp@hrms.test", "EMP001", "mgr@hrms.test");

        TimeRegularizationRequest r1 = new TimeRegularizationRequest();
        r1.setId(10L);
        r1.setEmployeeId(1L);
        r1.setStatus("PENDING_MANAGER");

        when(regRepository.findByStatusIgnoreCaseOrderByCreatedAtDesc("PENDING_MANAGER")).thenReturn(List.of(r1));
        when(employeeRepository.findFirstByEmailIgnoreCase("mgr@hrms.test")).thenReturn(Optional.of(manager));
        when(employeeRepository.findAllById(any())).thenReturn(List.of(directReport));

        List<TimeRegularizationRequest> pending = service.getPendingApprovalsForManager(mgrAuth);
        assertEquals(1, pending.size());

        when(regRepository.findByEmployeeIdOrderByAttendanceDateDesc(1L)).thenReturn(List.of(r1));
        assertEquals(1, service.listRequests("PENDING_MANAGER", 1L).size());
    }

    @Test
    void submitValidationMissedTypesConflictAndBulkApprove() {
        Employee employee = emp(1L, "emp@hrms.test", "EMP001", "mgr@hrms.test");
        LocalDate d = LocalDate.now().minusDays(2);
        when(employeeRepository.findById(1L)).thenReturn(Optional.of(employee));
        when(regRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        TimeRegularizationRequest checkInOnly = new TimeRegularizationRequest();
        checkInOnly.setEmployeeId(1L);
        checkInOnly.setAttendanceDate(d);
        checkInOnly.setMissedType("CHECK_IN");
        checkInOnly.setRequestedTime(LocalTime.of(9, 15));
        checkInOnly.setReason("Forgot punch in");
        assertEquals("CHECK_IN", service.submitRequest(checkInOnly, empAuth).getMissedType());

        TimeRegularizationRequest checkOutOnly = new TimeRegularizationRequest();
        checkOutOnly.setEmployeeId(1L);
        checkOutOnly.setAttendanceDate(d.minusDays(1));
        checkOutOnly.setMissedType("CHECK_OUT");
        checkOutOnly.setRequestedTime(LocalTime.of(18, 0));
        checkOutOnly.setReason("Forgot punch out");
        assertEquals("CHECK_OUT", service.submitRequest(checkOutOnly, empAuth).getMissedType());

        TimeRegularizationRequest invalidType = new TimeRegularizationRequest();
        invalidType.setEmployeeId(1L);
        invalidType.setAttendanceDate(d);
        invalidType.setMissedType("UNKNOWN");
        invalidType.setReason("Bad type");
        assertThrows(ResponseStatusException.class, () -> service.submitRequest(invalidType, empAuth));

        when(regRepository.existsByEmployeeIdAndAttendanceDateAndStatusIn(eq(1L), eq(d), anyList())).thenReturn(true);
        TimeRegularizationRequest dup = new TimeRegularizationRequest();
        dup.setEmployeeId(1L);
        dup.setAttendanceDate(d);
        dup.setMissedType("CHECK_IN");
        dup.setRequestedTime(LocalTime.of(9, 0));
        dup.setReason("Duplicate");
        assertThrows(ResponseStatusException.class, () -> service.submitRequest(dup, empAuth));

        TimeRegularizationRequest pendingReq = new TimeRegularizationRequest();
        pendingReq.setId(22L);
        pendingReq.setEmployeeId(1L);
        pendingReq.setStatus("PENDING_MANAGER");
        when(regRepository.findById(22L)).thenReturn(Optional.of(pendingReq));
        when(employeeRepository.findFirstByEmailIgnoreCase("mgr@hrms.test"))
                .thenReturn(Optional.of(emp(2L, "mgr@hrms.test", "EMP002", null)));

        List<TimeRegularizationRequest> approvedList = service.bulkAction(List.of(22L), "APPROVE", "OK", mgrAuth);
        assertEquals("MANAGER_APPROVED", approvedList.get(0).getStatus());
        assertThrows(ResponseStatusException.class, () -> service.bulkAction(List.of(22L), "INVALID", "OK", mgrAuth));
    }

    @Test
    void previousMonthSubmitsWhenCurrentMonthLocked_andLockedMonthRejected() {
        Employee employee = emp(1L, "emp@hrms.test", "EMP001", "mgr@hrms.test");
        LocalDate currentMonthDate = LocalDate.now();
        LocalDate prevMonthDate = currentMonthDate.minusMonths(1).withDayOfMonth(15);
        String currentMonthKey = YearMonth.from(currentMonthDate).toString();
        String prevMonthKey = YearMonth.from(prevMonthDate).toString();

        when(payrollBatchService.isMonthLocked(currentMonthKey)).thenReturn(true);
        when(payrollBatchService.isMonthLocked(prevMonthKey)).thenReturn(false);
        when(employeeRepository.findById(1L)).thenReturn(Optional.of(employee));
        when(regRepository.existsByEmployeeIdAndAttendanceDateAndStatusIn(eq(1L), eq(prevMonthDate), anyList()))
                .thenReturn(false);
        when(attendanceRepository.findByEmployeeIdAndAttendanceDate(1L, prevMonthDate))
                .thenReturn(Optional.empty());
        when(regRepository.save(any(TimeRegularizationRequest.class))).thenAnswer(inv -> {
            TimeRegularizationRequest r = inv.getArgument(0);
            r.setId(99L);
            return r;
        });

        // 1. Previous unlocked month submits cleanly even when current month is LOCKED
        TimeRegularizationRequest prevReq = new TimeRegularizationRequest();
        prevReq.setEmployeeId(1L);
        prevReq.setAttendanceDate(prevMonthDate);
        prevReq.setMissedType("CHECK_IN");
        prevReq.setRequestedCheckIn(LocalTime.of(9, 15));
        prevReq.setReason("Previous month biometric miss");

        TimeRegularizationRequest saved = service.submitRequest(prevReq, empAuth);
        assertEquals("PENDING_MANAGER", saved.getStatus());
        assertEquals(prevMonthDate, saved.getAttendanceDate());

        // 2. Date inside a LOCKED month is rejected with 403 PAYROLL_MONTH_LOCKED
        TimeRegularizationRequest lockedReq = new TimeRegularizationRequest();
        lockedReq.setEmployeeId(1L);
        lockedReq.setAttendanceDate(currentMonthDate);
        lockedReq.setMissedType("CHECK_IN");
        lockedReq.setRequestedCheckIn(LocalTime.of(9, 15));
        lockedReq.setReason("Locked month attempt");

        StrictWorkTimeException lockedEx = assertThrows(
                StrictWorkTimeException.class, () -> service.submitRequest(lockedReq, empAuth));
        assertEquals(HttpStatus.FORBIDDEN, lockedEx.getStatus());
        assertEquals("PAYROLL_MONTH_LOCKED", lockedEx.getErrorCode());
    }
}