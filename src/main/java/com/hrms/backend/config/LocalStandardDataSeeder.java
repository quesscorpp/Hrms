package com.hrms.backend.config;

import com.hrms.backend.entity.Branch;
import com.hrms.backend.entity.Department;
import com.hrms.backend.entity.Designation;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.entity.Role;
import com.hrms.backend.entity.User;
import com.hrms.backend.repository.BranchRepository;
import com.hrms.backend.repository.DepartmentRepository;
import com.hrms.backend.repository.DesignationRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OrganizationRepository;
import com.hrms.backend.repository.RoleRepository;
import com.hrms.backend.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
@Order(3)
@ConditionalOnProperty(name = "app.seed.local-standard", havingValue = "true")
public class LocalStandardDataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(LocalStandardDataSeeder.class);

    static final String DEFAULT_ORG_NAME = "Quess Local Dev";
    static final String DEFAULT_BRANCH_NAME = "Headquarters";

    private record DepartmentSeed(String name, String code, String description) {}
    private record DesignationSeed(String name, String code, String departmentName, String description) {}
    private record AccountSeed(
            String employeeCode,
            String firstName,
            String lastName,
            String email,
            String phone,
            String gender,
            String roleName,
            String department,
            String designation,
            String reportingManagerCode
    ) {}

    private static final List<DepartmentSeed> DEPARTMENT_SEEDS = List.of(
            new DepartmentSeed("Engineering", "ENG", "Software engineering and platform delivery"),
            new DepartmentSeed("Human Resources", "HR", "People operations, onboarding, and compliance"),
            new DepartmentSeed("Finance", "FIN", "Payroll processing, expenses, and accounting"),
            new DepartmentSeed("Operations", "OPS", "Business and workplace operations"),
            new DepartmentSeed("Sales", "SLS", "Client acquisition and account management"),
            new DepartmentSeed("Product", "PRD", "Product management and design")
    );

    private static final List<DesignationSeed> DESIGNATION_SEEDS = List.of(
            new DesignationSeed("Software Engineer", "SWE", "Engineering", "Full-stack and backend engineer"),
            new DesignationSeed("Engineering Manager", "EMGR", "Engineering", "Engineering team lead and approver"),
            new DesignationSeed("HR Admin", "HRADM", "Human Resources", "HR administration and employee lifecycle"),
            new DesignationSeed("Finance Analyst", "FINAN", "Finance", "Payroll and expense finance analyst"),
            new DesignationSeed("Operations Lead", "OPSLD", "Operations", "Operations and system administration"),
            new DesignationSeed("Account Executive", "ACCEX", "Sales", "Client account executive"),
            new DesignationSeed("Product Manager", "PMGR", "Product", "Product roadmap owner")
    );

    private static final List<AccountSeed> ACCOUNT_SEEDS = List.of(
            new AccountSeed("EMP-LOCAL-001", "Local", "SuperAdmin", "superadmin.local@hrms.local",
                    "9876500001", "MALE", "SUPER_ADMIN", "Operations", "Operations Lead", null),
            new AccountSeed("EMP-LOCAL-002", "Local", "HrAdmin", "hr.local@hrms.local",
                    "9876500002", "FEMALE", "HR_ADMIN", "Human Resources", "HR Admin", "EMP-LOCAL-001"),
            new AccountSeed("EMP-LOCAL-003", "Local", "FinanceAdmin", "finance.local@hrms.local",
                    "9876500003", "MALE", "FINANCE_ADMIN", "Finance", "Finance Analyst", "EMP-LOCAL-001"),
            new AccountSeed("EMP-LOCAL-004", "Local", "Manager", "manager.local@hrms.local",
                    "9876500004", "MALE", "MANAGER", "Engineering", "Engineering Manager", "EMP-LOCAL-001"),
            new AccountSeed("EMP-LOCAL-005", "Local", "Employee", "employee.local@hrms.local",
                    "9876500005", "FEMALE", "EMPLOYEE", "Engineering", "Software Engineer", "EMP-LOCAL-004")
    );

    private final OrganizationRepository organizationRepository;
    private final BranchRepository branchRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final EmployeeRepository employeeRepository;
    private final PasswordEncoder passwordEncoder;
    private final Environment environment;
    private final String localSeedPassword;
    private final boolean failFast;

    public LocalStandardDataSeeder(
            OrganizationRepository organizationRepository,
            BranchRepository branchRepository,
            DepartmentRepository departmentRepository,
            DesignationRepository designationRepository,
            RoleRepository roleRepository,
            UserRepository userRepository,
            EmployeeRepository employeeRepository,
            PasswordEncoder passwordEncoder,
            Environment environment,
            @Value("${app.seed.local-standard.password:}") String localSeedPassword,
            @Value("${app.config.fail-fast:false}") boolean failFast) {
        this.organizationRepository = organizationRepository;
        this.branchRepository = branchRepository;
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.roleRepository = roleRepository;
        this.userRepository = userRepository;
        this.employeeRepository = employeeRepository;
        this.passwordEncoder = passwordEncoder;
        this.environment = environment;
        this.localSeedPassword = localSeedPassword;
        this.failFast = failFast;
    }

    @Override
    public void run(String... args) {
        if (isNonLocalEnvironment()) {
            log.warn("LocalStandardDataSeeder skipped: disabled in cloud, staging, production, or fail-fast environments.");
            return;
        }

        Organization org = seedOrganization();
        Branch branch = seedBranch(org);
        Map<String, Department> departments = seedDepartments(branch);
        int createdDesignations = seedDesignations(departments);

        if (localSeedPassword == null || localSeedPassword.isBlank()) {
            log.warn("LocalStandardDataSeeder seeded master data ({} departments ready, {} new designations), "
                            + "but skipped local test logins because APP_SEED_LOCAL_PASSWORD is not set.",
                    departments.size(), createdDesignations);
            return;
        }

        int createdEmployees = 0;
        int createdUsers = 0;
        for (AccountSeed seed : ACCOUNT_SEEDS) {
            if (seedEmployeeIfMissing(seed, org)) {
                createdEmployees++;
            }
            if (seedUserIfMissing(seed, org)) {
                createdUsers++;
            }
        }

        log.info("LocalStandardDataSeeder completed: org='{}', branch='{}', departments={}, newDesignations={}, "
                        + "newEmployees={}, newUsers={}.",
                org.getName(), branch.getName(), departments.size(), createdDesignations,
                createdEmployees, createdUsers);
    }

    private boolean isNonLocalEnvironment() {
        if (failFast) {
            return true;
        }
        if (hasText(environment.getProperty("ECS_CONTAINER_METADATA_URI"))
                || hasText(environment.getProperty("ECS_CONTAINER_METADATA_URI_V4"))) {
            return true;
        }
        for (String profile : environment.getActiveProfiles()) {
            String p = profile == null ? "" : profile.trim().toLowerCase(Locale.ROOT);
            if (p.contains("prod") || p.contains("staging") || p.contains("aws") || p.contains("cloud")) {
                return true;
            }
        }
        return false;
    }

    private Organization seedOrganization() {
        return organizationRepository.findByNameIgnoreCase(DEFAULT_ORG_NAME)
                .orElseGet(() -> {
                    Organization org = new Organization();
                    org.setName(DEFAULT_ORG_NAME);
                    org.setContactEmail("admin.local@hrms.local");
                    org.setWeeklyOffDays("SATURDAY,SUNDAY");
                    return organizationRepository.save(org);
                });
    }

    private Branch seedBranch(Organization org) {
        return branchRepository.findFirstByNameIgnoreCaseAndOrganization_Id(DEFAULT_BRANCH_NAME, org.getId())
                .orElseGet(() -> {
                    Branch branch = new Branch();
                    branch.setName(DEFAULT_BRANCH_NAME);
                    branch.setLocation("Hyderabad");
                    branch.setOrganization(org);
                    return branchRepository.save(branch);
                });
    }

    private Map<String, Department> seedDepartments(Branch branch) {
        Map<String, Department> result = new LinkedHashMap<>();
        for (DepartmentSeed seed : DEPARTMENT_SEEDS) {
            Department dept = departmentRepository.findFirstByNameIgnoreCase(seed.name())
                    .orElseGet(() -> {
                        if (departmentRepository.existsByCodeIgnoreCase(seed.code())) {
                            return null;
                        }
                        Department created = new Department();
                        created.setName(seed.name());
                        created.setCode(seed.code());
                        created.setDescription(seed.description());
                        created.setBranch(branch);
                        return departmentRepository.save(created);
                    });
            if (dept != null) {
                result.put(seed.name(), dept);
            }
        }
        return result;
    }

    private int seedDesignations(Map<String, Department> departments) {
        int created = 0;
        for (DesignationSeed seed : DESIGNATION_SEEDS) {
            if (designationRepository.existsByNameIgnoreCase(seed.name())
                    || designationRepository.existsByCodeIgnoreCase(seed.code())) {
                continue;
            }
            Department dept = departments.get(seed.departmentName());
            if (dept == null) {
                continue;
            }
            Designation designation = new Designation();
            designation.setName(seed.name());
            designation.setCode(seed.code());
            designation.setDescription(seed.description());
            designation.setDepartment(dept);
            designationRepository.save(designation);
            created++;
        }
        return created;
    }

    private boolean seedEmployeeIfMissing(AccountSeed seed, Organization org) {
        if (employeeRepository.findFirstByEmailIgnoreCase(seed.email()).isPresent()
                || employeeRepository.existsByEmployeeCodeIgnoreCase(seed.employeeCode())) {
            return false;
        }
        Employee emp = new Employee();
        emp.setEmployeeCode(seed.employeeCode());
        emp.setFirstName(seed.firstName());
        emp.setLastName(seed.lastName());
        emp.setEmail(seed.email());
        emp.setPhone(seed.phone());
        emp.setDateOfBirth(LocalDate.of(1995, 5, 15));
        emp.setGender(seed.gender());
        emp.setDepartment(seed.department());
        emp.setDesignation(seed.designation());
        emp.setStatus("ACTIVE");
        emp.setJoiningDate(LocalDate.of(2026, 1, 15));
        emp.setEmploymentType("FULL_TIME");
        emp.setReportingManager(seed.reportingManagerCode());
        emp.setState("Telangana");
        emp.setOrganization(org);
        employeeRepository.save(emp);
        return true;
    }

    private boolean seedUserIfMissing(AccountSeed seed, Organization org) {
        if (userRepository.findByEmailIgnoreCase(seed.email()).isPresent()) {
            return false;
        }
        Role role = roleRepository.findByName(seed.roleName())
                .orElseGet(() -> {
                    Role created = new Role();
                    created.setName(seed.roleName());
                    return roleRepository.save(created);
                });
        User user = new User();
        user.setEmail(seed.email());
        user.setPassword(passwordEncoder.encode(localSeedPassword));
        user.setFullName(seed.firstName() + " " + seed.lastName());
        user.setRole(role);
        user.setOrganization(org);
        user.setActive(true);
        userRepository.save(user);
        return true;
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}