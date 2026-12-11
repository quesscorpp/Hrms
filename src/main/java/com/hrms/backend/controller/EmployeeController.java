package com.hrms.backend.controller;

import com.hrms.backend.dto.EmployeeDTO;
import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.mapper.EmployeeDtoAssembler;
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

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;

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

    public EmployeeController(EmployeeService employeeService, ShiftService shiftService,
                              EmployeeDtoAssembler dtoAssembler) {
        this.employeeService = employeeService;
        this.shiftService = shiftService;
        this.dtoAssembler = dtoAssembler;
    }

    @Operation(
            summary = "Create employee",
            description = "Creates a new employee record with validated PAN, UAN, email, and 10-digit Indian mobile number"
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "201",
                    description = "Employee created successfully",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = EmployeeDTO.class),
                            examples = @ExampleObject(value = "{\"id\":1,\"employeeCode\":\"EMP001\",\"firstName\":\"Kiran\",\"lastName\":\"Varma\",\"fullName\":\"Kiran Varma\",\"email\":\"kiran.varma@company.com\",\"phone\":\"9876543210\",\"department\":\"Engineering\",\"designation\":\"Software Engineer\",\"status\":\"ACTIVE\",\"panNumber\":\"ABCDE1234F\",\"uanNumber\":\"100123456789\"}")
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Validation error (invalid PAN, UAN, email, mobile number, or duplicate employee code)",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = "{\"message\":\"Validation failed\",\"errors\":{\"panNumber\":[\"Invalid PAN format\"],\"phone\":[\"Invalid Indian mobile number\"]}}")
                    )
            ),
            @ApiResponse(responseCode = "403", description = "Access denied (requires HR_ADMIN or SUPER_ADMIN)")
    })
    @PostMapping
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<EmployeeDTO> createEmployee(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "New employee details",
                    required = true,
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = Employee.class),
                            examples = @ExampleObject(value = "{\"firstName\":\"Kiran\",\"lastName\":\"Varma\",\"email\":\"kiran.varma@company.com\",\"phone\":\"9876543210\",\"department\":\"Engineering\",\"designation\":\"Software Engineer\",\"joiningDate\":\"2026-01-15\",\"employmentType\":\"FULL_TIME\",\"panNumber\":\"ABCDE1234F\",\"uanNumber\":\"100123456789\",\"ifscCode\":\"SBIN0001234\"}")
                    )
            )
            @Valid @RequestBody Employee employee,
            Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(dtoAssembler.toDto(employeeService.saveEmployee(employee), authentication));
    }

    @Operation(
            summary = "Get all employees",
            description = "Retrieves employees filtered by optional department, status, or keyword; masks sensitive statutory fields for non-HR viewers"
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "List of matching employees retrieved",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = EmployeeDTO.class))
            ),
            @ApiResponse(responseCode = "403", description = "Insufficient permissions to list employees")
    })
    @GetMapping
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'FINANCE_ADMIN', 'MANAGER', 'SUPER_ADMIN')")
    public List<EmployeeDTO> getAllEmployees(
            @Parameter(description = "Department filter", example = "Engineering") @RequestParam(required = false) String department,
            @Parameter(description = "Employment status filter", example = "ACTIVE") @RequestParam(required = false) String status,
            @Parameter(description = "Search by name, code, or email", example = "EMP001") @RequestParam(required = false) String search,
            Authentication authentication) {
        return dtoAssembler.toDtoList(employeeService.searchEmployees(department, status, search), authentication);
    }

    @Operation(
            summary = "Get own profile",
            description = "Retrieves the authenticated employee's own unmasked profile"
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Own employee profile retrieved",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = EmployeeDTO.class))
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "Employee profile not found for authenticated user",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = "{\"message\":\"No employee record is linked to this login (user@company.com). Ask HR to create one.\",\"errorCode\":\"EMPLOYEE_NOT_LINKED\"}")
                    )
            )
    })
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

    @Operation(
            summary = "Update own profile",
            description = "Updates allowed self-service contact fields for the authenticated employee"
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Profile updated successfully",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = EmployeeDTO.class))
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Invalid contact field format",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = "{\"message\":\"Validation failed\",\"errors\":{\"phone\":[\"Invalid Indian mobile number\"]}}")
                    )
            ),
            @ApiResponse(responseCode = "404", description = "Employee profile not found")
    })
    @PutMapping({"/me", "/me/profile"})
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> updateOwnProfile(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "Self-service contact updates",
                    required = true,
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = "{\"phone\":\"9123456789\",\"address\":\"Hyderabad, Telangana\",\"emergencyContactName\":\"Suresh Varma\",\"emergencyContactPhone\":\"9876543211\"}")
                    )
            )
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

    @Operation(
            summary = "Get employee by ID",
            description = "Retrieves employee details by ID (regular employees may only view their own record)"
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Employee details retrieved",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = EmployeeDTO.class))
            ),
            @ApiResponse(responseCode = "403", description = "Employees can only view their own profile"),
            @ApiResponse(responseCode = "404", description = "Employee not found")
    })
    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getEmployee(
            @Parameter(description = "Employee ID", example = "1") @PathVariable Long id,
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

    @Operation(
            summary = "Update employee",
            description = "Updates employee details by ID (full edit for HR/SUPER_ADMIN, self-service edit for own profile)"
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Employee updated successfully",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = EmployeeDTO.class))
            ),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "403", description = "Employees can only edit their own profile"),
            @ApiResponse(responseCode = "404", description = "Employee not found")
    })
    @PutMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> updateEmployee(
            @Parameter(description = "Employee ID", example = "1") @PathVariable Long id,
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

    @Operation(
            summary = "Get employee audit logs",
            description = "Retrieves change audit history for a specific employee"
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Audit logs retrieved",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AuditLog.class))
            ),
            @ApiResponse(responseCode = "403", description = "Access denied (requires HR_ADMIN or SUPER_ADMIN)")
    })
    @GetMapping("/{id}/audit-logs")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<List<AuditLog>> getEmployeeAuditLogs(
            @Parameter(description = "Employee ID", example = "1") @PathVariable Long id) {
        return ResponseEntity.ok(employeeService.getEmployeeAuditLogs(id));
    }

    @Operation(
            summary = "Assign shift",
            description = "Assigns a work shift to an employee"
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Shift assigned successfully",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = "{\"message\":\"Shift assigned successfully\"}")
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Missing shiftId or invalid employee/shift ID",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = "{\"message\":\"shiftId is required in the body\",\"errors\":{}}")
                    )
            )
    })
    @PostMapping("/{id}/assign-shift")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> assignShift(
            @Parameter(description = "Employee ID", example = "1") @PathVariable Long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "Shift assignment payload",
                    required = true,
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = "{\"shiftId\":1}")
                    )
            )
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

    @Operation(summary = "Delete employee", description = "SUPER_ADMIN only. Deletes an employee and linked login if no attendance, leave, payroll history or direct reports exist.")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<?> deleteEmployee(@PathVariable Long id, Authentication authentication) {
        employeeService.deleteEmployee(id, authentication != null ? authentication.getName() : null);
        return ResponseEntity.ok(Map.of("message", "Employee and linked login deleted successfully"));
    }

    @Operation(summary = "Deactivate employee", description = "Marks employee INACTIVE and disables the linked login.")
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