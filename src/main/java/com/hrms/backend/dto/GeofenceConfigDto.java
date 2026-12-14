package com.hrms.backend.dto;

import java.time.LocalDateTime;
import java.util.List;

public class GeofenceConfigDto {

    private Long id;
    private Long organizationId;
    private String officeName;
    private Double latitude;
    private Double longitude;
    private Integer radiusMeters;
    private List<String> ssids;
    private List<String> bssids;
    private Boolean requireLivenessSelfie;
    private Boolean requireDeviceBinding;
    private Boolean enforceGeofence;
    private Boolean enforceWifi;
    private String updatedBy;
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getOrganizationId() { return organizationId; }
    public void setOrganizationId(Long organizationId) { this.organizationId = organizationId; }
    public String getOfficeName() { return officeName; }
    public void setOfficeName(String officeName) { this.officeName = officeName; }
    public Double getLatitude() { return latitude; }
    public void setLatitude(Double latitude) { this.latitude = latitude; }
    public Double getLongitude() { return longitude; }
    public void setLongitude(Double longitude) { this.longitude = longitude; }
    public Integer getRadiusMeters() { return radiusMeters; }
    public void setRadiusMeters(Integer radiusMeters) { this.radiusMeters = radiusMeters; }
    public List<String> getSsids() { return ssids; }
    public void setSsids(List<String> ssids) { this.ssids = ssids; }
    public List<String> getBssids() { return bssids; }
    public void setBssids(List<String> bssids) { this.bssids = bssids; }
    public Boolean getRequireLivenessSelfie() { return requireLivenessSelfie; }
    public void setRequireLivenessSelfie(Boolean requireLivenessSelfie) { this.requireLivenessSelfie = requireLivenessSelfie; }
    public Boolean getRequireDeviceBinding() { return requireDeviceBinding; }
    public void setRequireDeviceBinding(Boolean requireDeviceBinding) { this.requireDeviceBinding = requireDeviceBinding; }
    public Boolean getEnforceGeofence() { return enforceGeofence; }
    public void setEnforceGeofence(Boolean enforceGeofence) { this.enforceGeofence = enforceGeofence; }
    public Boolean getEnforceWifi() { return enforceWifi; }
    public void setEnforceWifi(Boolean enforceWifi) { this.enforceWifi = enforceWifi; }
    public String getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(String updatedBy) { this.updatedBy = updatedBy; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}