package com.hrms.backend.service;

import com.hrms.backend.dto.GeofenceConfigDto;
import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.OfficeGeofenceConfig;
import com.hrms.backend.exception.StrictWorkTimeException;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.OfficeGeofenceConfigRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GeofenceValidationServiceTest {

    @Mock private OfficeGeofenceConfigRepository configRepository;
    @Mock private AuditLogRepository auditLogRepository;

    private GeofenceValidationService service;

    @BeforeEach
    void setUp() {
        service = new GeofenceValidationService(configRepository, auditLogRepository);
    }

    @Test
    void getConfigDto_returnsDefaultsWhenMissing() {
        when(configRepository.findByOrganizationId(1L)).thenReturn(Optional.empty());
        GeofenceConfigDto dto = service.getConfigDto(1L);
        assertEquals(1L, dto.getOrganizationId());
        assertEquals(50, dto.getRadiusMeters());
        assertFalse(dto.getEnforceGeofence());
    }

    @Test
    void saveConfig_validatesAndSavesAuditLog() {
        assertThrows(StrictWorkTimeException.class, () -> service.saveConfig(null, new GeofenceConfigDto(), "hr"));
        assertThrows(StrictWorkTimeException.class, () -> service.saveConfig(1L, null, "hr"));

        GeofenceConfigDto badRadius = new GeofenceConfigDto();
        badRadius.setLatitude(17.44);
        badRadius.setLongitude(78.38);
        badRadius.setRadiusMeters(20000);
        assertThrows(StrictWorkTimeException.class, () -> service.saveConfig(1L, badRadius, "hr"));

        GeofenceConfigDto badBssid = new GeofenceConfigDto();
        badBssid.setLatitude(17.44);
        badBssid.setLongitude(78.38);
        badBssid.setRadiusMeters(100);
        badBssid.setBssids(List.of("INVALID"));
        assertThrows(StrictWorkTimeException.class, () -> service.saveConfig(1L, badBssid, "hr"));

        GeofenceConfigDto valid = new GeofenceConfigDto();
        valid.setOfficeName(" Madhapur Office ");
        valid.setLatitude(17.448);
        valid.setLongitude(78.391);
        valid.setRadiusMeters(150);
        valid.setSsids(List.of("HRMS_WIFI"));
        valid.setBssids(List.of("aa:bb:cc:dd:ee:ff"));
        valid.setEnforceGeofence(true);
        valid.setEnforceWifi(true);
        valid.setRequireLivenessSelfie(true);
        valid.setRequireDeviceBinding(true);

        when(configRepository.findByOrganizationId(1L)).thenReturn(Optional.empty());
        when(configRepository.save(any(OfficeGeofenceConfig.class))).thenAnswer(inv -> {
            OfficeGeofenceConfig c = inv.getArgument(0);
            c.setId(5L);
            return c;
        });

        GeofenceConfigDto saved = service.saveConfig(1L, valid, "admin@hrms.test");
        assertEquals("Madhapur Office", saved.getOfficeName());
        assertEquals(List.of("AA:BB:CC:DD:EE:FF"), saved.getBssids());
        verify(auditLogRepository).save(any(AuditLog.class));
    }

    @Test
    void validateCheckInFactors_allChecksAndFailures() {
        service.validateCheckInFactors(null, null, null, null, null, null, null, true);

        OfficeGeofenceConfig config = new OfficeGeofenceConfig();
        config.setOrganizationId(1L);
        config.setRequireLivenessSelfie(true);
        config.setEnforceGeofence(true);
        config.setOfficeLatitude(17.448);
        config.setOfficeLongitude(78.391);
        config.setRadiusMeters(100);
        config.setEnforceWifi(true);
        config.setAllowedWifiSsids("HRMS_WIFI");
        config.setAllowedWifiBssids("AA:BB:CC:DD:EE:FF");
        config.setRequireDeviceBinding(true);

        when(configRepository.findByOrganizationId(1L)).thenReturn(Optional.of(config));

        assertThrows(StrictWorkTimeException.class,
                () -> service.validateCheckInFactors(1L, 17.448, 78.391, "HRMS_WIFI", "AA:BB:CC:DD:EE:FF", "DEV1", "DEV1", false));

        assertThrows(StrictWorkTimeException.class,
                () -> service.validateCheckInFactors(1L, null, null, "HRMS_WIFI", "AA:BB:CC:DD:EE:FF", "DEV1", "DEV1", true));

        assertThrows(StrictWorkTimeException.class,
                () -> service.validateCheckInFactors(1L, 18.0, 79.0, "HRMS_WIFI", "AA:BB:CC:DD:EE:FF", "DEV1", "DEV1", true));

        assertThrows(StrictWorkTimeException.class,
                () -> service.validateCheckInFactors(1L, 17.448, 78.391, "OTHER_WIFI", "00:00:00:00:00:00", "DEV1", "DEV1", true));

        assertThrows(StrictWorkTimeException.class,
                () -> service.validateCheckInFactors(1L, 17.448, 78.391, "HRMS_WIFI", "AA:BB:CC:DD:EE:FF", "", "DEV1", true));

        assertThrows(StrictWorkTimeException.class,
                () -> service.validateCheckInFactors(1L, 17.448, 78.391, "HRMS_WIFI", "AA:BB:CC:DD:EE:FF", "DEV2", "DEV1", true));

        assertDoesNotThrow(() ->
                service.validateCheckInFactors(1L, 17.448, 78.391, "hrms_wifi", null, "DEV1", "DEV1", true));
    }
}