package com.hrms.backend.service;

import com.hrms.backend.entity.*;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.HolidayRepository;
import com.hrms.backend.repository.LeaveRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ShiftLeaveBreakGeofenceTest {

    private AttendanceCalculationService attendanceCalculationService;
    private LeaveRequestRepository leaveRequestRepository;
    private EmployeeRepository employeeRepository;
    private AttendanceDataService attendanceDataService;
    private HolidayRepository holidayRepository;
    private LeaveDataService leaveDataService;

    @BeforeEach
    void setUp() {
        attendanceCalculationService = new AttendanceCalculationService();
        leaveRequestRepository = mock(LeaveRequestRepository.class);
        employeeRepository = mock(EmployeeRepository.class);
        attendanceDataService = mock(AttendanceDataService.class);
        holidayRepository = mock(HolidayRepository.class);
        leaveDataService = new LeaveDataService(
                leaveRequestRepository, employeeRepository, attendanceDataService, holidayRepository);
    }

    private Shift dayShift() {
        Shift s = new Shift();
        s.setStartTime(LocalTime.of(9, 0));
        s.setEndTime(LocalTime.of(18, 0));
        s.setGracePeriodMinutes(15);
        s.setBreakDurationMinutes(60);
        return s;
    }

    private Shift nightShift() {
        Shift s = new Shift();
        s.setStartTime(LocalTime.of(22, 0));
        s.setEndTime(LocalTime.of(6, 0));
        s.setGracePeriodMinutes(null); // triggers default 15-min grace
        s.setBreakDurationMinutes(null); // triggers default 0-min break
        return s;
    }

    // --- 1. Late Arrival, Grace Period & Incomplete Check-in ---

    @Test
    void nullShift_defaultsToPresentWithZeroLateMinutes() {
        Attendance att = new Attendance();
        att.setCheckInTime(LocalTime.of(10, 30));

        attendanceCalculationService.calculateAttendanceMetrics(att, null);

        assertFalse(att.getIsLate());
        assertEquals(0L, att.getLateMinutes());
        assertEquals("PRESENT", att.getStatus());
    }

    @Test
    void withinGracePeriod_isNotLate() {
        Attendance att = new Attendance();
        att.setCheckInTime(LocalTime.of(9, 15)); // exact grace boundary
        att.setCheckOutTime(LocalTime.of(18, 15));

        attendanceCalculationService.calculateAttendanceMetrics(att, dayShift());

        assertFalse(att.getIsLate());
        assertEquals(0L, att.getLateMinutes());
        assertFalse(att.getIsEarlyExit());
        assertEquals("PRESENT", att.getStatus());
    }

    @Test
    void lateArrival_calculatesExactLateMinutesAndMarksLate() {
        Attendance att = new Attendance();
        att.setCheckInTime(LocalTime.of(9, 40)); // 25 mins past 09:15 grace
        att.setCheckOutTime(LocalTime.of(18, 40));

        attendanceCalculationService.calculateAttendanceMetrics(att, dayShift());

        assertTrue(att.getIsLate());
        assertEquals(25L, att.getLateMinutes());
        assertEquals("LATE", att.getStatus());
    }

    @Test
    void noCheckOutYet_marksIncompleteOrLateWithZeroWorkingMinutes() {
        Attendance onTime = new Attendance();
        onTime.setCheckInTime(LocalTime.of(9, 5));
        attendanceCalculationService.calculateAttendanceMetrics(onTime, dayShift());
        assertEquals("INCOMPLETE", onTime.getStatus());
        assertEquals(0L, onTime.getWorkingMinutes());
        assertFalse(onTime.getIsEarlyExit());

        Attendance lateNoOut = new Attendance();
        lateNoOut.setCheckInTime(LocalTime.of(9, 30));
        attendanceCalculationService.calculateAttendanceMetrics(lateNoOut, dayShift());
        assertEquals("LATE", lateNoOut.getStatus());
        assertEquals(15L, lateNoOut.getLateMinutes());
    }

    // --- 2. Break Auto-Deduction, Half-Day, Night Shift & Early Exit ---

    @Test
    void breakAutoDeduction_subtractsBreakFromTotalDuration() {
        Attendance att = new Attendance();
        att.setCheckInTime(LocalTime.of(9, 0));
        att.setCheckOutTime(LocalTime.of(18, 0)); // 540 total - 60 break = 480 net mins

        attendanceCalculationService.calculateAttendanceMetrics(att, dayShift());

        assertEquals(480L, att.getWorkingMinutes());
        assertEquals("PRESENT", att.getStatus());
    }

    @Test
    void belowHalfDayThresholdAfterBreakDeduction_marksHalfDayAndEarlyExit() {
        Attendance att = new Attendance();
        att.setCheckInTime(LocalTime.of(9, 0));
        att.setCheckOutTime(LocalTime.of(13, 30)); // 270 total - 60 break = 210 mins (< 240 threshold)

        attendanceCalculationService.calculateAttendanceMetrics(att, dayShift());

        assertEquals(210L, att.getWorkingMinutes());
        assertTrue(att.getIsEarlyExit());
        assertEquals("HALF_DAY", att.getStatus());
    }

    @Test
    void nightShiftCrossMidnight_calculatesDurationAndEarlyExitBranches() {
        Shift night = nightShift();

        // Full night shift 22:00 -> 06:00 (480 mins, no early exit)
        Attendance fullNight = new Attendance();
        fullNight.setCheckInTime(LocalTime.of(22, 0));
        fullNight.setCheckOutTime(LocalTime.of(6, 0));
        attendanceCalculationService.calculateAttendanceMetrics(fullNight, night);
        assertEquals(480L, fullNight.getWorkingMinutes());
        assertFalse(fullNight.getIsEarlyExit());
        assertEquals("PRESENT", fullNight.getStatus());

        // Early exit before midnight (23:30)
        Attendance earlyBeforeMidnight = new Attendance();
        earlyBeforeMidnight.setCheckInTime(LocalTime.of(22, 0));
        earlyBeforeMidnight.setCheckOutTime(LocalTime.of(23, 30));
        attendanceCalculationService.calculateAttendanceMetrics(earlyBeforeMidnight, night);
        assertTrue(earlyBeforeMidnight.getIsEarlyExit());
        assertEquals("HALF_DAY", earlyBeforeMidnight.getStatus());

        // Early exit after midnight (04:30 < 06:00)
        Attendance earlyAfterMidnight = new Attendance();
        earlyAfterMidnight.setCheckInTime(LocalTime.of(22, 0));
        earlyAfterMidnight.setCheckOutTime(LocalTime.of(4, 30));
        attendanceCalculationService.calculateAttendanceMetrics(earlyAfterMidnight, night);
        assertTrue(earlyAfterMidnight.getIsEarlyExit());
        assertEquals(390L, earlyAfterMidnight.getWorkingMinutes());
    }

    // --- 3. 12-Hour Cap Rejection (720 Minutes) ---

    @Test
    void twelveHourCap_allowsExact720MinutesAndRejects721Minutes() {
        Shift noBreakShift = new Shift();
        noBreakShift.setStartTime(LocalTime.of(8, 0));
        noBreakShift.setEndTime(LocalTime.of(17, 0));
        noBreakShift.setGracePeriodMinutes(15);
        noBreakShift.setBreakDurationMinutes(0);

        // Exact 12 hours (720 mins): allowed
        Attendance exact12h = new Attendance();
        exact12h.setCheckInTime(LocalTime.of(8, 0));
        exact12h.setCheckOutTime(LocalTime.of(20, 0));
        attendanceCalculationService.calculateAttendanceMetrics(exact12h, noBreakShift);
        assertEquals(720L, exact12h.getWorkingMinutes());

        // 12 hours 1 minute (721 mins): rejected
        Attendance over12h = new Attendance();
        over12h.setCheckInTime(LocalTime.of(8, 0));
        over12h.setCheckOutTime(LocalTime.of(20, 1));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> attendanceCalculationService.calculateAttendanceMetrics(over12h, noBreakShift));
        assertTrue(ex.getMessage().contains("12-hour"));
    }

    // --- 4. Geofence Radius Math (Haversine) ---

    @Test
    void geofenceRadiusMath_validatesInsideBoundaryOutsideAndInvalidInputs() {
        double officeLat = 17.4486;
        double officeLon = 78.3908;

        // Same location -> 0m distance -> inside 100m radius
        assertEquals(0.0,
                attendanceCalculationService.calculateGeofenceDistanceMeters(officeLat, officeLon, officeLat, officeLon),
                0.01);
        assertTrue(attendanceCalculationService.isWithinGeofence(officeLat, officeLon, officeLat, officeLon, 100.0));

        // ~55m north -> inside 100m geofence
        assertTrue(attendanceCalculationService.isWithinGeofence(17.4491, officeLon, officeLat, officeLon, 100.0));

        // ~550m away -> outside 100m geofence
        double farDistance = attendanceCalculationService.calculateGeofenceDistanceMeters(
                17.4536, officeLon, officeLat, officeLon);
        assertTrue(farDistance > 500.0 && farDistance < 600.0);
        assertFalse(attendanceCalculationService.isWithinGeofence(17.4536, officeLon, officeLat, officeLon, 100.0));

        // Null coordinates or non-positive radius -> rejected safely
        assertFalse(attendanceCalculationService.isWithinGeofence(null, officeLon, officeLat, officeLon, 100.0));
        assertFalse(attendanceCalculationService.isWithinGeofence(officeLat, null, officeLat, officeLon, 100.0));
        assertFalse(attendanceCalculationService.isWithinGeofence(officeLat, officeLon, officeLat, officeLon, 0.0));
    }

    // --- 5. Leave & LOP Calculation (Excludes Weekly Offs & Holidays) ---

    @Test
    void leaveAndLopCalculation_proratesOverlapAndExcludesHolidaysAndWeeklyOffs() {
        Organization org = new Organization();
        org.setId(1L);
        org.setWeeklyOffDays("SATURDAY,SUNDAY");

        Employee emp = new Employee();
        emp.setId(10L);
        emp.setOrganization(org);

        YearMonth sept2026 = YearMonth.of(2026, 9);
        LocalDate start = sept2026.atDay(1);
        LocalDate end = sept2026.atEndOfMonth();

        when(employeeRepository.findAll()).thenReturn(List.of(emp));
        when(attendanceDataService.getAbsentDatesForAllEmployees(sept2026))
                .thenReturn(Map.of(10L, Set.of(LocalDate.of(2026, 9, 2)))); // Wednesday absent

        // Paid leave overlapping month boundary (Aug 30 - Sep 2 -> 2 days in Sep)
        LeaveRequest paidLeave = new LeaveRequest();
        paidLeave.setEmployeeId(10L);
        paidLeave.setLeaveType("CASUAL");
        paidLeave.setStartDate(LocalDate.of(2026, 8, 30));
        paidLeave.setEndDate(LocalDate.of(2026, 9, 2));
        paidLeave.setStatus("APPROVED");

        // Unpaid LOP Fri Sep 4 - Mon Sep 7 (Fri + Mon = 2 working days; Sat/Sun excluded)
        LeaveRequest lopLeave = new LeaveRequest();
        lopLeave.setEmployeeId(10L);
        lopLeave.setLeaveType("LOP");
        lopLeave.setStartDate(LocalDate.of(2026, 9, 4));
        lopLeave.setEndDate(LocalDate.of(2026, 9, 7));
        lopLeave.setStatus("APPROVED");

        when(leaveRequestRepository.findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual("APPROVED", end, start))
                .thenReturn(List.of(paidLeave, lopLeave));

        // Holiday on Mon Sep 7 -> excluded from LOP
        Holiday holiday = new Holiday();
        holiday.setHolidayDate(LocalDate.of(2026, 9, 7));
        when(holidayRepository.findByOrganization_IdAndHolidayDateBetweenAndActiveTrue(1L, start, end))
                .thenReturn(List.of(holiday));

        Map<Long, Double> approvedPaid = leaveDataService.getApprovedLeavesForAllEmployees(sept2026);
        assertEquals(2.0, approvedPaid.get(10L));

        Map<Long, Double> lopDays = leaveDataService.getLopDaysForAllEmployees(sept2026);
        // Sep 2 (absent) + Sep 4 (Fri LOP) = 2.0 days (Sep 5 Sat, Sep 6 Sun, Sep 7 Holiday excluded)
        assertEquals(2.0, lopDays.get(10L));
    }
}