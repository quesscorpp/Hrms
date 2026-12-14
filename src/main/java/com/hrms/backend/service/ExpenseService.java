package com.hrms.backend.service;

import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.ExpenseClaim;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.ExpenseClaimRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ExpenseService {

    private static final long MAX_RECEIPT_BYTES = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "application/pdf", "image/jpeg", "image/jpg", "image/png", "image/webp"
    );

    private final ExpenseClaimRepository expenseClaimRepository;
    private final EmployeeRepository employeeRepository;
    private final S3Service s3Service;
    private final AuditLogRepository auditLogRepository;

    public ExpenseService(ExpenseClaimRepository expenseClaimRepository,
                          EmployeeRepository employeeRepository,
                          S3Service s3Service,
                          AuditLogRepository auditLogRepository) {
        this.expenseClaimRepository = expenseClaimRepository;
        this.employeeRepository = employeeRepository;
        this.s3Service = s3Service;
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional
    public ExpenseClaim submitClaim(ExpenseClaim request, String actor) {
        if (request.getEmployeeId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "employeeId is required");
        }
        if (request.getTitle() == null || request.getTitle().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expense title is required");
        }
        if (request.getCategory() == null || request.getCategory().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expense category is required");
        }
        if (request.getAmount() == null || request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expense amount must be greater than zero");
        }

        Employee employee = employeeRepository.findById(request.getEmployeeId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Employee not found: " + request.getEmployeeId()));

        ExpenseClaim claim = new ExpenseClaim();
        claim.setOrganizationId(request.getOrganizationId() != null
                ? request.getOrganizationId()
                : (employee.getOrganization() != null ? employee.getOrganization().getId() : null));
        claim.setEmployeeId(employee.getId());
        claim.setTitle(request.getTitle().trim());
        claim.setCategory(request.getCategory().trim().toUpperCase(Locale.ROOT));
        claim.setAmount(request.getAmount().setScale(2, RoundingMode.HALF_UP));
        claim.setCurrency((request.getCurrency() == null || request.getCurrency().isBlank())
                ? "INR" : request.getCurrency().trim().toUpperCase(Locale.ROOT));
        claim.setExpenseDate(request.getExpenseDate() != null ? request.getExpenseDate() : LocalDate.now());
        claim.setDescription(request.getDescription() != null ? request.getDescription().trim() : null);
        claim.setReceiptUrl(request.getReceiptUrl() != null ? request.getReceiptUrl().trim() : null);
        claim.setStatus("PENDING");
        claim.setCreatedAt(LocalDateTime.now());
        claim.setUpdatedAt(LocalDateTime.now());

        ExpenseClaim saved = expenseClaimRepository.save(claim);
        saved.setEmployeeName(employee.getFullName());
        auditLogRepository.save(new AuditLog(
                "EXPENSE_SUBMITTED", "ExpenseClaim", saved.getId(), resolveActor(actor),
                "Submitted claim '" + saved.getTitle() + "' amount=" + saved.getAmount() + " " + saved.getCurrency()));
        return saved;
    }

    @Transactional
    public ExpenseClaim uploadReceipt(Long claimId, MultipartFile file, String actor) {
        ExpenseClaim claim = getClaim(claimId);
        if ("PAID".equalsIgnoreCase(claim.getStatus()) || "REJECTED".equalsIgnoreCase(claim.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot upload receipt for expense claim in terminal status: " + claim.getStatus());
        }
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Receipt file is required");
        }
        if (file.getSize() > MAX_RECEIPT_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Receipt file exceeds 5 MB limit");
        }
        String contentType = file.getContentType() != null ? file.getContentType().toLowerCase(Locale.ROOT) : "";
        if (!ALLOWED_CONTENT_TYPES.contains(contentType)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Unsupported receipt file type. Allowed: PDF, JPEG, PNG, WEBP");
        }

        try {
            String storedUrl = s3Service.uploadFile(file, "receipts");
            claim.setReceiptUrl(storedUrl);
            claim.setUpdatedAt(LocalDateTime.now());
            ExpenseClaim saved = expenseClaimRepository.save(claim);
            auditLogRepository.save(new AuditLog(
                    "EXPENSE_RECEIPT_UPLOADED", "ExpenseClaim", saved.getId(), resolveActor(actor),
                    "Uploaded receipt for claimId=" + saved.getId()));
            return enrichEmployeeName(saved);
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to store receipt: " + ex.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public String getReceiptPresignedUrl(Long claimId) {
        ExpenseClaim claim = getClaim(claimId);
        if (claim.getReceiptUrl() == null || claim.getReceiptUrl().isBlank()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No receipt uploaded for expense claim: " + claimId);
        }
        return s3Service.generatePresignedUrl(claim.getReceiptUrl());
    }

    @Transactional(readOnly = true)
    public S3Service.DownloadedFile downloadReceipt(Long claimId) {
        ExpenseClaim claim = getClaim(claimId);
        if (claim.getReceiptUrl() == null || claim.getReceiptUrl().isBlank()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No receipt uploaded for expense claim: " + claimId);
        }
        try {
            return s3Service.downloadFile(claim.getReceiptUrl());
        } catch (IOException ex) {
            String msg = ex.getMessage() != null ? ex.getMessage() : "Receipt file unavailable";
            if (msg.toLowerCase(Locale.ROOT).contains("not found")) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, msg);
            }
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to read receipt: " + msg);
        }
    }

    // Unified single-click approval for S-5.3 / Manager & Admin Approvals
    @Transactional
    public ExpenseClaim approveClaim(Long claimId, String comment, String actor) {
        ExpenseClaim claim = getClaim(claimId);
        String prevStatus = claim.getStatus();
        String trimmedComment = (comment != null && !comment.isBlank()) ? comment.trim() : null;
        String suffix = trimmedComment != null ? " | comment=" + trimmedComment : "";

        if ("PENDING".equalsIgnoreCase(prevStatus)) {
            claim.setStatus("MANAGER_APPROVED");
            claim.setManagerApprovedBy(resolveActor(actor));
            claim.setManagerApprovedAt(LocalDateTime.now());
            claim.setUpdatedAt(LocalDateTime.now());
            ExpenseClaim saved = expenseClaimRepository.save(claim);
            auditLogRepository.save(new AuditLog(
                    "EXPENSE_MANAGER_APPROVED", "ExpenseClaim", saved.getId(), resolveActor(actor),
                    "Approved claimId=" + saved.getId() + suffix, "PENDING", "MANAGER_APPROVED"));
            return enrichEmployeeName(saved);
        }

        if ("MANAGER_APPROVED".equalsIgnoreCase(prevStatus)) {
            claim.setStatus("FINANCE_APPROVED");
            claim.setFinanceApprovedBy(resolveActor(actor));
            claim.setFinanceApprovedAt(LocalDateTime.now());
            claim.setUpdatedAt(LocalDateTime.now());
            ExpenseClaim saved = expenseClaimRepository.save(claim);
            auditLogRepository.save(new AuditLog(
                    "EXPENSE_FINANCE_APPROVED", "ExpenseClaim", saved.getId(), resolveActor(actor),
                    "Finance approved claimId=" + saved.getId() + suffix, "MANAGER_APPROVED", "FINANCE_APPROVED"));
            return enrichEmployeeName(saved);
        }

        throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Cannot approve expense claim in status " + prevStatus);
    }

    // Strict State Machine: PENDING -> MANAGER_APPROVED
    @Transactional
    public ExpenseClaim managerApprove(Long claimId, String actor) {
        ExpenseClaim claim = getClaim(claimId);
        if (!"PENDING".equalsIgnoreCase(claim.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Manager approval requires status PENDING, but current status is " + claim.getStatus());
        }
        claim.setStatus("MANAGER_APPROVED");
        claim.setManagerApprovedBy(resolveActor(actor));
        claim.setManagerApprovedAt(LocalDateTime.now());
        claim.setUpdatedAt(LocalDateTime.now());

        ExpenseClaim saved = expenseClaimRepository.save(claim);
        auditLogRepository.save(new AuditLog(
                "EXPENSE_MANAGER_APPROVED", "ExpenseClaim", saved.getId(), resolveActor(actor),
                "Manager approved claimId=" + saved.getId(), "PENDING", "MANAGER_APPROVED"));
        return enrichEmployeeName(saved);
    }

    // Strict State Machine: MANAGER_APPROVED -> FINANCE_APPROVED
    @Transactional
    public ExpenseClaim financeApprove(Long claimId, String actor) {
        ExpenseClaim claim = getClaim(claimId);
        if (!"MANAGER_APPROVED".equalsIgnoreCase(claim.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Finance approval requires status MANAGER_APPROVED, but current status is " + claim.getStatus());
        }
        claim.setStatus("FINANCE_APPROVED");
        claim.setFinanceApprovedBy(resolveActor(actor));
        claim.setFinanceApprovedAt(LocalDateTime.now());
        claim.setUpdatedAt(LocalDateTime.now());

        ExpenseClaim saved = expenseClaimRepository.save(claim);
        auditLogRepository.save(new AuditLog(
                "EXPENSE_FINANCE_APPROVED", "ExpenseClaim", saved.getId(), resolveActor(actor),
                "Finance approved claimId=" + saved.getId(), "MANAGER_APPROVED", "FINANCE_APPROVED"));
        return enrichEmployeeName(saved);
    }

    // Strict State Machine: FINANCE_APPROVED -> PAID
    @Transactional
    public ExpenseClaim markPaid(Long claimId, String paymentReference, String actor) {
        ExpenseClaim claim = getClaim(claimId);
        if (!"FINANCE_APPROVED".equalsIgnoreCase(claim.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Reimbursement payment requires status FINANCE_APPROVED, but current status is " + claim.getStatus());
        }
        claim.setStatus("PAID");
        claim.setPaidBy(resolveActor(actor));
        claim.setPaidAt(LocalDateTime.now());
        claim.setPaymentReference(paymentReference != null && !paymentReference.isBlank()
                ? paymentReference.trim() : "PAY-" + claim.getId());
        claim.setUpdatedAt(LocalDateTime.now());

        ExpenseClaim saved = expenseClaimRepository.save(claim);
        auditLogRepository.save(new AuditLog(
                "EXPENSE_PAID", "ExpenseClaim", saved.getId(), resolveActor(actor),
                "Marked claimId=" + saved.getId() + " PAID (ref=" + saved.getPaymentReference() + ")",
                "FINANCE_APPROVED", "PAID"));
        return enrichEmployeeName(saved);
    }

    // Mandatory rejection comment from any non-terminal state
    @Transactional
    public ExpenseClaim rejectClaim(Long claimId, String reason, String actor) {
        if (reason == null || reason.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rejection comment/reason is mandatory");
        }
        ExpenseClaim claim = getClaim(claimId);
        String prevStatus = claim.getStatus();
        if ("PAID".equalsIgnoreCase(prevStatus) || "REJECTED".equalsIgnoreCase(prevStatus)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot reject expense claim in status " + prevStatus);
        }

        claim.setStatus("REJECTED");
        claim.setRejectionReason(reason.trim());
        claim.setRejectedBy(resolveActor(actor));
        claim.setRejectedAt(LocalDateTime.now());
        claim.setUpdatedAt(LocalDateTime.now());

        ExpenseClaim saved = expenseClaimRepository.save(claim);
        auditLogRepository.save(new AuditLog(
                "EXPENSE_REJECTED", "ExpenseClaim", saved.getId(), resolveActor(actor),
                "Rejected claimId=" + saved.getId() + " | reason=" + saved.getRejectionReason(),
                prevStatus, "REJECTED"));
        return enrichEmployeeName(saved);
    }

    @Transactional(readOnly = true)
    public List<ExpenseClaim> listClaims(String status, Long employeeId) {
        List<ExpenseClaim> claims;
        if (employeeId != null) {
            claims = expenseClaimRepository.findByEmployeeIdOrderByCreatedAtDesc(employeeId);
            if (status != null && !status.isBlank()) {
                String wanted = status.trim();
                claims = claims.stream()
                        .filter(c -> wanted.equalsIgnoreCase(c.getStatus()))
                        .collect(Collectors.toList());
            }
        } else if (status != null && !status.isBlank()) {
            claims = expenseClaimRepository.findByStatusIgnoreCaseOrderByCreatedAtDesc(status.trim());
        } else {
            claims = expenseClaimRepository.findAllByOrderByCreatedAtDesc();
        }
        return enrichEmployeeNames(claims);
    }

    @Transactional(readOnly = true)
    public ExpenseClaim getClaim(Long id) {
        ExpenseClaim claim = expenseClaimRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Expense claim not found: " + id));
        return enrichEmployeeName(claim);
    }

    private ExpenseClaim enrichEmployeeName(ExpenseClaim claim) {
        if (claim == null || claim.getEmployeeId() == null) {
            return claim;
        }
        employeeRepository.findById(claim.getEmployeeId())
                .ifPresent(emp -> claim.setEmployeeName(emp.getFullName()));
        return claim;
    }

    private List<ExpenseClaim> enrichEmployeeNames(List<ExpenseClaim> claims) {
        if (claims == null || claims.isEmpty()) {
            return claims;
        }
        Set<Long> ids = claims.stream()
                .map(ExpenseClaim::getEmployeeId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return claims;
        }
        Map<Long, String> namesById = new HashMap<>();
        for (Employee emp : employeeRepository.findAllById(ids)) {
            if (emp != null && emp.getId() != null) {
                namesById.put(emp.getId(), emp.getFullName());
            }
        }
        for (ExpenseClaim claim : claims) {
            if (claim.getEmployeeId() != null && namesById.containsKey(claim.getEmployeeId())) {
                claim.setEmployeeName(namesById.get(claim.getEmployeeId()));
            }
        }
        return claims;
    }

    private String resolveActor(String actor) {
        return (actor == null || actor.isBlank()) ? "SYSTEM" : actor.trim();
    }
}