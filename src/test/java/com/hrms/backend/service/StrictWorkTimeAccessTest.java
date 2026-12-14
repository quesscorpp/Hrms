package com.hrms.backend.service;

import com.hrms.backend.dto.GeofenceConfigDto;
import com.hrms.backend.entity.Attendance;
import com.hrms.backend.entity.OfficeGeofenceConfig;
import com.hrms.backend.entity.OvertimeRequest;
import com.hrms.backend.entity.Shift;
import com.hrms.backend.exception.StrictWorkTimeException;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OfficeGeofenceConfigRepository;
import com.hrms.backend.repository.OvertimeRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StrictWorkTimeAccessTest {

    @Mock private OfficeGeofenceConfigRepository geofenceRepo;
    @Mock private AuditLogRepository auditLogRepo;
    @Mock private OvertimeRequestRepository otRepo;
    @Mock private EmployeeRepository employeeRepo;

    private GeofenceValidationService geofenceService;
    private AttendanceCalculationService calculationService;
    private OvertimeService overtimeService;

    @BeforeEach
    void setUp() {
        geofenceService = new GeofenceValidationService(geofenceRepo, auditLogRepo);
        calculationService = new AttendanceCalculationService();
        overtimeService = new OvertimeService(otRepo, employeeRepo, auditLogRepo);
    }

    @Test
    void geofenceRejectsOutside50MetersAndInvalidBssid() {
        OfficeGeofenceConfig cfg = new OfficeGeofenceConfig();
        cfg.setOrganizationId(1L);
        cfg.setOfficeLatitude(17.440081);
        cfg.setOfficeLongitude(78.348915);
        cfg.setRadiusMeters(50);
        cfg.setAllowedWifiSsids("Office-WiFi-5G");
        cfg.setEnforceGeofence(true);
        cfg.setEnforceWifi(true);
        cfg.setRequireLivenessSelfie(true);
        cfg.setRequireDeviceBinding(true);

        when(geofenceRepo.findByOrganizationId(1L)).thenReturn(Optional.of(cfg));

        // Outside 50m (~200m away)
        StrictWorkTimeException geoEx = assertThrows(StrictWorkTimeException.class, () ->
                geofenceService.validateCheckInFactors(1L, 17.442000, 78.348915, "Office-WiFi-5G", null, "dev-1", "dev-1", true));
        assertEquals("GEOFENCE_OUT_OF_RANGE", geoEx.getErrorCode());

        // Inside 50m, wrong Wi-Fi
        StrictWorkTimeException wifiEx = assertThrows(StrictWorkTimeException.class, () ->
                geofenceService.validateCheckInFactors(1L, 17.440100, 78.348920, "Home-WiFi", null, "dev-1", "dev-1", true));
        assertEquals("WIFI_MISMATCH", wifiEx.getErrorCode());

        // Invalid BSSID format on save
        GeofenceConfigDto badDto = new GeofenceConfigDto();
        badDto.setLatitude(17.44);
        badDto.setLongitude(78.34);
        badDto.setRadiusMeters(50);
        badDto.setBssids(List.of("INVALID-MAC"));
        StrictWorkTimeException bssidEx = assertThrows(StrictWorkTimeException.class, () ->
                geofenceService.saveConfig(1L, badDto, "hr@company.com"));
        assertEquals("INVALID_BSSID_FORMAT", bssidEx.getErrorCode());
    }

    @Test
    void checkoutRejectsOver12HoursAndAutoDeductsUnloggedBreak() {
        Shift shift = new Shift();
        shift.setStartTime(LocalTime.of(9, 0));
        shift.setEndTime(LocalTime.of(18, 0));
        shift.setGracePeriodMinutes(15);
        shift.setBreakDurationMinutes(0);

        // > 12h rejected
        Attendance overCap = new Attendance();
        overCap.setCheckInTime(LocalTime.of(8, 0));
        overCap.setCheckOutTime(LocalTime.of(20, 30)); // 12h 30m
        StrictWorkTimeException capEx = assertThrows(StrictWorkTimeException.class, () ->
                calculationService.calculateStrictCheckoutMetrics(overCap, shift));
        assertEquals("MAX_DAILY_HOURS_EXCEEDED", capEx.getErrorCode());

        // 9h shift with 0 logged break -> auto-deducts 60 mins -> 480 net mins
        Attendance unloggedBreak = new Attendance();
        unloggedBreak.setCheckInTime(LocalTime.of(9, 0));
        unloggedBreak.setCheckOutTime(LocalTime.of(18, 0));
        unloggedBreak.setTotalBreakMinutes(0);
        calculationService.calculateStrictCheckoutMetrics(unloggedBreak, shift);
        assertTrue(Boolean.TRUE.equals(unloggedBreak.getAutoBreakDeducted()));
        assertEquals(60, unloggedBreak.getTotalBreakMinutes());
        assertEquals(480L, unloggedBreak.getWorkingMinutes());
    }

    @Test
    void overtimeUnapprovedHoursBecomeCompOffOnly() {
        LocalDate d = LocalDate.now();
        when(otRepo.findByEmployeeIdAndStatusIgnoreCaseAndOtDateBetween(eq(10L), eq("APPROVED"), eq(d), eq(d)))
                .thenReturn(List.of());

        OvertimeService.OvertimeSplit unapproved = overtimeService.resolvePaidVsCompOff(10L, d, d, new BigDecimal("2.50"));
        assertEquals(new BigDecimal("0.00"), unapproved.paidOvertimeHours());
        assertEquals(new BigDecimal("2.50"), unapproved.compOffHours());

        OvertimeRequest approvedReq = new OvertimeRequest();
        approvedReq.setApprovedHours(new BigDecimal("1.50"));
        when(otRepo.findByEmployeeIdAndStatusIgnoreCaseAndOtDateBetween(eq(10L), eq("APPROVED"), eq(d), eq(d)))
                .thenReturn(List.of(approvedReq));

        OvertimeService.OvertimeSplit partial = overtimeService.resolvePaidVsCompOff(10L, d, d, new BigDecimal("2.50"));
        assertEquals(new BigDecimal("1.50"), partial.paidOvertimeHours());
        assertEquals(new BigDecimal("1.00"), partial.compOffHours());
    }
}