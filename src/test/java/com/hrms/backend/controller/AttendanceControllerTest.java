package com.hrms.backend.controller;

import com.hrms.backend.dto.CheckInRequest;
import com.hrms.backend.dto.DailyAttendanceResponse;
import com.hrms.backend.entity.Attendance;
import com.hrms.backend.entity.AttendanceBreak;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.entity.Shift;
import com.hrms.backend.exception.StrictWorkTimeException;
import com.hrms.backend.repository.AttendanceBreakRepository;
import com.hrms.backend.repository.AttendanceRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.service.AttendanceAggregationService;
import com.hrms.backend.service.AttendanceCalculationService;
import com.hrms.backend.service.GeofenceValidationService;
import com.hrms.backend.service.OvertimeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AttendanceControllerTest {

    @Mock private AttendanceRepository attendanceRepository;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private AttendanceCalculationService calculationService;
    @Mock private AttendanceAggregationService attendanceAggregationService;
    @Mock private StringRedisTemplate redisTemplate;
    @Mock private ValueOperations<String, String> valueOperations;
    @Mock private GeofenceValidationService geofenceValidationService;
    @Mock private AttendanceBreakRepository attendanceBreakRepository;
    @Mock private OvertimeService overtimeService;

    private AttendanceController controller;
    private Employee employee;

    @BeforeEach
    void setUp() {
        controller = new AttendanceController(
                attendanceRepository,
                employeeRepository,
                calculationService,
                attendanceAggregationService,
                redisTemplate,
                geofenceValidationService,
                attendanceBreakRepository,
                overtimeService
        );

        Organization org = new Organization();
        org.setId(1L);

        Shift shift = new Shift();
        shift.setId(10L);

        employee = new Employee();
        employee.setId(5L);
        employee.setEmployeeCode("EMP005");
        employee.setFirstName("Varma");
        employee.setLastName("Dev");
        employee.setEmail("varma@hrms.test");
        employee.setDepartment("Engineering");
        employee.setReportingManager("mgr@hrms.test");
        employee.setOrganization(org);
        employee.setShift(shift);
    }

    @Test
    void getTodayStatus_notCheckedInAndCheckedIn() {
        when(attendanceRepository.findByEmployeeIdAndAttendanceDate(5L, LocalDate.now())).thenReturn(Optional.empty());
        ResponseEntity<?> resEmpty = controller.getTodayStatus(5L);
        assertEquals(HttpStatus.OK, resEmpty.getStatusCode());
        assertEquals("NOT_CHECKED_IN", ((Map<?, ?>) resEmpty.getBody()).get("status"));

        Attendance att = new Attendance();
        att.setId(100L);
        att.setEmployee(employee);
        att.setAttendanceDate(LocalDate.now());
        att.setCheckInTime(LocalTime.now().minusHours(2));
        att.setTotalBreakMinutes(15);
        att.setWorkingMinutes(105L);
        att.setLateMinutes(0L);
        att.setStatus("PRESENT");

        AttendanceBreak activeBreak = new AttendanceBreak();
        activeBreak.setId(9L);
        activeBreak.setBreakStart(LocalDateTime.now().minusMinutes(5));

        when(attendanceRepository.findByEmployeeIdAndAttendanceDate(5L, LocalDate.now())).thenReturn(Optional.of(att));
        when(attendanceBreakRepository.findFirstByAttendanceIdAndBreakEndIsNullOrderByBreakStartDesc(100L))
                .thenReturn(Optional.of(activeBreak));

        ResponseEntity<?> resActive = controller.getTodayStatus(5L);
        assertEquals(HttpStatus.OK, resActive.getStatusCode());
        Map<?, ?> body = (Map<?, ?>) resActive.getBody();
        assertEquals(true, body.get("checkedIn"));
        assertEquals(true, body.get("onBreak"));
    }

    @Test
    void checkIn_validationSuccessAndDuplicate() {
        CheckInRequest req = new CheckInRequest();
        req.setEmployeeId(999L);
        when(employeeRepository.findById(999L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, controller.checkIn(req).getStatusCode());

        req.setEmployeeId(5L);
        req.setDeviceId("DEV-1");
        req.setLivenessVerified(true);

        Attendance existingCheckedIn = new Attendance();
        existingCheckedIn.setCheckInTime(LocalTime.of(9, 0));
        when(employeeRepository.findById(5L)).thenReturn(Optional.of(employee));
        when(attendanceRepository.findByEmployeeIdAndAttendanceDate(5L, LocalDate.now()))
                .thenReturn(Optional.of(existingCheckedIn));
        assertEquals(HttpStatus.BAD_REQUEST, controller.checkIn(req).getStatusCode());

        when(attendanceRepository.findByEmployeeIdAndAttendanceDate(5L, LocalDate.now())).thenReturn(Optional.empty());
        doAnswer(inv -> {
            Attendance a = inv.getArgument(0);
            a.setStatus("PRESENT");
            a.setLateMinutes(0L);
            return null;
        }).when(calculationService).calculateAttendanceMetrics(any(), any());
        when(attendanceRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        ResponseEntity<?> created = controller.checkIn(req);
        assertEquals(HttpStatus.CREATED, created.getStatusCode());
        assertEquals("DEV-1", employee.getRegisteredDeviceId());
        assertEquals("PRESENT", ((Map<?, ?>) created.getBody()).get("status"));
        verify(geofenceValidationService).validateCheckInFactors(
                eq(1L), any(), any(), any(), any(), eq("DEV-1"), any(), eq(true));
    }

    @Test
    void breakInBreakOutCheckOutAndQueries() {
        assertThrows(StrictWorkTimeException.class, () -> controller.breakIn(Map.of(), null));

        Attendance att = new Attendance();
        att.setId(55L);
        att.setEmployee(employee);
        att.setShift(employee.getShift());
        att.setAttendanceDate(LocalDate.now());
        att.setCheckInTime(LocalTime.now().minusHours(9));
        att.setWorkingMinutes(540L);
        att.setStatus("PRESENT");

        when(attendanceRepository.findByEmployeeIdAndAttendanceDate(5L, LocalDate.now())).thenReturn(Optional.of(att));
        when(attendanceBreakRepository.findFirstByAttendanceIdAndBreakEndIsNullOrderByBreakStartDesc(55L))
                .thenReturn(Optional.empty());
        when(attendanceBreakRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(attendanceRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ResponseEntity<?> breakInRes = controller.breakIn(Map.of("employeeId", 5), null);
        assertEquals(HttpStatus.OK, breakInRes.getStatusCode());
        assertEquals(true, ((Map<?, ?>) breakInRes.getBody()).get("onBreak"));

        AttendanceBreak openBreak = new AttendanceBreak();
        openBreak.setId(12L);
        openBreak.setBreakStart(LocalDateTime.now().minusMinutes(10));
        when(attendanceBreakRepository.findFirstByAttendanceIdAndBreakEndIsNullOrderByBreakStartDesc(55L))
                .thenReturn(Optional.of(openBreak));

        ResponseEntity<?> breakOutRes = controller.breakOut(Map.of("employeeId", 5), null);
        assertEquals(HttpStatus.OK, breakOutRes.getStatusCode());
        assertEquals(false, ((Map<?, ?>) breakOutRes.getBody()).get("onBreak"));

        when(overtimeService.resolvePaidVsCompOff(eq(5L), any(), any(), any()))
                .thenReturn(new OvertimeService.OvertimeSplit(BigDecimal.ONE, BigDecimal.ZERO));

        ResponseEntity<?> checkOutRes = controller.checkOut(Map.of("employeeId", 5), null);
        assertEquals(HttpStatus.OK, checkOutRes.getStatusCode());

        assertThrows(StrictWorkTimeException.class, () -> controller.blockDirectAttendanceEdit(1L));

        when(attendanceRepository.findByAttendanceDate(LocalDate.now())).thenReturn(List.of(att));
        Authentication adminAuth = new UsernamePasswordAuthenticationToken(
                "hr@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_HR_ADMIN")));
        ResponseEntity<List<DailyAttendanceResponse>> daily = controller.getDailyAttendance(LocalDate.now(), adminAuth);
        assertEquals(1, daily.getBody().size());

        when(attendanceRepository.findByAttendanceDateBetween(any(), any())).thenReturn(List.of(att));
        ResponseEntity<List<DailyAttendanceResponse>> history = controller.getAttendanceHistory(
                LocalDate.now().minusDays(1), LocalDate.now(), "Engineering", "PRESENT", adminAuth);
        assertEquals(1, history.getBody().size());

        when(attendanceAggregationService.aggregateForDate(LocalDate.now())).thenReturn(Map.of("aggregated", 1));
        assertEquals(HttpStatus.OK, controller.triggerDailyAggregation(LocalDate.now()).getStatusCode());
        assertEquals(HttpStatus.OK, controller.triggerDailyAggregationByPath(LocalDate.now()).getStatusCode());
    }

    @Test
    void breakConflictsCheckoutGuardsAndManagerFiltering() {
        assertEquals(HttpStatus.BAD_REQUEST, controller.checkOut(Map.of(), null).getStatusCode());

        Attendance notCheckedIn = new Attendance();
        notCheckedIn.setId(60L);
        notCheckedIn.setEmployee(employee);
        when(attendanceRepository.findByEmployeeIdAndAttendanceDate(5L, LocalDate.now())).thenReturn(Optional.of(notCheckedIn));
        assertThrows(StrictWorkTimeException.class, () -> controller.breakIn(Map.of("employeeId", 5), null));

        notCheckedIn.setCheckInTime(LocalTime.of(9, 0));
        notCheckedIn.setCheckOutTime(LocalTime.of(17, 0));
        assertThrows(StrictWorkTimeException.class, () -> controller.breakIn(Map.of("employeeId", 5), null));
        assertEquals(HttpStatus.BAD_REQUEST, controller.checkOut(Map.of("employeeId", 5), null).getStatusCode());

        notCheckedIn.setCheckOutTime(null);
        when(attendanceBreakRepository.findFirstByAttendanceIdAndBreakEndIsNullOrderByBreakStartDesc(60L))
                .thenReturn(Optional.of(new AttendanceBreak()));
        assertThrows(StrictWorkTimeException.class, () -> controller.breakIn(Map.of("employeeId", 5), null));

        when(attendanceBreakRepository.findFirstByAttendanceIdAndBreakEndIsNullOrderByBreakStartDesc(60L))
                .thenReturn(Optional.empty());
        assertThrows(StrictWorkTimeException.class, () -> controller.breakOut(Map.of("employeeId", 5), null));

        Employee mgr = new Employee();
        mgr.setId(20L);
        mgr.setEmail("mgr@hrms.test");
        mgr.setEmployeeCode("EMP020");
        mgr.setFirstName("Mgr");
        mgr.setLastName("One");

        notCheckedIn.setStatus("PRESENT");
        when(attendanceRepository.findByAttendanceDate(LocalDate.now())).thenReturn(List.of(notCheckedIn));
        when(employeeRepository.findFirstByEmailIgnoreCase("mgr@hrms.test")).thenReturn(Optional.of(mgr));

        Authentication mgrAuth = new UsernamePasswordAuthenticationToken(
                "mgr@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_MANAGER")));
        ResponseEntity<List<DailyAttendanceResponse>> mgrDaily = controller.getDailyAttendance(LocalDate.now(), mgrAuth);
        assertEquals(1, mgrDaily.getBody().size());
    }
}