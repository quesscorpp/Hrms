package com.hrms.backend;

import static org.junit.jupiter.api.Assertions.*;

import com.hrms.backend.controller.EmployeeController;
import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OrganizationRepository;
import com.hrms.backend.service.DocumentUploadService;
import com.hrms.backend.service.EmployeeService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {
	    "spring.datasource.url=jdbc:h2:mem:hrms-employee-core-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
	    "spring.datasource.driver-class-name=org.h2.Driver",
	    "spring.datasource.username=sa",
	    "spring.datasource.password=",
	    "spring.jpa.hibernate.ddl-auto=create-drop",
	    "spring.flyway.enabled=false",
	    "app.storage.type=local"
	})
@Transactional
class EmployeeCoreAndDocumentUploadTest {

    @Autowired private EmployeeService employeeService;
    @Autowired private EmployeeController employeeController;
    @Autowired private DocumentUploadService documentUploadService;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private EmployeeRepository employeeRepository;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createAndUpdateEmployeeWritesAuditLogsAndPersistsMasterFields() {
        setAuth("hr@hrms.com", "ROLE_HR_ADMIN");

        Organization org = new Organization();
        org.setName("Test Org N37");
        org = organizationRepository.save(org);

        Employee emp = new Employee();
        emp.setEmployeeCode("EMP-N37-001");
        emp.setFirstName("Aarav");
        emp.setLastName("Rao");
        emp.setEmail("aarav.n37@hrms.com");
        emp.setDepartment("Engineering");
        emp.setDesignation("Java Developer");
        emp.setDateOfBirth(LocalDate.of(1998, 5, 10));
        emp.setJoiningDate(LocalDate.of(2025, 1, 15));
        emp.setEmploymentType("FULL_TIME");
        emp.setPanNumber("ABCDE1234F");
        emp.setUanNumber("100123456789");
        emp.setBankName("HDFC Bank");
        emp.setIfscCode("HDFC0001234");
        emp.setOrganization(org);

        Employee saved = employeeService.saveEmployee(emp);
        assertNotNull(saved.getId());
        assertNotNull(saved.getCreatedAt());

        Employee patch = new Employee();
        patch.setDesignation("Senior Java Developer");
        patch.setEmergencyContactName("Kiran Rao");
        Employee updated = employeeService.updateEmployee(saved.getId(), patch);

        assertEquals("Senior Java Developer", updated.getDesignation());
        assertEquals("Kiran Rao", updated.getEmergencyContactName());

        List<AuditLog> logs = employeeService.getEmployeeAuditLogs(saved.getId());
        assertEquals(2, logs.size());
        assertEquals("EMPLOYEE_UPDATED", logs.get(0).getAction());
        assertEquals("hr@hrms.com", logs.get(0).getPerformedBy());
        assertEquals("EMPLOYEE_CREATED", logs.get(1).getAction());
    }

    @Test
    void employeeCanViewOwnProfileButGetsForbiddenForOtherEmployee() {
        Organization org = new Organization();
        org.setName("Test Org N38");
        org = organizationRepository.save(org);

        Employee emp1 = createSampleEmployee("EMP-N38-1", "emp1.n38@hrms.com", org);
        Employee emp2 = createSampleEmployee("EMP-N38-2", "emp2.n38@hrms.com", org);

        UsernamePasswordAuthenticationToken emp1Auth = setAuth("emp1.n38@hrms.com", "ROLE_EMPLOYEE");

        ResponseEntity<?> ownResp = employeeController.getEmployee(emp1.getId(), emp1Auth);
        assertEquals(HttpStatus.OK, ownResp.getStatusCode());

        ResponseEntity<?> otherResp = employeeController.getEmployee(emp2.getId(), emp1Auth);
        assertEquals(HttpStatus.FORBIDDEN, otherResp.getStatusCode());

        UsernamePasswordAuthenticationToken hrAuth = setAuth("hr@hrms.com", "ROLE_HR_ADMIN");
        ResponseEntity<?> hrResp = employeeController.getEmployee(emp2.getId(), hrAuth);
        assertEquals(HttpStatus.OK, hrResp.getStatusCode());
    }

    @Test
    void documentPresignedUrlValidatesPdfJpgAndUnderFiveMb() {
        Map<String, Object> pdfResult = documentUploadService.generateDocumentPresignedUrl(
                "pan-card.pdf", "application/pdf", 1024L * 500, 10L);
        assertNotNull(pdfResult.get("uploadUrl"));
        assertTrue(pdfResult.get("objectKey").toString().startsWith("documents/emp-10/"));

        Map<String, Object> jpgResult = documentUploadService.generateDocumentPresignedUrl(
                "photo.jpg", "image/jpeg", 2L * 1024 * 1024, 10L);
        assertNotNull(jpgResult.get("fileUrl"));

        assertThrows(IllegalArgumentException.class, () ->
                documentUploadService.generateDocumentPresignedUrl("script.exe", "application/octet-stream", 1024L, 10L));

        assertThrows(IllegalArgumentException.class, () ->
                documentUploadService.generateDocumentPresignedUrl("fake.pdf", "image/jpeg", 1024L, 10L));

        assertThrows(IllegalArgumentException.class, () ->
                documentUploadService.generateDocumentPresignedUrl("huge.pdf", "application/pdf", 5L * 1024 * 1024, 10L));
    }

    private Employee createSampleEmployee(String code, String email, Organization org) {
        Employee e = new Employee();
        e.setEmployeeCode(code);
        e.setFirstName("Test");
        e.setLastName("User");
        e.setEmail(email);
        e.setDepartment("HR");
        e.setDesignation("Analyst");
        e.setOrganization(org);
        return employeeRepository.save(e);
    }

    private UsernamePasswordAuthenticationToken setAuth(String email, String role) {
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                email, null, List.of(new SimpleGrantedAuthority(role)));
        SecurityContextHolder.getContext().setAuthentication(auth);
        return auth;
    }
}