package com.hrms.backend.controller;

import com.hrms.backend.entity.TimeRegularizationRequest;
import com.hrms.backend.service.TimeRegularizationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/attendance/regularizations")
@CrossOrigin(originPatterns = "*")
@Tag(name = "Time Regularization / Missed Punch (N-05 / S-04 / T-04)", description = "Employee Request -> Manager Approval -> HR Regularize workflow with immutable audit trail")
public class TimeRegularizationController {

    private final TimeRegularizationService regularizationService;

    public TimeRegularizationController(TimeRegularizationService regularizationService) {
        this.regularizationService = regularizationService;
    }

    @Operation(summary = "Submit a missed-punch time regularization request")
    @PostMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<TimeRegularizationRequest> submit(@RequestBody TimeRegularizationRequest request,
                                                            Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(regularizationService.submitRequest(request, auth));
    }

    @Operation(summary = "List regularization requests (optional status or employeeId filter)")
    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<TimeRegularizationRequest>> list(@RequestParam(required = false) String status,
                                                                @RequestParam(required = false) Long employeeId,
                                                                Authentication auth) {
        return ResponseEntity.ok(regularizationService.listRequests(status, employeeId, auth));
    }

    @Operation(summary = "Get pending missed-punch approvals for logged-in manager (never own requests)")
    @GetMapping("/pending-approvals")
    @PreAuthorize("hasAnyRole('MANAGER', 'HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<List<TimeRegularizationRequest>> pendingApprovals(Authentication auth) {
        return ResponseEntity.ok(regularizationService.getPendingApprovalsForManager(auth));
    }

    @Operation(summary = "Manager approves a regularization request (optional comment; 403 on self-approval)")
    @PostMapping({"/{id}/approve", "/{id}/manager-approve"})
    @PreAuthorize("hasAnyRole('MANAGER', 'HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<TimeRegularizationRequest> managerApprove(@PathVariable Long id,
                                                                    @RequestBody(required = false) Map<String, Object> payload,
                                                                    Authentication auth) {
        String comment = (payload != null && payload.get("comment") != null)
                ? payload.get("comment").toString() : null;
        return ResponseEntity.ok(regularizationService.managerApprove(id, comment, auth));
    }

    @Operation(summary = "Reject a regularization request (mandatory comment; 403 on self-rejection)")
    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAnyRole('MANAGER', 'HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<TimeRegularizationRequest> reject(@PathVariable Long id,
                                                            @RequestBody(required = false) Map<String, Object> payload,
                                                            Authentication auth) {
        String comment = null;
        if (payload != null) {
            if (payload.get("comment") != null) comment = payload.get("comment").toString();
            else if (payload.get("reason") != null) comment = payload.get("reason").toString();
        }
        return ResponseEntity.ok(regularizationService.rejectRequest(id, comment, auth));
    }

    @Operation(summary = "HR finalizes a MANAGER_APPROVED regularization request and records immutable audit log")
    @PostMapping("/{id}/hr-regularize")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<TimeRegularizationRequest> hrRegularize(@PathVariable Long id,
                                                                  @RequestBody(required = false) Map<String, Object> payload,
                                                                  Authentication auth) {
        String comment = (payload != null && payload.get("comment") != null)
                ? payload.get("comment").toString() : null;
        return ResponseEntity.ok(regularizationService.hrRegularize(id, comment, auth));
    }

    @Operation(summary = "Bulk approve or reject regularization requests")
    @PostMapping("/bulk-action")
    @PreAuthorize("hasAnyRole('MANAGER', 'HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<List<TimeRegularizationRequest>> bulkAction(@RequestBody Map<String, Object> payload,
                                                                      Authentication auth) {
        @SuppressWarnings("unchecked")
        List<Number> rawIds = (List<Number>) payload.get("ids");
        List<Long> ids = rawIds == null ? List.of() : rawIds.stream().map(Number::longValue).toList();
        String action = payload.get("action") != null ? payload.get("action").toString() : null;
        String comment = payload.get("comment") != null ? payload.get("comment").toString() : null;
        return ResponseEntity.ok(regularizationService.bulkAction(ids, action, comment, auth));
    }
}