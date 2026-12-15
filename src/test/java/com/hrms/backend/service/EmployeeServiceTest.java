package com.hrms.backend.service;

import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.entity.Shift;
import com.hrms.backend.repository.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmployeeServiceTest {

    @Mock private EmployeeRepository employeeRepository;
    @Mock private OrganizationRepository organizationRepository;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private LeavePolicyRepository leavePolicyRepository;
    @Mock private LeaveBalanceRepository leaveBalanceRepository;
    @Mock private AttendanceRepository attendanceRepository;
    @Mock private LeaveRequestRepository leaveRequestRepository;
    @Mock private PayrollRepository payrollRepository;
    @Mock private UserRepository userRepository;
    @Mock private RoleRepository roleRepository;
    @Mock private PasswordEncoder passwordEncoder;

    private EmployeeService employeeService;
    private Organization organization;
    private Shift shift;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("hr@hrms.test", "pw", List.of()));

        employeeService = new EmployeeServiceImpl(
                employeeRepository,
                organizationRepository,
                auditLogRepository,
                leavePolicyRepository,
                leaveBalanceRepository,
                attendanceRepository,
                leaveRequestRepository,
                payrollRepository,
                userRepository,
                roleRepository,
                passwordEncoder
        );

        organization = new Organization();
        organization.setId(1L);

        shift = new Shift();
        shift.setId(10L);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private Employee buildSampleEmployee(Long id, String code, String email) {
        Employee emp = new Employee();
        emp.setId(id);
        emp.setEmployeeCode(code);
        emp.setFirstName("Varma");
        emp.setLastName("Nadimpalli");
        emp.setEmail(email);
        emp.setPhone("9876543210");
        emp.setDateOfBirth(LocalDate.of(2000, 1, 10));
        emp.setDepartment("Engineering");
        emp.setStatus("ACTIVE");
        emp.setJoiningDate(LocalDate.of(2025, 1, 10));
        emp.setOrganization(organization);
        emp.setShift(shift);
        return emp;
    }

    @Test
    void saveEmployee_successAndDuplicates() {
        Employee newEmp = buildSampleEmployee(null, "EMP101", "varma.101@hrms.test");

        when(employeeRepository.existsByEmployeeCodeIgnoreCase("EMP101")).thenReturn(false);
        when(organizationRepository.findById(1L)).thenReturn(Optional.of(organization));
        when(leavePolicyRepository.findAll()).thenReturn(List.of());
        when(employeeRepository.save(any(Employee.class))).thenAnswer(inv -> {
            Employee saved = inv.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(101L);
            }
            return saved;
        });

        Employee created = employeeService.saveEmployee(newEmp);
        assertEquals(101L, created.getId());
        assertEquals("ACTIVE", created.getStatus());
        verify(employeeRepository).save(any(Employee.class));

        when(employeeRepository.existsByEmployeeCodeIgnoreCase("EMP101")).thenReturn(true);
        assertThrows(Exception.class,
                () -> employeeService.saveEmployee(buildSampleEmployee(null, "EMP101", "varma.102@hrms.test")));
    }

    @Test
    void getUpdateAndListEmployees() {
        Employee manager = buildSampleEmployee(200L, "EMP200", "vp@hrms.test");
        manager.setFirstName("Lead");
        manager.setLastName("Eng");

        Employee existing = buildSampleEmployee(101L, "EMP101", "varma.101@hrms.test");
        when(employeeRepository.findById(101L)).thenReturn(Optional.of(existing));
        when(employeeRepository.findById(404L)).thenReturn(Optional.empty());
        when(employeeRepository.findAll()).thenReturn(List.of(existing, manager));

        assertEquals("EMP101", employeeService.getEmployeeById(101L).orElseThrow().getEmployeeCode());
        assertTrue(employeeService.getEmployeeById(404L).isEmpty());

        Employee patch = new Employee();
        patch.setDepartment("Platform");
        patch.setReportingManager("vp@hrms.test");
        when(employeeRepository.save(any(Employee.class))).thenAnswer(inv -> inv.getArgument(0));

        Employee updated = employeeService.updateEmployee(101L, patch);
        assertEquals("Platform", updated.getDepartment());
        assertEquals("vp@hrms.test", updated.getReportingManager());

        assertEquals(2, employeeService.getAllEmployees().size());
    }
}