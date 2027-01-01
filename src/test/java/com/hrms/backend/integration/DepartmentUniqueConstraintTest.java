package com.hrms.backend.integration;

import com.hrms.backend.controller.DepartmentController;
import com.hrms.backend.entity.Branch;
import com.hrms.backend.entity.Department;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.repository.BranchRepository;
import com.hrms.backend.repository.DepartmentRepository;
import com.hrms.backend.repository.OrganizationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:dept-unique-constraint-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.open-in-view=false",
        "spring.flyway.enabled=false",
        "app.queue.worker.enabled=false"
})
class DepartmentUniqueConstraintTest {

    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private BranchRepository branchRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private DepartmentController departmentController;

    @Test
    void tcM05074_databaseEnforcesUniqueDepartmentName_andControllerReturns409() {
        Organization org = new Organization();
        org.setName("Dept Unique Org");
        org.setWeeklyOffDays("SATURDAY,SUNDAY");
        org = organizationRepository.saveAndFlush(org);

        Branch branch = new Branch();
        branch.setName("Dept Unique HQ");
        branch.setLocation("Hyderabad");
        branch.setOrganization(org);
        branch = branchRepository.saveAndFlush(branch);

        Department first = new Department();
        first.setName("Platform Engineering");
        first.setCode("PLAT");
        first.setBranch(branch);
        departmentRepository.saveAndFlush(first);

        // 1. Direct DB insert with duplicate department name must fail with DataIntegrityViolationException
        Department duplicate = new Department();
        duplicate.setName("Platform Engineering");
        duplicate.setCode("PLAT2");
        duplicate.setBranch(branch);
        assertThrows(DataIntegrityViolationException.class, () -> departmentRepository.saveAndFlush(duplicate));

        // 2. Controller rejects case-insensitive duplicate with 409 CONFLICT
        var hrAuth = new UsernamePasswordAuthenticationToken(
                "hr@hrms.test", null, List.of(new SimpleGrantedAuthority("ROLE_HR_ADMIN")));

        Department caseVariant = new Department();
        caseVariant.setName("  platform engineering  ");
        caseVariant.setBranch(branch);
        ResponseEntity<?> createResp = departmentController.createDepartment(caseVariant, hrAuth);
        assertEquals(HttpStatus.CONFLICT, createResp.getStatusCode());

        // 3. Updating another department to an existing name returns 409 CONFLICT
        Department second = new Department();
        second.setName("Quality Assurance");
        second.setCode("QA");
        second.setBranch(branch);
        second = departmentRepository.saveAndFlush(second);

        Department renameToDuplicate = new Department();
        renameToDuplicate.setName("platform engineering");
        ResponseEntity<?> updateResp = departmentController.updateDepartment(second.getId(), renameToDuplicate, hrAuth);
        assertEquals(HttpStatus.CONFLICT, updateResp.getStatusCode());
    }
}