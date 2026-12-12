package com.hrms.backend.controller;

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
@RequestMapping("/api/v1/feature-flags")
@CrossOrigin(originPatterns = "*")
@Tag(name = "Per-Org Feature Flags (N-9.2)", description = "Organization-scoped module toggles with audit trail")
public class FeatureFlagController {

    private final FeatureFlagService featureFlagService;

    public FeatureFlagController(FeatureFlagService featureFlagService) {
        this.featureFlagService = featureFlagService;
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
}