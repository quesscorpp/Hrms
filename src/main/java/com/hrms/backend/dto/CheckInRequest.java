package com.hrms.backend.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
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
    @JsonAlias("ssid")
    private String wifiSsid;

    @Size(max = 100, message = "wifiBssid must not exceed 100 characters")
    @JsonAlias("bssid")
    private String wifiBssid;

    @Size(max = 128, message = "deviceId must not exceed 128 characters")
    private String deviceId;

    @JsonAlias("selfieUrl")
    private String livenessSelfieUrl;

    private Boolean livenessVerified;

    private String otp;

    public CheckInRequest() {}

    public Long getEmployeeId() { return employeeId; }
    public void setEmployeeId(Long employeeId) { this.employeeId = employeeId; }
    public Double getLatitude() { return latitude; }
    public void setLatitude(Double latitude) { this.latitude = latitude; }
    public Double getLongitude() { return longitude; }
    public void setLongitude(Double longitude) { this.longitude = longitude; }
    public String getWifiSsid() { return wifiSsid; }
    public void setWifiSsid(String wifiSsid) { this.wifiSsid = wifiSsid; }
    public String getWifiBssid() { return wifiBssid; }
    public void setWifiBssid(String wifiBssid) { this.wifiBssid = wifiBssid; }
    public String getDeviceId() { return deviceId; }
    public void setDeviceId(String deviceId) { this.deviceId = deviceId; }
    public String getLivenessSelfieUrl() { return livenessSelfieUrl; }
    public void setLivenessSelfieUrl(String livenessSelfieUrl) { this.livenessSelfieUrl = livenessSelfieUrl; }
    public Boolean getLivenessVerified() { return livenessVerified; }
    public void setLivenessVerified(Boolean livenessVerified) { this.livenessVerified = livenessVerified; }
    public String getOtp() { return otp; }
    public void setOtp(String otp) { this.otp = otp; }
}