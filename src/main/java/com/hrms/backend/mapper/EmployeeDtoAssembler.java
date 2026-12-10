package com.hrms.backend.mapper;

import com.hrms.backend.dto.EmployeeDTO;
import com.hrms.backend.entity.Employee;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/**
 * S-FE1: decides who sees the full record.
 *
 *   HR_ADMIN, SUPER_ADMIN            -> full
 *   the employee's own record        -> full (needed for the profile edit page)
 *   anybody else (MANAGER, FINANCE_ADMIN, EMPLOYEE viewing a peer) -> masked
 *
 * To let FINANCE_ADMIN see bank details, add "ROLE_FINANCE_ADMIN" to FULL_ACCESS_ROLES.
 */
@Component
public class EmployeeDtoAssembler {

    private static final Set<String> FULL_ACCESS_ROLES = Set.of("ROLE_HR_ADMIN", "ROLE_SUPER_ADMIN");

    private final EmployeeMapper mapper;

    public EmployeeDtoAssembler(EmployeeMapper mapper) {
        this.mapper = mapper;
    }

    public EmployeeDTO toDto(Employee employee, Authentication authentication) {
        if (employee == null) return null;
        return canSeeFullRecord(employee, authentication)
                ? mapper.toFullDto(employee)
                : mapper.toMaskedDto(employee);
    }

    public List<EmployeeDTO> toDtoList(List<Employee> employees, Authentication authentication) {
        return employees.stream().map(e -> toDto(e, authentication)).toList();
    }

    boolean canSeeFullRecord(Employee employee, Authentication authentication) {
        if (authentication == null) return false;
        boolean hr = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(FULL_ACCESS_ROLES::contains);
        if (hr) return true;
        String email = employee.getEmail();
        return email != null && email.equalsIgnoreCase(authentication.getName());
    }
}
