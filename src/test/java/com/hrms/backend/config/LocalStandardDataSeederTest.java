package com.hrms.backend.config;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class LocalStandardDataSeederTest {

    private OrganizationRepository organizationRepository;
    private BranchRepository branchRepository;
    private DepartmentRepository departmentRepository;
    private DesignationRepository designationRepository;
    private RoleRepository roleRepository;
    private UserRepository userRepository;
    private EmployeeRepository employeeRepository;
    private PasswordEncoder passwordEncoder;
    private Environment environment;
    private Logger seederLogger;
    private ListAppender<ILoggingEvent> logAppender;

    @BeforeEach
    void setUp() {
        organizationRepository = mock(OrganizationRepository.class);
        branchRepository = mock(BranchRepository.class);
        departmentRepository = mock(DepartmentRepository.class);
        designationRepository = mock(DesignationRepository.class);
        roleRepository = mock(RoleRepository.class);
        userRepository = mock(UserRepository.class);
        employeeRepository = mock(EmployeeRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        environment = mock(Environment.class);

        when(environment.getActiveProfiles()).thenReturn(new String[0]);

        seederLogger = (Logger) LoggerFactory.getLogger(LocalStandardDataSeeder.class);
        logAppender = new ListAppender<>();
        logAppender.start();
        seederLogger.addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        seederLogger.detachAppender(logAppender);
    }

    @Test
    void run_skipsInFailFastOrCloudStagingEnvironments() {
        new LocalStandardDataSeeder(
                organizationRepository, branchRepository, departmentRepository, designationRepository,
                roleRepository, userRepository, employeeRepository, passwordEncoder,
                environment, "LocalTest#123", true
        ).run();

        when(environment.getActiveProfiles()).thenReturn(new String[]{"staging"});
        new LocalStandardDataSeeder(
                organizationRepository, branchRepository, departmentRepository, designationRepository,
                roleRepository, userRepository, employeeRepository, passwordEncoder,
                environment, "LocalTest#123", false
        ).run();

        verifyNoInteractions(organizationRepository, branchRepository, departmentRepository,
                designationRepository, userRepository, employeeRepository, passwordEncoder);
    }

    @Test
    void run_seedsMasterDataOnlyWhenPasswordIsBlank() {
        stubEmptyDatabase();

        new LocalStandardDataSeeder(
                organizationRepository, branchRepository, departmentRepository, designationRepository,
                roleRepository, userRepository, employeeRepository, passwordEncoder,
                environment, "   ", false
        ).run();

        verify(organizationRepository, times(1)).save(any(Organization.class));
        verify(branchRepository, times(1)).save(any(Branch.class));
        verify(departmentRepository, times(6)).save(any(Department.class));
        verify(designationRepository, times(7)).save(any(Designation.class));
        verify(employeeRepository, never()).save(any(Employee.class));
        verify(userRepository, never()).save(any(User.class));
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void run_seedsLinkedUsersAndEmployeesWithExactEmailMatchAndNeverLogsPassword() {
        String localPassword = "LocalOnly#Secret99";
        stubEmptyDatabase();
        when(passwordEncoder.encode(localPassword)).thenReturn("$2a$10$encodedLocalHash");

        new LocalStandardDataSeeder(
                organizationRepository, branchRepository, departmentRepository, designationRepository,
                roleRepository, userRepository, employeeRepository, passwordEncoder,
                environment, localPassword, false
        ).run();

        ArgumentCaptor<Employee> empCaptor = ArgumentCaptor.forClass(Employee.class);
        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(employeeRepository, times(5)).save(empCaptor.capture());
        verify(userRepository, times(5)).save(userCaptor.capture());

        List<Employee> savedEmployees = empCaptor.getAllValues();
        List<User> savedUsers = userCaptor.getAllValues();

        Set<String> employeeEmails = savedEmployees.stream()
                .map(Employee::getEmail)
                .collect(Collectors.toSet());
        Set<String> userEmails = savedUsers.stream()
                .map(User::getEmail)
                .collect(Collectors.toSet());

        assertEquals(employeeEmails, userEmails, "Every seeded user login must exactly match an employee email");
        assertTrue(savedEmployees.stream().anyMatch(e ->
                "EMP-LOCAL-005".equals(e.getEmployeeCode()) && "EMP-LOCAL-004".equals(e.getReportingManager())));

        for (ILoggingEvent event : logAppender.list) {
            assertFalse(event.getFormattedMessage().contains(localPassword),
                    "Local seed password must never appear in logs");
        }
    }

    @Test
    void run_isIdempotentWhenSeedDataAlreadyExists() {
        Organization existingOrg = new Organization();
        existingOrg.setId(1L);
        existingOrg.setName(LocalStandardDataSeeder.DEFAULT_ORG_NAME);

        Branch existingBranch = new Branch();
        existingBranch.setId(1L);
        existingBranch.setName(LocalStandardDataSeeder.DEFAULT_BRANCH_NAME);
        existingBranch.setOrganization(existingOrg);

        Department existingDept = new Department();
        existingDept.setId(1L);
        existingDept.setName("Engineering");

        when(organizationRepository.findByNameIgnoreCase(anyString())).thenReturn(Optional.of(existingOrg));
        when(branchRepository.findFirstByNameIgnoreCaseAndOrganization_Id(anyString(), anyLong()))
                .thenReturn(Optional.of(existingBranch));
        when(departmentRepository.findFirstByNameIgnoreCase(anyString())).thenReturn(Optional.of(existingDept));
        when(designationRepository.existsByNameIgnoreCase(anyString())).thenReturn(true);
        when(employeeRepository.findFirstByEmailIgnoreCase(anyString())).thenReturn(Optional.of(new Employee()));
        when(userRepository.findByEmailIgnoreCase(anyString())).thenReturn(Optional.of(new User()));

        new LocalStandardDataSeeder(
                organizationRepository, branchRepository, departmentRepository, designationRepository,
                roleRepository, userRepository, employeeRepository, passwordEncoder,
                environment, "LocalOnly#Secret99", false
        ).run();

        verify(organizationRepository, never()).save(any());
        verify(branchRepository, never()).save(any());
        verify(departmentRepository, never()).save(any());
        verify(designationRepository, never()).save(any());
        verify(employeeRepository, never()).save(any());
        verify(userRepository, never()).save(any());
    }

    private void stubEmptyDatabase() {
        AtomicLong deptIds = new AtomicLong(1L);
        when(organizationRepository.findByNameIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(organizationRepository.save(any(Organization.class))).thenAnswer(inv -> {
            Organization o = inv.getArgument(0);
            o.setId(1L);
            return o;
        });

        when(branchRepository.findFirstByNameIgnoreCaseAndOrganization_Id(anyString(), anyLong()))
                .thenReturn(Optional.empty());
        when(branchRepository.save(any(Branch.class))).thenAnswer(inv -> {
            Branch b = inv.getArgument(0);
            b.setId(1L);
            return b;
        });

        when(departmentRepository.findFirstByNameIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(departmentRepository.existsByCodeIgnoreCase(anyString())).thenReturn(false);
        when(departmentRepository.save(any(Department.class))).thenAnswer(inv -> {
            Department d = inv.getArgument(0);
            d.setId(deptIds.getAndIncrement());
            return d;
        });

        when(designationRepository.existsByNameIgnoreCase(anyString())).thenReturn(false);
        when(designationRepository.existsByCodeIgnoreCase(anyString())).thenReturn(false);
        when(designationRepository.save(any(Designation.class))).thenAnswer(inv -> inv.getArgument(0));

        when(employeeRepository.findFirstByEmailIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(employeeRepository.existsByEmployeeCodeIgnoreCase(anyString())).thenReturn(false);
        when(employeeRepository.save(any(Employee.class))).thenAnswer(inv -> inv.getArgument(0));

        when(userRepository.findByEmailIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        when(roleRepository.findByName(anyString())).thenAnswer(inv -> {
            Role role = new Role();
            role.setName(inv.getArgument(0));
            return Optional.of(role);
        });
    }
}