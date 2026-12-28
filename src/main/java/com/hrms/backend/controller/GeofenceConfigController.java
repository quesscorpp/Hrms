package com.hrms.backend.controller;

import com.hrms.backend.dto.GeofenceConfigDto;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.entity.User;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OrganizationRepository;
import com.hrms.backend.repository.UserRepository;
import com.hrms.backend.service.GeofenceValidationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping({"/api/v1/attendance/geofence", "/api/v1/admin/geofence-config"})
@CrossOrigin(originPatterns = "*")
@Tag(name = "Geofence & Wi-Fi Config (N-02 / S-02)", description = "Per-organization office GPS radius and Wi-Fi SSID/BSSID rules")
public class GeofenceConfigController {

    private final GeofenceValidationService geofenceService;
    private final UserRepository userRepository;
    private final EmployeeRepository employeeRepository;
    private final OrganizationRepository organizationRepository;

    public GeofenceConfigController(GeofenceValidationService geofenceService,
                                    UserRepository userRepository,
                                    EmployeeRepository employeeRepository,
                                    OrganizationRepository organizationRepository) {
        this.geofenceService = geofenceService;
        this.userRepository = userRepository;
        this.employeeRepository = employeeRepository;
        this.organizationRepository = organizationRepository;
    }

    @Operation(summary = "Get office geofence & Wi-Fi configuration")
    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getConfig(
            @RequestParam(required = false) Long organizationId,
            Authentication auth) {
        try {
            Long orgId = resolveAndAuthorizeOrgId(organizationId, auth);
            return ResponseEntity.ok(geofenceService.getConfigDto(orgId));
        } catch (ResponseStatusException e) {
            return errorResponse(e);
        }
    }

    @Operation(summary = "Save office geofence & Wi-Fi configuration (HR_ADMIN / SUPER_ADMIN)")
    @PutMapping
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> saveConfig(
            @RequestParam(required = false) Long organizationId,
            @RequestBody GeofenceConfigDto payload,
            Authentication auth) {
        try {
            Long requestedOrg = (payload != null && payload.getOrganizationId() != null)
                    ? payload.getOrganizationId() : organizationId;
            Long orgId = resolveAndAuthorizeOrgId(requestedOrg, auth);
            String actor = (auth != null && auth.getName() != null) ? auth.getName() : "SYSTEM";
            return ResponseEntity.ok(geofenceService.saveConfig(orgId, payload, actor));
        } catch (ResponseStatusException e) {
            return errorResponse(e);
        }
    }

    private Long resolveAndAuthorizeOrgId(Long requestedOrgId, Authentication auth) {
        if (auth == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }

        if (isSuperAdmin(auth)) {
            if (requestedOrgId != null) {
                return requestedOrgId;
            }
            return resolveUserOrEmployeeOrgId(auth)
                    .or(this::findDefaultOrganizationId)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "No organization found. Create an organization or specify organizationId."));
        }

        Optional<Long> ownOrgId = resolveUserOrEmployeeOrgId(auth);

        if (isHrAdmin(auth)) {
            if (ownOrgId.isPresent()) {
                if (requestedOrgId != null && !requestedOrgId.equals(ownOrgId.get())) {
                    throw new ResponseStatusException(
                            HttpStatus.FORBIDDEN,
                            "HR admins can only access geofence configuration for their own organization");
                }
                return ownOrgId.get();
            }
            if (requestedOrgId != null) {
                return requestedOrgId;
            }
            return findDefaultOrganizationId()
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "No organization found. Create an organization or specify organizationId."));
        }

        if (ownOrgId.isPresent()) {
            if (requestedOrgId != null && !requestedOrgId.equals(ownOrgId.get())) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Users can only view geofence configuration for their own organization");
            }
            return ownOrgId.get();
        }
        if (requestedOrgId != null) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Users without an assigned organization cannot query another organization's geofence configuration");
        }
        return findDefaultOrganizationId()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "No organization found. Create an organization or specify organizationId."));
    }

    private Optional<Long> resolveUserOrEmployeeOrgId(Authentication auth) {
        if (auth == null || auth.getName() == null || auth.getName().isBlank()) {
            return Optional.empty();
        }
        String trimmedEmail = auth.getName().trim();

        Optional<Long> userOrgId = userRepository.findByEmailIgnoreCase(trimmedEmail)
                .map(User::getOrganization)
                .map(Organization::getId);
        if (userOrgId.isPresent()) {
            return userOrgId;
        }

        return employeeRepository.findFirstByEmailIgnoreCase(trimmedEmail)
                .map(Employee::getOrganization)
                .map(Organization::getId);
    }

    private Optional<Long> findDefaultOrganizationId() {
        return organizationRepository.findFirstByOrderByIdAsc()
                .map(Organization::getId);
    }

    private boolean isSuperAdmin(Authentication auth) {
        return hasRole(auth, "ROLE_SUPER_ADMIN");
    }

    private boolean isHrAdmin(Authentication auth) {
        return hasRole(auth, "ROLE_HR_ADMIN");
    }

    private boolean hasRole(Authentication auth, String role) {
        if (auth == null) return false;
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role::equals);
    }

    private ResponseEntity<?> errorResponse(ResponseStatusException e) {
        String message = e.getReason() != null ? e.getReason() : "Request failed";
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("message", message));
    }
}