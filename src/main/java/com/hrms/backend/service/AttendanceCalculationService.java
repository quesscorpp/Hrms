package com.hrms.backend.service;

import com.hrms.backend.entity.Attendance;
import com.hrms.backend.entity.Shift;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalTime;

@Service
public class AttendanceCalculationService {

    public static final int GRACE_PERIOD_MINUTES = 15;
    public static final int HALF_DAY_THRESHOLD_MINUTES = 240; // 4 Hours
    public static final long MAX_WORKING_MINUTES_CAP = 720L;  // 12 Hours
    public static final double EARTH_RADIUS_METERS = 6_371_000.0;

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

        // 1. Late Arrival & Late Minutes Calculation (Shift Start + Shift Grace Period)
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

        // 2. If employee has not checked out yet
        if (checkOut == null) {
            attendance.setStatus(isLate ? "LATE" : "INCOMPLETE");
            attendance.setWorkingMinutes(0L);
            attendance.setIsEarlyExit(false);
            return;
        }

        // 3. Early Exit Calculation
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

        // 4. Total Working Hours Calculation (Excluding Break)
        long totalMinutes = Duration.between(checkIn, checkOut).toMinutes();
        if (totalMinutes < 0) {
            totalMinutes += 24 * 60;
        }

        int breakMinutes = shift.getBreakDurationMinutes() != null ? shift.getBreakDurationMinutes() : 0;
        long netWorkingMinutes = Math.max(0, totalMinutes - breakMinutes);

        // 5. 12-Hour Cap Rejection (720 minutes max)
        if (netWorkingMinutes > MAX_WORKING_MINUTES_CAP) {
            throw new IllegalArgumentException(
                    "Working duration (" + netWorkingMinutes + " mins) exceeds the 12-hour (720 minutes) cap");
        }

        attendance.setWorkingMinutes(netWorkingMinutes);

        // 6. Status Resolution
        if (netWorkingMinutes < HALF_DAY_THRESHOLD_MINUTES) {
            attendance.setStatus("HALF_DAY");
        } else if (isLate) {
            attendance.setStatus("LATE");
        } else {
            attendance.setStatus("PRESENT");
        }
    }

    /**
     * Haversine distance in meters between employee GPS coordinates and office geofence center.
     */
    public double calculateGeofenceDistanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double radLat1 = Math.toRadians(lat1);
        double radLat2 = Math.toRadians(lat2);

        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(radLat1) * Math.cos(radLat2)
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return EARTH_RADIUS_METERS * c;
    }

    /**
     * Returns true if employee coordinates fall within allowedRadiusMeters of office coordinates.
     */
    public boolean isWithinGeofence(Double empLat, Double empLon,
                                    double officeLat, double officeLon,
                                    double allowedRadiusMeters) {
        if (empLat == null || empLon == null || allowedRadiusMeters <= 0.0) {
            return false;
        }
        return calculateGeofenceDistanceMeters(empLat, empLon, officeLat, officeLon) <= allowedRadiusMeters;
    }
}