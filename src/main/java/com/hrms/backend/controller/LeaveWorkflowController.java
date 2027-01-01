package com.hrms.backend.controller;

import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Holiday;
import com.hrms.backend.entity.LeaveBalance;
import com.hrms.backend.entity.LeavePolicy;
import com.hrms.backend.entity.LeaveRequest;
import com.hrms.backend.entity.User;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.HolidayRepository;
import com.hrms.backend.repository.LeaveBalanceRepository;
import com.hrms.backend.repository.LeavePolicyRepository;
import com.hrms.backend.repository.LeaveRequestRepository;
import com.hrms.backend.repository.UserRepository;
import com.hrms.backend.service.AuditTrailService;
import com.hrms.backend.service.EmailNotificationService;
import com.hrms.backend.service.TeamCalendarService;
import com.hrms.backend.service.TeamProjectService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/leaves")
@CrossOrigin(originPatterns = "*")
public class LeaveWorkflowController {

    private final LeaveRequestRepository leaveRequestRepository;
    private final LeaveBalanceRepository leaveBalanceRepository;
    private final LeavePolicyRepository leavePolicyRepository;
    private final AuditTrailService auditTrailService;
    private final UserRepository userRepository;
    private final EmployeeRepository employeeRepository;
    private final HolidayRepository holidayRepository;
    private final EmailNotificationService emailService;
    private final S3Presigner s3Presigner;
    private final String bucketName;
    private final String storageType;
    private final TeamCalendarService teamCalendarService;

    public LeaveWorkflowController(LeaveRequestRepository leaveRequestRepository,
                                   LeaveBalanceRepository leaveBalanceRepository,
                                   LeavePolicyRepository leavePolicyRepository,
                                   AuditTrailService auditTrailService,
                                   UserRepository userRepository,
                                   EmployeeRepository employeeRepository,
                                   HolidayRepository holidayRepository,
                                   EmailNotificationService emailService,
                                   S3Presigner s3Presigner,
                                   String bucketName,
                                   String storageType) {
        this(leaveRequestRepository, leaveBalanceRepository, leavePolicyRepository, auditTrailService,
                userRepository, employeeRepository, holidayRepository, emailService, s3Presigner,
                bucketName, storageType, null);
    }

    @Autowired
    public LeaveWorkflowController(LeaveRequestRepository leaveRequestRepository,
                                   LeaveBalanceRepository leaveBalanceRepository,
                                   LeavePolicyRepository leavePolicyRepository,
                                   AuditTrailService auditTrailService,
                                   UserRepository userRepository,
                                   EmployeeRepository employeeRepository,
                                   HolidayRepository holidayRepository,
                                   EmailNotificationService emailService,
                                   S3Presigner s3Presigner,
                                   @Value("${aws.s3.bucket-name:local-test-bucket}") String bucketName,
                                   @Value("${app.storage.type:local}") String storageType,
                                   TeamCalendarService teamCalendarService) {
        this.leaveRequestRepository = leaveRequestRepository;
        this.leaveBalanceRepository = leaveBalanceRepository;
        this.leavePolicyRepository = leavePolicyRepository;
        this.auditTrailService = auditTrailService;
        this.userRepository = userRepository;
        this.employeeRepository = employeeRepository;
        this.holidayRepository = holidayRepository;
        this.emailService = emailService;
        this.s3Presigner = s3Presigner;
        this.bucketName = bucketName;
        this.storageType = storageType;
        this.teamCalendarService = teamCalendarService;
    }

    private Optional<String> getRoleName(Authentication auth) {
        if (auth == null || auth.getName() == null) return Optional.empty();
        return userRepository.findByEmailIgnoreCase(auth.getName().trim())
                .map(User::getRole)
                .map(r -> r.getName());
    }

    private Optional<Employee> getLoggedInEmployee(Authentication auth) {
        if (auth == null || auth.getName() == null || auth.getName().isBlank()) return Optional.empty();
        return employeeRepository.findFirstByEmailIgnoreCase(auth.getName().trim());
    }

    private boolean isOwnLeave(LeaveRequest leave, Authentication auth) {
        if (leave == null || leave.getEmployeeId() == null) return false;
        return getLoggedInEmployee(auth)
                .map(emp -> leave.getEmployeeId().equals(emp.getId()))
                .orElse(false);
    }

    private Optional<String> getTargetEmployeeRole(Long employeeId) {
        if (employeeId == null) return Optional.empty();
        return employeeRepository.findById(employeeId)
                .map(Employee::getEmail)
                .filter(e -> e != null && !e.isBlank())
                .flatMap(email -> userRepository.findByEmailIgnoreCase(email.trim()))
                .map(User::getRole)
                .map(r -> r.getName());
    }

    private boolean isManagerOrAdminRole(String role) {
        return "MANAGER".equals(role) || "HR_ADMIN".equals(role) || "SUPER_ADMIN".equals(role);
    }

    private boolean canApproveOrReject(Authentication auth) {
        return getRoleName(auth)
                .map(role -> "SUPER_ADMIN".equals(role) || "HR_ADMIN".equals(role) || "MANAGER".equals(role))
                .orElse(false);
    }

    private boolean isAdminViewer(Authentication auth) {
        return getRoleName(auth)
                .map(role -> "SUPER_ADMIN".equals(role) || "HR_ADMIN".equals(role) || "FINANCE_ADMIN".equals(role))
                .orElse(false);
    }

    private boolean isHrOrSuperAdmin(Authentication auth) {
        return getRoleName(auth)
                .map(role -> "SUPER_ADMIN".equals(role) || "HR_ADMIN".equals(role))
                .orElse(false);
    }

    private boolean isManagerOnly(Authentication auth) {
        return getRoleName(auth)
                .map("MANAGER"::equals)
                .orElse(false);
    }

    private Set<Long> getDirectReportEmployeeIds(Authentication auth) {
        if (auth == null || auth.getName() == null) return Set.of();
        Optional<Employee> managerOpt = employeeRepository.findFirstByEmailIgnoreCase(auth.getName().trim());
        if (managerOpt.isEmpty()) return Set.of();

        Employee manager = managerOpt.get();
        String mgrEmail = normalize(manager.getEmail());
        String mgrCode = normalize(manager.getEmployeeCode());
        String mgrFullName = normalize(ManagerController.resolveFullName(manager));

        return employeeRepository.findAll().stream()
                .filter(emp -> !emp.getId().equals(manager.getId()))
                .filter(emp -> ManagerController.isDirectReport(emp, mgrEmail, mgrCode, mgrFullName))
                .map(Employee::getId)
                .collect(Collectors.toSet());
    }

    private boolean isEmployeeInManagerTeam(Long employeeId, Authentication auth) {
        if (employeeId == null) return false;
        return getDirectReportEmployeeIds(auth).contains(employeeId);
    }

    private Map<String, Object> snapshotLeave(LeaveRequest leave, LeaveBalance balance) {
        Map<String, Object> map = new HashMap<>();
        map.put("id", leave.getId());
        map.put("employeeId", leave.getEmployeeId());
        map.put("leaveType", leave.getLeaveType());
        map.put("startDate", leave.getStartDate() != null ? leave.getStartDate().toString() : null);
        map.put("endDate", leave.getEndDate() != null ? leave.getEndDate().toString() : null);
        map.put("totalDays", leave.getTotalDays());
        map.put("status", leave.getStatus());
        map.put("managerComment", leave.getManagerComment());
        map.put("actionedBy", leave.getActionedBy());
        if (balance != null) {
            map.put("usedLeaves", balance.getUsedLeaves());
            map.put("remainingBalance", balance.getRemainingBalance());
        }
        return map;
    }

    private List<LeaveRequest> enrichLeaveList(List<LeaveRequest> leaves) {
        if (leaves == null || leaves.isEmpty()) return leaves;
        Set<Long> empIds = leaves.stream()
                .map(LeaveRequest::getEmployeeId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (empIds.isEmpty()) return leaves;

        Map<Long, Employee> empMap = employeeRepository.findAllById(empIds).stream()
                .collect(Collectors.toMap(Employee::getId, Function.identity(), (a, b) -> a));

        for (LeaveRequest lr : leaves) {
            Employee emp = empMap.get(lr.getEmployeeId());
            if (emp != null) {
                lr.setEmployeeName(TeamProjectService.resolveEmployeeDisplayName(emp));
                lr.setEmployeeCode(emp.getEmployeeCode());
            }
        }
        return leaves;
    }

    private LeaveRequest enrichLeave(LeaveRequest leave) {
        if (leave != null && leave.getEmployeeId() != null) {
            employeeRepository.findById(leave.getEmployeeId()).ifPresent(emp -> {
                leave.setEmployeeName(ManagerController.resolveFullName(emp));
                leave.setEmployeeCode(emp.getEmployeeCode());
            });
        }
        return leave;
    }

    @PostMapping
    public ResponseEntity<?> applyForLeave(@RequestBody LeaveRequest req, Authentication auth) {
        if (req.getEmployeeId() == null && auth != null) {
            employeeRepository.findFirstByEmailIgnoreCase(auth.getName())
                    .ifPresent(emp -> req.setEmployeeId(emp.getId()));
        }

        if (req.getEmployeeId() == null || req.getLeaveType() == null || req.getStartDate() == null || req.getEndDate() == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "employeeId, leaveType, startDate, and endDate are required", "errors", Map.of()));
        }
        if (req.getEndDate().isBefore(req.getStartDate())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "End date cannot be earlier than start date", "errors", Map.of()));
        }

        String normalizedType = req.getLeaveType().trim().toUpperCase(Locale.ROOT);
        boolean requiresAttachment = leavePolicyRepository.findByLeaveTypeIgnoreCase(normalizedType)
                .map(LeavePolicy::getRequiresAttachment)
                .orElse(false);
        if (requiresAttachment && (req.getAttachmentUrl() == null || req.getAttachmentUrl().isBlank())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "A medical certificate is required for this leave type", "errors", Map.of()));
        }

        double days = countNonHolidayDays(req.getEmployeeId(), req.getStartDate(), req.getEndDate());
        if (days <= 0) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Selected leave dates fall entirely on company holidays", "errors", Map.of()));
        }

        req.setTotalDays(days);
        req.setLeaveType(normalizedType);
        req.setStatus("PENDING");

        LeaveRequest saved = leaveRequestRepository.save(req);

        auditTrailService.recordMutation(
                "LEAVE_APPLIED",
                "LeaveRequest",
                saved.getId(),
                null,
                snapshotLeave(saved, null),
                "Applied for " + saved.getTotalDays() + " days of " + saved.getLeaveType() + " for employeeId=" + saved.getEmployeeId()
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(enrichLeave(saved));
    }

    @GetMapping
    public ResponseEntity<List<LeaveRequest>> getAllLeaves(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) Long deptId,
            @RequestParam(required = false) Long teamId,
            @RequestParam(required = false) Long projectId,
            Authentication auth) {

        List<LeaveRequest> results = (status != null && !status.isEmpty())
                ? leaveRequestRepository.findByStatusOrderByCreatedAtDesc(status.toUpperCase(Locale.ROOT))
                : leaveRequestRepository.findAll();

        if (auth != null) {
            if (isManagerOnly(auth)) {
                Set<Long> visibleIds = new HashSet<>(getDirectReportEmployeeIds(auth));
                if (teamCalendarService != null) {
                    visibleIds.addAll(teamCalendarService.getManagerTeamEmployeeIds(auth));
                }
                results = results.stream()
                        .filter(lr -> lr.getEmployeeId() != null && visibleIds.contains(lr.getEmployeeId()))
                        .collect(Collectors.toList());
            } else if (!isAdminViewer(auth)) {
                Optional<Employee> self = employeeRepository.findFirstByEmailIgnoreCase(auth.getName());
                if (self.isEmpty()) {
                    return ResponseEntity.ok(List.of());
                }
                Long selfId = self.get().getId();
                results = results.stream()
                        .filter(lr -> selfId.equals(lr.getEmployeeId()))
                        .collect(Collectors.toList());
            }
        }

        Long effectiveDeptId = deptId != null ? deptId : departmentId;
        if (teamCalendarService != null && (effectiveDeptId != null || teamId != null || projectId != null)) {
            Set<Long> matchedIds = teamCalendarService.resolveFilteredEmployeeIds(effectiveDeptId, teamId, projectId);
            results = results.stream()
                    .filter(lr -> lr.getEmployeeId() != null && matchedIds.contains(lr.getEmployeeId()))
                    .collect(Collectors.toList());
        }

        return ResponseEntity.ok(enrichLeaveList(results));
    }

    @GetMapping("/pending-approvals")
    public ResponseEntity<List<LeaveRequest>> getPendingApprovals(Authentication auth) {
        if (!canApproveOrReject(auth)) {
            return ResponseEntity.ok(List.of());
        }

        Long selfEmployeeId = getLoggedInEmployee(auth).map(Employee::getId).orElse(null);
        List<LeaveRequest> pending = leaveRequestRepository.findByStatusOrderByCreatedAtDesc("PENDING");

        if (isHrOrSuperAdmin(auth)) {
            List<LeaveRequest> approvable = pending.stream()
                    .filter(lr -> selfEmployeeId == null || !selfEmployeeId.equals(lr.getEmployeeId()))
                    .collect(Collectors.toList());
            return ResponseEntity.ok(enrichLeaveList(approvable));
        }

        Set<Long> teamIds = getDirectReportEmployeeIds(auth);
        List<LeaveRequest> approvable = pending.stream()
                .filter(lr -> lr.getEmployeeId() != null)
                .filter(lr -> selfEmployeeId == null || !selfEmployeeId.equals(lr.getEmployeeId()))
                .filter(lr -> teamIds.contains(lr.getEmployeeId()))
                .filter(lr -> getTargetEmployeeRole(lr.getEmployeeId()).map(r -> !isManagerOrAdminRole(r)).orElse(true))
                .collect(Collectors.toList());
        return ResponseEntity.ok(enrichLeaveList(approvable));
    }

    @GetMapping("/team/approved")
    public ResponseEntity<List> getTeamApprovedLeaves(
            @RequestParam(required = false) Long managerId,
            Authentication auth) {
        if (!canApproveOrReject(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        Set<Long> teamIds;
        if (managerId != null && isHrOrSuperAdmin(auth)) {
            Employee mgr = employeeRepository.findById(managerId).orElse(null);
            if (mgr == null) {
                return ResponseEntity.ok(List.of());
            }
            String mgrEmail = normalize(mgr.getEmail());
            String mgrCode = normalize(mgr.getEmployeeCode());
            String mgrFullName = normalize(ManagerController.resolveFullName(mgr));
            teamIds = employeeRepository.findAll().stream()
                    .filter(emp -> !emp.getId().equals(mgr.getId()))
                    .filter(emp -> ManagerController.isDirectReport(emp, mgrEmail, mgrCode, mgrFullName))
                    .map(Employee::getId)
                    .collect(Collectors.toSet());
        } else {
            teamIds = getDirectReportEmployeeIds(auth);
        }

        if (teamIds.isEmpty()) {
            return ResponseEntity.ok(List.of());
        }

        List<LeaveRequest> approved = leaveRequestRepository.findByStatusOrderByCreatedAtDesc("APPROVED")
                .stream()
                .filter(lr -> lr.getEmployeeId() != null && teamIds.contains(lr.getEmployeeId()))
                .collect(Collectors.toList());

        enrichLeaveList(approved);

        List response = new ArrayList<>();
        for (LeaveRequest lr : approved) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", lr.getId());
            item.put("employeeId", lr.getEmployeeId());
            item.put("employeeName", lr.getEmployeeName());
            item.put("leaveType", lr.getLeaveType());
            item.put("startDate", lr.getStartDate());
            item.put("endDate", lr.getEndDate());
            response.add(item);
        }

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}/attachment")
    public ResponseEntity<?> getLeaveAttachment(@PathVariable Long id, Authentication auth) {
        LeaveRequest leave = leaveRequestRepository.findById(id).orElse(null);
        if (leave == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Leave request not found", "errors", Map.of()));
        }

        if (auth != null && !isAdminViewer(auth)) {
            if (isManagerOnly(auth)) {
                if (!isEmployeeInManagerTeam(leave.getEmployeeId(), auth)) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN)
                            .body(Map.of("message", "This employee does not report to you", "errors", Map.of()));
                }
            } else {
                Optional<Employee> self = employeeRepository.findFirstByEmailIgnoreCase(auth.getName());
                if (self.isEmpty() || !self.get().getId().equals(leave.getEmployeeId())) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN)
                            .body(Map.of("message", "Access denied to this leave attachment", "errors", Map.of()));
                }
            }
        }

        String rawUrl = leave.getAttachmentUrl();
        if (rawUrl == null || rawUrl.isBlank()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "No attachment found for this leave request", "errors", Map.of()));
        }

        String resolvedUrl = resolveDownloadUrl(rawUrl.trim());
        return ResponseEntity.ok(Map.of("url", resolvedUrl));
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<?> approveLeave(@PathVariable Long id,
                                          @RequestBody(required = false) Map<String, String> body,
                                          Authentication auth) {
        if (!canApproveOrReject(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "Only Managers, HR Admin, or Super Admin can approve leaves", "errors", Map.of()));
        }

        LeaveRequest leave = leaveRequestRepository.findById(id).orElse(null);
        if (leave == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Leave request not found", "errors", Map.of()));
        }
        if (isOwnLeave(leave, auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "You cannot approve or reject your own leave", "errors", Map.of()));
        }
        if (isManagerOnly(auth)) {
            if (getTargetEmployeeRole(leave.getEmployeeId()).map(this::isManagerOrAdminRole).orElse(false)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("message", "Manager or Admin leaves must be approved by HR_ADMIN or SUPER_ADMIN", "errors", Map.of()));
            }
            if (!isEmployeeInManagerTeam(leave.getEmployeeId(), auth)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("message", "This employee does not report to you", "errors", Map.of()));
            }
        }
        if ("APPROVED".equals(leave.getStatus())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Leave request is already approved", "errors", Map.of()));
        }

        int year = leave.getStartDate().getYear();
        LeaveBalance balance = null;
        if (!"UNPAID".equalsIgnoreCase(leave.getLeaveType())) {
            balance = leaveBalanceRepository
                    .findByEmployeeIdAndLeaveTypeIgnoreCaseAndYear(leave.getEmployeeId(), leave.getLeaveType(), year)
                    .orElse(null);

            if (balance == null || balance.getRemainingBalance() < leave.getTotalDays()) {
                return ResponseEntity.badRequest()
                        .body(Map.of("message", "Insufficient leave balance for " + leave.getLeaveType(), "errors", Map.of()));
            }
        }

        Map<String, Object> oldSnapshot = snapshotLeave(leave, balance);

        LeaveBalance updatedBalance = null;
        if (balance != null) {
            balance.setUsedLeaves(balance.getUsedLeaves() + leave.getTotalDays());
            balance.setRemainingBalance(balance.getRemainingBalance() - leave.getTotalDays());
            updatedBalance = leaveBalanceRepository.save(balance);
        }

        String comment = (body != null) ? body.get("comment") : "Approved";
        String actor = (auth != null) ? auth.getName() : "SYSTEM";

        leave.setStatus("APPROVED");
        leave.setManagerComment(comment);
        leave.setActionedBy(actor);
        LeaveRequest updated = leaveRequestRepository.save(leave);

        Map<String, Object> newSnapshot = snapshotLeave(updated, updatedBalance);

        auditTrailService.recordMutation(
                "LEAVE_APPROVED",
                "LeaveRequest",
                leave.getId(),
                oldSnapshot,
                newSnapshot,
                "Approved " + leave.getTotalDays() + " days of " + leave.getLeaveType() + " for employeeId=" + leave.getEmployeeId()
        );

        emailService.sendLeaveStatusEmail(
                leave.getEmployeeId(), leave.getLeaveType(),
                leave.getStartDate().toString(), leave.getEndDate().toString(), "APPROVED", comment
        );

        return ResponseEntity.ok(enrichLeave(updated));
    }

    @PostMapping("/{id}/reject")
    public ResponseEntity<?> rejectLeave(@PathVariable Long id,
                                         @RequestBody(required = false) Map<String, String> body,
                                         Authentication auth) {
        if (!canApproveOrReject(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "Only Managers, HR Admin, or Super Admin can reject leaves", "errors", Map.of()));
        }

        LeaveRequest leave = leaveRequestRepository.findById(id).orElse(null);
        if (leave == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Leave request not found", "errors", Map.of()));
        }
        if (isOwnLeave(leave, auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "You cannot approve or reject your own leave", "errors", Map.of()));
        }
        if (isManagerOnly(auth)) {
            if (getTargetEmployeeRole(leave.getEmployeeId()).map(this::isManagerOrAdminRole).orElse(false)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("message", "Manager or Admin leaves must be actioned by HR_ADMIN or SUPER_ADMIN", "errors", Map.of()));
            }
            if (!isEmployeeInManagerTeam(leave.getEmployeeId(), auth)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("message", "This employee does not report to you", "errors", Map.of()));
            }
        }
        if ("REJECTED".equals(leave.getStatus())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Leave request is already rejected", "errors", Map.of()));
        }

        int year = leave.getStartDate().getYear();
        LeaveBalance balance = null;
        if ("APPROVED".equals(leave.getStatus()) && !"UNPAID".equalsIgnoreCase(leave.getLeaveType())) {
            balance = leaveBalanceRepository
                    .findByEmployeeIdAndLeaveTypeIgnoreCaseAndYear(leave.getEmployeeId(), leave.getLeaveType(), year)
                    .orElse(null);
        }

        Map<String, Object> oldSnapshot = snapshotLeave(leave, balance);

        LeaveBalance updatedBalance = null;
        if (balance != null) {
            balance.setUsedLeaves(Math.max(0.0, balance.getUsedLeaves() - leave.getTotalDays()));
            balance.setRemainingBalance(balance.getRemainingBalance() + leave.getTotalDays());
            updatedBalance = leaveBalanceRepository.save(balance);
        }

        String comment = (body != null) ? body.get("comment") : "Rejected";
        String actor = (auth != null) ? auth.getName() : "SYSTEM";

        leave.setStatus("REJECTED");
        leave.setManagerComment(comment);
        leave.setActionedBy(actor);
        LeaveRequest updated = leaveRequestRepository.save(leave);

        Map<String, Object> newSnapshot = snapshotLeave(updated, updatedBalance);

        auditTrailService.recordMutation(
                "LEAVE_REJECTED",
                "LeaveRequest",
                leave.getId(),
                oldSnapshot,
                newSnapshot,
                "Rejected " + leave.getTotalDays() + " days of " + leave.getLeaveType() + " for employeeId=" + leave.getEmployeeId()
        );

        emailService.sendLeaveStatusEmail(
                leave.getEmployeeId(), leave.getLeaveType(),
                leave.getStartDate().toString(), leave.getEndDate().toString(), "REJECTED", comment
        );

        return ResponseEntity.ok(enrichLeave(updated));
    }

    private String resolveDownloadUrl(String rawUrl) {
        if ("local".equalsIgnoreCase(storageType) || s3Presigner == null) {
            return rawUrl;
        }
        try {
            String key = rawUrl;
            if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
                String path = URI.create(rawUrl).getPath();
                key = path != null && path.startsWith("/") ? path.substring(1) : path;
            }
            if (key == null || key.isBlank()) {
                return rawUrl;
            }
            GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                    .bucket(bucketName)
                    .key(key)
                    .build();
            GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
                    .signatureDuration(Duration.ofMinutes(15))
                    .getObjectRequest(getObjectRequest)
                    .build();
            return s3Presigner.presignGetObject(presignRequest).url().toString();
        } catch (Exception ignored) {
            return rawUrl;
        }
    }

    private double countNonHolidayDays(Long employeeId, LocalDate startDate, LocalDate endDate) {
        Set<LocalDate> holidayDates = new HashSet<>();
        employeeRepository.findById(employeeId).ifPresent(emp -> {
            if (emp.getOrganization() != null && emp.getOrganization().getId() != null) {
                List<Holiday> holidays = holidayRepository
                        .findByOrganization_IdAndHolidayDateBetweenAndActiveTrue(
                                emp.getOrganization().getId(), startDate, endDate);
                for (Holiday h : holidays) {
                    if (h.getHolidayDate() != null) {
                        holidayDates.add(h.getHolidayDate());
                    }
                }
            }
        });

        double count = 0.0;
        for (LocalDate d = startDate; !d.isAfter(endDate); d = d.plusDays(1)) {
            if (!holidayDates.contains(d)) {
                count += 1.0;
            }
        }
        return count;
    }

    private String normalize(String val) {
        return val == null ? "" : val.trim().toLowerCase(Locale.ROOT);
    }
}