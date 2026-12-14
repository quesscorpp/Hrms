package com.hrms.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "office_geofence_configs")
public class OfficeGeofenceConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id", nullable = false, unique = true)
    private Long organizationId;

    @Column(name = "office_name", length = 150)
    private String officeName;

    @Column(name = "office_latitude")
    private Double officeLatitude;

    @Column(name = "office_longitude")
    private Double officeLongitude;

    @Column(name = "radius_meters", nullable = false)
    private Integer radiusMeters = 50;

    @Column(name = "allowed_wifi_ssids", columnDefinition = "TEXT")
    private String allowedWifiSsids;

    @Column(name = "allowed_wifi_bssids", columnDefinition = "TEXT")
    private String allowedWifiBssids;

    @Column(name = "require_liveness_selfie", nullable = false)
    private Boolean requireLivenessSelfie = true;

    @Column(name = "require_device_binding", nullable = false)
    private Boolean requireDeviceBinding = true;

    @Column(name = "enforce_geofence", nullable = false)
    private Boolean enforceGeofence = true;

    @Column(name = "enforce_wifi", nullable = false)
    private Boolean enforceWifi = true;

    @Column(name = "updated_by", length = 150)
    private String updatedBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getOrganizationId() { return organizationId; }
    public void setOrganizationId(Long organizationId) { this.organizationId = organizationId; }
    public String getOfficeName() { return officeName; }
    public void setOfficeName(String officeName) { this.officeName = officeName; }
    public Double getOfficeLatitude() { return officeLatitude; }
    public void setOfficeLatitude(Double officeLatitude) { this.officeLatitude = officeLatitude; }
    public Double getOfficeLongitude() { return officeLongitude; }
    public void setOfficeLongitude(Double officeLongitude) { this.officeLongitude = officeLongitude; }
    public Integer getRadiusMeters() { return radiusMeters; }
    public void setRadiusMeters(Integer radiusMeters) { this.radiusMeters = radiusMeters; }
    public String getAllowedWifiSsids() { return allowedWifiSsids; }
    public void setAllowedWifiSsids(String allowedWifiSsids) { this.allowedWifiSsids = allowedWifiSsids; }
    public String getAllowedWifiBssids() { return allowedWifiBssids; }
    public void setAllowedWifiBssids(String allowedWifiBssids) { this.allowedWifiBssids = allowedWifiBssids; }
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
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}