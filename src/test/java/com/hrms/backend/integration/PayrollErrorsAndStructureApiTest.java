package com.hrms.backend.integration;

import com.hrms.backend.controller.AuthController;
import com.hrms.backend.controller.PayrollController;
import com.hrms.backend.entity.PayrollBatch;
import com.hrms.backend.entity.PayrollProcessingError;
import com.hrms.backend.entity.SalaryStructure;
import com.hrms.backend.repository.PayrollProcessingErrorRepository;
import com.hrms.backend.repository.RoleRepository;
import com.hrms.backend.repository.SalaryStructureRepository;
import com.hrms.backend.service.PayrollBatchService;
import com.hrms.backend.service.PayrollProcessingService.PayrollErrorItem;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:hrms-errors-and-structures;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
class PayrollErrorsAndStructureApiTest {

    @Autowired
    private PayrollController payrollController;

    @Autowired
    private AuthController authController;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private PayrollBatchService payrollBatchService;

    @Autowired
    private PayrollProcessingErrorRepository errorRepository;

    @Autowired
    private SalaryStructureRepository structureRepository;

    @Test
    void financeAdminRoleIsSeededAndSignupValidatesCompanyAndDuplicateEmail() {
        assertTrue(roleRepository.findByName("FINANCE_ADMIN").isPresent());

        ResponseEntity<?> missingCompany = authController.signup(Map.of(
                "fullName", "Finance Lead",
                "email", "finance.lead@hrms.test",
                "password", "StrongPass@123"
        ));
        assertEquals(HttpStatus.BAD_REQUEST, missingCompany.getStatusCode());

        ResponseEntity<?> response = authController.signup(Map.of(
                "fullName", "Finance Lead",
                "email", "finance.lead@hrms.test",
                "companyName", "Acme Corp",
                "password", "StrongPass@123",
                "role", "FINANCE_ADMIN"
        ));
        assertEquals(HttpStatus.OK, response.getStatusCode());

        ResponseEntity<?> duplicate = authController.signup(Map.of(
                "fullName", "Finance Lead",
                "email", "finance.lead@hrms.test",
                "companyName", "Acme Corp",
                "password", "StrongPass@123"
        ));
        assertEquals(HttpStatus.CONFLICT, duplicate.getStatusCode());
    }

    @Test
    void structureGetByDesignationUpdateAndUpsertWorkCleanly() {
        SalaryStructure initial = new SalaryStructure();
        initial.setDesignation("Software Engineer");
        initial.setTotalEarnings(42000.0);
        Map<String, Double> comps = new LinkedHashMap<>();
        comps.put("Basic Salary", 30000.0);
        comps.put("HRA", 12000.0);
        initial.setComponents(comps);

        ResponseEntity<?> created = payrollController.saveSalaryStructure(initial);
        assertEquals(HttpStatus.CREATED, created.getStatusCode());
        SalaryStructure saved = (SalaryStructure) created.getBody();
        assertNotNull(saved);
        assertNotNull(saved.getId());

        ResponseEntity<?> fetched = payrollController.getStructureByDesignation("software engineer");
        assertEquals(HttpStatus.OK, fetched.getStatusCode());
        assertEquals(42000.0, ((SalaryStructure) fetched.getBody()).getTotalEarnings());

        ResponseEntity<?> missing = payrollController.getStructureByDesignation("Nonexistent Role");
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatusCode());

        SalaryStructure updatedReq = new SalaryStructure();
        updatedReq.setDesignation("Software Engineer");
        updatedReq.setTotalEarnings(50000.0);
        Map<String, Double> updatedComps = new LinkedHashMap<>();
        updatedComps.put("Basic Salary", 35000.0);
        updatedComps.put("HRA", 15000.0);
        updatedReq.setComponents(updatedComps);

        ResponseEntity<?> updated = payrollController.updateSalaryStructure(saved.getId(), updatedReq);
        assertEquals(HttpStatus.OK, updated.getStatusCode());
        assertEquals(50000.0, ((SalaryStructure) updated.getBody()).getTotalEarnings());
        assertEquals(1, structureRepository.findAll().size());
    }

    @Test
    void processErrorsEndpointReturnsLatestBatchErrorsForMonth() {
        String month = "2026-11";
        PayrollBatch v1 = payrollBatchService.createNextVersionBatch(month, "SYSTEM");
        errorRepository.save(new PayrollProcessingError(
                v1.getId(), month, 101L, "Alice", "MISSING_PAN", "PAN number is required"
        ));

        PayrollBatch v2 = payrollBatchService.createNextVersionBatch(month, "SYSTEM");
        errorRepository.save(new PayrollProcessingError(
                v2.getId(), month, 102L, "Bob", "INVALID_BANK_ACCOUNT", "Bank account must be 9-18 digits"
        ));

        ResponseEntity<List<PayrollErrorItem>> response = payrollController.getPayrollProcessErrors(month);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        List<PayrollErrorItem> errors = response.getBody();
        assertNotNull(errors);
        assertEquals(1, errors.size());
        assertEquals(102L, errors.get(0).employeeId());
        assertEquals("Bob", errors.get(0).employeeName());
        assertEquals("INVALID_BANK_ACCOUNT", errors.get(0).errorCode());

        ResponseEntity<List<PayrollErrorItem>> emptyResp = payrollController.getPayrollProcessErrors("2025-01");
        assertEquals(HttpStatus.OK, emptyResp.getStatusCode());
        assertTrue(emptyResp.getBody().isEmpty());
    }
}