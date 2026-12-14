package com.hrms.backend.dto;

import com.hrms.backend.validation.ValidLatitude;
import com.hrms.backend.validation.ValidLongitude;
import com.hrms.backend.validation.ValidWifiSsid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class CheckInRequest {

    @NotNull(message = "employeeId is required")
    private Long employeeId;

    @ValidLatitude
    private Double latitude;

    @ValidLongitude
    private Double longitude;

    @ValidWifiSsid
    private String wifiSsid;

    @Size(max = 128, message = "deviceId must not exceed 128 characters")
    private String deviceId;

    public CheckInRequest() {}

    public Long getEmployeeId() { return employeeId; }
    public void setEmployeeId(Long employeeId) { this.employeeId = employeeId; }
    public Double getLatitude() { return latitude; }
    public void setLatitude(Double latitude) { this.latitude = latitude; }
    public Double getLongitude() { return longitude; }
    public void setLongitude(Double longitude) { this.longitude = longitude; }
    public String getWifiSsid() { return wifiSsid; }
    public void setWifiSsid(String wifiSsid) { this.wifiSsid = wifiSsid; }
    public String getDeviceId() { return deviceId; }
    public void setDeviceId(String deviceId) { this.deviceId = deviceId; }
}