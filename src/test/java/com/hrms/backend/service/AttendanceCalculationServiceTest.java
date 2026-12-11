package com.hrms.backend.service;

import com.hrms.backend.entity.Attendance;
import com.hrms.backend.entity.Shift;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;

class AttendanceCalculationServiceTest {

    private AttendanceCalculationService service;

    @BeforeEach
    void setUp() {
        service = new AttendanceCalculationService();
    }

    private Shift createShift(
            LocalTime startTime,
            LocalTime endTime,
            Integer gracePeriodMinutes,
            Integer breakDurationMinutes) {

        Shift shift = new Shift();
        shift.setName("Test Shift");
        shift.setStartTime(startTime);
        shift.setEndTime(endTime);
        shift.setGracePeriodMinutes(gracePeriodMinutes);
        shift.setBreakDurationMinutes(breakDurationMinutes);

        return shift;
    }

    private Attendance createAttendance(
            LocalTime checkIn,
            LocalTime checkOut) {

        Attendance attendance = new Attendance();
        attendance.setCheckInTime(checkIn);
        attendance.setCheckOutTime(checkOut);

        return attendance;
    }

    // Test 1: Check-in exactly at grace deadline should not be late
    @Test
    void testCheckInAtGraceDeadlineIsNotLate() {
        Shift shift = createShift(
                LocalTime.of(9, 0),
                LocalTime.of(18, 0),
                15,
                60);

        Attendance attendance = createAttendance(
                LocalTime.of(9, 15),
                LocalTime.of(18, 0));

        service.calculateAttendanceMetrics(attendance, shift);

        assertFalse(attendance.getIsLate());
        assertEquals(0L, attendance.getLateMinutes());
        assertEquals("PRESENT", attendance.getStatus());
    }

    // Test 2: Check-in after grace deadline should be late with exact lateMinutes
    @Test
    void testLateArrivalAfterGracePeriod() {
        Shift shift = createShift(
                LocalTime.of(9, 0),
                LocalTime.of(18, 0),
                15,
                60);

        Attendance attendance = createAttendance(
                LocalTime.of(9, 25),
                LocalTime.of(18, 0));

        service.calculateAttendanceMetrics(attendance, shift);

        assertTrue(attendance.getIsLate());
        assertEquals(10L, attendance.getLateMinutes());
        assertEquals("LATE", attendance.getStatus());
    }

    // Test 3: Check-in before shift start should not be late
    @Test
    void testEarlyCheckInIsNotLate() {
        Shift shift = createShift(
                LocalTime.of(9, 0),
                LocalTime.of(18, 0),
                15,
                60);

        Attendance attendance = createAttendance(
                LocalTime.of(8, 55),
                LocalTime.of(18, 0));

        service.calculateAttendanceMetrics(attendance, shift);

        assertFalse(attendance.getIsLate());
        assertEquals(0L, attendance.getLateMinutes());
        assertEquals("PRESENT", attendance.getStatus());
    }

    // Test 4: Checkout before shift end should be early exit
    @Test
    void testEarlyExitBeforeShiftEnd() {
        Shift shift = createShift(
                LocalTime.of(9, 0),
                LocalTime.of(18, 0),
                15,
                60);

        Attendance attendance = createAttendance(
                LocalTime.of(9, 0),
                LocalTime.of(17, 30));

        service.calculateAttendanceMetrics(attendance, shift);

        assertTrue(attendance.getIsEarlyExit());
        assertEquals("PRESENT", attendance.getStatus());
    }

    // Test 5: Checkout at shift end should not be early exit
    @Test
    void testCheckoutAtShiftEndIsNotEarlyExit() {
        Shift shift = createShift(
                LocalTime.of(9, 0),
                LocalTime.of(18, 0),
                15,
                60);

        Attendance attendance = createAttendance(
                LocalTime.of(9, 0),
                LocalTime.of(18, 0));

        service.calculateAttendanceMetrics(attendance, shift);

        assertFalse(attendance.getIsEarlyExit());
        assertEquals("PRESENT", attendance.getStatus());
    }

    // Test 6: Missing checkout on-time should result in INCOMPLETE
    @Test
    void testIncompleteAttendanceWithoutCheckout() {
        Shift shift = createShift(
                LocalTime.of(9, 0),
                LocalTime.of(18, 0),
                15,
                60);

        Attendance attendance = createAttendance(
                LocalTime.of(9, 0),
                null);

        service.calculateAttendanceMetrics(attendance, shift);

        assertEquals("INCOMPLETE", attendance.getStatus());
        assertEquals(0L, attendance.getWorkingMinutes());
        assertFalse(attendance.getIsEarlyExit());
    }

    // Test 7: Missing checkout after late arrival should result in LATE
    @Test
    void testLateArrivalWithoutCheckoutSetsLateStatus() {
        Shift shift = createShift(
                LocalTime.of(9, 0),
                LocalTime.of(18, 0),
                15,
                60);

        Attendance attendance = createAttendance(
                LocalTime.of(9, 30),
                null);

        service.calculateAttendanceMetrics(attendance, shift);

        assertTrue(attendance.getIsLate());
        assertEquals(15L, attendance.getLateMinutes());
        assertEquals("LATE", attendance.getStatus());
        assertEquals(0L, attendance.getWorkingMinutes());
        assertFalse(attendance.getIsEarlyExit());
    }

    // Test 8: Working minutes < 240 should result in HALF_DAY
    @Test
    void testHalfDayWhenWorkingMinutesBelowThreshold() {
        Shift shift = createShift(
                LocalTime.of(9, 0),
                LocalTime.of(18, 0),
                15,
                30);

        Attendance attendance = createAttendance(
                LocalTime.of(9, 0),
                LocalTime.of(12, 30)); // 210 gross - 30 break = 180 mins (< 240)

        service.calculateAttendanceMetrics(attendance, shift);

        assertTrue(attendance.getIsEarlyExit());
        assertEquals(180L, attendance.getWorkingMinutes());
        assertEquals("HALF_DAY", attendance.getStatus());
    }

    // Test 9: Working minutes should exclude break duration
    @Test
    void testWorkingMinutesExcludeBreakDuration() {
        Shift shift = createShift(
                LocalTime.of(9, 0),
                LocalTime.of(18, 0),
                15,
                60);

        Attendance attendance = createAttendance(
                LocalTime.of(9, 0),
                LocalTime.of(18, 0));

        service.calculateAttendanceMetrics(attendance, shift);

        assertEquals(480L, attendance.getWorkingMinutes());
    }

    // Test 10: Overnight shift full completion
    @Test
    void testOvernightShiftWorkingMinutes() {
        Shift shift = createShift(
                LocalTime.of(22, 0),
                LocalTime.of(6, 0),
                15,
                30);

        Attendance attendance = createAttendance(
                LocalTime.of(22, 0),
                LocalTime.of(6, 0));

        service.calculateAttendanceMetrics(attendance, shift);

        assertFalse(attendance.getIsEarlyExit());
        assertEquals(450L, attendance.getWorkingMinutes());
        assertEquals("PRESENT", attendance.getStatus());
    }

    // Test 11: Overnight shift early exit before midnight
    @Test
    void testOvernightShiftEarlyExitBeforeMidnight() {
        Shift shift = createShift(
                LocalTime.of(22, 0),
                LocalTime.of(6, 0),
                15,
                0);

        Attendance attendance = createAttendance(
                LocalTime.of(22, 0),
                LocalTime.of(23, 30));

        service.calculateAttendanceMetrics(attendance, shift);

        assertTrue(attendance.getIsEarlyExit());
        assertEquals(90L, attendance.getWorkingMinutes());
        assertEquals("HALF_DAY", attendance.getStatus());
    }

    // Test 12: Overnight shift early exit after midnight
    @Test
    void testOvernightShiftEarlyExitAfterMidnight() {
        Shift shift = createShift(
                LocalTime.of(22, 0),
                LocalTime.of(6, 0),
                15,
                0);

        Attendance attendance = createAttendance(
                LocalTime.of(22, 0),
                LocalTime.of(4, 30));

        service.calculateAttendanceMetrics(attendance, shift);

        assertTrue(attendance.getIsEarlyExit());
        assertEquals(390L, attendance.getWorkingMinutes());
        assertEquals("PRESENT", attendance.getStatus());
    }

    // Test 13: Null grace/break defaults and null checkIn handling
    @Test
    void testDefaultGraceAndBreakAndNullCheckIn() {
        Shift shift = createShift(
                LocalTime.of(9, 0),
                LocalTime.of(18, 0),
                null,
                null);

        Attendance attendance = createAttendance(null, null);

        service.calculateAttendanceMetrics(attendance, shift);

        assertFalse(attendance.getIsLate());
        assertEquals(0L, attendance.getLateMinutes());
        assertEquals("INCOMPLETE", attendance.getStatus());
    }

    // Test 14: Null shift should set attendance status to PRESENT
    @Test
    void testNullShiftSetsPresentStatus() {
        Attendance attendance = createAttendance(
                LocalTime.of(9, 0),
                LocalTime.of(18, 0));

        service.calculateAttendanceMetrics(attendance, null);

        assertFalse(attendance.getIsLate());
        assertEquals(0L, attendance.getLateMinutes());
        assertEquals("PRESENT", attendance.getStatus());
    }
}