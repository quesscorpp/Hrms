package com.hrms.backend.controller;

import com.hrms.backend.entity.Employee;
import com.hrms.backend.repository.EmployeeRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/manager")
@CrossOrigin(originPatterns = "*")
public class ManagerController {

    public record TeamMemberDto(
            Long id,
            String employeeCode,
            String name,
            String department,
            String designation
    ) {}

    private final EmployeeRepository employeeRepository;

    public ManagerController(EmployeeRepository employeeRepository) {
        this.employeeRepository = employeeRepository;
    }

    @GetMapping("/team")
    @PreAuthorize("hasAnyRole('MANAGER', 'HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<List<TeamMemberDto>> getManagerTeam(Authentication auth) {
        if (auth == null || auth.getName() == null) {
            return ResponseEntity.ok(List.of());
        }

        Optional<Employee> managerOpt = employeeRepository.findFirstByEmailIgnoreCase(auth.getName());
        if (managerOpt.isEmpty()) {
            return ResponseEntity.ok(List.of());
        }

        Employee manager = managerOpt.get();
        String mgrEmail = normalize(manager.getEmail());
        String mgrCode = normalize(manager.getEmployeeCode());
        String mgrFullName = normalize(resolveFullName(manager));

        List<TeamMemberDto> team = employeeRepository.findAll().stream()
                .filter(emp -> isDirectReport(emp, mgrEmail, mgrCode, mgrFullName))
                .map(emp -> new TeamMemberDto(
                        emp.getId(),
                        emp.getEmployeeCode(),
                        resolveFullName(emp),
                        emp.getDepartment(),
                        emp.getDesignation()
                ))
                .toList();

        return ResponseEntity.ok(team);
    }

    public static boolean isDirectReport(Employee emp, String mgrEmail, String mgrCode, String mgrFullName) {
        if (emp == null || emp.getReportingManager() == null) {
            return false;
        }
        String rm = normalize(emp.getReportingManager());
        if (rm.isEmpty()) {
            return false;
        }
        return (!mgrEmail.isEmpty() && rm.equals(mgrEmail))
                || (!mgrCode.isEmpty() && rm.equals(mgrCode))
                || (!mgrFullName.isEmpty() && rm.equals(mgrFullName));
    }

    public static String resolveFullName(Employee emp) {
        if (emp == null) {
            return "";
        }
        String first = emp.getFirstName() != null ? emp.getFirstName().trim() : "";
        String last = emp.getLastName() != null ? emp.getLastName().trim() : "";
        return (first + " " + last).trim();
    }

    private static String normalize(String val) {
        return val == null ? "" : val.trim().toLowerCase(Locale.ROOT);
    }
}