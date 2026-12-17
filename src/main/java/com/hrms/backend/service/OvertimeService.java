package com.hrms.backend.service;

import com.hrms.backend.controller.ManagerController;
import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.OtRequest;
import com.hrms.backend.exception.StrictWorkTimeException;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OtRequestRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class OvertimeService {

    public record OvertimeSplit(BigDecimal paidOvertimeHours, BigDecimal compOffHours) {}

    private final OtRequestRepository otRepository;
    private final EmployeeRepository employeeRepository;
    private final AuditLogRepository auditLogRepository;

    public OvertimeService(OtRequestRepository otRepository,
                           EmployeeRepository employeeRepository,
                           AuditLogRepository auditLogRepository) {
        this.otRepository = otRepository;
        this.employeeRepository = employeeRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional
    public OtRequest submitRequest(OtRequest payload, Authentication auth) {
        Long employeeId = payload.getEmployeeId();
        if (employeeId == null && auth != null && auth.getName() != null) {
            employeeId = employeeRepository.findFirstByEmailIgnoreCase(auth.getName())
                    .map(Employee::getId)
                    .orElse(null);
        }
        if (employeeId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "employeeId is required");
        }
        if (payload.getOtDate() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "date (otDate) is required");
        }
        if (payload.getOtDate().isBefore(LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Overtime must be pre-approved; past dates are not allowed");
        }
        if (payload.getOtHours() == null
                || payload.getOtHours().compareTo(BigDecimal.ZERO) <= 0
                || payload.getOtHours().compareTo(new BigDecimal("4.00")) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "hours (otHours) must be greater than 0 and at most 4.00 hours");
        }
        if (payload.getReason() == null || payload.getReason().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Overtime reason is required");
        }

        final Long targetEmpId = employeeId;
        Employee employee = employeeRepository.findById(targetEmpId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Employee not found: " + targetEmpId));

        if (otRepository.existsByEmployee_IdAndOtDateAndStatusIn(
                employee.getId(), payload.getOtDate(), List.of("PENDING", "APPROVED"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "An active overtime request already exists for " + payload.getOtDate());
        }

        String actor = resolveActor(auth);
        OtRequest req = new OtRequest();
        req.setOrganizationId(employee.getOrganization() != null ? employee.getOrganization().getId() : payload.getOrganizationId());
        req.setEmployee(employee);
        req.setOtDate(payload.getOtDate());
        req.setOtHours(payload.getOtHours().setScale(2, RoundingMode.HALF_UP));
        req.setReason(payload.getReason().trim());
        req.setStatus("PENDING");
        req.setCreatedAt(LocalDateTime.now());
        req.setUpdatedAt(LocalDateTime.now());

        OtRequest saved = otRepository.save(req);
        saved.setEmployeeName(ManagerController.resolveFullName(employee));
        auditLogRepository.save(new AuditLog(
                "OT_REQUEST_SUBMITTED", "OtRequest", saved.getId(), actor,
                "Submitted OT request date=" + saved.getOtDate() + " hours=" + saved.getOtHours()));
        return saved;
    }

    @Transactional
    public OtRequest approveRequest(Long id, BigDecimal approvedHours, String comment, Authentication auth) {
        OtRequest req = getRequest(id);
        enforceNotSelfApproval(req.getEmployeeId(), auth);

        if (!"PENDING".equalsIgnoreCase(req.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only PENDING overtime requests can be approved (current: " + req.getStatus() + ")");
        }

        BigDecimal finalHours = (approvedHours != null && approvedHours.compareTo(BigDecimal.ZERO) > 0)
                ? approvedHours.min(req.getOtHours()).setScale(2, RoundingMode.HALF_UP)
                : req.getOtHours();

        String actor = resolveActor(auth);
        req.setStatus("APPROVED");
        req.setApprovedHours(finalHours);
        req.setApprovedBy(actor);
        req.setApprovedAt(LocalDateTime.now());
        req.setReviewComment(comment != null && !comment.isBlank() ? comment.trim() : null);
        req.setUpdatedAt(LocalDateTime.now());

        OtRequest saved = otRepository.save(req);
        auditLogRepository.save(new AuditLog(
                "OT_REQUEST_APPROVED", "OtRequest", saved.getId(), actor,
                "Approved OT request id=" + saved.getId() + " approvedHours=" + finalHours,
                "PENDING", "APPROVED"));
        return saved;
    }

    @Transactional
    public OtRequest rejectRequest(Long id, String comment, Authentication auth) {
        if (comment == null || comment.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rejection comment is mandatory");
        }
        OtRequest req = getRequest(id);
        enforceNotSelfApproval(req.getEmployeeId(), auth);

        if (!"PENDING".equalsIgnoreCase(req.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only PENDING overtime requests can be rejected (current: " + req.getStatus() + ")");
        }

        String actor = resolveActor(auth);
        req.setStatus("REJECTED");
        req.setApprovedHours(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        req.setApprovedBy(actor);
        req.setApprovedAt(LocalDateTime.now());
        req.setReviewComment(comment.trim());
        req.setUpdatedAt(LocalDateTime.now());

        OtRequest saved = otRepository.save(req);
        auditLogRepository.save(new AuditLog(
                "OT_REQUEST_REJECTED", "OtRequest", saved.getId(), actor,
                "Rejected OT request id=" + saved.getId() + " comment=" + saved.getReviewComment(),
                "PENDING", "REJECTED"));
        return saved;
    }

    @Transactional
    public List<OtRequest> bulkAction(List<Long> ids, String action, String comment, Authentication auth) {
        if (ids == null || ids.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ids list is required");
        }
        if (action == null || action.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "action (APPROVE or REJECT) is required");
        }
        List<OtRequest> results = new ArrayList<>();
        for (Long id : ids) {
            if ("APPROVE".equalsIgnoreCase(action.trim())) {
                results.add(approveRequest(id, null, comment, auth));
            } else if ("REJECT".equalsIgnoreCase(action.trim())) {
                results.add(rejectRequest(id, comment, auth));
            } else {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported action: " + action);
            }
        }
        return results;
    }

    @Transactional(readOnly = true)
    public List<OtRequest> getPendingApprovalsForManager(Authentication auth) {
        List<OtRequest> pending = otRepository.findByStatusIgnoreCaseOrderByCreatedAtDesc("PENDING");
        if (pending.isEmpty()) return List.of();

        Optional<Employee> actorEmpOpt = (auth != null && auth.getName() != null)
                ? employeeRepository.findFirstByEmailIgnoreCase(auth.getName())
                : Optional.empty();
        Long selfEmpId = actorEmpOpt.map(Employee::getId).orElse(null);

        if (hasAnyRole(auth, "ROLE_HR_ADMIN", "ROLE_SUPER_ADMIN")) {
            return pending.stream()
                    .filter(r -> selfEmpId == null || !selfEmpId.equals(r.getEmployeeId()))
                    .collect(Collectors.toList());
        }

        if (actorEmpOpt.isEmpty()) return List.of();
        Employee mgr = actorEmpOpt.get();
        String mgrEmail = mgr.getEmail() != null ? mgr.getEmail().trim().toLowerCase(Locale.ROOT) : "";
        String mgrCode = mgr.getEmployeeCode() != null ? mgr.getEmployeeCode().trim().toLowerCase(Locale.ROOT) : "";
        String mgrName = ManagerController.resolveFullName(mgr).toLowerCase(Locale.ROOT);

        return pending.stream()
                .filter(r -> !mgr.getId().equals(r.getEmployeeId()))
                .filter(r -> r.getEmployee() != null
                        && ManagerController.isDirectReport(r.getEmployee(), mgrEmail, mgrCode, mgrName))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public OvertimeSplit resolvePaidVsCompOff(Long employeeId, LocalDate startDate, LocalDate endDate, BigDecimal actualExtraHours) {
        BigDecimal extra = (actualExtraHours != null && actualExtraHours.compareTo(BigDecimal.ZERO) > 0)
                ? actualExtraHours.setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        if (extra.compareTo(BigDecimal.ZERO) == 0) {
            return new OvertimeSplit(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                    BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        }

        List<OtRequest> approved = otRepository.findByEmployee_IdAndStatusIgnoreCaseAndOtDateBetween(
                employeeId, "APPROVED", startDate, endDate);

        BigDecimal totalApprovedCap = approved.stream()
                .map(r -> r.getApprovedHours() != null ? r.getApprovedHours() : r.getOtHours())
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal paidOt = extra.min(totalApprovedCap).setScale(2, RoundingMode.HALF_UP);
        BigDecimal compOff = extra.subtract(paidOt).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        return new OvertimeSplit(paidOt, compOff);
    }

    @Transactional(readOnly = true)
    public List<OtRequest> listRequests(String status, Long employeeId) {
        return listRequests(status, employeeId, null);
    }

    @Transactional(readOnly = true)
    public List<OtRequest> listRequests(String status, Long employeeId, Authentication auth) {
        Long effectiveEmployeeId = employeeId;
        if (auth != null && !hasAnyRole(auth, "ROLE_MANAGER", "ROLE_HR_ADMIN", "ROLE_SUPER_ADMIN")) {
            Optional<Employee> self = auth.getName() != null
                    ? employeeRepository.findFirstByEmailIgnoreCase(auth.getName())
                    : Optional.empty();
            if (self.isEmpty()) {
                return List.of();
            }
            effectiveEmployeeId = self.get().getId();
        }

        if (effectiveEmployeeId != null) {
            List<OtRequest> items = otRepository.findByEmployee_IdOrderByOtDateDesc(effectiveEmployeeId);
            if (status != null && !status.isBlank()) {
                return items.stream()
                        .filter(r -> status.trim().equalsIgnoreCase(r.getStatus()))
                        .collect(Collectors.toList());
            }
            return items;
        }
        if (status != null && !status.isBlank()) {
            return otRepository.findByStatusIgnoreCaseOrderByCreatedAtDesc(status.trim());
        }
        return otRepository.findAllByOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public OtRequest getRequest(Long id) {
        return otRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Overtime request not found: " + id));
    }

    private void enforceNotSelfApproval(Long targetEmployeeId, Authentication auth) {
        if (targetEmployeeId == null || auth == null || auth.getName() == null) return;
        employeeRepository.findFirstByEmailIgnoreCase(auth.getName()).ifPresent(self -> {
            if (targetEmployeeId.equals(self.getId())) {
                throw new StrictWorkTimeException(HttpStatus.FORBIDDEN, "SELF_APPROVAL_FORBIDDEN",
                        "You cannot approve or reject your own overtime request");
            }
        });
    }

    private boolean hasAnyRole(Authentication auth, String... roles) {
        if (auth == null) return false;
        Set<String> target = Set.of(roles);
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(target::contains);
    }

    private String resolveActor(Authentication auth) {
        return (auth != null && auth.getName() != null && !auth.getName().isBlank()) ? auth.getName().trim() : "SYSTEM";
    }
}