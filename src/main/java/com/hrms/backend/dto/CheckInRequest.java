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

    private Double accuracy;

    @ValidWifiSsid
    @JsonAlias({"ssid", "wifi_ssid"})
    private String wifiSsid;

    @Size(max = 100, message = "wifiBssid must not exceed 100 characters")
    @JsonAlias({"bssid", "wifi_bssid"})
    private String wifiBssid;

    @Size(max = 128, message = "deviceId must not exceed 128 characters")
    @JsonAlias({"device_id"})
    private String deviceId;

    @JsonAlias({"selfieUrl", "selfie_image", "liveness_selfie_url"})
    private String livenessSelfieUrl;

    private String selfieImage;

    @JsonAlias({"liveness_verified"})
    private Boolean livenessVerified;

    private String otp;

    public CheckInRequest() {}

    public Long getEmployeeId() { return employeeId; }
    public void setEmployeeId(Long employeeId) { this.employeeId = employeeId; }
    public Double getLatitude() { return latitude; }
    public void setLatitude(Double latitude) { this.latitude = latitude; }
    public Double getLongitude() { return longitude; }
    public void setLongitude(Double longitude) { this.longitude = longitude; }
    public Double getAccuracy() { return accuracy; }
    public void setAccuracy(Double accuracy) { this.accuracy = accuracy; }
    public String getWifiSsid() { return wifiSsid; }
    public void setWifiSsid(String wifiSsid) { this.wifiSsid = wifiSsid; }
    public String getWifiBssid() { return wifiBssid; }
    public void setWifiBssid(String wifiBssid) { this.wifiBssid = wifiBssid; }
    public String getDeviceId() { return deviceId; }
    public void setDeviceId(String deviceId) { this.deviceId = deviceId; }
    public String getLivenessSelfieUrl() { return livenessSelfieUrl; }
    public void setLivenessSelfieUrl(String livenessSelfieUrl) { this.livenessSelfieUrl = livenessSelfieUrl; }
    public String getSelfieImage() { return selfieImage; }
    public void setSelfieImage(String selfieImage) { this.selfieImage = selfieImage; }
    public Boolean getLivenessVerified() { return livenessVerified; }
    public void setLivenessVerified(Boolean livenessVerified) { this.livenessVerified = livenessVerified; }
    public String getOtp() { return otp; }
    public void setOtp(String otp) { this.otp = otp; }
}