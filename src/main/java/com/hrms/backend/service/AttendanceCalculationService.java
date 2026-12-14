package com.hrms.backend.service;

import com.hrms.backend.entity.Attendance;
import com.hrms.backend.entity.Shift;
import com.hrms.backend.exception.StrictWorkTimeException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalTime;

@Service
public class AttendanceCalculationService {

    public static final int GRACE_PERIOD_MINUTES = 15;
    public static final int HALF_DAY_THRESHOLD_MINUTES = 240; // 4 Hours
    public static final long MAX_DAILY_CAP_MINUTES = 720L;    // 12 Hours hard cap (N-03)
    public static final int STANDARD_AUTO_BREAK_MINUTES = 60; // Auto-deducted if unclocked (N-03)
    public static final long AUTO_BREAK_MIN_SHIFT_MINUTES = 360L; // Applies to shifts >= 6 hours

    public void calculateAttendanceMetrics(Attendance attendance, Shift shift) {
        if (shift == null) {
            attendance.setIsLate(false);
            attendance.setLateMinutes(0L);
            attendance.setStatus("PRESENT");
            return;
        }

        LocalTime checkIn = attendance.getCheckInTime();
        LocalTime checkOut = attendance.getCheckOutTime();
        LocalTime shiftStart = shift.getStartTime();
        LocalTime shiftEnd = shift.getEndTime();

        int graceMinutes = (shift.getGracePeriodMinutes() != null)
                ? shift.getGracePeriodMinutes()
                : GRACE_PERIOD_MINUTES;
        LocalTime graceDeadline = shiftStart.plusMinutes(graceMinutes);
        boolean isLate = checkIn != null && checkIn.isAfter(graceDeadline);
        long lateMinutes = isLate
                ? Math.max(0L, Duration.between(graceDeadline, checkIn).toMinutes())
                : 0L;
        attendance.setIsLate(isLate);
        attendance.setLateMinutes(lateMinutes);

        if (checkOut == null) {
            attendance.setStatus(isLate ? "LATE" : "INCOMPLETE");
            attendance.setWorkingMinutes(0L);
            attendance.setIsEarlyExit(false);
            return;
        }

        boolean isNightShift = shiftEnd.isBefore(shiftStart);
        boolean isEarlyExit;
        if (!isNightShift) {
            isEarlyExit = checkOut.isBefore(shiftEnd);
        } else {
            if (checkOut.isAfter(shiftStart)) {
                isEarlyExit = true;
            } else {
                isEarlyExit = checkOut.isBefore(shiftEnd);
            }
        }
        attendance.setIsEarlyExit(isEarlyExit);

        long totalMinutes = computeElapsedMinutes(checkIn, checkOut);

        int breakMinutes = (attendance.getTotalBreakMinutes() != null && attendance.getTotalBreakMinutes() > 0)
                ? attendance.getTotalBreakMinutes()
                : (shift.getBreakDurationMinutes() != null ? shift.getBreakDurationMinutes() : 0);

        long netWorkingMinutes = Math.max(0, totalMinutes - breakMinutes);
        attendance.setWorkingMinutes(netWorkingMinutes);

        if (netWorkingMinutes < HALF_DAY_THRESHOLD_MINUTES) {
            attendance.setStatus("HALF_DAY");
        } else if (isLate) {
            attendance.setStatus("LATE");
        } else {
            attendance.setStatus("PRESENT");
        }
    }

    /**
     * N-03 Strict Check-Out & Regularization rules:
     * 1) Hard 12-hour daily cap: rejects check-out > 720 minutes.
     * 2) Unlogged breaks on >= 6h shifts auto-deduct standard 60 minutes.
     */
    public void calculateStrictCheckoutMetrics(Attendance attendance, Shift shift) {
        LocalTime checkIn = attendance.getCheckInTime();
        LocalTime checkOut = attendance.getCheckOutTime();
        if (checkIn == null || checkOut == null) {
            calculateAttendanceMetrics(attendance, shift);
            return;
        }

        long elapsedMinutes = computeElapsedMinutes(checkIn, checkOut);
        if (elapsedMinutes > MAX_DAILY_CAP_MINUTES) {
            throw new StrictWorkTimeException(
                    HttpStatus.BAD_REQUEST,
                    "MAX_DAILY_HOURS_EXCEEDED",
                    "Check-out rejected: total duration (" + elapsedMinutes
                            + " mins) exceeds the hard 12-hour (720 mins) daily cap");
        }

        int loggedBreak = attendance.getTotalBreakMinutes() != null ? attendance.getTotalBreakMinutes() : 0;
        int effectiveBreak;
        if (loggedBreak > 0) {
            effectiveBreak = loggedBreak;
            attendance.setAutoBreakDeducted(false);
        } else if (elapsedMinutes >= AUTO_BREAK_MIN_SHIFT_MINUTES) {
            effectiveBreak = STANDARD_AUTO_BREAK_MINUTES;
            attendance.setTotalBreakMinutes(STANDARD_AUTO_BREAK_MINUTES);
            attendance.setAutoBreakDeducted(true);
        } else {
            effectiveBreak = (shift != null && shift.getBreakDurationMinutes() != null)
                    ? shift.getBreakDurationMinutes() : 0;
            attendance.setAutoBreakDeducted(false);
        }

        if (shift == null) {
            attendance.setIsLate(false);
            attendance.setLateMinutes(0L);
            attendance.setIsEarlyExit(false);
            long netMinutes = Math.max(0L, elapsedMinutes - effectiveBreak);
            attendance.setWorkingMinutes(netMinutes);
            attendance.setStatus(netMinutes < HALF_DAY_THRESHOLD_MINUTES ? "HALF_DAY" : "PRESENT");
            return;
        }

        calculateAttendanceMetrics(attendance, shift);
    }

    public long computeElapsedMinutes(LocalTime checkIn, LocalTime checkOut) {
        long totalMinutes = Duration.between(checkIn, checkOut).toMinutes();
        if (totalMinutes < 0) {
            totalMinutes += 24 * 60;
        }
        return totalMinutes;
    }
}