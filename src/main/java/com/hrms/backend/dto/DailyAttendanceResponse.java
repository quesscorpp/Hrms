package com.hrms.backend.dto;

import java.time.LocalDate;
import java.time.LocalTime;

public class DailyAttendanceResponse {
    private final Long id;
    private final Long employeeId;
    private final String employeeCode;
    private final String employeeName;
    private final String departmentName;
    private final LocalDate attendanceDate;
    private final LocalTime checkInTime;
    private final LocalTime checkOutTime;
    private final Long workingMinutes;
    private final String workingHours;
    private final String status;
    private final Boolean isLate;
    private final Long lateMinutes;
    private final Boolean isEarlyExit;

    public DailyAttendanceResponse(Long id, Long employeeId, String employeeCode, String employeeName,
                                   String departmentName, LocalDate attendanceDate, LocalTime checkInTime,
                                   LocalTime checkOutTime, Long workingMinutes, String status,
                                   Boolean isLate, Boolean isEarlyExit) {
        this(id, employeeId, employeeCode, employeeName, departmentName, attendanceDate, checkInTime,
                checkOutTime, workingMinutes, status, isLate, 0L, isEarlyExit);
    }

    public DailyAttendanceResponse(Long id, Long employeeId, String employeeCode, String employeeName,
                                   String departmentName, LocalDate attendanceDate, LocalTime checkInTime,
                                   LocalTime checkOutTime, Long workingMinutes, String status,
                                   Boolean isLate, Long lateMinutes, Boolean isEarlyExit) {
        this.id = id;
        this.employeeId = employeeId;
        this.employeeCode = employeeCode;
        this.employeeName = employeeName;
        this.departmentName = departmentName;
        this.attendanceDate = attendanceDate;
        this.checkInTime = checkInTime;
        this.checkOutTime = checkOutTime;
        this.workingMinutes = workingMinutes != null ? workingMinutes : 0L;
        this.workingHours = formatMinutes(this.workingMinutes);
        this.status = status;
        this.isLate = isLate;
        this.lateMinutes = lateMinutes != null ? lateMinutes : 0L;
        this.isEarlyExit = isEarlyExit;
    }

    private String formatMinutes(Long minutes) {
        if (minutes == null || minutes <= 0) return "0h 0m";
        long hrs = minutes / 60;
        long mins = minutes % 60;
        return hrs + "h " + mins + "m";
    }

    public Long getId() { return id; }
    public Long getEmployeeId() { return employeeId; }
    public String getEmployeeCode() { return employeeCode; }
    public String getEmployeeName() { return employeeName; }
    public String getDepartmentName() { return departmentName; }
    public String getDepartment() { return departmentName; }
    public LocalDate getAttendanceDate() { return attendanceDate; }
    public LocalDate getDate() { return attendanceDate; }
    public LocalTime getCheckInTime() { return checkInTime; }
    public LocalTime getCheckIn() { return checkInTime; }
    public LocalTime getCheckOutTime() { return checkOutTime; }
    public LocalTime getCheckOut() { return checkOutTime; }
    public Long getWorkingMinutes() { return workingMinutes; }
    public String getWorkingHours() { return workingHours; }
    public String getStatus() { return status; }
    public Boolean getIsLate() { return isLate; }
    public Long getLateMinutes() { return lateMinutes; }
    public Boolean getIsEarlyExit() { return isEarlyExit; }
}