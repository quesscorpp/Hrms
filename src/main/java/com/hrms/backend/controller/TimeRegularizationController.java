package com.hrms.backend.controller;

import com.hrms.backend.entity.TimeRegularizationRequest;
import com.hrms.backend.service.S3Service;
import com.hrms.backend.service.TimeRegularizationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/attendance/regularizations")
@CrossOrigin(originPatterns = "*")
@Tag(name = "Time Regularization / Missed Punch (N-05 / S-04 / T-04)", description = "Employee Request -> Manager Approval -> HR Regularize workflow with immutable audit trail")
public class TimeRegularizationController {

    private static final long MAX_PROOF_BYTES = 5L * 1024 * 1024;

    private final TimeRegularizationService regularizationService;
    private final S3Service s3Service;

    @Autowired
    public TimeRegularizationController(TimeRegularizationService regularizationService,
                                        S3Service s3Service) {
        this.regularizationService = regularizationService;
        this.s3Service = s3Service;
    }

    public TimeRegularizationController(TimeRegularizationService regularizationService) {
        this(regularizationService, null);
    }

    @Operation(summary = "Submit a missed-punch time regularization request (JSON)")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<TimeRegularizationRequest> submit(@RequestBody TimeRegularizationRequest request,
                                                            Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(regularizationService.submitRequest(request, auth));
    }

    @Operation(summary = "Submit a missed-punch time regularization request (multipart/form-data with optional proof file)")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<TimeRegularizationRequest> submitMultipart(
            @RequestParam(value = "employeeId", required = false) Long employeeId,
            @RequestParam(value = "attendanceDate", required = false) String attendanceDate,
            @RequestParam(value = "date", required = false) String date,
            @RequestParam(value = "missedType", required = false) String missedType,
            @RequestParam(value = "requestedTime", required = false) String requestedTime,
            @RequestParam(value = "requestedCheckIn", required = false) String requestedCheckIn,
            @RequestParam(value = "requestedCheckOut", required = false) String requestedCheckOut,
            @RequestParam(value = "reason", required = false) String reason,
            @RequestParam(value = "proofUrl", required = false) String proofUrl,
            @RequestParam(value = "proof", required = false) MultipartFile proof,
            @RequestParam(value = "file", required = false) MultipartFile file,
            Authentication auth) {

        TimeRegularizationRequest req = new TimeRegularizationRequest();
        req.setEmployeeId(employeeId);

        String dateValue = (attendanceDate != null && !attendanceDate.isBlank()) ? attendanceDate : date;
        req.setAttendanceDate(parseLocalDate(dateValue));

        if (missedType != null && !missedType.isBlank()) {
            req.setMissedType(missedType.trim());
        }
        req.setRequestedTime(parseLocalTime(requestedTime, "requestedTime"));
        req.setRequestedCheckIn(parseLocalTime(requestedCheckIn, "requestedCheckIn"));
        req.setRequestedCheckOut(parseLocalTime(requestedCheckOut, "requestedCheckOut"));
        req.setReason(reason);
        req.setProofUrl(proofUrl);

        MultipartFile proofFile = (proof != null && !proof.isEmpty()) ? proof : file;
        if (proofFile != null && !proofFile.isEmpty()) {
            validateProofFile(proofFile);
            try {
                if (s3Service != null) {
                    req.setProofUrl(s3Service.uploadFile(proofFile, "regularization-proofs/"));
                }
            } catch (IOException ex) {
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "Failed to store proof file: " + ex.getMessage());
            }
        }

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(regularizationService.submitRequest(req, auth));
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

    private LocalDate parseLocalDate(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid attendanceDate format (expected YYYY-MM-DD)");
        }
    }

    private LocalTime parseLocalTime(String value, String fieldName) {
        if (value == null || value.isBlank()) return null;
        try {
            return LocalTime.parse(value.trim());
        } catch (DateTimeParseException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid " + fieldName + " format (expected HH:mm or HH:mm:ss)");
        }
    }

    private void validateProofFile(MultipartFile file) {
        if (file.getSize() > MAX_PROOF_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Proof file must be smaller than 5 MB");
        }
        String contentType = file.getContentType() != null
                ? file.getContentType().toLowerCase(Locale.ROOT) : "";
        String originalName = file.getOriginalFilename() != null
                ? file.getOriginalFilename().toLowerCase(Locale.ROOT) : "";
        boolean allowed = contentType.equals("application/pdf")
                || contentType.equals("image/jpeg")
                || contentType.equals("image/jpg")
                || contentType.equals("image/png")
                || ((contentType.isBlank() || contentType.equals("application/octet-stream"))
                    && (originalName.endsWith(".pdf") || originalName.endsWith(".jpg")
                        || originalName.endsWith(".jpeg") || originalName.endsWith(".png")));
        if (!allowed) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Proof must be a PDF, JPG, or PNG file");
        }
    }
}