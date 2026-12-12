package com.hrms.backend.controller;

import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.service.FeatureFlagService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/feature-flags")
@CrossOrigin(originPatterns = "*")
@Tag(name = "Per-Org Feature Flags (N-9.2)", description = "Organization-scoped module toggles with audit trail")
public class FeatureFlagController {

    private final FeatureFlagService featureFlagService;
    private final EmployeeRepository employeeRepository;
    private final JdbcTemplate jdbcTemplate;

    public FeatureFlagController(FeatureFlagService featureFlagService) {
        this(featureFlagService, null, null);
    }

    @Autowired
    public FeatureFlagController(FeatureFlagService featureFlagService,
                                 EmployeeRepository employeeRepository,
                                 JdbcTemplate jdbcTemplate) {
        this.featureFlagService = featureFlagService;
        this.employeeRepository = employeeRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Operation(summary = "Get effective feature flags for an organization")
    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getFlags(@RequestParam Long organizationId) {
        return ResponseEntity.ok(Map.of(
                "organizationId", organizationId,
                "flags", featureFlagService.getEffectiveFlags(organizationId)
        ));
    }

    @Operation(summary = "Get feature flags for the logged-in user's organization")
    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getMyOrganizationFlags(Authentication auth) {
        Long orgId = resolveOrganizationId(auth);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("organizationId", orgId);
        response.put("flags", featureFlagService.getEffectiveFlags(orgId));
        response.put("items", featureFlagService.getDetailedFlags(orgId));
        return ResponseEntity.ok(response);
    }

    @Operation(summary = "Check whether a specific feature flag is enabled for an organization")
    @GetMapping("/{organizationId}/{flagKey}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> checkFlag(@PathVariable Long organizationId, @PathVariable String flagKey) {
        return ResponseEntity.ok(Map.of(
                "organizationId", organizationId,
                "flagKey", flagKey.toUpperCase(),
                "enabled", featureFlagService.isEnabled(organizationId, flagKey)
        ));
    }

    @Operation(summary = "Toggle a feature flag for an organization")
    @PutMapping("/{organizationId}/{flagKey}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'HR_ADMIN')")
    public ResponseEntity<?> updateFlag(@PathVariable Long organizationId,
                                        @PathVariable String flagKey,
                                        @RequestBody Map<String, Object> payload,
                                        Authentication auth) {
        if (payload.get("enabled") == null) {
            return ResponseEntity.badRequest().body(Map.of(
                    "message", "enabled (true/false) is required",
                    "errors", Map.of("enabled", List.of("enabled is required"))
            ));
        }
        boolean enabled = Boolean.parseBoolean(payload.get("enabled").toString());
        String description = payload.get("description") != null ? payload.get("description").toString() : null;
        String actor = (auth != null && auth.getName() != null) ? auth.getName() : "SYSTEM";
        return ResponseEntity.ok(featureFlagService.setFlag(organizationId, flagKey, enabled, description, actor));
    }

    private Long resolveOrganizationId(Authentication auth) {
        String email = (auth != null && auth.getName() != null) ? auth.getName().trim() : "";
        if (!email.isEmpty() && employeeRepository != null) {
            Long fromEmp = employeeRepository.findFirstByEmailIgnoreCase(email)
                    .map(e -> e.getOrganization() != null ? e.getOrganization().getId() : null)
                    .orElse(null);
            if (fromEmp != null) {
                return fromEmp;
            }
        }
        if (!email.isEmpty() && jdbcTemplate != null) {
            try {
                Long fromUser = jdbcTemplate.queryForObject(
                        "SELECT organization_id FROM users WHERE LOWER(email) = LOWER(?)", Long.class, email);
                if (fromUser != null) {
                    return fromUser;
                }
            } catch (Exception ignored) {
                // fall through
            }
            try {
                Long firstOrg = jdbcTemplate.queryForObject("SELECT id FROM organizations ORDER BY id ASC LIMIT 1", Long.class);
                if (firstOrg != null) {
                    return firstOrg;
                }
            } catch (Exception ignored) {
                // fall through
            }
        }
        return 1L;
    }
}