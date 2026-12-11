package com.hrms.backend.controller;

import com.hrms.backend.entity.Employee;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.service.EmployeeSalaryBreakdownService;
import com.hrms.backend.service.EmployeeSalaryBreakdownService.UpdateOverridesRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/payroll/employees")
@CrossOrigin(originPatterns = "*")
public class EmployeeSalaryController {

    private final EmployeeSalaryBreakdownService salaryBreakdownService;
    private final EmployeeRepository employeeRepository;

    public EmployeeSalaryController(
            EmployeeSalaryBreakdownService salaryBreakdownService,
            EmployeeRepository employeeRepository) {
        this.salaryBreakdownService = salaryBreakdownService;
        this.employeeRepository = employeeRepository;
    }

    @GetMapping("/{id}/salary-breakdown")
    public ResponseEntity<?> getSalaryBreakdown(@PathVariable Long id, Authentication auth) {
        if (!canViewEmployeeSalary(id, auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "You are not allowed to view this employee's salary breakdown"));
        }
        return ResponseEntity.ok(salaryBreakdownService.getSalaryBreakdown(id));
    }

    @PutMapping("/{id}/salary-overrides")
    public ResponseEntity<?> updateSalaryOverrides(
            @PathVariable Long id,
            @RequestBody UpdateOverridesRequest request,
            Authentication auth) {
        if (!isSalaryAdmin(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "Only HR_ADMIN, FINANCE_ADMIN, or SUPER_ADMIN can update salary overrides"));
        }
        String actor = (auth != null && auth.getName() != null) ? auth.getName() : "HR_ADMIN";
        return ResponseEntity.ok(salaryBreakdownService.updateSalaryOverrides(id, request, actor));
    }

    @GetMapping("/{id}/salary-audit-log")
    public ResponseEntity<?> getSalaryAuditLog(@PathVariable Long id, Authentication auth) {
        if (!canViewEmployeeSalary(id, auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "You are not allowed to view this employee's salary audit log"));
        }
        return ResponseEntity.ok(salaryBreakdownService.getSalaryAuditLog(id));
    }

    private boolean isSalaryAdmin(Authentication auth) {
        if (auth == null || auth.getAuthorities() == null) return false;
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(r -> "ROLE_HR_ADMIN".equals(r)
                        || "ROLE_FINANCE_ADMIN".equals(r)
                        || "ROLE_SUPER_ADMIN".equals(r));
    }

    private boolean canViewEmployeeSalary(Long employeeId, Authentication auth) {
        if (isSalaryAdmin(auth)) {
            return true;
        }
        if (auth == null || auth.getName() == null) {
            return false;
        }
        Optional<Employee> self = employeeRepository.findFirstByEmailIgnoreCase(auth.getName());
        return self.isPresent() && self.get().getId().equals(employeeId);
    }
}