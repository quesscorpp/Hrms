package com.hrms.backend.service;

import com.hrms.backend.audit.Audit;
import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OrganizationRepository;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmployeeServiceImpl implements EmployeeService {

    private static final String AUDIT_ENTITY_TYPE = "Employee";

    private final EmployeeRepository employeeRepository;
    private final OrganizationRepository organizationRepository;
    private final AuditLogRepository auditLogRepository;

    public EmployeeServiceImpl(
            EmployeeRepository employeeRepository,
            OrganizationRepository organizationRepository,
            AuditLogRepository auditLogRepository) {
        this.employeeRepository = employeeRepository;
        this.organizationRepository = organizationRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @Override
    @Transactional
    @Audit(entityType = AUDIT_ENTITY_TYPE)
    public Employee saveEmployee(Employee employee) {
        if (employee.getOrganization() != null && employee.getOrganization().getId() != null) {
            Organization org = organizationRepository.findById(employee.getOrganization().getId())
                    .orElseThrow(() -> new IllegalArgumentException("Organization not found"));
            employee.setOrganization(org);
        }
        Employee saved = employeeRepository.save(employee);
        recordAudit("EMPLOYEE_CREATED", saved.getId(), "Created employee " + saved.getEmployeeCode(), null, snapshot(saved));
        return saved;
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

        String before = snapshot(existing);

        if (updates.getFirstName() != null) existing.setFirstName(updates.getFirstName());
        if (updates.getLastName() != null) existing.setLastName(updates.getLastName());
        if (updates.getEmail() != null) existing.setEmail(updates.getEmail());
        if (updates.getPhone() != null) existing.setPhone(updates.getPhone());
        if (updates.getDateOfBirth() != null) existing.setDateOfBirth(updates.getDateOfBirth());
        if (updates.getGender() != null) existing.setGender(updates.getGender());
        if (updates.getAddress() != null) existing.setAddress(updates.getAddress());
        if (updates.getEmergencyContactName() != null) existing.setEmergencyContactName(updates.getEmergencyContactName());
        if (updates.getEmergencyContactPhone() != null) existing.setEmergencyContactPhone(updates.getEmergencyContactPhone());
        if (updates.getDepartment() != null) existing.setDepartment(updates.getDepartment());
        if (updates.getDesignation() != null) existing.setDesignation(updates.getDesignation());
        if (updates.getStatus() != null) existing.setStatus(updates.getStatus());
        if (updates.getJoiningDate() != null) existing.setJoiningDate(updates.getJoiningDate());
        if (updates.getEmploymentType() != null) existing.setEmploymentType(updates.getEmploymentType());
        if (updates.getState() != null) existing.setState(updates.getState());
        if (updates.getPanNumber() != null) existing.setPanNumber(updates.getPanNumber());
        if (updates.getUanNumber() != null) existing.setUanNumber(updates.getUanNumber());
        if (updates.getPfNumber() != null) existing.setPfNumber(updates.getPfNumber());
        if (updates.getEsiNumber() != null) existing.setEsiNumber(updates.getEsiNumber());
        if (updates.getBankName() != null) existing.setBankName(updates.getBankName());
        if (updates.getBankAccountNumber() != null) existing.setBankAccountNumber(updates.getBankAccountNumber());
        if (updates.getIfscCode() != null) existing.setIfscCode(updates.getIfscCode());
        if (updates.getResumeS3Url() != null) existing.setResumeS3Url(updates.getResumeS3Url());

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

        String before = snapshot(existing);

        // Self-service editable fields only (T-42): employment/statutory fields stay read-only
        if (updates.getPhone() != null) existing.setPhone(updates.getPhone());
        if (updates.getAddress() != null) existing.setAddress(updates.getAddress());
        if (updates.getEmergencyContactName() != null) existing.setEmergencyContactName(updates.getEmergencyContactName());
        if (updates.getEmergencyContactPhone() != null) existing.setEmergencyContactPhone(updates.getEmergencyContactPhone());
        if (updates.getBankName() != null) existing.setBankName(updates.getBankName());
        if (updates.getBankAccountNumber() != null) existing.setBankAccountNumber(updates.getBankAccountNumber());
        if (updates.getIfscCode() != null) existing.setIfscCode(updates.getIfscCode());

        Employee saved = employeeRepository.save(existing);
        recordAudit("EMPLOYEE_SELF_PROFILE_UPDATED", saved.getId(),
                "Employee self-updated profile " + saved.getEmployeeCode(), before, snapshot(saved));
        return saved;
    }

    @Override
    public List<AuditLog> getEmployeeAuditLogs(Long employeeId) {
        return auditLogRepository.findByEntityTypeAndEntityIdOrderByTimestampDesc(AUDIT_ENTITY_TYPE, employeeId);
    }

    private void recordAudit(String action, Long entityId, String details, String previousValue, String newValue) {
        AuditLog log = new AuditLog(
                action,
                AUDIT_ENTITY_TYPE,
                entityId,
                resolveCurrentUser(),
                truncate(details, 1000),
                truncate(previousValue, 500),
                truncate(newValue, 500)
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
                safe(e.getDesignation()), safe(e.getStatus()), safe(e.getPanNumber()),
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