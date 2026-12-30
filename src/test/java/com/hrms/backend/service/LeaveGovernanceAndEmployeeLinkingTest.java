package com.hrms.backend.service;

import com.hrms.backend.controller.EmployeeController;
import com.hrms.backend.controller.LeaveWorkflowController;
import com.hrms.backend.controller.UserController;
import com.hrms.backend.dto.UserCreationDto;
import com.hrms.backend.entity.*;
import com.hrms.backend.exception.EmployeeNotLinkedException;
import com.hrms.backend.exception.FieldValidationException;
import com.hrms.backend.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:leave-gov-emp-link-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
class LeaveGovernanceAndEmployeeLinkingTest {

    @Autowired private EmployeeService employeeService;
    @Autowired private EmployeeController employeeController;
    @Autowired private LeaveWorkflowController leaveWorkflowController;
    @Autowired private UserController userController;
    @Autowired private PayslipService payslipService;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private LeaveRequestRepository leaveRequestRepository;
    @Autowired private LeaveBalanceRepository leaveBalanceRepository;
    @Autowired private AttendanceRepository attendanceRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private Role roleEmployee;
    private Role roleManager;
    private Role roleHr;
    private Role roleSuper;

    @BeforeEach
    void seedRoles() {
        roleEmployee = ensureRole("EMPLOYEE");
        roleManager = ensureRole("MANAGER");
        roleHr = ensureRole("HR_ADMIN");
        roleSuper = ensureRole("SUPER_ADMIN");
    }

    private Role ensureRole(String name) {
        return roleRepository.findByName(name).orElseGet(() -> {
            Role r = new Role();
            r.setName(name);
            return roleRepository.save(r);
        });
    }

    private Authentication authAs(String email, String role) {
        return new UsernamePasswordAuthenticationToken(
                email, "pw", List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }

    private Employee createEmpWithLogin(String code, String first, String last, String email, String role, String mgr) {
        Employee emp = new Employee();
        emp.setEmployeeCode(code);
        emp.setFirstName(first);
        emp.setLastName(last);
        emp.setEmail(email);
        emp.setReportingManager(mgr);
        emp.setAccountHolderName(first + " " + last);
        emp.setCreateLogin(true);
        emp.setLoginRole(role);
        emp.setTemporaryPassword("Temp@1234");
        return employeeService.saveEmployee(emp);
    }

    @Test
    void itemsA_and_B_blockSelfApproval_enforceHierarchy_andEnrichLeaveResponse() {
        Employee mgr = createEmpWithLogin("EMP801", "Alice", "Manager", "alice.mgr@hrms.test", "MANAGER", null);
        Employee hr = createEmpWithLogin("EMP802", "Bob", "Hr", "bob.hr@hrms.test", "HR_ADMIN", null);
        Employee emp = createEmpWithLogin("EMP803", "Charlie", "Dev", "charlie.dev@hrms.test", "EMPLOYEE", "alice.mgr@hrms.test");

        // Manager applies for own leave (seed target-year balance if date crosses into next calendar year)
        LocalDate mgrLeaveDate = LocalDate.now().plusDays(2);
        if (leaveBalanceRepository.findByEmployeeIdAndLeaveTypeIgnoreCaseAndYear(
                mgr.getId(), "CASUAL", mgrLeaveDate.getYear()).isEmpty()) {
            LeaveBalance balance = new LeaveBalance();
            balance.setEmployeeId(mgr.getId());
            balance.setLeaveType("CASUAL");
            balance.setYear(mgrLeaveDate.getYear());
            balance.setTotalAllocated(12.0);
            balance.setUsedLeaves(0.0);
            balance.setRemainingBalance(12.0);
            leaveBalanceRepository.save(balance);
        }

        LeaveRequest mgrLeave = new LeaveRequest();
        mgrLeave.setEmployeeId(mgr.getId());
        mgrLeave.setLeaveType("CASUAL");
        mgrLeave.setStartDate(mgrLeaveDate);
        mgrLeave.setEndDate(mgrLeaveDate);
        ResponseEntity<?> createdMgrLeaveResp = leaveWorkflowController.applyForLeave(mgrLeave, authAs(mgr.getEmail(), "MANAGER"));
        LeaveRequest savedMgrLeave = (LeaveRequest) createdMgrLeaveResp.getBody();
        assertNotNull(savedMgrLeave);
        assertEquals("Alice Manager", savedMgrLeave.getEmployeeName());
        assertEquals("EMP801", savedMgrLeave.getEmployeeCode());

        // Manager tries to approve own leave -> 403 exact message
        ResponseEntity<?> selfApprove = leaveWorkflowController.approveLeave(
                savedMgrLeave.getId(), Map.of("comment", "self"), authAs(mgr.getEmail(), "MANAGER"));
        assertEquals(HttpStatus.FORBIDDEN, selfApprove.getStatusCode());
        assertEquals("You cannot approve or reject your own leave", ((Map<?, ?>) selfApprove.getBody()).get("message"));

        // HR approves Manager's leave -> 200 OK
        ResponseEntity<?> hrApprove = leaveWorkflowController.approveLeave(
                savedMgrLeave.getId(), Map.of("comment", "ok"), authAs(hr.getEmail(), "HR_ADMIN"));
        assertEquals(HttpStatus.OK, hrApprove.getStatusCode());

        // Employee applies -> appears in Manager's pending-approvals with employeeName & employeeCode
        LeaveRequest empLeave = new LeaveRequest();
        empLeave.setEmployeeId(emp.getId());
        empLeave.setLeaveType("CASUAL");
        empLeave.setStartDate(LocalDate.now().plusDays(4));
        empLeave.setEndDate(LocalDate.now().plusDays(4));
        leaveWorkflowController.applyForLeave(empLeave, authAs(emp.getEmail(), "EMPLOYEE"));

        List<LeaveRequest> pending = leaveWorkflowController.getPendingApprovals(authAs(mgr.getEmail(), "MANAGER")).getBody();
        assertNotNull(pending);
        assertEquals(1, pending.size());
        assertEquals("Charlie Dev", pending.get(0).getEmployeeName());
        assertEquals("EMP803", pending.get(0).getEmployeeCode());
    }

    @Test
    void itemsE_F_G_validations_emailSync_userGuard_andSafeDelete() {
        Employee mgr = createEmpWithLogin("EMP810", "Priya", "Lead", "priya.lead@hrms.test", "MANAGER", null);

        // Item E: invalid reportingManager & mismatched accountHolderName rejected
        Employee bad = new Employee();
        bad.setFirstName("Raju");
        bad.setLastName("Kumar");
        bad.setEmail("raju.k@hrms.test");
        bad.setReportingManager("nonexistent@hrms.test");
        bad.setAccountHolderName("Someone Else");
        FieldValidationException ex = assertThrows(FieldValidationException.class, () -> employeeService.saveEmployee(bad));
        assertTrue(ex.getErrors().containsKey("reportingManager"));
        assertTrue(ex.getErrors().containsKey("accountHolderName"));

        // Item G.1: Creating EMPLOYEE user without matching employee fails with 400
        UserCreationDto orphanUser = new UserCreationDto();
        orphanUser.setEmail("no.emp@hrms.test");
        orphanUser.setFullName("Orphan");
        orphanUser.setPassword("Pass@123");
        orphanUser.setRoleId(roleEmployee.getId());
        ResponseEntity<?> orphanResp = userController.createUser(orphanUser);
        assertEquals(HttpStatus.BAD_REQUEST, orphanResp.getStatusCode());
        assertEquals("No employee with this email. Create the employee first.", ((Map<?, ?>) orphanResp.getBody()).get("message"));

        // Item G.3: /employees/me & PayslipService return 404 EMPLOYEE_NOT_LINKED for unlinked login
        Authentication ghostAuth = authAs("ghost@hrms.test", "EMPLOYEE");
        SecurityContextHolder.getContext().setAuthentication(ghostAuth);
        ResponseEntity<?> meResp;
        try {
            meResp = employeeController.getOwnProfile(ghostAuth);
        } finally {
            SecurityContextHolder.clearContext();
        }
        assertEquals(HttpStatus.NOT_FOUND, meResp.getStatusCode());
        assertEquals("EMPLOYEE_NOT_LINKED", ((Map<?, ?>) meResp.getBody()).get("errorCode"));
        assertThrows(EmployeeNotLinkedException.class, () -> payslipService.getPayslipList(null, authAs("ghost@hrms.test", "EMPLOYEE")));

        // Item F.3 & G.4: Immutable employeeCode + email edit syncs users table
        Employee dev = createEmpWithLogin("EMP811", "Kiran", "Rao", "kiran.old@hrms.test", "EMPLOYEE", "EMP810");
        Employee codeEdit = new Employee();
        codeEdit.setEmployeeCode("EMP999");
        assertThrows(FieldValidationException.class, () -> employeeService.updateEmployee(dev.getId(), codeEdit));

        Employee emailEdit = new Employee();
        emailEdit.setEmail("kiran.new@hrms.test");
        employeeService.updateEmployee(dev.getId(), emailEdit);
        assertTrue(userRepository.findByEmailIgnoreCase("kiran.new@hrms.test").isPresent());

        // Item F.1: Cannot delete manager with direct reports (409)
        ResponseStatusException mgrDelEx = assertThrows(ResponseStatusException.class,
                () -> employeeService.deleteEmployee(mgr.getId(), "super@hrms.test"));
        assertEquals(HttpStatus.CONFLICT, mgrDelEx.getStatusCode());

        // Item F.1: Cannot delete employee with attendance history (409)
        Attendance att = new Attendance();
        att.setEmployee(dev);
        att.setAttendanceDate(LocalDate.now());
        att.setStatus("PRESENT");
        attendanceRepository.save(att);
        ResponseStatusException histDelEx = assertThrows(ResponseStatusException.class,
                () -> employeeService.deleteEmployee(dev.getId(), "super@hrms.test"));
        assertEquals(HttpStatus.CONFLICT, histDelEx.getStatusCode());

        // Item F.2: Deactivate disables login
        employeeService.deactivateEmployee(dev.getId(), "super@hrms.test");
        assertFalse(userRepository.findByEmailIgnoreCase("kiran.new@hrms.test").orElseThrow().getActive());

        // Item F.1: Clean employee without history or reports deletes employee + linked user
        Employee temp = createEmpWithLogin("EMP812", "Temp", "User", "temp.user@hrms.test", "EMPLOYEE", "EMP810");
        employeeService.deleteEmployee(temp.getId(), "super@hrms.test");
        assertTrue(employeeService.getEmployeeById(temp.getId()).isEmpty());
        assertTrue(userRepository.findByEmailIgnoreCase("temp.user@hrms.test").isEmpty());
    }
}