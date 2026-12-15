package com.hrms.backend.service;

import com.hrms.backend.entity.*;
import com.hrms.backend.repository.AttendanceRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.HolidayRepository;
import com.hrms.backend.repository.LeaveRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AttendanceAggregationServiceTest {

    @Mock private EmployeeRepository employeeRepository;
    @Mock private AttendanceRepository attendanceRepository;
    @Mock private HolidayRepository holidayRepository;
    @Mock private LeaveRequestRepository leaveRequestRepository;
    @Mock private AttendanceCalculationService calculationService;

    private AttendanceAggregationService service;

    @BeforeEach
    void setUp() {
        service = new AttendanceAggregationService(
                employeeRepository,
                attendanceRepository,
                holidayRepository,
                leaveRequestRepository,
                calculationService
        );
    }

    private Employee empWithId(Long id, Long orgId, Set<DayOfWeek> shiftOffDays, String orgOffDays) {
        Employee e = new Employee();
        e.setId(id);
        e.setStatus("ACTIVE");
        if (orgId != null) {
            Organization org = new Organization();
            org.setId(orgId);
            org.setWeeklyOffDays(orgOffDays);
            e.setOrganization(org);
        }
        if (shiftOffDays != null) {
            Shift s = new Shift();
            s.setWeeklyOffDays(shiftOffDays);
            e.setShift(s);
        }
        return e;
    }

    @Test
    void aggregateForDate_handlesExistingLeaveHolidayWeeklyOffAndAbsent() {
        // 2026-12-14 is Monday
        LocalDate date = LocalDate.of(2026, 12, 14);

        Employee e1 = empWithId(1L, 10L, null, "SATURDAY,SUNDAY");
        Attendance existingAtt = new Attendance();
        existingAtt.setEmployee(e1);
        existingAtt.setAttendanceDate(date);
        existingAtt.setCheckInTime(LocalTime.of(9, 5));
        existingAtt.setStatus("PRESENT");

        Employee e2 = empWithId(2L, 10L, null, "SATURDAY,SUNDAY"); // on approved leave
        Employee e3 = empWithId(3L, 10L, null, "SATURDAY,SUNDAY"); // holiday (org 10)
        Employee e4 = empWithId(4L, 20L, Set.of(DayOfWeek.MONDAY), null); // shift weekly off (org 20)
        Employee e5 = empWithId(5L, null, null, null); // absent

        when(employeeRepository.findByStatusIgnoreCase("ACTIVE")).thenReturn(List.of(e1, e2, e3, e4, e5));
        when(attendanceRepository.findByAttendanceDate(date)).thenReturn(List.of(existingAtt));

        LeaveRequest lr = new LeaveRequest();
        lr.setEmployeeId(2L);
        when(leaveRequestRepository.findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual("APPROVED", date, date))
                .thenReturn(List.of(lr));

        when(holidayRepository.findByOrganization_IdAndHolidayDateBetweenAndActiveTrue(10L, date, date))
                .thenReturn(List.of(new Holiday()));
        when(holidayRepository.findByOrganization_IdAndHolidayDateBetweenAndActiveTrue(20L, date, date))
                .thenReturn(List.of());

        when(attendanceRepository.save(any(Attendance.class))).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Object> summary = service.aggregateForDate(date);
        assertEquals(5, summary.get("totalActiveEmployees"));
        assertEquals(1, summary.get("present"));
        assertEquals(1, summary.get("leave"));
        assertEquals(1, summary.get("holiday"));
        assertEquals(1, summary.get("weeklyOff"));
        assertEquals(1, summary.get("absent"));
        assertEquals(3, summary.get("skippedNonWorking"));
        verify(calculationService).calculateAttendanceMetrics(eq(existingAtt), any());
    }

    @Test
    void runDailyAggregationJob_respectsWorkerEnabledFlag() {
        ReflectionTestUtils.setField(service, "workerEnabled", false);
        service.runDailyAggregationJob();
        verify(employeeRepository, never()).findByStatusIgnoreCase(any());

        ReflectionTestUtils.setField(service, "workerEnabled", true);
        when(employeeRepository.findByStatusIgnoreCase("ACTIVE")).thenReturn(List.of());
        when(attendanceRepository.findByAttendanceDate(any())).thenReturn(List.of());
        when(leaveRequestRepository.findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(any(), any(), any()))
                .thenReturn(List.of());

        service.runDailyAggregationJob();
        verify(employeeRepository).findByStatusIgnoreCase("ACTIVE");
    }
}