package com.hrms.backend.service;

import com.hrms.backend.entity.*;
import com.hrms.backend.exception.FieldValidationException;
import com.hrms.backend.repository.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmployeeServiceImplTest {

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

    private EmployeeServiceImpl service;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin@hrms.test", "pw", List.of()));
        service = new EmployeeServiceImpl(
                employeeRepository, organizationRepository, auditLogRepository,
                leavePolicyRepository, leaveBalanceRepository, attendanceRepository,
                leaveRequestRepository, payrollRepository, userRepository,
                roleRepository, passwordEncoder);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private Employee baseEmployee(Long id, String code, String first, String last, String email) {
        Employee e = new Employee();
        e.setId(id);
        e.setEmployeeCode(code);
        e.setFirstName(first);
        e.setLastName(last);
        e.setEmail(email);
        e.setPhone("9876543210");
        e.setDateOfBirth(LocalDate.of(1998, 5, 10));
        return e;
    }

    @Test
    void saveEmployee_generatesCodeSeedsDefaultBalancesAndCreatesLogin() {
        Employee input = baseEmployee(null, null, "Rohan", "Verma", "rohan@hrms.test");
        input.setCreateLogin(true);
        input.setTemporaryPassword("Temp@123");
        input.setLoginRole("EMPLOYEE");

        Organization org = new Organization();
        org.setId(1L);
        org.setName("Default Org");

        Role role = new Role();
        role.setName("EMPLOYEE");

        when(employeeRepository.getNextEmployeeCodeSeq()).thenReturn(7L);
        when(employeeRepository.existsByEmployeeCodeIgnoreCase("EMP007")).thenReturn(false);
        when(organizationRepository.findById(1L)).thenReturn(Optional.of(org));
        when(employeeRepository.save(any(Employee.class))).thenAnswer(inv -> {
            Employee saved = inv.getArgument(0);
            saved.setId(50L);
            return saved;
        });
        when(leavePolicyRepository.findAll()).thenReturn(List.of());
        when(leaveBalanceRepository.findByEmployeeIdAndLeaveTypeIgnoreCaseAndYear(anyLong(), anyString(), anyInt()))
                .thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("rohan@hrms.test")).thenReturn(Optional.empty());
        when(roleRepository.findByName("EMPLOYEE")).thenReturn(Optional.of(role));
        when(passwordEncoder.encode("Temp@123")).thenReturn("HASHED_PW");

        Employee saved = service.saveEmployee(input);

        assertEquals(50L, saved.getId());
        assertEquals("EMP007", saved.getEmployeeCode());
        assertEquals("ACTIVE", saved.getStatus());
        verify(leaveBalanceRepository, times(3)).save(any(LeaveBalance.class));
        verify(userRepository).save(any(User.class));
        verify(auditLogRepository).save(any(AuditLog.class));
    }

    @Test
    void saveEmployee_validationFailures() {
        Employee invalid = new Employee();
        invalid.setFirstName(" ");
        invalid.setLastName("");
        invalid.setEmail("bad-email");
        invalid.setPhone("12345");
        invalid.setDateOfBirth(LocalDate.now().minusYears(15));
        invalid.setPanNumber("INVALID");
        invalid.setIfscCode("BADIFSC");

        assertThrows(FieldValidationException.class, () -> service.saveEmployee(invalid));
    }

    @Test
    void searchEmployees_andGetByEmail() {
        Employee e1 = baseEmployee(1L, "EMP001", "Aarav", "Sharma", "aarav@hrms.test");
        e1.setDepartment("Engineering");
        e1.setStatus("ACTIVE");

        Employee e2 = baseEmployee(2L, "EMP002", "Priya", "Nair", "priya@hrms.test");
        e2.setDepartment("HR");
        e2.setStatus("INACTIVE");

        when(employeeRepository.findAll()).thenReturn(List.of(e1, e2));
        assertEquals(1, service.searchEmployees("engineering", "active", "aarav").size());
        assertEquals(2, service.getAllEmployees().size());

        when(employeeRepository.findFirstByEmailIgnoreCase("priya@hrms.test")).thenReturn(Optional.of(e2));
        assertTrue(service.getEmployeeByEmail("  priya@hrms.test ").isPresent());
        assertTrue(service.getEmployeeByEmail(" ").isEmpty());
    }

    @Test
    void updateEmployee_andUpdateSelfProfile() {
        Employee existing = baseEmployee(10L, "EMP010", "Kiran", "Rao", "kiran@hrms.test");
        existing.setStatus("ACTIVE");

        when(employeeRepository.findById(10L)).thenReturn(Optional.of(existing));
        when(employeeRepository.save(any(Employee.class))).thenAnswer(inv -> inv.getArgument(0));

        Employee immutableCodeUpdate = new Employee();
        immutableCodeUpdate.setEmployeeCode("EMP999");
        assertThrows(FieldValidationException.class, () -> service.updateEmployee(10L, immutableCodeUpdate));

        Employee validUpdate = new Employee();
        validUpdate.setDepartment("Product");
        validUpdate.setPhone("9123456789");
        validUpdate.setAccountHolderName("Kiran Rao");

        Employee updated = service.updateEmployee(10L, validUpdate);
        assertEquals("Product", updated.getDepartment());
        assertEquals("9123456789", updated.getPhone());

        when(employeeRepository.findFirstByEmailIgnoreCase("kiran@hrms.test")).thenReturn(Optional.of(updated));
        Employee selfPatch = new Employee();
        selfPatch.setAddress("Hyderabad");
        Employee selfUpdated = service.updateSelfProfile("kiran@hrms.test", selfPatch);
        assertEquals("Hyderabad", selfUpdated.getAddress());
    }

    @Test
    void deleteAndDeactivateEmployee_guardsAndSuccess() {
        Employee target = baseEmployee(20L, "EMP020", "Vikram", "Das", "vikram@hrms.test");
        when(employeeRepository.findById(20L)).thenReturn(Optional.of(target));

        ResponseStatusException selfDelete = assertThrows(ResponseStatusException.class,
                () -> service.deleteEmployee(20L, "vikram@hrms.test"));
        assertEquals(HttpStatus.BAD_REQUEST, selfDelete.getStatusCode());

        when(attendanceRepository.existsByEmployeeId(20L)).thenReturn(true);
        ResponseStatusException historyConflict = assertThrows(ResponseStatusException.class,
                () -> service.deleteEmployee(20L, "admin@hrms.test"));
        assertEquals(HttpStatus.CONFLICT, historyConflict.getStatusCode());

        when(attendanceRepository.existsByEmployeeId(20L)).thenReturn(false);
        when(leaveRequestRepository.existsByEmployeeId(20L)).thenReturn(false);
        when(payrollRepository.existsByEmployeeId(20L)).thenReturn(false);
        when(employeeRepository.findAll()).thenReturn(List.of(target));

        service.deleteEmployee(20L, "admin@hrms.test");
        verify(leaveBalanceRepository).deleteByEmployeeId(20L);
        verify(employeeRepository).delete(target);

        Employee activeEmp = baseEmployee(21L, "EMP021", "Neha", "Kapoor", "neha@hrms.test");
        activeEmp.setStatus("ACTIVE");
        when(employeeRepository.findById(21L)).thenReturn(Optional.of(activeEmp));
        when(employeeRepository.save(any(Employee.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findByEmailIgnoreCase("neha@hrms.test")).thenReturn(Optional.empty());

        Employee deactivated = service.deactivateEmployee(21L, "admin@hrms.test");
        assertEquals("INACTIVE", deactivated.getStatus());
    }
}