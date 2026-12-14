package com.hrms.backend.controller;

import com.hrms.backend.dto.GeofenceConfigDto;
import com.hrms.backend.repository.UserRepository;
import com.hrms.backend.service.GeofenceValidationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping({"/api/v1/attendance/geofence", "/api/v1/admin/geofence-config"})
@CrossOrigin(originPatterns = "*")
@Tag(name = "Geofence & Wi-Fi Config (N-02 / S-02)", description = "Per-organization office GPS radius and Wi-Fi SSID/BSSID rules")
public class GeofenceConfigController {

    private final GeofenceValidationService geofenceService;
    private final UserRepository userRepository;

    public GeofenceConfigController(GeofenceValidationService geofenceService,
                                    UserRepository userRepository) {
        this.geofenceService = geofenceService;
        this.userRepository = userRepository;
    }

    @Operation(summary = "Get office geofence & Wi-Fi configuration")
    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<GeofenceConfigDto> getConfig(
            @RequestParam(required = false) Long organizationId,
            Authentication auth) {
        Long orgId = resolveOrgId(organizationId, auth);
        return ResponseEntity.ok(geofenceService.getConfigDto(orgId));
    }

    @Operation(summary = "Save office geofence & Wi-Fi configuration (HR_ADMIN / SUPER_ADMIN)")
    @PutMapping
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<GeofenceConfigDto> saveConfig(
            @RequestParam(required = false) Long organizationId,
            @RequestBody GeofenceConfigDto payload,
            Authentication auth) {
        Long requestedOrg = (payload != null && payload.getOrganizationId() != null)
                ? payload.getOrganizationId() : organizationId;
        Long orgId = resolveOrgId(requestedOrg, auth);
        String actor = (auth != null && auth.getName() != null) ? auth.getName() : "SYSTEM";
        return ResponseEntity.ok(geofenceService.saveConfig(orgId, payload, actor));
    }

    private Long resolveOrgId(Long requestedOrgId, Authentication auth) {
        if (requestedOrgId != null) {
            return requestedOrgId;
        }
        if (auth != null && auth.getName() != null) {
            return userRepository.findByEmail(auth.getName())
                    .map(u -> u.getOrganization() != null ? u.getOrganization().getId() : 1L)
                    .orElse(1L);
        }
        return 1L;
    }
}