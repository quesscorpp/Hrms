package com.hrms.backend;

import com.hrms.backend.controller.DepartmentController;
import com.hrms.backend.controller.DesignationController;
import com.hrms.backend.controller.LeavePolicyController;
import com.hrms.backend.entity.Department;
import com.hrms.backend.entity.Designation;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.LeavePolicy;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.LeavePolicyRepository;
import com.hrms.backend.repository.OrganizationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.TimeZone;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:hrms-leave-org-masters-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.properties.hibernate.jdbc.time_zone=Asia/Kolkata",
    "spring.flyway.enabled=false",
    "app.storage.type=local"
})
class LeavePolicyAndOrgMastersTest {

    static {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
    }

    @Autowired
    private LeavePolicyRepository leavePolicyRepository;

    @Autowired
    private LeavePolicyController leavePolicyController;

    @Autowired
    private DepartmentController departmentController;

    @Autowired
    private DesignationController designationController;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private EmployeeRepository employeeRepository;

    private Authentication authWithRole(String email, String role) {
        return new UsernamePasswordAuthenticationToken(
                email, null, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }

    @Test
    void defaultLeavePoliciesAreSeededAndCrudWorks() {
        assertTrue(leavePolicyRepository.existsByLeaveTypeIgnoreCase("CASUAL"));
        assertTrue(leavePolicyRepository.existsByLeaveTypeIgnoreCase("SICK"));
        assertTrue(leavePolicyRepository.existsByLeaveTypeIgnoreCase("EARNED"));

        Authentication hrAuth = authWithRole("hr@test.com", "HR_ADMIN");
        Authentication empAuth = authWithRole("emp@test.com", "EMPLOYEE");

        LeavePolicy custom = new LeavePolicy("MATERNITY", 180, false);
        assertEquals(403, leavePolicyController.createPolicy(custom, empAuth).getStatusCode().value());

        ResponseEntity<?> createdResp = leavePolicyController.createPolicy(custom, hrAuth);
        assertEquals(201, createdResp.getStatusCode().value());
        LeavePolicy created = (LeavePolicy) createdResp.getBody();
        assertNotNull(created);
        assertNotNull(created.getId());

        LeavePolicy updateReq = new LeavePolicy("MATERNITY", 182, true);
        ResponseEntity<?> updatedResp = leavePolicyController.updatePolicy(created.getId(), updateReq, hrAuth);
        assertEquals(200, updatedResp.getStatusCode().value());
        LeavePolicy updated = (LeavePolicy) updatedResp.getBody();
        assertEquals(182, updated.getAnnualQuota());
        assertTrue(updated.getCarryForwardAllowed());

        ResponseEntity<?> deleteResp = leavePolicyController.deletePolicy(created.getId(), hrAuth);
        assertEquals(200, deleteResp.getStatusCode().value());
        assertFalse(leavePolicyRepository.existsById(created.getId()));
    }

    @Test
    void departmentAndDesignationCrudEnforces409WhenInUse() {
        Authentication hrAuth = authWithRole("hr@test.com", "HR_ADMIN");
        Authentication empAuth = authWithRole("emp@test.com", "EMPLOYEE");

        // Create Department without explicit branch (auto-resolves default branch)
        Department deptReq = new Department();
        deptReq.setName("Engineering");
        deptReq.setCode("ENG");
        assertEquals(403, departmentController.createDepartment(deptReq, empAuth).getStatusCode().value());

        ResponseEntity<?> deptResp = departmentController.createDepartment(deptReq, hrAuth);
        assertEquals(201, deptResp.getStatusCode().value());
        Department dept = (Department) deptResp.getBody();
        assertNotNull(dept);
        assertEquals("ENG", dept.getCode());

        // Create Designation without explicit department (auto-resolves existing department)
        Designation desigReq = new Designation();
        desigReq.setName("Software Developer");
        desigReq.setCode("SDE");
        ResponseEntity<?> desigResp = designationController.createDesignation(desigReq, hrAuth);
        assertEquals(201, desigResp.getStatusCode().value());
        Designation desig = (Designation) desigResp.getBody();
        assertNotNull(desig);
        assertEquals("SDE", desig.getCode());

        // Attach an employee using this department & designation
        Organization org = organizationRepository.findAll().stream().findFirst().orElseThrow();
        Employee emp = new Employee();
        emp.setEmployeeCode("EMP-MASTER-1");
        emp.setFirstName("Anita");
        emp.setLastName("Rao");
        emp.setEmail("anita.master@test.com");
        emp.setDepartment("Engineering");
        emp.setDesignation("Software Developer");
        emp.setStatus("ACTIVE");
        emp.setOrganization(org);
        employeeRepository.save(emp);

        // Deleting in-use department or designation must return 409 Conflict
        assertEquals(409, departmentController.deleteDepartment(dept.getId(), hrAuth).getStatusCode().value());
        assertEquals(409, designationController.deleteDesignation(desig.getId(), hrAuth).getStatusCode().value());

        // Create an unused department and designation -> update and delete should succeed
        Department unusedDeptReq = new Department();
        unusedDeptReq.setName("Temp Dept");
        unusedDeptReq.setCode("TMP");
        Department unusedDept = (Department) departmentController.createDepartment(unusedDeptReq, hrAuth).getBody();
        assertNotNull(unusedDept);

        Department renameDept = new Department();
        renameDept.setName("Temp Dept Renamed");
        renameDept.setCode("TMPR");
        assertEquals(200, departmentController.updateDepartment(unusedDept.getId(), renameDept, hrAuth).getStatusCode().value());
        assertEquals(200, departmentController.deleteDepartment(unusedDept.getId(), hrAuth).getStatusCode().value());

        Designation unusedDesigReq = new Designation();
        unusedDesigReq.setName("Temp Role");
        unusedDesigReq.setCode("TRL");
        Designation unusedDesig = (Designation) designationController.createDesignation(unusedDesigReq, hrAuth).getBody();
        assertNotNull(unusedDesig);
        assertEquals(200, designationController.deleteDesignation(unusedDesig.getId(), hrAuth).getStatusCode().value());
    }
}