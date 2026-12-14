package com.hrms.backend.service;

import com.hrms.backend.audit.Audit;
import com.hrms.backend.controller.ManagerController;
import com.hrms.backend.entity.*;
import com.hrms.backend.exception.FieldValidationException;
import com.hrms.backend.repository.*;
import com.hrms.backend.security.SensitiveDataEncryptor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.Period;
import java.util.*;
import java.util.regex.Pattern;

@Service
public class EmployeeServiceImpl implements EmployeeService {

    private static final String AUDIT_ENTITY_TYPE = "Employee";
    private static final Pattern PAN_PATTERN = Pattern.compile("^[A-Z]{5}[0-9]{4}[A-Z]$");
    private static final Pattern TWELVE_DIGIT_PATTERN = Pattern.compile("^[0-9]{12}$");
    private static final Pattern MOBILE_PATTERN = Pattern.compile("^[6-9][0-9]{9}$");
    private static final Pattern IFSC_PATTERN = Pattern.compile("^[A-Z]{4}0[A-Z0-9]{6}$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final EmployeeRepository employeeRepository;
    private final OrganizationRepository organizationRepository;
    private final AuditLogRepository auditLogRepository;
    private final LeavePolicyRepository leavePolicyRepository;
    private final LeaveBalanceRepository leaveBalanceRepository;
    private final AttendanceRepository attendanceRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final PayrollRepository payrollRepository;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;

    public EmployeeServiceImpl(
            EmployeeRepository employeeRepository,
            OrganizationRepository organizationRepository,
            AuditLogRepository auditLogRepository,
            LeavePolicyRepository leavePolicyRepository,
            LeaveBalanceRepository leaveBalanceRepository,
            AttendanceRepository attendanceRepository,
            LeaveRequestRepository leaveRequestRepository,
            PayrollRepository payrollRepository,
            UserRepository userRepository,
            RoleRepository roleRepository,
            PasswordEncoder passwordEncoder) {
        this.employeeRepository = employeeRepository;
        this.organizationRepository = organizationRepository;
        this.auditLogRepository = auditLogRepository;
        this.leavePolicyRepository = leavePolicyRepository;
        this.leaveBalanceRepository = leaveBalanceRepository;
        this.attendanceRepository = attendanceRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.payrollRepository = payrollRepository;
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    @Audit(entityType = AUDIT_ENTITY_TYPE)
    public Employee saveEmployee(Employee employee) {
        normalizeOptionalFields(employee);
        validateEmployeeFields(employee, true, null);

        employee.setEmployeeCode(resolveEmployeeCode(employee.getEmployeeCode()));
        employee.setOrganization(resolveOrganization(employee.getOrganization()));

        if (employee.getStatus() == null || employee.getStatus().isBlank()) {
            employee.setStatus("ACTIVE");
        }

        Employee saved = employeeRepository.save(employee);
        seedDefaultLeaveBalances(saved);
        createLinkedLoginIfRequested(employee, saved);

        recordAudit("EMPLOYEE_CREATED", saved.getId(), "Created employee " + saved.getEmployeeCode(), null, snapshot(saved));
        return saved;
    }

    private void createLinkedLoginIfRequested(Employee request, Employee saved) {
        boolean shouldCreate = Boolean.TRUE.equals(request.getCreateLogin())
                || (request.getTemporaryPassword() != null && !request.getTemporaryPassword().isBlank());
        if (!shouldCreate) {
            return;
        }
        if (request.getTemporaryPassword() == null || request.getTemporaryPassword().isBlank()) {
            throw new FieldValidationException(
                    "Validation failed",
                    Map.of("temporaryPassword", List.of("Temporary password is required when creating a login")));
        }
        if (userRepository.findByEmailIgnoreCase(saved.getEmail()).isPresent()) {
            throw new FieldValidationException(
                    "Validation failed",
                    Map.of("email", List.of("A login account with this email already exists")));
        }

        String requestedRole = (request.getLoginRole() == null || request.getLoginRole().isBlank())
                ? "EMPLOYEE"
                : request.getLoginRole().trim().toUpperCase(Locale.ROOT);
        Role role = roleRepository.findByName(requestedRole)
                .orElseThrow(() -> new FieldValidationException(
                        "Validation failed",
                        Map.of("role", List.of("Invalid role: " + requestedRole))));

        User user = new User();
        user.setEmail(saved.getEmail());
        user.setPassword(passwordEncoder.encode(request.getTemporaryPassword()));
        user.setFullName(ManagerController.resolveFullName(saved));
        user.setRole(role);
        user.setOrganization(saved.getOrganization());
        user.setActive(!"INACTIVE".equalsIgnoreCase(saved.getStatus()) && !"TERMINATED".equalsIgnoreCase(saved.getStatus()));
        userRepository.save(user);
    }

    private void seedDefaultLeaveBalances(Employee employee) {
        if (employee == null || employee.getId() == null) {
            return;
        }
        int currentYear = LocalDate.now().getYear();
        List<LeavePolicy> policies = leavePolicyRepository.findAll();

        if (!policies.isEmpty()) {
            for (LeavePolicy policy : policies) {
                if (policy.getLeaveType() == null || policy.getLeaveType().isBlank()) {
                    continue;
                }
                double quota = policy.getAnnualQuota() != null ? Math.max(0.0, policy.getAnnualQuota().doubleValue()) : 0.0;
                createBalanceIfMissing(employee.getId(), policy.getLeaveType().trim().toUpperCase(Locale.ROOT), currentYear, quota);
            }
            return;
        }

        createBalanceIfMissing(employee.getId(), "CASUAL", currentYear, 12.0);
        createBalanceIfMissing(employee.getId(), "SICK", currentYear, 10.0);
        createBalanceIfMissing(employee.getId(), "EARNED", currentYear, 15.0);
    }

    private void createBalanceIfMissing(Long employeeId, String leaveType, int year, double quota) {
        if (leaveBalanceRepository.findByEmployeeIdAndLeaveTypeIgnoreCaseAndYear(employeeId, leaveType, year).isPresent()) {
            return;
        }
        LeaveBalance balance = new LeaveBalance();
        balance.setEmployeeId(employeeId);
        balance.setLeaveType(leaveType);
        balance.setYear(year);
        balance.setTotalAllocated(quota);
        balance.setUsedLeaves(0.0);
        balance.setRemainingBalance(quota);
        leaveBalanceRepository.save(balance);
    }

    @Override
    public List<Employee> getAllEmployees() {
        return employeeRepository.findAll();
    }

    @Override
    public List<Employee> searchEmployees(String department, String status, String search) {
        String deptFilter = normalize(department);
        String statusFilter = normalize(status);
        String query = normalize(search);

        return employeeRepository.findAll().stream()
                .filter(e -> deptFilter == null || deptFilter.equals(normalize(e.getDepartment())))
                .filter(e -> statusFilter == null || statusFilter.equals(normalize(e.getStatus())))
                .filter(e -> query == null || matchesSearch(e, query))
                .toList();
    }

    @Override
    public Optional<Employee> getEmployeeById(Long id) {
        return employeeRepository.findById(id);
    }

    @Override
    public Optional<Employee> getEmployeeByEmail(String email) {
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }
        return employeeRepository.findFirstByEmailIgnoreCase(email.trim());
    }

    @Override
    @Transactional
    @Audit(entityType = AUDIT_ENTITY_TYPE)
    public Employee updateEmployee(Long id, Employee updates) {
        Employee existing = employeeRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Employee not found: " + id));

        normalizeOptionalFields(updates);
        dropMaskedPlaceholders(updates);

        // Item F.3: employeeCode is immutable after creation
        if (updates.getEmployeeCode() != null
                && existing.getEmployeeCode() != null
                && !updates.getEmployeeCode().equalsIgnoreCase(existing.getEmployeeCode())) {
            throw new FieldValidationException(
                    "Employee code cannot be changed after creation",
                    Map.of("employeeCode", List.of("Employee code cannot be edited after creation")));
        }

        validateEmployeeFields(updates, false, existing);

        String before = snapshot(existing);
        String oldEmail = existing.getEmail();

        // Item G.4: Sync linked User email if employee email changes
        if (updates.getEmail() != null && oldEmail != null && !updates.getEmail().equalsIgnoreCase(oldEmail)) {
            Optional<User> conflictingUser = userRepository.findByEmailIgnoreCase(updates.getEmail());
            Optional<User> currentLinkedUser = userRepository.findByEmailIgnoreCase(oldEmail);
            if (conflictingUser.isPresent()
                    && (currentLinkedUser.isEmpty() || !conflictingUser.get().getId().equals(currentLinkedUser.get().getId()))) {
                throw new FieldValidationException(
                        "Email is already assigned to another login",
                        Map.of("email", List.of("Email is already assigned to another login account")));
            }
            if (currentLinkedUser.isPresent()) {
                User linked = currentLinkedUser.get();
                linked.setEmail(updates.getEmail());
                userRepository.save(linked);
            }
            existing.setEmail(updates.getEmail());
        } else if (updates.getEmail() != null) {
            existing.setEmail(updates.getEmail());
        }

        if (updates.getFirstName() != null) existing.setFirstName(updates.getFirstName());
        if (updates.getLastName() != null) existing.setLastName(updates.getLastName());
        if (updates.getPhone() != null) existing.setPhone(updates.getPhone());
        if (updates.getDateOfBirth() != null) existing.setDateOfBirth(updates.getDateOfBirth());
        if (updates.getGender() != null) existing.setGender(updates.getGender());
        if (updates.getAddress() != null) existing.setAddress(updates.getAddress());
        if (updates.getEmergencyContactName() != null) existing.setEmergencyContactName(updates.getEmergencyContactName());
        if (updates.getEmergencyContactPhone() != null) existing.setEmergencyContactPhone(updates.getEmergencyContactPhone());
        if (updates.getEmergencyContactRelation() != null) existing.setEmergencyContactRelation(updates.getEmergencyContactRelation());
        if (updates.getDepartment() != null) existing.setDepartment(updates.getDepartment());
        if (updates.getDesignation() != null) existing.setDesignation(updates.getDesignation());
        if (updates.getStatus() != null) existing.setStatus(updates.getStatus());
        if (updates.getJoiningDate() != null) existing.setJoiningDate(updates.getJoiningDate());
        if (updates.getEmploymentType() != null) existing.setEmploymentType(updates.getEmploymentType());
        if (updates.getReportingManager() != null) existing.setReportingManager(updates.getReportingManager());
        if (updates.getState() != null) existing.setState(updates.getState());
        if (updates.getPanNumber() != null) existing.setPanNumber(updates.getPanNumber());
        if (updates.getAadhaarNumber() != null) existing.setAadhaarNumber(updates.getAadhaarNumber());
        if (updates.getUanNumber() != null) existing.setUanNumber(updates.getUanNumber());
        if (updates.getPfNumber() != null) existing.setPfNumber(updates.getPfNumber());
        if (updates.getEsiNumber() != null) existing.setEsiNumber(updates.getEsiNumber());
        if (updates.getBankName() != null) existing.setBankName(updates.getBankName());
        if (updates.getAccountHolderName() != null) existing.setAccountHolderName(updates.getAccountHolderName());
        if (updates.getBankAccountNumber() != null) existing.setBankAccountNumber(updates.getBankAccountNumber());
        if (updates.getIfscCode() != null) existing.setIfscCode(updates.getIfscCode());
        if (updates.getResumeS3Url() != null) existing.setResumeS3Url(updates.getResumeS3Url());
        if (existing.getOrganization() == null) {
            existing.setOrganization(resolveOrganization(updates.getOrganization()));
        }

        // Item F.2: Sync User active state with INACTIVE / TERMINATED / ACTIVE status
        if (existing.getEmail() != null) {
            userRepository.findByEmailIgnoreCase(existing.getEmail()).ifPresent(linked -> {
                linked.setFullName(ManagerController.resolveFullName(existing));
                if ("INACTIVE".equalsIgnoreCase(existing.getStatus()) || "TERMINATED".equalsIgnoreCase(existing.getStatus())) {
                    linked.setActive(false);
                } else if ("ACTIVE".equalsIgnoreCase(existing.getStatus())) {
                    linked.setActive(true);
                }
                userRepository.save(linked);
            });
        }

        Employee saved = employeeRepository.save(existing);
        recordAudit("EMPLOYEE_UPDATED", saved.getId(), "Updated employee " + saved.getEmployeeCode(), before, snapshot(saved));
        return saved;
    }

    @Override
    @Transactional
    @Audit(entityType = AUDIT_ENTITY_TYPE)
    public Employee updateSelfProfile(String email, Employee updates) {
        Employee existing = employeeRepository.findFirstByEmailIgnoreCase(email)
                .orElseThrow(() -> new IllegalArgumentException("Employee profile not found for " + email));

        normalizeOptionalFields(updates);
        dropMaskedPlaceholders(updates);
        validateSelfUpdateFields(updates, existing);

        String before = snapshot(existing);

        if (updates.getPhone() != null) existing.setPhone(updates.getPhone());
        if (updates.getAddress() != null) existing.setAddress(updates.getAddress());
        if (updates.getEmergencyContactName() != null) existing.setEmergencyContactName(updates.getEmergencyContactName());
        if (updates.getEmergencyContactPhone() != null) existing.setEmergencyContactPhone(updates.getEmergencyContactPhone());
        if (updates.getEmergencyContactRelation() != null) existing.setEmergencyContactRelation(updates.getEmergencyContactRelation());
        if (updates.getBankName() != null) existing.setBankName(updates.getBankName());
        if (updates.getAccountHolderName() != null) existing.setAccountHolderName(updates.getAccountHolderName());
        if (updates.getBankAccountNumber() != null) existing.setBankAccountNumber(updates.getBankAccountNumber());
        if (updates.getIfscCode() != null) existing.setIfscCode(updates.getIfscCode());

        Employee saved = employeeRepository.save(existing);
        recordAudit("EMPLOYEE_SELF_PROFILE_UPDATED", saved.getId(),
                "Employee self-updated profile " + saved.getEmployeeCode(), before, snapshot(saved));
        return saved;
    }

    @Override
    @Transactional
    public void deleteEmployee(Long id, String actorEmail) {
        Employee target = employeeRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Employee not found"));

        if (actorEmail != null && target.getEmail() != null && target.getEmail().equalsIgnoreCase(actorEmail.trim())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot delete your own employee record");
        }

        boolean hasHistory = attendanceRepository.existsByEmployeeId(id)
                || leaveRequestRepository.existsByEmployeeId(id)
                || payrollRepository.existsByEmployeeId(id);
        if (hasHistory) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Employee has attendance/payroll history. Set the status to INACTIVE instead.");
        }

        String empEmail = target.getEmail() != null ? target.getEmail().trim().toLowerCase(Locale.ROOT) : "";
        String empCode = target.getEmployeeCode() != null ? target.getEmployeeCode().trim().toLowerCase(Locale.ROOT) : "";
        String empFullName = ManagerController.resolveFullName(target).toLowerCase(Locale.ROOT);

        boolean hasDirectReports = employeeRepository.findAll().stream()
                .filter(other -> !other.getId().equals(id))
                .anyMatch(other -> ManagerController.isDirectReport(other, empEmail, empCode, empFullName));
        if (hasDirectReports) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Employee has direct reports. Reassign them first.");
        }

        String before = snapshot(target);
        leaveBalanceRepository.deleteByEmployeeId(id);

        if (target.getEmail() != null && !target.getEmail().isBlank()) {
            userRepository.findByEmailIgnoreCase(target.getEmail().trim())
                    .ifPresent(userRepository::delete);
        }

        employeeRepository.delete(target);
        recordAudit("EMPLOYEE_DELETED", id,
                "Deleted employee " + target.getEmployeeCode() + " and linked login", before, null);
    }

    @Override
    @Transactional
    public Employee deactivateEmployee(Long id, String actorEmail) {
        Employee existing = employeeRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Employee not found"));
        if (actorEmail != null && existing.getEmail() != null && existing.getEmail().equalsIgnoreCase(actorEmail.trim())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot deactivate your own account");
        }

        String before = snapshot(existing);
        existing.setStatus("INACTIVE");
        Employee saved = employeeRepository.save(existing);

        if (saved.getEmail() != null && !saved.getEmail().isBlank()) {
            userRepository.findByEmailIgnoreCase(saved.getEmail().trim()).ifPresent(u -> {
                u.setActive(false);
                userRepository.save(u);
            });
        }

        recordAudit("EMPLOYEE_DEACTIVATED", saved.getId(),
                "Deactivated employee " + saved.getEmployeeCode() + " and disabled login", before, snapshot(saved));
        return saved;
    }

    @Override
    public List<AuditLog> getEmployeeAuditLogs(Long employeeId) {
        return auditLogRepository.findByEntityTypeAndEntityIdOrderByTimestampDesc(AUDIT_ENTITY_TYPE, employeeId);
    }

    private String resolveEmployeeCode(String requestedCode) {
        if (requestedCode != null && !requestedCode.isBlank()) {
            String normalized = requestedCode.trim().toUpperCase(Locale.ROOT);
            if (employeeRepository.existsByEmployeeCodeIgnoreCase(normalized)) {
                throw new FieldValidationException(
                        "Employee code already exists: " + normalized,
                        Map.of("employeeCode", List.of("Employee code already exists")));
            }
            return normalized;
        }

        String generated;
        do {
            long seq = employeeRepository.getNextEmployeeCodeSeq();
            generated = String.format("EMP%03d", seq);
        } while (employeeRepository.existsByEmployeeCodeIgnoreCase(generated));

        return generated;
    }

    private Organization resolveOrganization(Organization requested) {
        if (requested != null && requested.getId() != null) {
            return organizationRepository.findById(requested.getId())
                    .orElseThrow(() -> new IllegalArgumentException("Organization not found"));
        }
        return organizationRepository.findById(1L)
                .or(() -> organizationRepository.findAll().stream().findFirst())
                .orElseGet(() -> {
                    Organization o = new Organization();
                    o.setName("Default Organization");
                    o.setWeeklyOffDays("SATURDAY,SUNDAY");
                    return organizationRepository.save(o);
                });
    }

    private void normalizeOptionalFields(Employee e) {
        e.setEmployeeCode(blankToNull(e.getEmployeeCode()));
        e.setFirstName(blankToNull(e.getFirstName()));
        e.setLastName(blankToNull(e.getLastName()));
        e.setEmail(blankToNull(e.getEmail()));
        e.setPhone(blankToNull(e.getPhone()));
        e.setAddress(blankToNull(e.getAddress()));
        e.setEmergencyContactName(blankToNull(e.getEmergencyContactName()));
        e.setEmergencyContactPhone(blankToNull(e.getEmergencyContactPhone()));
        e.setEmergencyContactRelation(blankToNull(e.getEmergencyContactRelation()));
        e.setDepartment(blankToNull(e.getDepartment()));
        e.setDesignation(blankToNull(e.getDesignation()));
        e.setReportingManager(blankToNull(e.getReportingManager()));
        e.setPanNumber(upperOrNull(e.getPanNumber()));
        e.setAadhaarNumber(blankToNull(e.getAadhaarNumber()));
        e.setUanNumber(blankToNull(e.getUanNumber()));
        e.setPfNumber(blankToNull(e.getPfNumber()));
        e.setEsiNumber(blankToNull(e.getEsiNumber()));
        e.setBankName(blankToNull(e.getBankName()));
        e.setAccountHolderName(blankToNull(e.getAccountHolderName()));
        e.setBankAccountNumber(blankToNull(e.getBankAccountNumber()));
        e.setIfscCode(upperOrNull(e.getIfscCode()));
    }

    private void dropMaskedPlaceholders(Employee e) {
        if (isMasked(e.getPanNumber())) e.setPanNumber(null);
        if (isMasked(e.getAadhaarNumber())) e.setAadhaarNumber(null);
        if (isMasked(e.getUanNumber())) e.setUanNumber(null);
        if (isMasked(e.getPfNumber())) e.setPfNumber(null);
        if (isMasked(e.getEsiNumber())) e.setEsiNumber(null);
        if (isMasked(e.getBankAccountNumber())) e.setBankAccountNumber(null);
        if (isMasked(e.getIfscCode())) e.setIfscCode(null);
    }

    private boolean isMasked(String val) {
        return val != null && (val.contains("*") || val.toUpperCase(Locale.ROOT).contains("XXXX"));
    }

    private void validateEmployeeFields(Employee e, boolean isCreate, Employee existing) {
        Map<String, List<String>> errors = new LinkedHashMap<>();

        if (isCreate) {
            if (e.getFirstName() == null) addError(errors, "firstName", "First name is required");
            if (e.getLastName() == null) addError(errors, "lastName", "Last name is required");
            if (e.getEmail() == null) addError(errors, "email", "Email is required");
        }
        if (e.getEmail() != null && !EMAIL_PATTERN.matcher(e.getEmail()).matches()) {
            addError(errors, "email", "Invalid email format");
        }
        if (e.getPhone() != null && !MOBILE_PATTERN.matcher(e.getPhone()).matches()) {
            addError(errors, "phone", "Enter a valid 10-digit Indian mobile number");
        }
        if (e.getEmergencyContactPhone() != null && !MOBILE_PATTERN.matcher(e.getEmergencyContactPhone()).matches()) {
            addError(errors, "emergencyContactPhone", "Enter a valid 10-digit Indian mobile number");
        }
        if (e.getDateOfBirth() != null && Period.between(e.getDateOfBirth(), LocalDate.now()).getYears() < 18) {
            addError(errors, "dateOfBirth", "Employee must be at least 18 years old");
        }
        if (e.getPanNumber() != null && !PAN_PATTERN.matcher(e.getPanNumber()).matches()) {
            addError(errors, "panNumber", "Invalid PAN format");
        }
        if (e.getAadhaarNumber() != null && !TWELVE_DIGIT_PATTERN.matcher(e.getAadhaarNumber()).matches()) {
            addError(errors, "aadhaarNumber", "Must be 12 digits");
        }
        if (e.getUanNumber() != null && !TWELVE_DIGIT_PATTERN.matcher(e.getUanNumber()).matches()) {
            addError(errors, "uanNumber", "UAN must be 12 digits");
        }
        if (e.getIfscCode() != null && !IFSC_PATTERN.matcher(e.getIfscCode()).matches()) {
            addError(errors, "ifscCode", "Invalid IFSC format");
        }

        // Item E.1: Reporting manager must match an existing employee (email, employeeCode, or fullName)
        if (e.getReportingManager() != null) {
            String rmNorm = collapseSpaces(e.getReportingManager());
            Long selfId = existing != null ? existing.getId() : null;
            boolean matched = employeeRepository.findAll().stream()
                    .filter(cand -> selfId == null || !cand.getId().equals(selfId))
                    .anyMatch(cand -> matchesEmployeeIdentifier(cand, rmNorm));
            if (!matched) {
                addError(errors, "reportingManager",
                        "Reporting manager must match an existing employee (email, employee code, or full name)");
            }
        }

        // Item E.2: Account holder name must equal employee's full name (case & extra spaces ignored)
        if (e.getAccountHolderName() != null) {
            String effFirst = e.getFirstName() != null ? e.getFirstName() : (existing != null ? existing.getFirstName() : "");
            String effLast = e.getLastName() != null ? e.getLastName() : (existing != null ? existing.getLastName() : "");
            String expectedFullName = collapseSpaces((safe(effFirst) + " " + safe(effLast)).trim());
            if (!expectedFullName.isEmpty() && !expectedFullName.equals(collapseSpaces(e.getAccountHolderName()))) {
                addError(errors, "accountHolderName", "Account holder name must match the employee's full name");
            }
        }

        if (!errors.isEmpty()) {
            throw new FieldValidationException("Validation failed", errors);
        }
    }

    private void validateSelfUpdateFields(Employee e, Employee existing) {
        Map<String, List<String>> errors = new LinkedHashMap<>();
        if (e.getPhone() != null && !MOBILE_PATTERN.matcher(e.getPhone()).matches()) {
            addError(errors, "phone", "Enter a valid 10-digit Indian mobile number");
        }
        if (e.getEmergencyContactPhone() != null && !MOBILE_PATTERN.matcher(e.getEmergencyContactPhone()).matches()) {
            addError(errors, "emergencyContactPhone", "Enter a valid 10-digit Indian mobile number");
        }
        if (e.getIfscCode() != null && !IFSC_PATTERN.matcher(e.getIfscCode()).matches()) {
            addError(errors, "ifscCode", "Invalid IFSC format");
        }
        if (e.getAccountHolderName() != null) {
            String expectedFullName = collapseSpaces(ManagerController.resolveFullName(existing));
            if (!expectedFullName.isEmpty() && !expectedFullName.equals(collapseSpaces(e.getAccountHolderName()))) {
                addError(errors, "accountHolderName", "Account holder name must match the employee's full name");
            }
        }
        if (!errors.isEmpty()) {
            throw new FieldValidationException("Validation failed", errors);
        }
    }

    private boolean matchesEmployeeIdentifier(Employee cand, String normalizedTarget) {
        if (cand == null || normalizedTarget.isEmpty()) return false;
        String email = collapseSpaces(cand.getEmail());
        String code = collapseSpaces(cand.getEmployeeCode());
        String fullName = collapseSpaces(ManagerController.resolveFullName(cand));
        return (!email.isEmpty() && email.equals(normalizedTarget))
                || (!code.isEmpty() && code.equals(normalizedTarget))
                || (!fullName.isEmpty() && fullName.equals(normalizedTarget));
    }

    private String collapseSpaces(String value) {
        if (value == null) return "";
        return value.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private void addError(Map<String, List<String>> errors, String field, String msg) {
        errors.computeIfAbsent(field, k -> new ArrayList<>()).add(msg);
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private String upperOrNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim().toUpperCase(Locale.ROOT);
    }

    private void recordAudit(String action, Long entityId, String details, String previousValue, String newValue) {
        AuditLog log = new AuditLog(
                action, AUDIT_ENTITY_TYPE, entityId, resolveCurrentUser(),
                truncate(details, 1000), truncate(previousValue, 500), truncate(newValue, 500)
        );
        auditLogRepository.save(log);
    }

    private String resolveCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) {
            return "SYSTEM";
        }
        return auth.getName();
    }

    private String snapshot(Employee e) {
        return String.format(
                "code=%s,name=%s %s,email=%s,phone=%s,dept=%s,desig=%s,status=%s,pan=%s,uan=%s,bank=%s/%s",
                safe(e.getEmployeeCode()), safe(e.getFirstName()), safe(e.getLastName()),
                safe(e.getEmail()), safe(e.getPhone()), safe(e.getDepartment()),
                safe(e.getDesignation()), safe(e.getStatus()), SensitiveDataEncryptor.mask(e.getPanNumber()),
                safe(e.getUanNumber()), safe(e.getBankName()), safe(e.getIfscCode())
        );
    }

    private boolean matchesSearch(Employee e, String query) {
        return contains(e.getFirstName(), query)
                || contains(e.getLastName(), query)
                || contains(e.getEmployeeCode(), query)
                || contains(e.getEmail(), query)
                || contains(e.getDepartment(), query)
                || contains(e.getDesignation(), query);
    }

    private boolean contains(String field, String query) {
        return field != null && field.toLowerCase(Locale.ROOT).contains(query);
    }

    private String normalize(String value) {
        return (value == null || value.isBlank()) ? null : value.trim().toLowerCase(Locale.ROOT);
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    private String truncate(String value, int maxLen) {
        if (value == null || value.length() <= maxLen) return value;
        return value.substring(0, maxLen);
    }
}