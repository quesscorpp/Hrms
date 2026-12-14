package com.hrms.backend.controller;

import com.hrms.backend.dto.EmployeeDTO;
import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.Department;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.mapper.EmployeeDtoAssembler;
import com.hrms.backend.repository.DepartmentRepository;
import com.hrms.backend.service.EmployeeService;
import com.hrms.backend.service.ShiftService;

import jakarta.validation.Valid;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Tag(name = "Employees", description = "Employee onboarding, profile management, and shift assignment APIs")
@RestController
@RequestMapping("/api/v1/employees")
@CrossOrigin(originPatterns = "*")
public class EmployeeController {

    private final EmployeeService employeeService;
    private final ShiftService shiftService;
    private final EmployeeDtoAssembler dtoAssembler;
    private final DepartmentRepository departmentRepository;

    @Autowired
    public EmployeeController(EmployeeService employeeService, ShiftService shiftService,
                              EmployeeDtoAssembler dtoAssembler, DepartmentRepository departmentRepository) {
        this.employeeService = employeeService;
        this.shiftService = shiftService;
        this.dtoAssembler = dtoAssembler;
        this.departmentRepository = departmentRepository;
    }

    // Legacy constructor retained for unit tests
    public EmployeeController(EmployeeService employeeService, ShiftService shiftService,
                              EmployeeDtoAssembler dtoAssembler) {
        this(employeeService, shiftService, dtoAssembler, null);
    }

    @Operation(summary = "Create employee")
    @PostMapping
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<EmployeeDTO> createEmployee(
            @Valid @RequestBody Employee employee,
            Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(dtoAssembler.toDto(employeeService.saveEmployee(employee), authentication));
    }

    @Operation(
            summary = "Get employees (supports server-side paging for S-03)",
            description = "Returns a plain list when page/size are omitted, or {content, page, size, totalElements, totalPages} when page or size is supplied"
    )
    @GetMapping
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'FINANCE_ADMIN', 'MANAGER', 'SUPER_ADMIN')")
    public ResponseEntity<?> getAllEmployees(
            @Parameter(description = "Department name filter", example = "Engineering") @RequestParam(required = false) String department,
            @Parameter(description = "Department ID filter", example = "1") @RequestParam(required = false) Long departmentId,
            @Parameter(description = "Employment status filter", example = "ACTIVE") @RequestParam(required = false) String status,
            @Parameter(description = "Search by name, code, or email", example = "EMP001") @RequestParam(required = false) String search,
            @Parameter(description = "Zero-based page index", example = "0") @RequestParam(required = false) Integer page,
            @Parameter(description = "Page size (1..200)", example = "20") @RequestParam(required = false) Integer size,
            Authentication authentication) {

        String resolvedDepartment = department;
        if ((resolvedDepartment == null || resolvedDepartment.isBlank()) && departmentId != null && departmentRepository != null) {
            resolvedDepartment = departmentRepository.findById(departmentId)
                    .map(Department::getName)
                    .orElse("__NO_SUCH_DEPARTMENT__");
        }

        List<Employee> matched = employeeService.searchEmployees(resolvedDepartment, status, search);

        // Backward-compatible: unpaged callers receive a plain JSON array
        if (page == null && size == null) {
            return ResponseEntity.ok(dtoAssembler.toDtoList(matched, authentication));
        }

        int safePage = (page != null && page >= 0) ? page : 0;
        int safeSize = (size != null && size > 0) ? Math.min(size, 200) : 20;
        int totalElements = matched.size();
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / safeSize);

        int fromIndex = Math.min(safePage * safeSize, totalElements);
        int toIndex = Math.min(fromIndex + safeSize, totalElements);
        List<EmployeeDTO> pageContent = dtoAssembler.toDtoList(matched.subList(fromIndex, toIndex), authentication);

        Map<String, Object> paged = new LinkedHashMap<>();
        paged.put("content", pageContent);
        paged.put("page", safePage);
        paged.put("size", safeSize);
        paged.put("totalElements", totalElements);
        paged.put("totalPages", totalPages);
        return ResponseEntity.ok(paged);
    }

    @Operation(summary = "Get own profile")
    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getOwnProfile(Authentication authentication) {
        String email = authentication.getName();
        return employeeService.getEmployeeByEmail(email)
                .<ResponseEntity<?>>map(e -> ResponseEntity.ok(dtoAssembler.toDto(e, authentication)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                        "message", "No employee record is linked to this login (" + email + "). Ask HR to create one.",
                        "errorCode", "EMPLOYEE_NOT_LINKED"
                )));
    }

    @Operation(summary = "Update own profile")
    @PutMapping({"/me", "/me/profile"})
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> updateOwnProfile(
            @Valid @RequestBody Employee updates,
            Authentication authentication) {
        String email = authentication.getName();
        if (employeeService.getEmployeeByEmail(email).isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                    "message", "No employee record is linked to this login (" + email + "). Ask HR to create one.",
                    "errorCode", "EMPLOYEE_NOT_LINKED"
            ));
        }

        return ResponseEntity.ok(dtoAssembler.toDto(
                employeeService.updateSelfProfile(authentication.getName(), updates), authentication));
    }

    @Operation(summary = "Get employee by ID")
    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getEmployee(
            @PathVariable Long id,
            Authentication authentication) {
        Optional<Employee> found = employeeService.getEmployeeById(id);

        if (found.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Employee not found", "errors", Map.of()));
        }

        Employee employee = found.get();

        if (!isPrivilegedViewer(authentication)) {
            String loggedInEmail = authentication.getName();

            if (employee.getEmail() == null
                    || !employee.getEmail().equalsIgnoreCase(loggedInEmail)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of(
                                "message", "Employees can only view their own profile",
                                "errors", Map.of()));
            }
        }

        return ResponseEntity.ok(dtoAssembler.toDto(employee, authentication));
    }

    @Operation(summary = "Update employee")
    @PutMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> updateEmployee(
            @PathVariable Long id,
            @Valid @RequestBody Employee request,
            Authentication authentication) {

        Optional<Employee> found = employeeService.getEmployeeById(id);

        if (found.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Employee not found", "errors", Map.of()));
        }

        if (isAdminEditor(authentication)) {
            return ResponseEntity.ok(dtoAssembler.toDto(employeeService.updateEmployee(id, request), authentication));
        }

        Employee target = found.get();

        if (target.getEmail() == null
                || !target.getEmail().equalsIgnoreCase(authentication.getName())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of(
                            "message", "Employees can only edit their own profile",
                            "errors", Map.of()));
        }

        return ResponseEntity.ok(dtoAssembler.toDto(
                employeeService.updateSelfProfile(authentication.getName(), request), authentication));
    }

    @Operation(summary = "Get employee audit logs")
    @GetMapping("/{id}/audit-logs")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<List<AuditLog>> getEmployeeAuditLogs(@PathVariable Long id) {
        return ResponseEntity.ok(employeeService.getEmployeeAuditLogs(id));
    }

    @Operation(summary = "Assign shift")
    @PostMapping("/{id}/assign-shift")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> assignShift(
            @PathVariable Long id,
            @RequestBody Map<String, Long> payload) {

        Long shiftId = payload.get("shiftId");

        if (shiftId == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of(
                            "message", "shiftId is required in the body",
                            "errors", Map.of()));
        }

        try {
            shiftService.assignShiftToEmployee(id, shiftId);
            return ResponseEntity.ok(Map.of("message", "Shift assigned successfully"));
        } catch (Exception e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", e.getMessage(), "errors", Map.of()));
        }
    }

    @Operation(summary = "Delete employee")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<?> deleteEmployee(@PathVariable Long id, Authentication authentication) {
        employeeService.deleteEmployee(id, authentication != null ? authentication.getName() : null);
        return ResponseEntity.ok(Map.of("message", "Employee and linked login deleted successfully"));
    }

    @Operation(summary = "Deactivate employee")
    @PostMapping("/{id}/deactivate")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> deactivateEmployee(@PathVariable Long id, Authentication authentication) {
        Employee deactivated = employeeService.deactivateEmployee(id, authentication != null ? authentication.getName() : null);
        return ResponseEntity.ok(Map.of(
                "message", "Employee deactivated and login disabled",
                "employee", dtoAssembler.toDto(deactivated, authentication)
        ));
    }

    private boolean isAdminEditor(Authentication authentication) {
        if (authentication == null) return false;

        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role -> role.equals("ROLE_HR_ADMIN")
                        || role.equals("ROLE_SUPER_ADMIN"));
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