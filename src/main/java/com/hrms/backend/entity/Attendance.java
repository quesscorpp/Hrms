package com.hrms.backend.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

@Entity
@Table(
    name = "attendance",
    uniqueConstraints = {
        @UniqueConstraint(columnNames = {"employee_id", "attendance_date"})
    },
    indexes = {
        @Index(name = "idx_attendance_employee_id", columnList = "employee_id"),
        @Index(name = "idx_attendance_date", columnList = "attendance_date"),
        @Index(name = "idx_attendance_employee_date", columnList = "employee_id, attendance_date")
    }
)
public class Attendance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "employee_id", nullable = false)
    private Employee employee;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "shift_id")
    private Shift shift;

    @Column(name = "attendance_date", nullable = false)
    private LocalDate attendanceDate;

    @Column(name = "check_in_time")
    private LocalTime checkInTime;

    @Column(name = "check_out_time")
    private LocalTime checkOutTime;

    @Column(name = "working_minutes")
    private Long workingMinutes = 0L;

    @Column(name = "late_minutes")
    private Long lateMinutes = 0L;

    @Column(name = "is_late")
    private Boolean isLate = false;

    @Column(name = "is_early_exit")
    private Boolean isEarlyExit = false;

    @Column(name = "status", nullable = false)
    private String status; // PRESENT, LATE, HALF_DAY, ABSENT, INCOMPLETE

    // Task V-01 (V19) fields
    @Column(name = "latitude")
    private Double latitude;

    @Column(name = "longitude")
    private Double longitude;

    @Column(name = "wifi_ssid", length = 128)
    private String wifiSsid;

    @Column(name = "device_id", length = 128)
    private String deviceId;

    @Column(name = "break_start")
    private LocalTime breakStart;

    @Column(name = "break_end")
    private LocalTime breakEnd;

    @Column(name = "is_regularized")
    private Boolean isRegularized = false;

    // Task N-02 / N-03 / N-04 (V20) fields
    @Column(name = "wifi_bssid", length = 100)
    private String wifiBssid;

    @Column(name = "liveness_selfie_url", columnDefinition = "TEXT")
    private String livenessSelfieUrl;

    @Column(name = "liveness_verified", nullable = false)
    private Boolean livenessVerified = false;

    @Column(name = "total_break_minutes", nullable = false)
    private Integer totalBreakMinutes = 0;

    @Column(name = "auto_break_deducted", nullable = false)
    private Boolean autoBreakDeducted = false;

    @Column(name = "comp_off_hours", nullable = false, precision = 5, scale = 2)
    private BigDecimal compOffHours = BigDecimal.ZERO;

    public Attendance() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Employee getEmployee() { return employee; }
    public void setEmployee(Employee employee) { this.employee = employee; }
    public Shift getShift() { return shift; }
    public void setShift(Shift shift) { this.shift = shift; }
    public LocalDate getAttendanceDate() { return attendanceDate; }
    public void setAttendanceDate(LocalDate attendanceDate) { this.attendanceDate = attendanceDate; }
    public LocalTime getCheckInTime() { return checkInTime; }
    public void setCheckInTime(LocalTime checkInTime) { this.checkInTime = checkInTime; }
    public LocalTime getCheckOutTime() { return checkOutTime; }
    public void setCheckOutTime(LocalTime checkOutTime) { this.checkOutTime = checkOutTime; }
    public Long getWorkingMinutes() { return workingMinutes; }
    public void setWorkingMinutes(Long workingMinutes) { this.workingMinutes = workingMinutes; }
    public Long getLateMinutes() { return lateMinutes; }
    public void setLateMinutes(Long lateMinutes) { this.lateMinutes = lateMinutes; }
    public Boolean getIsLate() { return isLate; }
    public void setIsLate(Boolean isLate) { this.isLate = isLate; }
    public Boolean getIsEarlyExit() { return isEarlyExit; }
    public void setIsEarlyExit(Boolean isEarlyExit) { this.isEarlyExit = isEarlyExit; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Double getLatitude() { return latitude; }
    public void setLatitude(Double latitude) { this.latitude = latitude; }
    public Double getLongitude() { return longitude; }
    public void setLongitude(Double longitude) { this.longitude = longitude; }
    public String getWifiSsid() { return wifiSsid; }
    public void setWifiSsid(String wifiSsid) { this.wifiSsid = wifiSsid; }
    public String getDeviceId() { return deviceId; }
    public void setDeviceId(String deviceId) { this.deviceId = deviceId; }
    public LocalTime getBreakStart() { return breakStart; }
    public void setBreakStart(LocalTime breakStart) { this.breakStart = breakStart; }
    public LocalTime getBreakEnd() { return breakEnd; }
    public void setBreakEnd(LocalTime breakEnd) { this.breakEnd = breakEnd; }
    public Boolean getIsRegularized() { return isRegularized; }
    public void setIsRegularized(Boolean isRegularized) { this.isRegularized = isRegularized; }

    public String getWifiBssid() { return wifiBssid; }
    public void setWifiBssid(String wifiBssid) { this.wifiBssid = wifiBssid; }
    public String getLivenessSelfieUrl() { return livenessSelfieUrl; }
    public void setLivenessSelfieUrl(String livenessSelfieUrl) { this.livenessSelfieUrl = livenessSelfieUrl; }
    public Boolean getLivenessVerified() { return livenessVerified; }
    public void setLivenessVerified(Boolean livenessVerified) { this.livenessVerified = livenessVerified; }
    public Integer getTotalBreakMinutes() { return totalBreakMinutes; }
    public void setTotalBreakMinutes(Integer totalBreakMinutes) { this.totalBreakMinutes = totalBreakMinutes; }
    public Boolean getAutoBreakDeducted() { return autoBreakDeducted; }
    public void setAutoBreakDeducted(Boolean autoBreakDeducted) { this.autoBreakDeducted = autoBreakDeducted; }
    public BigDecimal getCompOffHours() { return compOffHours; }
    public void setCompOffHours(BigDecimal compOffHours) { this.compOffHours = compOffHours; }
}