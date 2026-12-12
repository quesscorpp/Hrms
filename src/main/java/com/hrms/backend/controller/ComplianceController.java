package com.hrms.backend.controller;

import com.hrms.backend.service.DpdpComplianceService;
import com.hrms.backend.util.PiiMaskingUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/compliance")
@CrossOrigin(originPatterns = "*")
@Tag(name = "DPDP Compliance & Retention (N-9.1)", description = "PII log masking verification and S3 data retention lifecycle management")
public class ComplianceController {

    private final DpdpComplianceService complianceService;

    public ComplianceController(DpdpComplianceService complianceService) {
        this.complianceService = complianceService;
    }

    @Operation(summary = "List DPDP data retention policies for an organization")
    @GetMapping("/retention-policies")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> listPolicies(@RequestParam Long organizationId) {
        return ResponseEntity.ok(complianceService.listPolicies(organizationId));
    }

    @Operation(summary = "Create or update a DPDP S3 retention policy")
    @PutMapping("/retention-policies")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN')")
    public ResponseEntity<?> upsertPolicy(@RequestBody Map<String, Object> payload, Authentication auth) {
        Long orgId = payload.get("organizationId") instanceof Number n ? n.longValue() : null;
        String category = payload.get("dataCategory") != null ? payload.get("dataCategory").toString() : null;
        String prefix = payload.get("s3Prefix") != null ? payload.get("s3Prefix").toString() : null;
        Integer days = payload.get("retentionDays") instanceof Number n ? n.intValue() : null;
        Boolean autoPurge = payload.get("autoPurgeEnabled") != null
                ? Boolean.parseBoolean(payload.get("autoPurgeEnabled").toString()) : Boolean.TRUE;

        String actor = (auth != null && auth.getName() != null) ? auth.getName() : "SYSTEM";
        return ResponseEntity.ok(complianceService.upsertPolicy(orgId, category, prefix, days, autoPurge, actor));
    }

    @Operation(summary = "Apply configured DPDP retention policies to S3 bucket lifecycle rules")
    @PostMapping("/retention-policies/apply-s3")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN')")
    public ResponseEntity<?> applyS3(@RequestParam Long organizationId, Authentication auth) {
        String actor = (auth != null && auth.getName() != null) ? auth.getName() : "SYSTEM";
        return ResponseEntity.ok(complianceService.applyS3LifecyclePolicies(organizationId, actor));
    }

    @Operation(summary = "Preview DPDP PII masking on sample log text")
    @PostMapping("/mask-preview")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> maskPreview(@RequestBody Map<String, Object> payload) {
        String text = payload.get("text") != null ? payload.get("text").toString() : "";
        return ResponseEntity.ok(Map.of("masked", PiiMaskingUtil.maskPii(text)));
    }
}