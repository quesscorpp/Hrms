package com.hrms.backend.service;

import com.hrms.backend.dto.GeofenceConfigDto;
import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.OfficeGeofenceConfig;
import com.hrms.backend.exception.StrictWorkTimeException;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.OfficeGeofenceConfigRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class GeofenceValidationService {

    private static final double EARTH_RADIUS_METERS = 6_371_000.0;
    private static final Pattern BSSID_PATTERN = Pattern.compile("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$");

    private final OfficeGeofenceConfigRepository configRepository;
    private final AuditLogRepository auditLogRepository;

    public GeofenceValidationService(OfficeGeofenceConfigRepository configRepository,
                                     AuditLogRepository auditLogRepository) {
        this.configRepository = configRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional(readOnly = true)
    public GeofenceConfigDto getConfigDto(Long organizationId) {
        OfficeGeofenceConfig config = configRepository.findByOrganizationId(organizationId)
                .orElseGet(() -> {
                    OfficeGeofenceConfig defaults = new OfficeGeofenceConfig();
                    defaults.setOrganizationId(organizationId);
                    defaults.setRadiusMeters(50);
                    defaults.setEnforceGeofence(false);
                    defaults.setEnforceWifi(false);
                    defaults.setRequireLivenessSelfie(false);
                    defaults.setRequireDeviceBinding(false);
                    return defaults;
                });
        return toDto(config);
    }

    @Transactional
    public GeofenceConfigDto saveConfig(Long organizationId, GeofenceConfigDto payload, String actor) {
        if (organizationId == null) {
            throw new StrictWorkTimeException(HttpStatus.BAD_REQUEST, "ORGANIZATION_REQUIRED", "organizationId is required");
        }
        if (payload == null) {
            throw new StrictWorkTimeException(HttpStatus.BAD_REQUEST, "INVALID_PAYLOAD", "Geofence configuration body is required");
        }
        validateCoordinateBounds(payload.getLatitude(), payload.getLongitude());

        if (payload.getRadiusMeters() == null || payload.getRadiusMeters() <= 0 || payload.getRadiusMeters() > 10_000) {
            throw new StrictWorkTimeException(HttpStatus.BAD_REQUEST, "INVALID_GEOFENCE_RADIUS",
                    "radiusMeters must be greater than 0 and at most 10000 meters");
        }

        List<String> cleanSsids = sanitizeList(payload.getSsids());
        List<String> cleanBssids = sanitizeBssids(payload.getBssids());

        OfficeGeofenceConfig config = configRepository.findByOrganizationId(organizationId)
                .orElseGet(() -> {
                    OfficeGeofenceConfig created = new OfficeGeofenceConfig();
                    created.setOrganizationId(organizationId);
                    created.setCreatedAt(LocalDateTime.now());
                    return created;
                });

        String oldSnapshot = "lat=" + config.getOfficeLatitude() + ",lon=" + config.getOfficeLongitude()
                + ",radius=" + config.getRadiusMeters() + ",ssids=" + config.getAllowedWifiSsids()
                + ",bssids=" + config.getAllowedWifiBssids();

        if (payload.getOfficeName() != null) config.setOfficeName(payload.getOfficeName().trim());
        config.setOfficeLatitude(payload.getLatitude());
        config.setOfficeLongitude(payload.getLongitude());
        config.setRadiusMeters(payload.getRadiusMeters());
        config.setAllowedWifiSsids(cleanSsids.isEmpty() ? null : String.join(",", cleanSsids));
        config.setAllowedWifiBssids(cleanBssids.isEmpty() ? null : String.join(",", cleanBssids));

        if (payload.getRequireLivenessSelfie() != null) config.setRequireLivenessSelfie(payload.getRequireLivenessSelfie());
        if (payload.getRequireDeviceBinding() != null) config.setRequireDeviceBinding(payload.getRequireDeviceBinding());
        if (payload.getEnforceGeofence() != null) config.setEnforceGeofence(payload.getEnforceGeofence());
        if (payload.getEnforceWifi() != null) config.setEnforceWifi(payload.getEnforceWifi());

        config.setUpdatedBy(actor != null && !actor.isBlank() ? actor.trim() : "SYSTEM");
        config.setUpdatedAt(LocalDateTime.now());

        OfficeGeofenceConfig saved = configRepository.save(config);
        String newSnapshot = "lat=" + saved.getOfficeLatitude() + ",lon=" + saved.getOfficeLongitude()
                + ",radius=" + saved.getRadiusMeters() + ",ssids=" + saved.getAllowedWifiSsids()
                + ",bssids=" + saved.getAllowedWifiBssids();

        auditLogRepository.save(new AuditLog(
                "GEOFENCE_CONFIG_UPDATED", "OfficeGeofenceConfig", saved.getId(),
                saved.getUpdatedBy(),
                "Updated geofence config for orgId=" + organizationId,
                oldSnapshot, newSnapshot));

        return toDto(saved);
    }

    public void validateCheckInFactors(Long organizationId,
                                       Double latitude,
                                       Double longitude,
                                       String wifiSsid,
                                       String wifiBssid,
                                       String deviceId,
                                       String registeredDeviceId,
                                       boolean livenessPassed) {
        if (organizationId == null) {
            return;
        }
        OfficeGeofenceConfig config = configRepository.findByOrganizationId(organizationId).orElse(null);
        if (config == null) {
            return;
        }

        if (Boolean.TRUE.equals(config.getRequireLivenessSelfie()) && !livenessPassed) {
            throw new StrictWorkTimeException(HttpStatus.BAD_REQUEST, "LIVENESS_REQUIRED",
                    "Liveness selfie or OTP verification is required to check in");
        }

        if (Boolean.TRUE.equals(config.getEnforceGeofence())
                && config.getOfficeLatitude() != null
                && config.getOfficeLongitude() != null) {
            if (latitude == null || longitude == null) {
                throw new StrictWorkTimeException(HttpStatus.BAD_REQUEST, "GPS_COORDINATES_REQUIRED",
                        "GPS latitude and longitude are required to check in");
            }
            validateCoordinateBounds(latitude, longitude);
            double distanceMeters = haversineDistanceMeters(
                    config.getOfficeLatitude(), config.getOfficeLongitude(), latitude, longitude);
            int allowedRadius = config.getRadiusMeters() != null ? config.getRadiusMeters() : 50;
            if (distanceMeters > allowedRadius) {
                throw new StrictWorkTimeException(HttpStatus.FORBIDDEN, "GEOFENCE_OUT_OF_RANGE",
                        String.format(Locale.ROOT,
                                "Check-in rejected: you are outside the allowed %dm office radius (%.1fm away)",
                                allowedRadius, distanceMeters));
            }
        }

        if (Boolean.TRUE.equals(config.getEnforceWifi())) {
            Set<String> allowedSsids = parseCsvLowerSet(config.getAllowedWifiSsids());
            Set<String> allowedBssids = parseCsvLowerSet(config.getAllowedWifiBssids());
            if (!allowedSsids.isEmpty() || !allowedBssids.isEmpty()) {
                boolean ssidMatch = wifiSsid != null && allowedSsids.contains(wifiSsid.trim().toLowerCase(Locale.ROOT));
                boolean bssidMatch = wifiBssid != null && allowedBssids.contains(wifiBssid.trim().toLowerCase(Locale.ROOT));
                if (!ssidMatch && !bssidMatch) {
                    throw new StrictWorkTimeException(HttpStatus.FORBIDDEN, "WIFI_MISMATCH",
                            "Check-in rejected: connected Wi-Fi SSID/BSSID does not match configured office Wi-Fi");
                }
            }
        }

        if (Boolean.TRUE.equals(config.getRequireDeviceBinding())) {
            if (deviceId == null || deviceId.isBlank()) {
                throw new StrictWorkTimeException(HttpStatus.BAD_REQUEST, "DEVICE_ID_REQUIRED",
                        "Device ID is required for bound check-in");
            }
            if (registeredDeviceId != null && !registeredDeviceId.isBlank()
                    && !registeredDeviceId.trim().equals(deviceId.trim())) {
                throw new StrictWorkTimeException(HttpStatus.FORBIDDEN, "DEVICE_MISMATCH",
                        "Check-in rejected: unrecognized device. Please use your bound device or contact HR");
            }
        }
    }

    public double haversineDistanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return EARTH_RADIUS_METERS * c;
    }

    public void validateCoordinateBounds(Double latitude, Double longitude) {
        if (latitude != null && (latitude < -90.0 || latitude > 90.0)) {
            throw new StrictWorkTimeException(HttpStatus.BAD_REQUEST, "INVALID_GPS_COORDINATES",
                    "Latitude must be between -90 and 90");
        }
        if (longitude != null && (longitude < -180.0 || longitude > 180.0)) {
            throw new StrictWorkTimeException(HttpStatus.BAD_REQUEST, "INVALID_GPS_COORDINATES",
                    "Longitude must be between -180 and 180");
        }
    }

    private List<String> sanitizeList(List<String> values) {
        if (values == null) return List.of();
        return values.stream()
                .filter(v -> v != null && !v.isBlank())
                .map(String::trim)
                .distinct()
                .collect(Collectors.toList());
    }

    private List<String> sanitizeBssids(List<String> values) {
        List<String> list = sanitizeList(values);
        for (String bssid : list) {
            if (!BSSID_PATTERN.matcher(bssid).matches()) {
                throw new StrictWorkTimeException(HttpStatus.BAD_REQUEST, "INVALID_BSSID_FORMAT",
                        "Invalid BSSID '" + bssid + "'. Expected MAC format like AA:BB:CC:DD:EE:FF");
            }
        }
        return list.stream().map(b -> b.toUpperCase(Locale.ROOT)).collect(Collectors.toList());
    }

    private GeofenceConfigDto toDto(OfficeGeofenceConfig c) {
        GeofenceConfigDto dto = new GeofenceConfigDto();
        dto.setId(c.getId());
        dto.setOrganizationId(c.getOrganizationId());
        dto.setOfficeName(c.getOfficeName());
        dto.setLatitude(c.getOfficeLatitude());
        dto.setLongitude(c.getOfficeLongitude());
        dto.setRadiusMeters(c.getRadiusMeters());
        dto.setSsids(parseCsvList(c.getAllowedWifiSsids()));
        dto.setBssids(parseCsvList(c.getAllowedWifiBssids()));
        dto.setRequireLivenessSelfie(c.getRequireLivenessSelfie());
        dto.setRequireDeviceBinding(c.getRequireDeviceBinding());
        dto.setEnforceGeofence(c.getEnforceGeofence());
        dto.setEnforceWifi(c.getEnforceWifi());
        dto.setUpdatedBy(c.getUpdatedBy());
        dto.setUpdatedAt(c.getUpdatedAt());
        return dto;
    }

    private List<String> parseCsvList(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }

    private Set<String> parseCsvLowerSet(String raw) {
        if (raw == null || raw.isBlank()) return Set.of();
        return Arrays.stream(raw.split(","))
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }
}