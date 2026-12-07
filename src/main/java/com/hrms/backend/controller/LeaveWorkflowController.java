package com.hrms.backend.controller;

import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Holiday;
import com.hrms.backend.entity.LeaveBalance;
import com.hrms.backend.entity.LeaveRequest;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.HolidayRepository;
import com.hrms.backend.repository.LeaveBalanceRepository;
import com.hrms.backend.repository.LeaveRequestRepository;
import com.hrms.backend.repository.UserRepository;
import com.hrms.backend.service.EmailNotificationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/leaves")
@CrossOrigin(originPatterns = "*")
public class LeaveWorkflowController {

    private final LeaveRequestRepository leaveRequestRepository;
    private final LeaveBalanceRepository leaveBalanceRepository;
    private final AuditLogRepository auditLogRepository;
    private final UserRepository userRepository;
    private final EmployeeRepository employeeRepository;
    private final HolidayRepository holidayRepository;
    private final EmailNotificationService emailService;

    public LeaveWorkflowController(LeaveRequestRepository leaveRequestRepository,
                                   LeaveBalanceRepository leaveBalanceRepository,
                                   AuditLogRepository auditLogRepository,
                                   UserRepository userRepository,
                                   EmployeeRepository employeeRepository,
                                   HolidayRepository holidayRepository,
                                   EmailNotificationService emailService) {
        this.leaveRequestRepository = leaveRequestRepository;
        this.leaveBalanceRepository = leaveBalanceRepository;
        this.auditLogRepository = auditLogRepository;
        this.userRepository = userRepository;
        this.employeeRepository = employeeRepository;
        this.holidayRepository = holidayRepository;
        this.emailService = emailService;
    }

    private boolean canApproveOrReject(Authentication auth) {
        if (auth == null) return false;
        return userRepository.findByEmail(auth.getName())
                .map(u -> u.getRole() != null && (
                        "SUPER_ADMIN".equals(u.getRole().getName()) ||
                        "HR_ADMIN".equals(u.getRole().getName()) ||
                        "MANAGER".equals(u.getRole().getName())
                )).orElse(false);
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

        double days = countNonHolidayDays(req.getEmployeeId(), req.getStartDate(), req.getEndDate());
        if (days <= 0) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Selected leave dates fall entirely on company holidays", "errors", Map.of()));
        }

        req.setTotalDays(days);
        req.setLeaveType(req.getLeaveType().trim().toUpperCase(Locale.ROOT));
        req.setStatus("PENDING");

        LeaveRequest saved = leaveRequestRepository.save(req);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping
    public ResponseEntity<List<LeaveRequest>> getAllLeaves(
            @RequestParam(required = false) String status,
            Authentication auth) {

        List<LeaveRequest> results = (status != null && !status.isEmpty())
                ? leaveRequestRepository.findByStatusOrderByCreatedAtDesc(status.toUpperCase(Locale.ROOT))
                : leaveRequestRepository.findAll();

        if (auth != null && !canApproveOrReject(auth)) {
            Optional<Employee> self = employeeRepository.findFirstByEmailIgnoreCase(auth.getName());
            if (self.isEmpty()) {
                return ResponseEntity.ok(List.of());
            }
            Long selfId = self.get().getId();
            results = results.stream()
                    .filter(lr -> selfId.equals(lr.getEmployeeId()))
                    .toList();
        }

        return ResponseEntity.ok(results);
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
        if ("APPROVED".equals(leave.getStatus())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Leave request is already approved", "errors", Map.of()));
        }

        int year = leave.getStartDate().getYear();
        if (!"UNPAID".equalsIgnoreCase(leave.getLeaveType())) {
            LeaveBalance balance = leaveBalanceRepository
                    .findByEmployeeIdAndLeaveTypeIgnoreCaseAndYear(leave.getEmployeeId(), leave.getLeaveType(), year)
                    .orElse(null);

            if (balance == null || balance.getRemainingBalance() < leave.getTotalDays()) {
                return ResponseEntity.badRequest()
                        .body(Map.of("message", "Insufficient leave balance for " + leave.getLeaveType(), "errors", Map.of()));
            }

            balance.setUsedLeaves(balance.getUsedLeaves() + leave.getTotalDays());
            balance.setRemainingBalance(balance.getRemainingBalance() - leave.getTotalDays());
            leaveBalanceRepository.save(balance);
        }

        String comment = (body != null) ? body.get("comment") : "Approved";
        String actor = (auth != null) ? auth.getName() : "SYSTEM";

        leave.setStatus("APPROVED");
        leave.setManagerComment(comment);
        leave.setActionedBy(actor);
        LeaveRequest updated = leaveRequestRepository.save(leave);

        auditLogRepository.save(new AuditLog(
                "LEAVE_APPROVED", "LeaveRequest", leave.getId(), actor,
                "Approved " + leave.getTotalDays() + " days of " + leave.getLeaveType() + " for employeeId=" + leave.getEmployeeId()
        ));

        emailService.sendLeaveStatusEmail(
                leave.getEmployeeId(), leave.getLeaveType(),
                leave.getStartDate().toString(), leave.getEndDate().toString(), "APPROVED", comment
        );

        return ResponseEntity.ok(updated);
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
        if ("REJECTED".equals(leave.getStatus())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Leave request is already rejected", "errors", Map.of()));
        }

        if ("APPROVED".equals(leave.getStatus()) && !"UNPAID".equalsIgnoreCase(leave.getLeaveType())) {
            int year = leave.getStartDate().getYear();
            leaveBalanceRepository
                    .findByEmployeeIdAndLeaveTypeIgnoreCaseAndYear(leave.getEmployeeId(), leave.getLeaveType(), year)
                    .ifPresent(balance -> {
                        balance.setUsedLeaves(Math.max(0.0, balance.getUsedLeaves() - leave.getTotalDays()));
                        balance.setRemainingBalance(balance.getRemainingBalance() + leave.getTotalDays());
                        leaveBalanceRepository.save(balance);
                    });
        }

        String comment = (body != null) ? body.get("comment") : "Rejected";
        String actor = (auth != null) ? auth.getName() : "SYSTEM";

        leave.setStatus("REJECTED");
        leave.setManagerComment(comment);
        leave.setActionedBy(actor);
        LeaveRequest updated = leaveRequestRepository.save(leave);

        auditLogRepository.save(new AuditLog(
                "LEAVE_REJECTED", "LeaveRequest", leave.getId(), actor,
                "Rejected " + leave.getTotalDays() + " days of " + leave.getLeaveType() + " for employeeId=" + leave.getEmployeeId()
        ));

        emailService.sendLeaveStatusEmail(
                leave.getEmployeeId(), leave.getLeaveType(),
                leave.getStartDate().toString(), leave.getEndDate().toString(), "REJECTED", comment
        );

        return ResponseEntity.ok(updated);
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
}