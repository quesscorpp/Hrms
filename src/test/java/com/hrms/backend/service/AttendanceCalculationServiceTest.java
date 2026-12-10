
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
            int gracePeriodMinutes,
            int breakDurationMinutes) {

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
        assertEquals("PRESENT", attendance.getStatus());
    }

    // Test 2: Check-in after grace deadline should be late
    @Test
    void testLateArrivalAfterGracePeriod() {
        Shift shift = createShift(
                LocalTime.of(9, 0),
                LocalTime.of(18, 0),
                15,
                60);

        Attendance attendance = createAttendance(
                LocalTime.of(9, 16),
                LocalTime.of(18, 0));

        service.calculateAttendanceMetrics(attendance, shift);

        assertTrue(attendance.getIsLate());
        assertEquals("LATE", attendance.getStatus());
    }

    // Test 3: Check-in before grace deadline should not be late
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

    // Test 6: Missing checkout should result in incomplete attendance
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

    // Test 7: Working minutes should exclude break duration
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

    // Test 8: Overnight shift should calculate working minutes correctly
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

        assertEquals(450L, attendance.getWorkingMinutes());
    }

    // Test 9: Null shift should set attendance status to PRESENT
    @Test
    void testNullShiftSetsPresentStatus() {
        Attendance attendance = createAttendance(
                LocalTime.of(9, 0),
                LocalTime.of(18, 0));

        service.calculateAttendanceMetrics(attendance, null);

        assertEquals("PRESENT", attendance.getStatus());
    }
}
