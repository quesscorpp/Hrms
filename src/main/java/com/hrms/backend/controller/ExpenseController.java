package com.hrms.backend.controller;

import com.hrms.backend.entity.ExpenseClaim;
import com.hrms.backend.service.ExpenseService;
import com.hrms.backend.service.S3Service;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/expenses")
@CrossOrigin(originPatterns = "*")
@Tag(name = "Expense Claims & Reimbursement (N-5.2)", description = "Receipt uploads and strict PENDING -> MANAGER_APPROVED -> FINANCE_APPROVED -> PAID workflow")
public class ExpenseController {

    private final ExpenseService expenseService;

    public ExpenseController(ExpenseService expenseService) {
        this.expenseService = expenseService;
    }

    @Operation(summary = "Submit a new expense claim")
    @PostMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> submitClaim(@RequestBody ExpenseClaim claim, Authentication auth) {
        ExpenseClaim created = expenseService.submitClaim(claim, resolveActor(auth));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @Operation(summary = "Upload receipt file for an expense claim")
    @PostMapping(value = "/{id}/receipt", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> uploadReceipt(@PathVariable Long id,
                                           @RequestParam("file") MultipartFile file,
                                           Authentication auth) {
        return ResponseEntity.ok(expenseService.uploadReceipt(id, file, resolveActor(auth)));
    }

    @Operation(summary = "Stream uploaded receipt image/PDF using Bearer token")
    @GetMapping("/{id}/receipt")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<byte[]> downloadReceipt(@PathVariable Long id) {
        S3Service.DownloadedFile receipt = expenseService.downloadReceipt(id);
        MediaType mediaType;
        try {
            mediaType = MediaType.parseMediaType(receipt.contentType());
        } catch (Exception ex) {
            mediaType = MediaType.APPLICATION_OCTET_STREAM;
        }
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + receipt.fileName() + "\"")
                .body(receipt.bytes());
    }

    @Operation(summary = "Get presigned URL to view an uploaded receipt")
    @GetMapping("/{id}/receipt-url")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getReceiptUrl(@PathVariable Long id) {
        String url = expenseService.getReceiptPresignedUrl(id);
        return ResponseEntity.ok(Map.of("claimId", id, "url", url));
    }

    @Operation(summary = "List expense claims with optional status or employeeId filter")
    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> listClaims(@RequestParam(required = false) String status,
                                        @RequestParam(required = false) Long employeeId) {
        return ResponseEntity.ok(expenseService.listClaims(status, employeeId));
    }

    @Operation(summary = "Get expense claim details by ID")
    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getClaim(@PathVariable Long id) {
        return ResponseEntity.ok(expenseService.getClaim(id));
    }

    @Operation(summary = "Approve an expense claim with optional comment")
    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('MANAGER', 'HR_ADMIN', 'FINANCE_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> approveClaim(@PathVariable Long id,
                                          @RequestBody(required = false) Map<String, Object> payload,
                                          Authentication auth) {
        String comment = (payload != null && payload.get("comment") != null)
                ? payload.get("comment").toString() : null;
        return ResponseEntity.ok(expenseService.approveClaim(id, comment, resolveActor(auth)));
    }

    @Operation(summary = "Manager approval step (PENDING -> MANAGER_APPROVED)")
    @PutMapping("/{id}/manager-approve")
    @PreAuthorize("hasAnyRole('MANAGER', 'HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> managerApprove(@PathVariable Long id, Authentication auth) {
        return ResponseEntity.ok(expenseService.managerApprove(id, resolveActor(auth)));
    }

    @Operation(summary = "Finance approval step (MANAGER_APPROVED -> FINANCE_APPROVED)")
    @PutMapping("/{id}/finance-approve")
    @PreAuthorize("hasAnyRole('FINANCE_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> financeApprove(@PathVariable Long id, Authentication auth) {
        return ResponseEntity.ok(expenseService.financeApprove(id, resolveActor(auth)));
    }

    @Operation(summary = "Mark claim as PAID (FINANCE_APPROVED -> PAID)")
    @PutMapping("/{id}/pay")
    @PreAuthorize("hasAnyRole('FINANCE_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> markPaid(@PathVariable Long id,
                                      @RequestBody(required = false) Map<String, Object> payload,
                                      Authentication auth) {
        String ref = payload != null && payload.get("paymentReference") != null
                ? payload.get("paymentReference").toString() : null;
        return ResponseEntity.ok(expenseService.markPaid(id, ref, resolveActor(auth)));
    }

    @Operation(summary = "Reject an expense claim via POST (comment/reason is mandatory)")
    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAnyRole('MANAGER', 'HR_ADMIN', 'FINANCE_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> rejectClaimPost(@PathVariable Long id,
                                             @RequestBody(required = false) Map<String, Object> payload,
                                             Authentication auth) {
        return rejectClaim(id, payload, auth);
    }

    @Operation(summary = "Reject an expense claim (comment/reason is mandatory)")
    @PutMapping("/{id}/reject")
    @PreAuthorize("hasAnyRole('MANAGER', 'HR_ADMIN', 'FINANCE_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> rejectClaim(@PathVariable Long id,
                                         @RequestBody(required = false) Map<String, Object> payload,
                                         Authentication auth) {
        String reason = null;
        if (payload != null) {
            if (payload.get("reason") != null) {
                reason = payload.get("reason").toString();
            } else if (payload.get("comment") != null) {
                reason = payload.get("comment").toString();
            }
        }
        return ResponseEntity.ok(expenseService.rejectClaim(id, reason, resolveActor(auth)));
    }

    private String resolveActor(Authentication auth) {
        return (auth != null && auth.getName() != null) ? auth.getName() : "SYSTEM";
    }
}