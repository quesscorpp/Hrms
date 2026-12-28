package com.hrms.backend.service;

import com.hrms.backend.controller.ManagerController;
import com.hrms.backend.entity.Attendance;
import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.TimeRegularizationRequest;
import com.hrms.backend.exception.StrictWorkTimeException;
import com.hrms.backend.repository.AttendanceRepository;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.TimeRegularizationRequestRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class TimeRegularizationService {

    private static final Set<String> VALID_MISSED_TYPES = Set.of("CHECK_IN", "CHECK_OUT", "BOTH");

    private final TimeRegularizationRequestRepository regRepository;
    private final EmployeeRepository employeeRepository;
    private final AttendanceRepository attendanceRepository;
    private final AttendanceCalculationService calculationService;
    private final AuditLogRepository auditLogRepository;
    private final PayrollBatchService payrollBatchService;

    public TimeRegularizationService(TimeRegularizationRequestRepository regRepository,
                                     EmployeeRepository employeeRepository,
                                     AttendanceRepository attendanceRepository,
                                     AttendanceCalculationService calculationService,
                                     AuditLogRepository auditLogRepository) {
        this(regRepository, employeeRepository, attendanceRepository, calculationService, auditLogRepository, null);
    }

    @Autowired
    public TimeRegularizationService(TimeRegularizationRequestRepository regRepository,
                                     EmployeeRepository employeeRepository,
                                     AttendanceRepository attendanceRepository,
                                     AttendanceCalculationService calculationService,
                                     AuditLogRepository auditLogRepository,
                                     PayrollBatchService payrollBatchService) {
        this.regRepository = regRepository;
        this.employeeRepository = employeeRepository;
        this.attendanceRepository = attendanceRepository;
        this.calculationService = calculationService;
        this.auditLogRepository = auditLogRepository;
        this.payrollBatchService = payrollBatchService;
    }

    @Transactional
    public TimeRegularizationRequest submitRequest(TimeRegularizationRequest payload, Authentication auth) {
        Long employeeId = payload.getEmployeeId();
        if (employeeId == null && auth != null && auth.getName() != null) {
            employeeId = employeeRepository.findFirstByEmailIgnoreCase(auth.getName())
                    .map(Employee::getId)
                    .orElse(null);
        }
        if (employeeId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "employeeId is required");
        }
        if (payload.getAttendanceDate() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "date (attendanceDate) is required");
        }
        if (payload.getAttendanceDate().isAfter(LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Cannot request missed-punch regularization for a future date");
        }
        assertAttendanceMonthNotLocked(payload.getAttendanceDate());

        if (payload.getReason() == null || payload.getReason().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reason is mandatory for missed-punch regularization");
        }

        String missedType = (payload.getMissedType() != null && !payload.getMissedType().isBlank())
                ? payload.getMissedType().trim().toUpperCase(Locale.ROOT)
                : inferMissedType(payload);

        if (!VALID_MISSED_TYPES.contains(missedType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "missedType must be CHECK_IN, CHECK_OUT, or BOTH");
        }

        LocalTime reqIn = payload.getRequestedCheckIn();
        LocalTime reqOut = payload.getRequestedCheckOut();
        LocalTime reqTime = payload.getRequestedTime();

        if ("CHECK_IN".equals(missedType)) {
            reqIn = reqIn != null ? reqIn : reqTime;
            reqTime = reqIn;
            if (reqIn == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "requestedTime (or requestedCheckIn) is required for CHECK_IN");
            }
        } else if ("CHECK_OUT".equals(missedType)) {
            reqOut = reqOut != null ? reqOut : reqTime;
            reqTime = reqOut;
            if (reqOut == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "requestedTime (or requestedCheckOut) is required for CHECK_OUT");
            }
        } else {
            if (reqIn == null || reqOut == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Both requestedCheckIn and requestedCheckOut are required when missedType is BOTH");
            }
            reqTime = reqIn;
        }

        final Long targetEmpId = employeeId;
        Employee employee = employeeRepository.findById(targetEmpId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Employee not found: " + targetEmpId));

        if (regRepository.existsByEmployeeIdAndAttendanceDateAndStatusIn(
                employee.getId(), payload.getAttendanceDate(), List.of("PENDING_MANAGER", "MANAGER_APPROVED"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "An active regularization request already exists for " + payload.getAttendanceDate());
        }

        Optional<Attendance> existingAtt = attendanceRepository
                .findByEmployeeIdAndAttendanceDate(employee.getId(), payload.getAttendanceDate());

        String actor = resolveActor(auth);
        TimeRegularizationRequest req = new TimeRegularizationRequest();
        req.setOrganizationId(employee.getOrganization() != null ? employee.getOrganization().getId() : payload.getOrganizationId());
        req.setEmployeeId(employee.getId());
        req.setAttendanceDate(payload.getAttendanceDate());
        req.setMissedType(missedType);
        req.setRequestedTime(reqTime);
        req.setOriginalCheckIn(existingAtt.map(Attendance::getCheckInTime).orElse(null));
        req.setOriginalCheckOut(existingAtt.map(Attendance::getCheckOutTime).orElse(null));
        req.setRequestedCheckIn(reqIn);
        req.setRequestedCheckOut(reqOut);
        req.setReason(payload.getReason().trim());
        req.setProofUrl(payload.getProofUrl() != null ? payload.getProofUrl().trim() : null);
        req.setStatus("PENDING_MANAGER");
        req.setCreatedAt(LocalDateTime.now());
        req.setUpdatedAt(LocalDateTime.now());

        TimeRegularizationRequest saved = regRepository.save(req);
        saved.setEmployeeName(ManagerController.resolveFullName(employee));
        auditLogRepository.save(new AuditLog(
                "TIME_REGULARIZATION_SUBMITTED", "TimeRegularizationRequest", saved.getId(), actor,
                "Submitted missed punch (" + missedType + ") for date=" + saved.getAttendanceDate() + " | Reason=" + saved.getReason()));
        return saved;
    }

    @Transactional
    public TimeRegularizationRequest managerApprove(Long id, String comment, Authentication auth) {
        TimeRegularizationRequest req = getRequest(id);
        enforceNotSelfApproval(req.getEmployeeId(), auth);

        if (!"PENDING_MANAGER".equalsIgnoreCase(req.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Manager approval requires status PENDING_MANAGER (current: " + req.getStatus() + ")");
        }
        assertAttendanceMonthNotLocked(req.getAttendanceDate());

        String actor = resolveActor(auth);
        req.setStatus("MANAGER_APPROVED");
        req.setManagerReviewedBy(actor);
        req.setManagerReviewedAt(LocalDateTime.now());
        req.setManagerComment(comment != null && !comment.isBlank() ? comment.trim() : null);
        req.setUpdatedAt(LocalDateTime.now());

        TimeRegularizationRequest saved = regRepository.save(req);
        auditLogRepository.save(new AuditLog(
                "TIME_REGULARIZATION_MANAGER_APPROVED", "TimeRegularizationRequest", saved.getId(), actor,
                "Manager approved regularization id=" + saved.getId(), "PENDING_MANAGER", "MANAGER_APPROVED"));
        return enrichEmployeeName(saved);
    }

    @Transactional
    public TimeRegularizationRequest rejectRequest(Long id, String comment, Authentication auth) {
        if (comment == null || comment.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rejection comment is mandatory");
        }
        TimeRegularizationRequest req = getRequest(id);
        enforceNotSelfApproval(req.getEmployeeId(), auth);

        if ("REGULARIZED".equalsIgnoreCase(req.getStatus()) || "REJECTED".equalsIgnoreCase(req.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot reject regularization request in status " + req.getStatus());
        }
        assertAttendanceMonthNotLocked(req.getAttendanceDate());

        String prev = req.getStatus();
        String actor = resolveActor(auth);
        req.setStatus("REJECTED");
        req.setManagerReviewedBy(actor);
        req.setManagerReviewedAt(LocalDateTime.now());
        req.setManagerComment(comment.trim());
        req.setUpdatedAt(LocalDateTime.now());

        TimeRegularizationRequest saved = regRepository.save(req);
        auditLogRepository.save(new AuditLog(
                "TIME_REGULARIZATION_REJECTED", "TimeRegularizationRequest", saved.getId(), actor,
                "Rejected regularization id=" + saved.getId() + " | Reason=" + comment.trim(), prev, "REJECTED"));
        return enrichEmployeeName(saved);
    }

    /**
     * N-05 AC: HR can ONLY process manager-approved requests; writes immutable audit trail
     * recording Old_Time, New_Time, User_ID, and Reason.
     */
    @Transactional
    public TimeRegularizationRequest hrRegularize(Long id, String hrComment, Authentication auth) {
        TimeRegularizationRequest req = getRequest(id);
        enforceNotSelfApproval(req.getEmployeeId(), auth);

        if (!"MANAGER_APPROVED".equalsIgnoreCase(req.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "HR regularization requires status MANAGER_APPROVED (current: " + req.getStatus() + ")");
        }
        assertAttendanceMonthNotLocked(req.getAttendanceDate());

        Employee employee = employeeRepository.findById(req.getEmployeeId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Employee not found: " + req.getEmployeeId()));

        Attendance attendance = attendanceRepository
                .findByEmployeeIdAndAttendanceDate(employee.getId(), req.getAttendanceDate())
                .orElseGet(() -> {
                    Attendance fresh = new Attendance();
                    fresh.setEmployee(employee);
                    fresh.setShift(employee.getShift());
                    fresh.setAttendanceDate(req.getAttendanceDate());
                    return fresh;
                });

        String oldTime = "checkIn=" + attendance.getCheckInTime() + ", checkOut=" + attendance.getCheckOutTime();

        if (req.getRequestedCheckIn() != null) {
            attendance.setCheckInTime(req.getRequestedCheckIn());
        }
        if (req.getRequestedCheckOut() != null) {
            attendance.setCheckOutTime(req.getRequestedCheckOut());
        }
        attendance.setIsRegularized(true);

        // Enforce N-03 12-hour cap & recalculate working minutes/status
        calculationService.calculateStrictCheckoutMetrics(attendance, attendance.getShift());
        Attendance savedAtt = attendanceRepository.save(attendance);

        String newTime = "checkIn=" + savedAtt.getCheckInTime() + ", checkOut=" + savedAtt.getCheckOutTime();
        String actor = resolveActor(auth);
        String combinedReason = req.getReason()
                + (hrComment != null && !hrComment.isBlank() ? " | HR note: " + hrComment.trim() : "");

        req.setStatus("REGULARIZED");
        req.setHrRegularizedBy(actor);
        req.setHrRegularizedAt(LocalDateTime.now());
        req.setHrComment(hrComment != null && !hrComment.isBlank() ? hrComment.trim() : null);
        req.setUpdatedAt(LocalDateTime.now());
        TimeRegularizationRequest savedReq = regRepository.save(req);

        // Immutable Audit Trail: Old_Time, New_Time, User_ID, Reason
        auditLogRepository.save(new AuditLog(
                "ATTENDANCE_REGULARIZED",
                "Attendance",
                savedAtt.getId(),
                actor,
                "User_ID=" + actor + " | EmployeeId=" + employee.getId()
                        + " | Date=" + req.getAttendanceDate()
                        + " | Old_Time=(" + oldTime + ")"
                        + " | New_Time=(" + newTime + ")"
                        + " | Reason=" + combinedReason,
                oldTime,
                newTime
        ));

        return enrichEmployeeName(savedReq);
    }

    @Transactional
    public List<TimeRegularizationRequest> bulkAction(List<Long> ids, String action, String comment, Authentication auth) {
        if (ids == null || ids.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ids list is required");
        }
        if (action == null || action.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "action (APPROVE or REJECT) is required");
        }
        List<TimeRegularizationRequest> results = new ArrayList<>();
        for (Long id : ids) {
            if ("APPROVE".equalsIgnoreCase(action.trim())) {
                results.add(managerApprove(id, comment, auth));
            } else if ("REJECT".equalsIgnoreCase(action.trim())) {
                results.add(rejectRequest(id, comment, auth));
            } else {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported action: " + action);
            }
        }
        return results;
    }

    @Transactional(readOnly = true)
    public List<TimeRegularizationRequest> getPendingApprovalsForManager(Authentication auth) {
        List<TimeRegularizationRequest> pending = regRepository.findByStatusIgnoreCaseOrderByCreatedAtDesc("PENDING_MANAGER");
        if (pending.isEmpty()) return List.of();

        Optional<Employee> actorEmpOpt = (auth != null && auth.getName() != null)
                ? employeeRepository.findFirstByEmailIgnoreCase(auth.getName())
                : Optional.empty();
        Long selfEmpId = actorEmpOpt.map(Employee::getId).orElse(null);

        boolean isAdmin = hasAnyRole(auth, "ROLE_HR_ADMIN", "ROLE_SUPER_ADMIN");
        if (isAdmin) {
            List<TimeRegularizationRequest> filtered = pending.stream()
                    .filter(r -> selfEmpId == null || !selfEmpId.equals(r.getEmployeeId()))
                    .collect(Collectors.toList());
            return enrichEmployeeNames(filtered);
        }

        if (actorEmpOpt.isEmpty()) return List.of();
        Employee mgr = actorEmpOpt.get();
        String mgrEmail = mgr.getEmail() != null ? mgr.getEmail().trim().toLowerCase(Locale.ROOT) : "";
        String mgrCode = mgr.getEmployeeCode() != null ? mgr.getEmployeeCode().trim().toLowerCase(Locale.ROOT) : "";
        String mgrName = ManagerController.resolveFullName(mgr).toLowerCase(Locale.ROOT);

        Map<Long, Employee> empMap = loadEmployees(pending.stream().map(TimeRegularizationRequest::getEmployeeId).collect(Collectors.toSet()));
        List<TimeRegularizationRequest> teamPending = pending.stream()
                .filter(r -> !mgr.getId().equals(r.getEmployeeId()))
                .filter(r -> {
                    Employee emp = empMap.get(r.getEmployeeId());
                    return emp != null && ManagerController.isDirectReport(emp, mgrEmail, mgrCode, mgrName);
                })
                .collect(Collectors.toList());
        return enrichEmployeeNames(teamPending);
    }

    @Transactional(readOnly = true)
    public List<TimeRegularizationRequest> listRequests(String status, Long employeeId) {
        return listRequests(status, employeeId, null);
    }

    @Transactional(readOnly = true)
    public List<TimeRegularizationRequest> listRequests(String status, Long employeeId, Authentication auth) {
        Long effectiveEmployeeId = employeeId;
        if (auth != null) {
            boolean isPrivileged = auth.getAuthorities().stream()
                    .map(a -> a.getAuthority())
                    .anyMatch(r -> "ROLE_MANAGER".equals(r) || "ROLE_HR_ADMIN".equals(r) || "ROLE_SUPER_ADMIN".equals(r));
            if (!isPrivileged) {
                Optional<Employee> self = auth.getName() != null
                        ? employeeRepository.findFirstByEmailIgnoreCase(auth.getName())
                        : Optional.empty();
                if (self.isEmpty()) {
                    return List.of();
                }
                effectiveEmployeeId = self.get().getId();
            }
        }

        List<TimeRegularizationRequest> items;
        if (effectiveEmployeeId != null) {
            items = regRepository.findByEmployeeIdOrderByAttendanceDateDesc(effectiveEmployeeId);
            if (status != null && !status.isBlank()) {
                items = items.stream()
                        .filter(r -> status.trim().equalsIgnoreCase(r.getStatus()))
                        .collect(Collectors.toList());
            }
        } else if (status != null && !status.isBlank()) {
            items = regRepository.findByStatusIgnoreCaseOrderByCreatedAtDesc(status.trim());
        } else {
            items = regRepository.findAllByOrderByCreatedAtDesc();
        }
        return enrichEmployeeNames(items);
    }

    @Transactional(readOnly = true)
    public TimeRegularizationRequest getRequest(Long id) {
        TimeRegularizationRequest req = regRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Regularization request not found: " + id));
        return enrichEmployeeName(req);
    }

    private void assertAttendanceMonthNotLocked(LocalDate attendanceDate) {
        if (payrollBatchService == null || attendanceDate == null) {
            return;
        }
        String payrollMonth = YearMonth.from(attendanceDate).toString();
        if (payrollBatchService.isMonthLocked(payrollMonth)) {
            throw new StrictWorkTimeException(
                    HttpStatus.FORBIDDEN,
                    "PAYROLL_MONTH_LOCKED",
                    "Payroll batch for " + payrollMonth
                            + " is LOCKED. Modifications to salary or attendance for this month are prohibited.");
        }
    }

    private String inferMissedType(TimeRegularizationRequest payload) {
        if (payload.getRequestedCheckIn() != null && payload.getRequestedCheckOut() != null) return "BOTH";
        if (payload.getRequestedCheckOut() != null) return "CHECK_OUT";
        return "CHECK_IN";
    }

    private void enforceNotSelfApproval(Long targetEmployeeId, Authentication auth) {
        if (targetEmployeeId == null || auth == null || auth.getName() == null) return;
        employeeRepository.findFirstByEmailIgnoreCase(auth.getName()).ifPresent(self -> {
            if (targetEmployeeId.equals(self.getId())) {
                throw new StrictWorkTimeException(HttpStatus.FORBIDDEN, "SELF_APPROVAL_FORBIDDEN",
                        "You cannot approve or reject your own time regularization request");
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

    private TimeRegularizationRequest enrichEmployeeName(TimeRegularizationRequest req) {
        if (req != null && req.getEmployeeId() != null) {
            employeeRepository.findById(req.getEmployeeId())
                    .ifPresent(e -> req.setEmployeeName(ManagerController.resolveFullName(e)));
        }
        return req;
    }

    private List<TimeRegularizationRequest> enrichEmployeeNames(List<TimeRegularizationRequest> items) {
        Set<Long> ids = items.stream().map(TimeRegularizationRequest::getEmployeeId).filter(Objects::nonNull).collect(Collectors.toSet());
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