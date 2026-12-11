package com.hrms.backend.controller;

import com.hrms.backend.dto.UserCreationDto;
import com.hrms.backend.entity.Role;
import com.hrms.backend.entity.User;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.RoleRepository;
import com.hrms.backend.service.UserService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class UserController {

    private final UserService userService;
    private final EmployeeRepository employeeRepository;
    private final RoleRepository roleRepository;

    public UserController(UserService userService,
                          EmployeeRepository employeeRepository,
                          RoleRepository roleRepository) {
        this.userService = userService;
        this.employeeRepository = employeeRepository;
        this.roleRepository = roleRepository;
    }

    @GetMapping("/roles")
    public ResponseEntity<List<Role>> getRoles() {
        return ResponseEntity.ok(userService.getAllRoles());
    }

    @PostMapping("/users")
    public ResponseEntity<?> createUser(@RequestBody UserCreationDto dto) {
        try {
            String email = dto.getEmail() != null ? dto.getEmail().trim() : "";
            if (dto.getRoleId() != null) {
                String roleName = roleRepository.findById(dto.getRoleId())
                        .map(Role::getName)
                        .orElse("");
                if (("EMPLOYEE".equalsIgnoreCase(roleName) || "MANAGER".equalsIgnoreCase(roleName))
                        && (email.isEmpty() || employeeRepository.findFirstByEmailIgnoreCase(email).isEmpty())) {
                    return ResponseEntity.badRequest().body(Map.of(
                            "message", "No employee with this email. Create the employee first.",
                            "errors", Map.of("email", List.of("No matching employee"))
                    ));
                }
            }

            User createdUser = userService.createUserWithRole(dto);

            Map<String, Object> response = new HashMap<>();
            response.put("message", "User created successfully");
            response.put("userId", createdUser.getId());
            response.put("email", createdUser.getEmail());
            response.put("fullName", createdUser.getFullName());

            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage(), "errors", Map.of()));
        }
    }
}