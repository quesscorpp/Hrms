package com.hrms.backend.controller;

import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Holiday;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.entity.User;
import com.hrms.backend.repository.OrganizationRepository;
import com.hrms.backend.repository.UserRepository;
import com.hrms.backend.service.EmployeeService;
import com.hrms.backend.service.HolidayService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/holidays")
@CrossOrigin(originPatterns = "*")
public class HolidayController {

    private final HolidayService holidayService;
    private final EmployeeService employeeService;
    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;

    public HolidayController(HolidayService holidayService,
                             EmployeeService employeeService,
                             UserRepository userRepository,
                             OrganizationRepository organizationRepository) {
        this.holidayService = holidayService;
        this.employeeService = employeeService;
        this.userRepository = userRepository;
        this.organizationRepository = organizationRepository;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> createHoliday(
            @RequestParam(required = false) Long organizationId,
            @RequestBody Holiday holiday,
            Authentication authentication) {

        try {
            Long resolvedOrgId = resolveAndAuthorizeOrgId(organizationId, authentication);
            Holiday savedHoliday = holidayService.createHoliday(resolvedOrgId, holiday);
            return ResponseEntity.status(HttpStatus.CREATED).body(savedHoliday);
        } catch (ResponseStatusException e) {
            return errorResponse(e);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getHolidays(
            @RequestParam(required = false) Long organizationId,
            @RequestParam(required = false) Integer year,
            Authentication authentication) {

        try {
            Long resolvedOrgId = resolveAndAuthorizeOrgId(organizationId, authentication);
            List<Holiday> holidays = holidayService.getActiveHolidaysByOrganization(resolvedOrgId);

            if (year != null) {
                holidays = holidays.stream()
                        .filter(h -> h.getHolidayDate() != null && h.getHolidayDate().getYear() == year)
                        .toList();
            }

            return ResponseEntity.ok(holidays);
        } catch (ResponseStatusException e) {
            return errorResponse(e);
        }
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getHolidayById(@PathVariable Long id, Authentication authentication) {
        try {
            Holiday holiday = holidayService.getHolidayById(id);
            if (!isSuperAdmin(authentication)) {
                if (isHrAdmin(authentication)) {
                    Optional<Long> ownOrgId = resolveUserOrEmployeeOrgId(authentication);
                    if (ownOrgId.isPresent()
                            && (holiday.getOrganization() == null
                                || !ownOrgId.get().equals(holiday.getOrganization().getId()))) {
                        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                                .body(Map.of("message", "HR admins can only view holidays of their own organization"));
                    }
                } else {
                    Long userOrgId = getLoggedInUserOrgId(authentication);
                    if (holiday.getOrganization() == null || !holiday.getOrganization().getId().equals(userOrgId)) {
                        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                                .body(Map.of("message", "Employees can only view holidays of their own organization"));
                    }
                }
            }
            return ResponseEntity.ok(holiday);
        } catch (ResponseStatusException e) {
            return errorResponse(e);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", e.getMessage()));
        }
    }

    @GetMapping("/active")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getActiveHolidays(
            @RequestParam(required = false) Long organizationId,
            @RequestParam(required = false) Integer year,
            Authentication authentication) {

        return getHolidays(organizationId, year, authentication);
    }

    @GetMapping("/range")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getHolidaysBetweenDates(
            @RequestParam(required = false) Long organizationId,
            @RequestParam LocalDate startDate,
            @RequestParam LocalDate endDate,
            Authentication authentication) {

        try {
            Long resolvedOrgId = resolveAndAuthorizeOrgId(organizationId, authentication);
            return ResponseEntity.ok(
                    holidayService.getHolidaysBetweenDates(resolvedOrgId, startDate, endDate));
        } catch (ResponseStatusException e) {
            return errorResponse(e);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> updateHoliday(
            @PathVariable Long id,
            @RequestBody Holiday holiday) {

        try {
            return ResponseEntity.ok(holidayService.updateHoliday(id, holiday));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", e.getMessage()));
        }
    }

    @PatchMapping("/{id}/deactivate")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> deactivateHoliday(@PathVariable Long id) {
        try {
            holidayService.deactivateHoliday(id);
            return ResponseEntity.ok(Map.of("message", "Holiday deactivated successfully"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", e.getMessage()));
        }
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> deleteHoliday(@PathVariable Long id) {
        try {
            holidayService.deleteHoliday(id);
            return ResponseEntity.ok(Map.of("message", "Holiday deleted successfully"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", e.getMessage()));
        }
    }

    private Long resolveAndAuthorizeOrgId(Long requestedOrgId, Authentication authentication) {
        if (authentication == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }

        if (isSuperAdmin(authentication)) {
            if (requestedOrgId != null) {
                return requestedOrgId;
            }
            return resolveUserOrEmployeeOrgId(authentication)
                    .or(this::findDefaultOrganizationId)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "No organization found. Create an organization or specify organizationId."));
        }

        if (isHrAdmin(authentication)) {
            Optional<Long> ownOrgId = resolveUserOrEmployeeOrgId(authentication);
            if (ownOrgId.isPresent()) {
                if (requestedOrgId != null && !requestedOrgId.equals(ownOrgId.get())) {
                    throw new ResponseStatusException(
                            HttpStatus.FORBIDDEN,
                            "HR admins can only access holidays of their own organization");
                }
                return ownOrgId.get();
            }
            if (requestedOrgId != null) {
                return requestedOrgId;
            }
            return findDefaultOrganizationId()
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "No organization found. Create an organization or specify organizationId."));
        }

        Long userOrgId = getLoggedInUserOrgId(authentication);
        if (requestedOrgId != null && !requestedOrgId.equals(userOrgId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Employees can only view holidays of their own organization");
        }
        return userOrgId;
    }

    private Long getLoggedInUserOrgId(Authentication authentication) {
        if (authentication == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        return resolveUserOrEmployeeOrgId(authentication)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "No organization or employee record linked to this login"));
    }

    private Optional<Long> resolveUserOrEmployeeOrgId(Authentication authentication) {
        if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
            return Optional.empty();
        }
        String trimmedEmail = authentication.getName().trim();

        Optional<Long> userOrgId = userRepository.findByEmailIgnoreCase(trimmedEmail)
                .map(User::getOrganization)
                .map(Organization::getId);
        if (userOrgId.isPresent()) {
            return userOrgId;
        }

        return employeeService.getEmployeeByEmail(trimmedEmail)
                .map(Employee::getOrganization)
                .map(Organization::getId);
    }

    private Optional<Long> findDefaultOrganizationId() {
        return organizationRepository.findFirstByOrderByIdAsc()
                .map(Organization::getId);
    }

    private boolean isSuperAdmin(Authentication authentication) {
        return hasRole(authentication, "ROLE_SUPER_ADMIN");
    }

    private boolean isHrAdmin(Authentication authentication) {
        return hasRole(authentication, "ROLE_HR_ADMIN");
    }

    private boolean hasRole(Authentication authentication, String role) {
        if (authentication == null) return false;
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role::equals);
    }

    private ResponseEntity<?> errorResponse(ResponseStatusException e) {
        String message = e.getReason() != null ? e.getReason() : "Request failed";
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("message", message));
    }
}