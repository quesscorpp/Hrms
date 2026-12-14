package com.hrms.backend.controller;

import com.hrms.backend.entity.OvertimeRequest;
import com.hrms.backend.service.OvertimeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/overtime")
@CrossOrigin(originPatterns = "*")
@Tag(name = "Pre-Approved Overtime (N-04 / S-04 / T-04)", description = "Overtime request submission, manager pending queue, and approvals")
public class OvertimeController {

    private final OvertimeService overtimeService;

    public OvertimeController(OvertimeService overtimeService) {
        this.overtimeService = overtimeService;
    }

    @Operation(summary = "Submit a pre-approved overtime request (future/current dates only)")
    @PostMapping({"", "/requests"})
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<OvertimeRequest> submit(@RequestBody OvertimeRequest request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(overtimeService.submitRequest(request, auth));
    }

    @Operation(summary = "List overtime requests with optional status or employeeId filter")
    @GetMapping({"", "/requests"})
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<OvertimeRequest>> list(@RequestParam(required = false) String status,
                                                      @RequestParam(required = false) Long employeeId) {
        return ResponseEntity.ok(overtimeService.listRequests(status, employeeId));
    }

    @Operation(summary = "Get pending overtime approvals for logged-in manager (never own requests)")
    @GetMapping({"/pending-approvals", "/requests/pending-approvals"})
    @PreAuthorize("hasAnyRole('MANAGER', 'HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<List<OvertimeRequest>> pendingApprovals(Authentication auth) {
        return ResponseEntity.ok(overtimeService.getPendingApprovalsForManager(auth));
    }

    @Operation(summary = "Approve an overtime request (optional comment; 403 on self-approval)")
    @PostMapping({"/{id}/approve", "/requests/{id}/approve"})
    @PreAuthorize("hasAnyRole('MANAGER', 'HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<OvertimeRequest> approve(@PathVariable Long id,
                                                   @RequestBody(required = false) Map<String, Object> payload,
                                                   Authentication auth) {
        BigDecimal approvedHours = (payload != null && payload.get("approvedHours") != null)
                ? new BigDecimal(payload.get("approvedHours").toString()) : null;
        String comment = (payload != null && payload.get("comment") != null)
                ? payload.get("comment").toString() : null;
        return ResponseEntity.ok(overtimeService.approveRequest(id, approvedHours, comment, auth));
    }

    @Operation(summary = "Reject an overtime request (mandatory comment; 403 on self-rejection)")
    @PostMapping({"/{id}/reject", "/requests/{id}/reject"})
    @PreAuthorize("hasAnyRole('MANAGER', 'HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<OvertimeRequest> reject(@PathVariable Long id,
                                                  @RequestBody(required = false) Map<String, Object> payload,
                                                  Authentication auth) {
        String comment = null;
        if (payload != null) {
            if (payload.get("comment") != null) comment = payload.get("comment").toString();
            else if (payload.get("reason") != null) comment = payload.get("reason").toString();
        }
        return ResponseEntity.ok(overtimeService.rejectRequest(id, comment, auth));
    }

    @Operation(summary = "Bulk approve or reject overtime requests")
    @PostMapping({"/bulk-action", "/requests/bulk-action"})
    @PreAuthorize("hasAnyRole('MANAGER', 'HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<List<OvertimeRequest>> bulkAction(@RequestBody Map<String, Object> payload,
                                                            Authentication auth) {
        @SuppressWarnings("unchecked")
        List<Number> rawIds = (List<Number>) payload.get("ids");
        List<Long> ids = rawIds == null ? List.of() : rawIds.stream().map(Number::longValue).toList();
        String action = payload.get("action") != null ? payload.get("action").toString() : null;
        String comment = payload.get("comment") != null ? payload.get("comment").toString() : null;
        return ResponseEntity.ok(overtimeService.bulkAction(ids, action, comment, auth));
    }
}