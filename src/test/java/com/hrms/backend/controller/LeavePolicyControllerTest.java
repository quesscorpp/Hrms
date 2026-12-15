package com.hrms.backend.controller;

import com.hrms.backend.entity.LeaveBalance;
import com.hrms.backend.entity.LeavePolicy;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.LeaveBalanceRepository;
import com.hrms.backend.repository.LeavePolicyRepository;
import com.hrms.backend.repository.UserRepository;
import com.hrms.backend.service.AuditTrailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LeavePolicyControllerTest {

    @Mock private LeavePolicyRepository policyRepository;
    @Mock private LeaveBalanceRepository balanceRepository;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private UserRepository userRepository;
    @Mock private AuditTrailService auditTrailService;

    private LeavePolicyController controller;
    private Authentication adminAuth;
    private Authentication empAuth;

    @BeforeEach
    void setUp() {
        controller = new LeavePolicyController(
                policyRepository, balanceRepository, employeeRepository, userRepository, auditTrailService);
        adminAuth = new UsernamePasswordAuthenticationToken(
                "hr@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_HR_ADMIN")));
        empAuth = new UsernamePasswordAuthenticationToken(
                "emp@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_EMPLOYEE")));
    }

    @Test
    void createUpdateAndDeletePolicyFlows() {
        LeavePolicy policy = new LeavePolicy();
        policy.setLeaveType("casual");
        policy.setCode("cl");
        policy.setAnnualQuota(12);

        when(userRepository.findByEmail("emp@hrms.test")).thenReturn(Optional.empty());
        assertEquals(HttpStatus.FORBIDDEN, controller.createPolicy(policy, empAuth).getStatusCode());

        LeavePolicy invalid = new LeavePolicy();
        assertEquals(HttpStatus.BAD_REQUEST, controller.createPolicy(invalid, adminAuth).getStatusCode());

        invalid.setLeaveType("CASUAL");
        invalid.setAnnualQuota(-1);
        assertEquals(HttpStatus.BAD_REQUEST, controller.createPolicy(invalid, adminAuth).getStatusCode());

        when(policyRepository.existsByLeaveTypeIgnoreCase("CASUAL")).thenReturn(false);
        when(policyRepository.save(any(LeavePolicy.class))).thenAnswer(inv -> {
            LeavePolicy p = inv.getArgument(0);
            p.setId(1L);
            return p;
        });

        ResponseEntity<?> created = controller.createPolicy(policy, adminAuth);
        assertEquals(HttpStatus.CREATED, created.getStatusCode());
        LeavePolicy saved = (LeavePolicy) created.getBody();
        assertEquals("CASUAL", saved.getLeaveType());
        assertEquals("CL", saved.getCode());

        when(policyRepository.findAll()).thenReturn(List.of(saved));
        assertEquals(1, controller.getAllPolicies().getBody().size());

        when(policyRepository.findById(99L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, controller.updatePolicy(99L, policy, adminAuth).getStatusCode());

        when(policyRepository.findById(1L)).thenReturn(Optional.of(saved));
        when(policyRepository.existsByLeaveTypeIgnoreCaseAndIdNot("CASUAL", 1L)).thenReturn(false);
        assertEquals(HttpStatus.OK, controller.updatePolicy(1L, policy, adminAuth).getStatusCode());

        when(balanceRepository.existsByLeaveTypeIgnoreCase("CASUAL")).thenReturn(true);
        assertEquals(HttpStatus.BAD_REQUEST, controller.deletePolicy(1L, adminAuth).getStatusCode());

        when(balanceRepository.existsByLeaveTypeIgnoreCase("CASUAL")).thenReturn(false);
        when(balanceRepository.existsByLeaveTypeIgnoreCase("CL")).thenReturn(false);
        assertEquals(HttpStatus.OK, controller.deletePolicy(1L, adminAuth).getStatusCode());
        verify(policyRepository).deleteById(1L);
    }

    @Test
    void getEmployeeLeaveBalances_proratesWhenMissing() {
        when(employeeRepository.existsById(5L)).thenReturn(false);
        assertEquals(HttpStatus.NOT_FOUND, controller.getEmployeeLeaveBalances(5L, null).getStatusCode());

        int year = LocalDate.now().getYear();
        when(employeeRepository.existsById(5L)).thenReturn(true);
        when(balanceRepository.findByEmployeeIdAndYear(5L, year)).thenReturn(List.of());

        LeavePolicy p = new LeavePolicy();
        p.setLeaveType("CASUAL");
        p.setAnnualQuota(12);
        when(policyRepository.findAll()).thenReturn(List.of(p));
        when(balanceRepository.save(any(LeaveBalance.class))).thenAnswer(inv -> inv.getArgument(0));

        ResponseEntity<?> res = controller.getEmployeeLeaveBalances(5L, LocalDate.of(year, 7, 1));
        assertEquals(HttpStatus.OK, res.getStatusCode());
        List<?> balances = (List<?>) res.getBody();
        assertEquals(1, balances.size());
        assertEquals(6.0, ((LeaveBalance) balances.get(0)).getTotalAllocated());
    }
}