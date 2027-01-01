package com.hrms.backend.service;

import com.hrms.backend.controller.TimeRegularizationController;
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
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MissedPunchDateValidationTest {

    @Mock private TimeRegularizationRequestRepository regRepository;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private AttendanceRepository attendanceRepository;
    @Mock private AttendanceCalculationService calculationService;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private PayrollBatchService payrollBatchService;
    @Mock private S3Service s3Service;

    private TimeRegularizationService service;
    private TimeRegularizationController controller;
    private Authentication empAuth;
    private Authentication mgrAuth;
    private Authentication hrAuth;

    @BeforeEach
    void setUp() {
        service = new TimeRegularizationService(
                regRepository, employeeRepository, attendanceRepository,
                calculationService, auditLogRepository, payrollBatchService);
        controller = new TimeRegularizationController(service, s3Service);

        empAuth = new UsernamePasswordAuthenticationToken(
                "emp@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_EMPLOYEE")));
        mgrAuth = new UsernamePasswordAuthenticationToken(
                "mgr@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_MANAGER")));
        hrAuth = new UsernamePasswordAuthenticationToken(
                "hr@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_HR_ADMIN")));
    }

    private Employee employee(Long id, String email) {
        Employee e = new Employee();
        e.setId(id);
        e.setEmail(email);
        e.setFirstName("Varma");
        e.setLastName("Dev");
        return e;
    }

    @Test
    void rejectsNullDateFutureDateAndMalformedMultipartDate() {
        // 1. Missing date -> 400
        TimeRegularizationRequest nullDate = new TimeRegularizationRequest();
        nullDate.setEmployeeId(1L);
        nullDate.setReason("Forgot punch");
        ResponseStatusException nullEx = assertThrows(
                ResponseStatusException.class, () -> service.submitRequest(nullDate, empAuth));
        assertEquals(HttpStatus.BAD_REQUEST, nullEx.getStatusCode());

        // 2. Future date -> 400
        TimeRegularizationRequest futureDate = new TimeRegularizationRequest();
        futureDate.setEmployeeId(1L);
        futureDate.setAttendanceDate(LocalDate.now().plusDays(1));
        futureDate.setReason("Future attempt");
        ResponseStatusException futureEx = assertThrows(
                ResponseStatusException.class, () -> service.submitRequest(futureDate, empAuth));
        assertEquals(HttpStatus.BAD_REQUEST, futureEx.getStatusCode());
        assertTrue(futureEx.getReason().toLowerCase().contains("future"));

        // 3. Invalid date format on multipart endpoint -> 400
        ResponseStatusException badFormatEx = assertThrows(ResponseStatusException.class, () ->
                controller.submitMultipart(1L, "15-12-2026", null, "CHECK_IN",
                        "09:15", null, null, "Forgot punch", null, null, null, empAuth));
        assertEquals(HttpStatus.BAD_REQUEST, badFormatEx.getStatusCode());
        assertTrue(badFormatEx.getReason().contains("YYYY-MM-DD"));
    }

    @Test
    void allowsTodayAndPreviousUnlockedMonthEvenWhenCurrentMonthIsLocked() {
        Employee emp = employee(1L, "emp@hrms.test");
        LocalDate today = LocalDate.now();
        LocalDate prevMonthDate = today.minusMonths(1).withDayOfMonth(15);
        String currentMonth = YearMonth.from(today).toString();
        String prevMonth = YearMonth.from(prevMonthDate).toString();

        when(employeeRepository.findById(1L)).thenReturn(Optional.of(emp));
        when(regRepository.existsByEmployeeIdAndAttendanceDateAndStatusIn(eq(1L), any(LocalDate.class), anyList()))
                .thenReturn(false);
        when(attendanceRepository.findByEmployeeIdAndAttendanceDate(eq(1L), any(LocalDate.class)))
                .thenReturn(Optional.empty());
        when(regRepository.save(any(TimeRegularizationRequest.class))).thenAnswer(inv -> {
            TimeRegularizationRequest r = inv.getArgument(0);
            r.setId(42L);
            return r;
        });

        // Current month locked, previous month unlocked -> previous month submits cleanly
        when(payrollBatchService.isMonthLocked(currentMonth)).thenReturn(true);
        when(payrollBatchService.isMonthLocked(prevMonth)).thenReturn(false);

        TimeRegularizationRequest prevReq = new TimeRegularizationRequest();
        prevReq.setEmployeeId(1L);
        prevReq.setAttendanceDate(prevMonthDate);
        prevReq.setMissedType("CHECK_IN");
        prevReq.setRequestedCheckIn(LocalTime.of(9, 10));
        prevReq.setReason("Missed previous month check-in");

        TimeRegularizationRequest savedPrev = service.submitRequest(prevReq, empAuth);
        assertEquals("PENDING_MANAGER", savedPrev.getStatus());
        assertEquals(prevMonthDate, savedPrev.getAttendanceDate());

        // When current month is unlocked, today's date also submits cleanly
        when(payrollBatchService.isMonthLocked(currentMonth)).thenReturn(false);

        TimeRegularizationRequest todayReq = new TimeRegularizationRequest();
        todayReq.setEmployeeId(1L);
        todayReq.setAttendanceDate(today);
        todayReq.setMissedType("CHECK_OUT");
        todayReq.setRequestedCheckOut(LocalTime.of(18, 0));
        todayReq.setReason("Missed check-out today");

        TimeRegularizationRequest savedToday = service.submitRequest(todayReq, empAuth);
        assertEquals("PENDING_MANAGER", savedToday.getStatus());
        assertEquals(today, savedToday.getAttendanceDate());
    }

    @Test
    void blocksSubmitApproveRejectAndHrRegularizeWhenAttendanceMonthIsLocked() {
        LocalDate lockedDate = LocalDate.now().minusMonths(1).withDayOfMonth(10);
        String lockedMonth = YearMonth.from(lockedDate).toString();
        when(payrollBatchService.isMonthLocked(lockedMonth)).thenReturn(true);

        // 1. Submit blocked with 403 PAYROLL_MONTH_LOCKED
        TimeRegularizationRequest submitReq = new TimeRegularizationRequest();
        submitReq.setEmployeeId(1L);
        submitReq.setAttendanceDate(lockedDate);
        submitReq.setMissedType("CHECK_IN");
        submitReq.setRequestedCheckIn(LocalTime.of(9, 0));
        submitReq.setReason("Locked month");

        StrictWorkTimeException submitEx = assertThrows(
                StrictWorkTimeException.class, () -> service.submitRequest(submitReq, empAuth));
        assertEquals(HttpStatus.FORBIDDEN, submitEx.getStatus());
        assertEquals("PAYROLL_MONTH_LOCKED", submitEx.getErrorCode());

        // 2. Manager approve & reject blocked for locked month
        TimeRegularizationRequest pending = new TimeRegularizationRequest();
        pending.setId(77L);
        pending.setEmployeeId(1L);
        pending.setAttendanceDate(lockedDate);
        pending.setStatus("PENDING_MANAGER");
        when(regRepository.findById(77L)).thenReturn(Optional.of(pending));
        when(employeeRepository.findFirstByEmailIgnoreCase("mgr@hrms.test"))
                .thenReturn(Optional.of(employee(2L, "mgr@hrms.test")));

        StrictWorkTimeException approveEx = assertThrows(
                StrictWorkTimeException.class, () -> service.managerApprove(77L, "ok", mgrAuth));
        assertEquals("PAYROLL_MONTH_LOCKED", approveEx.getErrorCode());

        StrictWorkTimeException rejectEx = assertThrows(
                StrictWorkTimeException.class, () -> service.rejectRequest(77L, "Month closed", mgrAuth));
        assertEquals("PAYROLL_MONTH_LOCKED", rejectEx.getErrorCode());

        // 3. HR regularize blocked for locked month
        pending.setStatus("MANAGER_APPROVED");
        when(employeeRepository.findFirstByEmailIgnoreCase("hr@hrms.test"))
                .thenReturn(Optional.of(employee(3L, "hr@hrms.test")));

        StrictWorkTimeException hrEx = assertThrows(
                StrictWorkTimeException.class, () -> service.hrRegularize(77L, "Finalize", hrAuth));
        assertEquals("PAYROLL_MONTH_LOCKED", hrEx.getErrorCode());
    }
}