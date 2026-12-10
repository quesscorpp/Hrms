package com.hrms.backend.integration;

import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.LeaveBalance;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.entity.Role;
import com.hrms.backend.entity.User;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.LeaveBalanceRepository;
import com.hrms.backend.repository.LeaveRequestRepository;
import com.hrms.backend.repository.OrganizationRepository;
import com.hrms.backend.repository.RoleRepository;
import com.hrms.backend.repository.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:hrms-v46;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "manager.v46@test.com", roles = "MANAGER")
class LeaveWorkflowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EmployeeRepository employeeRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private LeaveBalanceRepository leaveBalanceRepository;

    @Autowired
    private LeaveRequestRepository leaveRequestRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    private Employee employee;

    @BeforeEach
    void setUp() {

        // Create or retrieve MANAGER role
        Role managerRole = roleRepository.findByName("MANAGER")
                .orElseGet(() -> {
                    Role role = new Role();
                    role.setName("MANAGER");
                    return roleRepository.save(role);
                });

        // Create manager user
        User manager = new User();
        manager.setEmail("manager.v46@test.com");
        manager.setFullName("V46 Test Manager");
        manager.setPassword("test-password");
        manager.setRole(managerRole);
        userRepository.save(manager);

        // Create organization
        Organization organization = new Organization();
        organization.setName("V46 Test Organization");
        organization = organizationRepository.save(organization);

        // Create manager employee record
        Employee managerEmployee = new Employee();
        managerEmployee.setEmployeeCode("V46-MGR-001");
        managerEmployee.setFirstName("V46 Test");
        managerEmployee.setLastName("Manager");
        managerEmployee.setEmail("manager.v46@test.com");
        managerEmployee.setStatus("ACTIVE");
        managerEmployee.setOrganization(organization);

        employeeRepository.save(managerEmployee);

        // Create employee who reports to the manager
        employee = new Employee();
        employee.setEmployeeCode("V46-EMP-001");
        employee.setFirstName("V46");
        employee.setLastName("Employee");
        employee.setEmail("employee.v46@test.com");
        employee.setStatus("ACTIVE");
        employee.setOrganization(organization);

        // Assign employee to manager
        employee.setReportingManager("V46 Test Manager");

        employee = employeeRepository.save(employee);

        // Create initial leave balance
        LeaveBalance leaveBalance = new LeaveBalance();
        leaveBalance.setEmployeeId(employee.getId());
        leaveBalance.setLeaveType("CASUAL");
        leaveBalance.setYear(2026);
        leaveBalance.setTotalAllocated(12.0);
        leaveBalance.setUsedLeaves(0.0);
        leaveBalance.setRemainingBalance(12.0);

        leaveBalanceRepository.save(leaveBalance);
    }

    @Test
    void testApplyApproveAndDeductLeaveBalance() throws Exception {

        // STEP 1: Apply for two days of casual leave
        String leaveRequestBody = """
                {
                  "employeeId": %d,
                  "leaveType": "CASUAL",
                  "startDate": "2026-12-14",
                  "endDate": "2026-12-15",
                  "reason": "V46 integration test"
                }
                """.formatted(employee.getId());

        String response = mockMvc.perform(
                        post("/api/v1/leaves")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(leaveRequestBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.totalDays").value(2.0))
                .andReturn()
                .getResponse()
                .getContentAsString();

        // Safely convert JsonPath numeric ID to Long
        Number leaveRequestIdNumber =
                com.jayway.jsonpath.JsonPath.read(response, "$.id");

        Long leaveRequestId = leaveRequestIdNumber.longValue();

        // STEP 2: Verify initial balance before approval
        LeaveBalance balanceBeforeApproval =
                leaveBalanceRepository
                        .findByEmployeeIdAndLeaveTypeIgnoreCaseAndYear(
                                employee.getId(),
                                "CASUAL",
                                2026)
                        .orElseThrow();

        assertEquals(0.0, balanceBeforeApproval.getUsedLeaves());
        assertEquals(12.0, balanceBeforeApproval.getRemainingBalance());

        // STEP 3: Approve leave as MANAGER
        mockMvc.perform(
                        post("/api/v1/leaves/{id}/approve", leaveRequestId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "comment": "Approved for V46 integration test"
                                        }
                                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.managerComment")
                        .value("Approved for V46 integration test"));

        // STEP 4: Verify leave request status
        var savedLeaveRequest =
                leaveRequestRepository.findById(leaveRequestId)
                        .orElseThrow();

        assertEquals("APPROVED", savedLeaveRequest.getStatus());
        assertEquals(2.0, savedLeaveRequest.getTotalDays());

        // STEP 5: Verify leave balance deduction
        LeaveBalance balanceAfterApproval =
                leaveBalanceRepository
                        .findByEmployeeIdAndLeaveTypeIgnoreCaseAndYear(
                                employee.getId(),
                                "CASUAL",
                                2026)
                        .orElseThrow();

        assertEquals(2.0, balanceAfterApproval.getUsedLeaves());
        assertEquals(10.0, balanceAfterApproval.getRemainingBalance());
    }
}