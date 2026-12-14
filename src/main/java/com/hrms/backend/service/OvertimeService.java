package com.hrms.backend.service;

import com.hrms.backend.controller.ManagerController;
import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.OvertimeRequest;
import com.hrms.backend.exception.StrictWorkTimeException;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OvertimeRequestRepository;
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

    private final OvertimeRequestRepository otRepository;
    private final EmployeeRepository employeeRepository;
    private final AuditLogRepository auditLogRepository;

    public OvertimeService(OvertimeRequestRepository otRepository,
                           EmployeeRepository employeeRepository,
                           AuditLogRepository auditLogRepository) {
        this.otRepository = otRepository;
        this.employeeRepository = employeeRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional
    public OvertimeRequest submitRequest(OvertimeRequest payload, Authentication auth) {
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
        if (payload.getRequestedHours() == null
                || payload.getRequestedHours().compareTo(BigDecimal.ZERO) <= 0
                || payload.getRequestedHours().compareTo(new BigDecimal("4.00")) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "hours (requestedHours) must be greater than 0 and at most 4.00 hours");
        }
        if (payload.getReason() == null || payload.getReason().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Overtime reason is required");
        }

        final Long targetEmpId = employeeId;
        Employee employee = employeeRepository.findById(targetEmpId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Employee not found: " + targetEmpId));

        if (otRepository.existsByEmployeeIdAndOtDateAndStatusIn(
                employee.getId(), payload.getOtDate(), List.of("PENDING", "APPROVED"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "An active overtime request already exists for " + payload.getOtDate());
        }

        String actor = resolveActor(auth);
        OvertimeRequest req = new OvertimeRequest();
        req.setOrganizationId(employee.getOrganization() != null ? employee.getOrganization().getId() : payload.getOrganizationId());
        req.setEmployeeId(employee.getId());
        req.setOtDate(payload.getOtDate());
        req.setRequestedHours(payload.getRequestedHours().setScale(2, RoundingMode.HALF_UP));
        req.setReason(payload.getReason().trim());
        req.setStatus("PENDING");
        req.setCreatedAt(LocalDateTime.now());
        req.setUpdatedAt(LocalDateTime.now());

        OvertimeRequest saved = otRepository.save(req);
        saved.setEmployeeName(ManagerController.resolveFullName(employee));
        auditLogRepository.save(new AuditLog(
                "OT_REQUEST_SUBMITTED", "OvertimeRequest", saved.getId(), actor,
                "Submitted OT request date=" + saved.getOtDate() + " hours=" + saved.getRequestedHours()));
        return saved;
    }

    @Transactional
    public OvertimeRequest approveRequest(Long id, BigDecimal approvedHours, String comment, Authentication auth) {
        OvertimeRequest req = getRequest(id);
        enforceNotSelfApproval(req.getEmployeeId(), auth);

        if (!"PENDING".equalsIgnoreCase(req.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only PENDING overtime requests can be approved (current: " + req.getStatus() + ")");
        }

        BigDecimal finalHours = (approvedHours != null && approvedHours.compareTo(BigDecimal.ZERO) > 0)
                ? approvedHours.min(req.getRequestedHours()).setScale(2, RoundingMode.HALF_UP)
                : req.getRequestedHours();

        String actor = resolveActor(auth);
        req.setStatus("APPROVED");
        req.setApprovedHours(finalHours);
        req.setReviewedBy(actor);
        req.setReviewedAt(LocalDateTime.now());
        req.setReviewComment(comment != null && !comment.isBlank() ? comment.trim() : null);
        req.setUpdatedAt(LocalDateTime.now());

        OvertimeRequest saved = otRepository.save(req);
        auditLogRepository.save(new AuditLog(
                "OT_REQUEST_APPROVED", "OvertimeRequest", saved.getId(), actor,
                "Approved OT request id=" + saved.getId() + " approvedHours=" + finalHours,
                "PENDING", "APPROVED"));
        return enrichEmployeeName(saved);
    }

    @Transactional
    public OvertimeRequest rejectRequest(Long id, String comment, Authentication auth) {
        if (comment == null || comment.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rejection comment is mandatory");
        }
        OvertimeRequest req = getRequest(id);
        enforceNotSelfApproval(req.getEmployeeId(), auth);

        if (!"PENDING".equalsIgnoreCase(req.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only PENDING overtime requests can be rejected (current: " + req.getStatus() + ")");
        }

        String actor = resolveActor(auth);
        req.setStatus("REJECTED");
        req.setApprovedHours(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        req.setReviewedBy(actor);
        req.setReviewedAt(LocalDateTime.now());
        req.setReviewComment(comment.trim());
        req.setUpdatedAt(LocalDateTime.now());

        OvertimeRequest saved = otRepository.save(req);
        auditLogRepository.save(new AuditLog(
                "OT_REQUEST_REJECTED", "OvertimeRequest", saved.getId(), actor,
                "Rejected OT request id=" + saved.getId() + " comment=" + saved.getReviewComment(),
                "PENDING", "REJECTED"));
        return enrichEmployeeName(saved);
    }

    @Transactional
    public List<OvertimeRequest> bulkAction(List<Long> ids, String action, String comment, Authentication auth) {
        if (ids == null || ids.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ids list is required");
        }
        if (action == null || action.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "action (APPROVE or REJECT) is required");
        }
        List<OvertimeRequest> results = new ArrayList<>();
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

    /**
     * S-04: Pending OT approvals for the logged-in manager (never includes the manager's own requests).
     */
    @Transactional(readOnly = true)
    public List<OvertimeRequest> getPendingApprovalsForManager(Authentication auth) {
        List<OvertimeRequest> pending = otRepository.findByStatusIgnoreCaseOrderByCreatedAtDesc("PENDING");
        if (pending.isEmpty()) return List.of();

        Optional<Employee> actorEmpOpt = (auth != null && auth.getName() != null)
                ? employeeRepository.findFirstByEmailIgnoreCase(auth.getName())
                : Optional.empty();
        Long selfEmpId = actorEmpOpt.map(Employee::getId).orElse(null);

        boolean isAdmin = hasAnyRole(auth, "ROLE_HR_ADMIN", "ROLE_SUPER_ADMIN");
        if (isAdmin) {
            List<OvertimeRequest> filtered = pending.stream()
                    .filter(r -> selfEmpId == null || !selfEmpId.equals(r.getEmployeeId()))
                    .collect(Collectors.toList());
            return enrichEmployeeNames(filtered);
        }

        if (actorEmpOpt.isEmpty()) return List.of();
        Employee mgr = actorEmpOpt.get();
        String mgrEmail = mgr.getEmail() != null ? mgr.getEmail().trim().toLowerCase(Locale.ROOT) : "";
        String mgrCode = mgr.getEmployeeCode() != null ? mgr.getEmployeeCode().trim().toLowerCase(Locale.ROOT) : "";
        String mgrName = ManagerController.resolveFullName(mgr).toLowerCase(Locale.ROOT);

        Map<Long, Employee> empMap = loadEmployees(pending.stream().map(OvertimeRequest::getEmployeeId).collect(Collectors.toSet()));
        List<OvertimeRequest> teamPending = pending.stream()
                .filter(r -> !mgr.getId().equals(r.getEmployeeId()))
                .filter(r -> {
                    Employee emp = empMap.get(r.getEmployeeId());
                    return emp != null && ManagerController.isDirectReport(emp, mgrEmail, mgrCode, mgrName);
                })
                .collect(Collectors.toList());
        return enrichEmployeeNames(teamPending);
    }

    /**
     * N-04 Payroll Engine rule:
     * Paid OT hours require a manager-approved OT request; any unapproved extra hours become Comp-Off.
     */
    @Transactional(readOnly = true)
    public OvertimeSplit resolvePaidVsCompOff(Long employeeId, LocalDate startDate, LocalDate endDate, BigDecimal actualExtraHours) {
        BigDecimal extra = (actualExtraHours != null && actualExtraHours.compareTo(BigDecimal.ZERO) > 0)
                ? actualExtraHours.setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        if (extra.compareTo(BigDecimal.ZERO) == 0) {
            return new OvertimeSplit(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                    BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        }

        List<OvertimeRequest> approved = otRepository.findByEmployeeIdAndStatusIgnoreCaseAndOtDateBetween(
                employeeId, "APPROVED", startDate, endDate);

        BigDecimal totalApprovedCap = approved.stream()
                .map(r -> r.getApprovedHours() != null ? r.getApprovedHours() : r.getRequestedHours())
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal paidOt = extra.min(totalApprovedCap).setScale(2, RoundingMode.HALF_UP);
        BigDecimal compOff = extra.subtract(paidOt).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        return new OvertimeSplit(paidOt, compOff);
    }

    @Transactional(readOnly = true)
    public List<OvertimeRequest> listRequests(String status, Long employeeId) {
        List<OvertimeRequest> items;
        if (employeeId != null) {
            items = otRepository.findByEmployeeIdOrderByOtDateDesc(employeeId);
            if (status != null && !status.isBlank()) {
                items = items.stream()
                        .filter(r -> status.trim().equalsIgnoreCase(r.getStatus()))
                        .collect(Collectors.toList());
            }
        } else if (status != null && !status.isBlank()) {
            items = otRepository.findByStatusIgnoreCaseOrderByCreatedAtDesc(status.trim());
        } else {
            items = otRepository.findAllByOrderByCreatedAtDesc();
        }
        return enrichEmployeeNames(items);
    }

    @Transactional(readOnly = true)
    public OvertimeRequest getRequest(Long id) {
        OvertimeRequest req = otRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Overtime request not found: " + id));
        return enrichEmployeeName(req);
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

    private Map<Long, Employee> loadEmployees(Set<Long> ids) {
        if (ids == null || ids.isEmpty()) return Map.of();
        Map<Long, Employee> map = new HashMap<>();
        employeeRepository.findAllById(ids).forEach(e -> {
            if (e != null && e.getId() != null) map.put(e.getId(), e);
        });
        return map;
    }

    private OvertimeRequest enrichEmployeeName(OvertimeRequest req) {
        if (req != null && req.getEmployeeId() != null) {
            employeeRepository.findById(req.getEmployeeId())
                    .ifPresent(e -> req.setEmployeeName(ManagerController.resolveFullName(e)));
        }
        return req;
    }

    private List<OvertimeRequest> enrichEmployeeNames(List<OvertimeRequest> items) {
        Set<Long> ids = items.stream().map(OvertimeRequest::getEmployeeId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Employee> empMap = loadEmployees(ids);
        items.forEach(r -> {
            Employee emp = empMap.get(r.getEmployeeId());
            if (emp != null) r.setEmployeeName(ManagerController.resolveFullName(emp));
        });
        return items;
    }

    private String resolveActor(Authentication auth) {
        return (auth != null && auth.getName() != null && !auth.getName().isBlank()) ? auth.getName().trim() : "SYSTEM";
    }
}