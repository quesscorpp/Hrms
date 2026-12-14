package com.hrms.backend.controller;

import com.hrms.backend.entity.LeaveBalance;
import com.hrms.backend.entity.LeavePolicy;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.LeaveBalanceRepository;
import com.hrms.backend.repository.LeavePolicyRepository;
import com.hrms.backend.repository.UserRepository;
import com.hrms.backend.service.AuditTrailService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@CrossOrigin(originPatterns = "*")
public class LeavePolicyController {

    private final LeavePolicyRepository policyRepository;
    private final LeaveBalanceRepository balanceRepository;
    private final EmployeeRepository employeeRepository;
    private final UserRepository userRepository;
    private final AuditTrailService auditTrailService;

    public LeavePolicyController(LeavePolicyRepository policyRepository,
                                 LeaveBalanceRepository balanceRepository,
                                 EmployeeRepository employeeRepository,
                                 UserRepository userRepository,
                                 AuditTrailService auditTrailService) {
        this.policyRepository = policyRepository;
        this.balanceRepository = balanceRepository;
        this.employeeRepository = employeeRepository;
        this.userRepository = userRepository;
        this.auditTrailService = auditTrailService;
    }

    private boolean isAdmin(Authentication auth) {
        if (auth == null) return false;

        boolean hasAuthority = auth.getAuthorities() != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_SUPER_ADMIN".equals(a.getAuthority())
                        || "ROLE_HR_ADMIN".equals(a.getAuthority()));
        if (hasAuthority) return true;

        return userRepository.findByEmail(auth.getName())
                .map(u -> u.getRole() != null &&
                        ("SUPER_ADMIN".equals(u.getRole().getName()) || "HR_ADMIN".equals(u.getRole().getName())))
                .orElse(false);
    }

    private Map<String, Object> snapshotPolicy(LeavePolicy policy) {
        Map<String, Object> map = new HashMap<>();
        map.put("id", policy.getId());
        map.put("leaveType", policy.getLeaveType());
        map.put("code", policy.getCode());
        map.put("annualQuota", policy.getAnnualQuota());
        map.put("carryForwardAllowed", policy.getCarryForwardAllowed());
        map.put("maxCarryForwardDays", policy.getMaxCarryForwardDays());
        map.put("requiresAttachment", policy.getRequiresAttachment());
        map.put("paid", policy.getPaid());
        return map;
    }

    @PostMapping("/leave/policies")
    public ResponseEntity<?> createPolicy(@RequestBody LeavePolicy policy, Authentication auth) {
        if (!isAdmin(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "Only HR Admin or Super Admin can create leave policies", "errors", Map.of()));
        }
        if (policy.getLeaveType() == null || policy.getLeaveType().trim().isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "leaveType is required", "errors", Map.of("name", List.of("Leave type name is required"))));
        }
        if (policy.getAnnualQuota() == null || policy.getAnnualQuota() < 0) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "annualQuota must be 0 or greater", "errors", Map.of("totalDays", List.of("Must be 0 or greater"))));
        }

        String normalizedType = policy.getLeaveType().trim().toUpperCase(Locale.ROOT);
        if (policyRepository.existsByLeaveTypeIgnoreCase(normalizedType)) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Leave policy already exists for type: " + normalizedType, "errors", Map.of()));
        }

        policy.setId(null);
        policy.setLeaveType(normalizedType);
        if (policy.getCode() != null && !policy.getCode().isBlank()) {
            policy.setCode(policy.getCode().trim().toUpperCase(Locale.ROOT));
        }
        if (policy.getCarryForwardAllowed() == null) policy.setCarryForwardAllowed(false);
        if (policy.getMaxCarryForwardDays() == null) policy.setMaxCarryForwardDays(0);
        if (policy.getRequiresAttachment() == null) policy.setRequiresAttachment(false);
        if (policy.getPaid() == null) policy.setPaid(true);

        LeavePolicy saved = policyRepository.save(policy);

        auditTrailService.recordMutation(
                "LEAVE_POLICY_CREATED",
                "LeavePolicy",
                saved.getId(),
                null,
                snapshotPolicy(saved),
                "Created leave policy '" + saved.getLeaveType() + "' with annual quota " + saved.getAnnualQuota()
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/leave/policies")
    public ResponseEntity<List<LeavePolicy>> getAllPolicies() {
        return ResponseEntity.ok(policyRepository.findAll());
    }

    @PutMapping("/leave/policies/{id}")
    public ResponseEntity<?> updatePolicy(@PathVariable Long id,
                                          @RequestBody LeavePolicy body,
                                          Authentication auth) {
        if (!isAdmin(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "Only HR Admin or Super Admin can edit leave policies", "errors", Map.of()));
        }

        LeavePolicy existing = policyRepository.findById(id).orElse(null);
        if (existing == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Leave policy not found", "errors", Map.of()));
        }

        if (body.getLeaveType() == null || body.getLeaveType().trim().isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "leaveType is required", "errors", Map.of("name", List.of("Leave type name is required"))));
        }
        if (body.getAnnualQuota() == null || body.getAnnualQuota() < 0) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "annualQuota must be 0 or greater", "errors", Map.of("totalDays", List.of("Must be 0 or greater"))));
        }

        String normalizedType = body.getLeaveType().trim().toUpperCase(Locale.ROOT);
        if (policyRepository.existsByLeaveTypeIgnoreCaseAndIdNot(normalizedType, id)) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Leave policy already exists for type: " + normalizedType, "errors", Map.of()));
        }

        Map<String, Object> oldSnapshot = snapshotPolicy(existing);

        existing.setLeaveType(normalizedType);
        existing.setAnnualQuota(body.getAnnualQuota());
        if (body.getCode() != null && !body.getCode().isBlank()) {
            existing.setCode(body.getCode().trim().toUpperCase(Locale.ROOT));
        }
        if (body.getCarryForwardAllowed() != null) existing.setCarryForwardAllowed(body.getCarryForwardAllowed());
        if (body.getMaxCarryForwardDays() != null) existing.setMaxCarryForwardDays(body.getMaxCarryForwardDays());
        if (body.getRequiresAttachment() != null) existing.setRequiresAttachment(body.getRequiresAttachment());
        if (body.getPaid() != null) existing.setPaid(body.getPaid());

        LeavePolicy updated = policyRepository.save(existing);

        auditTrailService.recordMutation(
                "LEAVE_POLICY_UPDATED",
                "LeavePolicy",
                updated.getId(),
                oldSnapshot,
                snapshotPolicy(updated),
                "Updated leave policy '" + updated.getLeaveType() + "'"
        );

        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/leave/policies/{id}")
    public ResponseEntity<?> deletePolicy(@PathVariable Long id, Authentication auth) {
        if (!isAdmin(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "Only HR Admin or Super Admin can delete leave policies", "errors", Map.of()));
        }

        LeavePolicy existing = policyRepository.findById(id).orElse(null);
        if (existing == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Leave policy not found", "errors", Map.of()));
        }

        boolean inUse = balanceRepository.existsByLeaveTypeIgnoreCase(existing.getLeaveType())
                || (existing.getCode() != null && balanceRepository.existsByLeaveTypeIgnoreCase(existing.getCode()));
        if (inUse) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Cannot delete leave policy because employee balances already use this leave type", "errors", Map.of()));
        }

        Map<String, Object> oldSnapshot = snapshotPolicy(existing);
        policyRepository.deleteById(id);

        auditTrailService.recordMutation(
                "LEAVE_POLICY_DELETED",
                "LeavePolicy",
                id,
                oldSnapshot,
                null,
                "Deleted leave policy '" + existing.getLeaveType() + "'"
        );

        return ResponseEntity.ok(Map.of("message", "Leave policy deleted"));
    }

    @GetMapping("/employees/{id}/leave-balances")
    public ResponseEntity<?> getEmployeeLeaveBalances(
            @PathVariable Long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate joiningDate) {

        if (!employeeRepository.existsById(id)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Employee not found", "errors", Map.of()));
        }

        int currentYear = LocalDate.now().getYear();
        List<LeaveBalance> existingBalances = balanceRepository.findByEmployeeIdAndYear(id, currentYear);

        if (!existingBalances.isEmpty()) {
            return ResponseEntity.ok(existingBalances);
        }

        LocalDate effectiveJoinDate = (joiningDate != null) ? joiningDate : LocalDate.of(currentYear, 1, 1);
        int remainingMonthsInYear = (effectiveJoinDate.getYear() == currentYear)
                ? (12 - effectiveJoinDate.getMonthValue() + 1)
                : 12;

        List<LeavePolicy> policies = policyRepository.findAll();
        List<LeaveBalance> createdBalances = new ArrayList<>();

        for (LeavePolicy policy : policies) {
            double proratedQuota = Math.round(((policy.getAnnualQuota() / 12.0) * remainingMonthsInYear) * 2.0) / 2.0;

            LeaveBalance lb = new LeaveBalance();
            lb.setEmployeeId(id);
            lb.setLeaveType(policy.getLeaveType());
            lb.setYear(currentYear);
            lb.setTotalAllocated(proratedQuota);
            lb.setUsedLeaves(0.0);
            lb.setRemainingBalance(proratedQuota);
            createdBalances.add(balanceRepository.save(lb));
        }

        return ResponseEntity.ok(createdBalances);
    }
}