package com.hrms.backend.controller;

import com.hrms.backend.entity.PayrollJob;
import com.hrms.backend.entity.SystemFlag;
import com.hrms.backend.service.AsyncPayrollQueueService;
import com.hrms.backend.service.PayrollFreezeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/payroll")
@CrossOrigin(originPatterns = "*")
@Tag(name = "Payroll Safeguards & Async Jobs", description = "Payroll freeze controls (N-4.1) and background payroll queue APIs (N-4.2)")
public class PayrollJobController {

    private final PayrollFreezeService payrollFreezeService;
    private final AsyncPayrollQueueService asyncPayrollQueueService;

    public PayrollJobController(PayrollFreezeService payrollFreezeService,
                                AsyncPayrollQueueService asyncPayrollQueueService) {
        this.payrollFreezeService = payrollFreezeService;
        this.asyncPayrollQueueService = asyncPayrollQueueService;
    }

    @Operation(summary = "Get payroll freeze flag status")
    @GetMapping("/freeze")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getFreezeStatus() {
        SystemFlag flag = payrollFreezeService.getPayrollFreezeState();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("flagKey", flag.getFlagKey());
        body.put("enabled", Boolean.TRUE.equals(flag.getEnabled()));
        body.put("reason", flag.getReason());
        body.put("updatedBy", flag.getUpdatedBy());
        body.put("updatedAt", flag.getUpdatedAt());
        return ResponseEntity.ok(body);
    }

    @Operation(summary = "Toggle PAYROLL_FREEZE flag", description = "When enabled, blocks routine attendance and salary structure writes with 403 Forbidden unless SUPER_ADMIN sends X-Admin-Override: true.")
    @PutMapping("/freeze")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'FINANCE_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> updateFreezeStatus(@RequestBody Map<String, Object> payload,
                                                Authentication authentication) {
        Object rawEnabled = payload.get("enabled");
        if (rawEnabled == null) {
            return ResponseEntity.badRequest().body(Map.of(
                    "message", "enabled (true/false) is required",
                    "errors", Map.of("enabled", List.of("enabled is required"))
            ));
        }

        boolean enabled = Boolean.parseBoolean(rawEnabled.toString());
        String reason = payload.get("reason") != null ? payload.get("reason").toString() : null;
        String actor = (authentication != null && authentication.getName() != null)
                ? authentication.getName()
                : "SYSTEM";

        SystemFlag saved = payrollFreezeService.setPayrollFreeze(enabled, reason, actor);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("flagKey", saved.getFlagKey());
        body.put("enabled", Boolean.TRUE.equals(saved.getEnabled()));
        body.put("reason", saved.getReason());
        body.put("updatedBy", saved.getUpdatedBy());
        body.put("updatedAt", saved.getUpdatedAt());
        body.put("message", enabled ? "Payroll freeze enabled" : "Payroll freeze disabled");
        return ResponseEntity.ok(body);
    }

    @Operation(summary = "Enqueue async monthly payroll job", description = "Immediately returns 202 Accepted and processes payroll in a background worker.")
    @PostMapping("/process-async/{month}")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'FINANCE_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> enqueueByPath(@PathVariable String month,
                                           @RequestParam(required = false) Long organizationId,
                                           Authentication authentication) {
        return acceptJob(month, organizationId, authentication);
    }

    @Operation(summary = "Enqueue async monthly payroll job via JSON payload")
    @PostMapping("/process-async")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'FINANCE_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> enqueueByBody(@RequestBody Map<String, Object> payload,
                                           Authentication authentication) {
        String month = payload.get("payrollMonth") != null ? payload.get("payrollMonth").toString() : null;
        Long orgId = payload.get("organizationId") instanceof Number n ? n.longValue() : null;
        return acceptJob(month, orgId, authentication);
    }

    @Operation(summary = "Get async payroll job status")
    @GetMapping("/jobs/{jobId}")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'FINANCE_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> getJobStatus(@PathVariable String jobId) {
        Optional<PayrollJob> jobOpt = asyncPayrollQueueService.getJob(jobId);
        if (jobOpt.isPresent()) {
            return ResponseEntity.ok(jobOpt.get());
        }
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("message", "Payroll job not found: " + jobId, "errorCode", "RESOURCE_NOT_FOUND"));
    }

    @Operation(summary = "List recent async payroll jobs")
    @GetMapping("/jobs")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'FINANCE_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> listJobs(@RequestParam(required = false) String month) {
        return ResponseEntity.ok(asyncPayrollQueueService.getRecentJobs(month));
    }

    private ResponseEntity<?> acceptJob(String month, Long orgId, Authentication auth) {
        String actor = (auth != null && auth.getName() != null) ? auth.getName() : "SYSTEM";
        PayrollJob job = asyncPayrollQueueService.enqueuePayrollJob(month, orgId, actor);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("jobId", job.getJobId());
        body.put("payrollMonth", job.getPayrollMonth());
        body.put("status", job.getStatus());
        body.put("statusUrl", "/api/v1/payroll/jobs/" + job.getJobId());
        body.put("message", "Payroll processing job accepted and queued");
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(body);
    }
}