package com.hrms.backend.integration;

import com.hrms.backend.controller.LeaveWorkflowController;
import com.hrms.backend.controller.ProjectController;
import com.hrms.backend.controller.TeamCalendarController;
import com.hrms.backend.controller.TeamController;
import com.hrms.backend.dto.ProjectResponseDto;
import com.hrms.backend.dto.TeamCalendarEntryDto;
import com.hrms.backend.dto.TeamResponseDto;
import com.hrms.backend.entity.*;
import com.hrms.backend.repository.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:teams-projects-cal-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.open-in-view=false",
        "spring.flyway.enabled=false",
        "app.queue.worker.enabled=false"
})
class TeamsProjectsAndCalendarTest {

    @Autowired private TeamController teamController;
    @Autowired private ProjectController projectController;
    @Autowired private TeamCalendarController teamCalendarController;
    @Autowired private LeaveWorkflowController leaveWorkflowController;

    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private BranchRepository branchRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private EmployeeRepository employeeRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private LeaveRequestRepository leaveRequestRepository;
    @Autowired private TeamRepository teamRepository;
    @Autowired private TeamMemberRepository teamMemberRepository;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private Department engDept;
    private Department finDept;
    private Employee mgrA;
    private Employee mgrB;
    private Employee devEmp;
    private Employee finEmp;

    @BeforeEach
    void setUp() {
        projectRepository.deleteAll();
        teamMemberRepository.deleteAll();
        teamRepository.deleteAll();
        leaveRequestRepository.deleteAll();

        Organization org = organizationRepository.findAll().stream().findFirst().orElseGet(() -> {
            Organization o = new Organization();
            o.setName("Teams Test Org");
            o.setWeeklyOffDays("SATURDAY,SUNDAY");
            return organizationRepository.save(o);
        });

        Branch branch = branchRepository.findAll().stream().findFirst().orElseGet(() -> {
            Branch b = new Branch();
            b.setName("Teams HQ");
            b.setLocation("Hyd");
            b.setOrganization(org);
            return branchRepository.save(b);
        });

        engDept = departmentRepository.findFirstByNameIgnoreCase("Engineering").orElseGet(() -> {
            Department d = new Department();
            d.setName("Engineering");
            d.setCode("ENG");
            d.setBranch(branch);
            return departmentRepository.save(d);
        });

        finDept = departmentRepository.findFirstByNameIgnoreCase("Finance").orElseGet(() -> {
            Department d = new Department();
            d.setName("Finance");
            d.setCode("FIN");
            d.setBranch(branch);
            return departmentRepository.save(d);
        });

        mgrA = upsertEmployee("EMP-TM-M1", "Ravi", "Kumar", "mgr.a@teams.test", "Engineering", "Manager", null, org);
        mgrB = upsertEmployee("EMP-TM-M2", "Priya", "Nair", "mgr.b@teams.test", "Finance", "Manager", null, org);
        devEmp = upsertEmployee("EMP-TM-E1", "Ananya", "Rao", "ananya@teams.test", "Engineering", "Developer", "mgr.a@teams.test", org);
        finEmp = upsertEmployee("EMP-TM-E2", "Karan", "Mehta", "karan@teams.test", "Finance", "Analyst", "mgr.b@teams.test", org);

        upsertUser("hr@teams.test", "HR_ADMIN", org);
        upsertUser("mgr.a@teams.test", "MANAGER", org);
        upsertUser("mgr.b@teams.test", "MANAGER", org);
        upsertUser("ananya@teams.test", "EMPLOYEE", org);
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void hrms27_teamsMembersAndProjectsCrud_withRbacEnforcement() {
        Authentication hrAuth = authenticate("hr@teams.test", "ROLE_HR_ADMIN");

        // HR creates two teams across different departments
        TeamResponseDto platform = teamController.createTeam(Map.of(
                "name", "Platform",
                "departmentId", engDept.getId(),
                "leadEmployeeId", mgrA.getId()
        )).getBody();
        assertNotNull(platform);
        assertEquals("Engineering", platform.departmentName());
        assertEquals("Ravi Kumar", platform.lead().name());

        TeamResponseDto treasury = teamController.createTeam(Map.of(
                "name", "Treasury",
                "departmentId", finDept.getId(),
                "leadEmployeeId", mgrB.getId()
        )).getBody();
        assertNotNull(treasury);

        // Duplicate team name (case-insensitive) -> 409 Conflict
        ResponseStatusException dupTeam = assertThrows(ResponseStatusException.class, () ->
                teamController.createTeam(Map.of("name", "platform", "departmentId", engDept.getId())));
        assertEquals(409, dupTeam.getStatusCode().value());

        // Add same employee to two teams (multi-team supported) + block duplicate in same team
        TeamResponseDto withMember = teamController.addMember(platform.id(), Map.of("employeeId", devEmp.getId())).getBody();
        assertNotNull(withMember);
        assertEquals(1, withMember.members().size());
        assertEquals("Ananya Rao", withMember.members().get(0).name());

        ResponseStatusException dupMember = assertThrows(ResponseStatusException.class, () ->
                teamController.addMember(platform.id(), Map.of("employeeId", devEmp.getId())));
        assertEquals(409, dupMember.getStatusCode().value());

        teamController.addMember(treasury.id(), Map.of("employeeId", devEmp.getId()));

        // Create projects for each team
        ProjectResponseDto hrmsProj = projectController.createProject(Map.of(
                "name", "HRMS v2",
                "teamId", platform.id()
        )).getBody();
        assertNotNull(hrmsProj);
        assertEquals("Platform", hrmsProj.teamName());

        ProjectResponseDto auditProj = projectController.createProject(Map.of(
                "name", "Audit Tool",
                "teamId", treasury.id()
        )).getBody();
        assertNotNull(auditProj);

        // HR sees all teams and all projects
        assertEquals(2, teamController.listTeams(null, null, hrAuth).getBody().size());
        assertEquals(2, projectController.listProjects(null, null, null, hrAuth).getBody().size());

        // Manager A sees ONLY their own team ("Platform") and its project ("HRMS v2"), and CANNOT edit
        Authentication mgrAAuth = authenticate("mgr.a@teams.test", "ROLE_MANAGER");
        List<TeamResponseDto> mgrATeams = teamController.listTeams(null, null, mgrAAuth).getBody();
        assertEquals(1, mgrATeams.size());
        assertEquals("Platform", mgrATeams.get(0).name());
        assertEquals(1, mgrATeams.get(0).projects().size());
        assertEquals("HRMS v2", mgrATeams.get(0).projects().get(0).name());

        List<ProjectResponseDto> mgrAProjects = projectController.listProjects(null, null, null, mgrAAuth).getBody();
        assertEquals(1, mgrAProjects.size());
        assertEquals("HRMS v2", mgrAProjects.get(0).name());

        // Manager cannot create/update/delete Teams, Members, or Projects
        assertThrows(AccessDeniedException.class, () ->
                teamController.createTeam(Map.of("name", "Blocked Team", "departmentId", engDept.getId())));
        assertThrows(AccessDeniedException.class, () ->
                teamController.addMember(platform.id(), Map.of("employeeId", finEmp.getId())));
        assertThrows(AccessDeniedException.class, () ->
                projectController.createProject(Map.of("name", "Blocked Proj", "teamId", platform.id())));

        // HR updates and deletes cleanly
        authenticate("hr@teams.test", "ROLE_HR_ADMIN");
        TeamResponseDto updatedTeam = teamController.updateTeam(platform.id(), Map.of("name", "Platform Core")).getBody();
        assertEquals("Platform Core", updatedTeam.name());

        ProjectResponseDto updatedProj = projectController.updateProject(hrmsProj.id(), Map.of("name", "HRMS v3")).getBody();
        assertEquals("HRMS v3", updatedProj.name());

        TeamResponseDto afterRemove = teamController.removeMember(platform.id(), devEmp.getId()).getBody();
        assertTrue(afterRemove.members().isEmpty());

        projectController.deleteProject(hrmsProj.id());
        teamController.deleteTeam(platform.id());
        assertEquals(1, teamRepository.count());
    }

    @Test
    void hrms33_andHrms35_filteredTeamCalendarAndRealEmployeeNames() {
        Authentication hrAuth = authenticate("hr@teams.test", "ROLE_HR_ADMIN");

        TeamResponseDto engTeam = teamController.createTeam(Map.of(
                "name", "Core Backend",
                "departmentId", engDept.getId(),
                "leadEmployeeId", mgrA.getId()
        )).getBody();
        teamController.addMember(engTeam.id(), Map.of("employeeId", devEmp.getId()));

        TeamResponseDto finTeam = teamController.createTeam(Map.of(
                "name", "Payroll Ops",
                "departmentId", finDept.getId(),
                "leadEmployeeId", mgrB.getId()
        )).getBody();
        teamController.addMember(finTeam.id(), Map.of("employeeId", finEmp.getId()));

        ProjectResponseDto engProj = projectController.createProject(Map.of(
                "name", "API Gateway",
                "teamId", engTeam.id()
        )).getBody();
        ProjectResponseDto finProj = projectController.createProject(Map.of(
                "name", "Tax Engine",
                "teamId", finTeam.id()
        )).getBody();

        saveApprovedLeave(devEmp.getId(), LocalDate.of(2027, 1, 10), LocalDate.of(2027, 1, 12));
        saveApprovedLeave(finEmp.getId(), LocalDate.of(2027, 1, 15), LocalDate.of(2027, 1, 16));

        // 1. Filter by deptId -> only Engineering employee returned, with real full name (no "Employee#N")
        List<TeamCalendarEntryDto> engCal = teamCalendarController.getTeamCalendar(
                engDept.getId(), null, null, null, "2027-01", null, null, null, null, "APPROVED", hrAuth).getBody();
        assertEquals(1, engCal.size());
        assertEquals(devEmp.getId(), engCal.get(0).employeeId());
        assertEquals("Ananya Rao", engCal.get(0).employeeName());
        assertFalse(engCal.get(0).employeeName().startsWith("Employee#"));

        // 2. Filter by teamId -> only Payroll Ops employee returned
        List<TeamCalendarEntryDto> finTeamCal = teamCalendarController.getTeamCalendar(
                null, null, finTeam.id(), null, "2027-01", null, null, null, null, "APPROVED", hrAuth).getBody();
        assertEquals(1, finTeamCal.size());
        assertEquals("Karan Mehta", finTeamCal.get(0).employeeName());

        // 3. Filter by projectId -> only API Gateway project's team member returned
        List<TeamCalendarEntryDto> projCal = teamCalendarController.getTeamCalendar(
                null, null, null, engProj.id(), "2027-01", null, null, null, null, "APPROVED", hrAuth).getBody();
        assertEquals(1, projCal.size());
        assertEquals("Ananya Rao", projCal.get(0).employeeName());

        // 4. Cross-filter mismatch (Engineering dept + Finance project) -> empty list
        List<TeamCalendarEntryDto> mismatch = teamCalendarController.getTeamCalendar(
                engDept.getId(), null, null, finProj.id(), "2027-01", null, null, null, null, "APPROVED", hrAuth).getBody();
        assertTrue(mismatch.isEmpty());

        // 5. HRMS-35: GET /api/v1/leaves?status=APPROVED&departmentId=&teamId=&projectId=
        List<LeaveRequest> filteredLeaves = leaveWorkflowController.getAllLeaves(
                "APPROVED", engDept.getId(), null, engTeam.id(), engProj.id(), hrAuth).getBody();
        assertEquals(1, filteredLeaves.size());
        assertEquals("Ananya Rao", filteredLeaves.get(0).getEmployeeName());
    }

    private Employee upsertEmployee(String code, String first, String last, String email,
                                    String dept, String desig, String reportingMgr, Organization org) {
        return employeeRepository.findFirstByEmailIgnoreCase(email).orElseGet(() -> {
            Employee e = new Employee();
            e.setEmployeeCode(code);
            e.setFirstName(first);
            e.setLastName(last);
            e.setEmail(email);
            e.setDepartment(dept);
            e.setDesignation(desig);
            e.setReportingManager(reportingMgr);
            e.setStatus("ACTIVE");
            e.setOrganization(org);
            return employeeRepository.save(e);
        });
    }

    private void upsertUser(String email, String roleName, Organization org) {
        Role role = roleRepository.findByName(roleName).orElseGet(() -> {
            Role r = new Role();
            r.setName(roleName);
            return roleRepository.save(r);
        });
        userRepository.findByEmailIgnoreCase(email).orElseGet(() -> {
            User u = new User();
            u.setEmail(email);
            u.setPassword(passwordEncoder.encode("Pass@123"));
            u.setFullName(email);
            u.setRole(role);
            u.setOrganization(org);
            u.setActive(true);
            return userRepository.save(u);
        });
    }

    private void saveApprovedLeave(Long empId, LocalDate start, LocalDate end) {
        LeaveRequest lr = new LeaveRequest();
        lr.setEmployeeId(empId);
        lr.setLeaveType("CASUAL");
        lr.setStartDate(start);
        lr.setEndDate(end);
        lr.setTotalDays(2.0);
        lr.setReason("Vacation");
        lr.setStatus("APPROVED");
        leaveRequestRepository.save(lr);
    }

    private Authentication authenticate(String email, String role) {
        Authentication auth = new UsernamePasswordAuthenticationToken(
                email, null, List.of(new SimpleGrantedAuthority(role)));
        SecurityContextHolder.getContext().setAuthentication(auth);
        return auth;
    }
}