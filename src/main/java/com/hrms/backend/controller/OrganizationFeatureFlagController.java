package com.hrms.backend.controller;

import com.hrms.backend.entity.OrganizationFeatureFlag;
import com.hrms.backend.service.FeatureFlagService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/organizations/{id}/feature-flags")
@CrossOrigin(originPatterns = "*")
@Tag(name = "Organization Feature Flags (S-9.1)", description = "List and toggle organization feature flags")
public class OrganizationFeatureFlagController {

    private final FeatureFlagService featureFlagService;

    public OrganizationFeatureFlagController(FeatureFlagService featureFlagService) {
        this.featureFlagService = featureFlagService;
    }

    @Operation(summary = "List feature flags with displayName, description, and enabled status for an organization")
    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> listOrganizationFlags(@PathVariable("id") Long organizationId) {
        return ResponseEntity.ok(featureFlagService.getDetailedFlags(organizationId));
    }

    @Operation(summary = "Enable or disable a feature flag for an organization (SUPER_ADMIN only)")
    @PutMapping("/{flagKey}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<?> updateOrganizationFlag(@PathVariable("id") Long organizationId,
                                                    @PathVariable String flagKey,
                                                    @RequestBody Map<String, Object> payload,
                                                    Authentication auth) {
        if (payload == null || payload.get("enabled") == null) {
            return ResponseEntity.badRequest().body(Map.of(
                    "message", "enabled (true/false) is required",
                    "errors", Map.of("enabled", List.of("enabled is required"))
            ));
        }
        boolean enabled = Boolean.parseBoolean(payload.get("enabled").toString());
        String description = payload.get("description") != null ? payload.get("description").toString() : null;
        String actor = (auth != null && auth.getName() != null) ? auth.getName() : "SYSTEM";
        OrganizationFeatureFlag saved = featureFlagService.setFlag(organizationId, flagKey, enabled, description, actor);
        return ResponseEntity.ok(featureFlagService.toFlagItem(saved));
    }
}