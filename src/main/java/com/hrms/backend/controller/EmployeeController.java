package com.hrms.backend.controller;

import com.hrms.backend.dto.EmployeeDTO;            // S-FE1 (Srilekha)
import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.mapper.EmployeeDtoAssembler; // S-FE1 (Srilekha)
import com.hrms.backend.service.EmployeeService;
import com.hrms.backend.service.ShiftService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/employees")
@CrossOrigin(originPatterns = "*")
public class EmployeeController {

    private final EmployeeService employeeService;
    private final ShiftService shiftService;
    // S-FE1 (Srilekha): turns Employee entities into EmployeeDTO and masks sensitive fields for non-HR viewers
    private final EmployeeDtoAssembler dtoAssembler;

    public EmployeeController(EmployeeService employeeService, ShiftService shiftService,
                              EmployeeDtoAssembler dtoAssembler) {
        this.employeeService = employeeService;
        this.shiftService = shiftService;
        this.dtoAssembler = dtoAssembler; // S-FE1 (Srilekha)
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    // S-FE1 (Srilekha): returns EmployeeDTO (was Employee). Only HR/SUPER_ADMIN can create, so it is the full view.
    public ResponseEntity<EmployeeDTO> createEmployee(@RequestBody Employee employee, Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(dtoAssembler.toDto(employeeService.saveEmployee(employee), authentication));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'FINANCE_ADMIN', 'MANAGER', 'SUPER_ADMIN')")
    // S-FE1 (Srilekha): returns List<EmployeeDTO> (was List<Employee>); MANAGER / FINANCE_ADMIN get masked rows.
    public List<EmployeeDTO> getAllEmployees(
            @RequestParam(required = false) String department,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String search,
            Authentication authentication) {
        return dtoAssembler.toDtoList(employeeService.searchEmployees(department, status, search), authentication);
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    // S-FE1 (Srilekha): own record is never masked (assembler compares the e-mail)
    public ResponseEntity<EmployeeDTO> getOwnProfile(Authentication authentication) {
        return employeeService.getEmployeeByEmail(authentication.getName())
                .map(e -> ResponseEntity.ok(dtoAssembler.toDto(e, authentication)))
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping({"/me", "/me/profile"})
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> updateOwnProfile(
            @RequestBody Employee updates,
            Authentication authentication) {
        if (employeeService.getEmployeeByEmail(authentication.getName()).isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Employee profile not found", "errors", Map.of()));
        }
        // S-FE1 (Srilekha): DTO in the response; masked placeholders in the request are dropped in EmployeeServiceImpl
        return ResponseEntity.ok(dtoAssembler.toDto(
                employeeService.updateSelfProfile(authentication.getName(), updates), authentication));
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getEmployee(@PathVariable Long id, Authentication authentication) {
        Optional<Employee> found = employeeService.getEmployeeById(id);
        if (found.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Employee not found", "errors", Map.of()));
        }
        Employee employee = found.get();

        if (!isPrivilegedViewer(authentication)) {
            String loggedInEmail = authentication.getName();
            if (employee.getEmail() == null || !employee.getEmail().equalsIgnoreCase(loggedInEmail)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("message", "Employees can only view their own profile", "errors", Map.of()));
            }
        }
        // S-FE1 (Srilekha): was ResponseEntity.ok(employee) - now DTO, masked unless HR/SUPER_ADMIN or own record
        return ResponseEntity.ok(dtoAssembler.toDto(employee, authentication));
    }

    @PutMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> updateEmployee(
            @PathVariable Long id,
            @RequestBody Employee request,
            Authentication authentication) {
        Optional<Employee> found = employeeService.getEmployeeById(id);
        if (found.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Employee not found", "errors", Map.of()));
        }

        if (isAdminEditor(authentication)) {
            // S-FE1 (Srilekha): DTO in the response
            return ResponseEntity.ok(dtoAssembler.toDto(employeeService.updateEmployee(id, request), authentication));
        }

        Employee target = found.get();
        if (target.getEmail() == null || !target.getEmail().equalsIgnoreCase(authentication.getName())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "Employees can only edit their own profile", "errors", Map.of()));
        }
        // S-FE1 (Srilekha): DTO in the response
        return ResponseEntity.ok(dtoAssembler.toDto(
                employeeService.updateSelfProfile(authentication.getName(), request), authentication));
    }

    @GetMapping("/{id}/audit-logs")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<List<AuditLog>> getEmployeeAuditLogs(@PathVariable Long id) {
        return ResponseEntity.ok(employeeService.getEmployeeAuditLogs(id));
    }

    @PostMapping("/{id}/assign-shift")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> assignShift(@PathVariable Long id, @RequestBody Map<String, Long> payload) {
        Long shiftId = payload.get("shiftId");
        if (shiftId == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "shiftId is required in the body", "errors", Map.of()));
        }
        try {
            shiftService.assignShiftToEmployee(id, shiftId);
            return ResponseEntity.ok(Map.of("message", "Shift assigned successfully"));
        } catch (Exception e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", e.getMessage(), "errors", Map.of()));
        }
    }

    private boolean isAdminEditor(Authentication authentication) {
        if (authentication == null) return false;
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role -> role.equals("ROLE_HR_ADMIN") || role.equals("ROLE_SUPER_ADMIN"));
    }

    private boolean isPrivilegedViewer(Authentication authentication) {
        if (authentication == null) return false;
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role -> role.equals("ROLE_HR_ADMIN")
                        || role.equals("ROLE_SUPER_ADMIN")
                        || role.equals("ROLE_FINANCE_ADMIN")
                        || role.equals("ROLE_MANAGER"));
    }
}