package com.hrms.backend.compliance;

import com.hrms.backend.entity.DataRetentionPolicy;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OrganizationRepository;
import com.hrms.backend.service.DpdpComplianceService;
import com.hrms.backend.service.DynamicReportService;
import com.hrms.backend.service.FeatureFlagService;
import com.hrms.backend.util.PiiMaskingUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:stage8-9-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "app.storage.type=local"
})
class Stage8To9ComplianceAndReportsTest {

    @Autowired private DynamicReportService dynamicReportService;
    @Autowired private DpdpComplianceService complianceService;
    @Autowired private FeatureFlagService featureFlagService;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private EmployeeRepository employeeRepository;

    private Organization ensureOrg(String name) {
        Organization org = new Organization();
        org.setName(name);
        return organizationRepository.saveAndFlush(org);
    }

    @Test
    void taskN81_dynamicReports_paginatesAndStreamsCsvAndXlsx() throws Exception {
        Organization org = ensureOrg("Quess Reports Org");
        Employee emp = new Employee();
        emp.setOrganization(org);
        emp.setEmployeeCode("RPT001");
        emp.setFirstName("Report");
        emp.setLastName("User");
        emp.setEmail("report.user@hrms.test");
        emp.setDepartment("Engineering");
        emp.setDesignation("Developer");
        emp.setState("Telangana");
        emp.setStatus("ACTIVE");
        employeeRepository.saveAndFlush(emp);

        Map<String, Object> preview = dynamicReportService.previewReport(
                "EMPLOYEES", org.getId(), "ACTIVE", "Engineering", null, 0, 50);
        assertEquals("EMPLOYEES", preview.get("reportType"));
        assertTrue(((Number) preview.get("rowCount")).intValue() >= 1);

        ByteArrayOutputStream csvOut = new ByteArrayOutputStream();
        dynamicReportService.streamCsv("EMPLOYEES", org.getId(), "ACTIVE", "Engineering", null, csvOut);
        String csv = csvOut.toString(StandardCharsets.UTF_8);
        assertTrue(csv.contains("EmployeeCode"));
        assertTrue(csv.contains("RPT001"));

        ByteArrayOutputStream xlsxOut = new ByteArrayOutputStream();
        dynamicReportService.streamXlsx("EMPLOYEES", org.getId(), "ACTIVE", "Engineering", null, xlsxOut);
        byte[] bytes = xlsxOut.toByteArray();
        assertTrue(bytes.length > 100);
        assertEquals('P', (char) bytes[0]); // ZIP/XLSX magic header PK
        assertEquals('K', (char) bytes[1]);
    }

    @Test
    void taskN91_dpdpPiiMaskingAndRetentionPolicies() {
        String rawLog = "Employee PAN=ABCDE1234F Aadhaar=1234 5678 9012 Bank=987654321012 Email=naresh@quess.com Phone=+91 9876543210";
        String masked = PiiMaskingUtil.maskPii(rawLog);

        assertFalse(masked.contains("ABCDE1234F"));
        assertTrue(masked.contains("AB******4F"));
        assertFalse(masked.contains("1234 5678 9012"));
        assertTrue(masked.contains("XXXX-XXXX-9012"));
        assertFalse(masked.contains("987654321012"));
        assertFalse(masked.contains("naresh@quess.com"));
        assertTrue(masked.contains("n***@quess.com"));
        assertFalse(masked.contains("9876543210"));

        Organization org = ensureOrg("Quess DPDP Org");
        DataRetentionPolicy policy = complianceService.upsertPolicy(
                org.getId(), "RECEIPTS", "receipts/", 365, true, "super@hrms.test");
        assertEquals("RECEIPTS", policy.getDataCategory());
        assertEquals("receipts/", policy.getS3Prefix());
        assertEquals(365, policy.getRetentionDays());

        Map<String, Object> applyResult = complianceService.applyS3LifecyclePolicies(org.getId(), "super@hrms.test");
        assertEquals(1, applyResult.get("rulesCount"));
        assertEquals(false, applyResult.get("appliedToAws")); // local storage mode in tests
    }

    @Test
    void taskN92_perOrgFeatureFlags_areIsolatedPerOrganization() {
        Organization orgA = ensureOrg("Org Alpha");
        Organization orgB = ensureOrg("Org Beta");

        assertTrue(featureFlagService.isEnabled(orgA.getId(), "EXPENSES"));
        assertTrue(featureFlagService.isEnabled(orgB.getId(), "EXPENSES"));

        featureFlagService.setFlag(orgA.getId(), "EXPENSES", false, "Disabled for Org Alpha pilot", "super@hrms.test");

        assertFalse(featureFlagService.isEnabled(orgA.getId(), "EXPENSES"));
        assertTrue(featureFlagService.isEnabled(orgB.getId(), "EXPENSES"));

        Map<String, Boolean> orgAFlags = featureFlagService.getEffectiveFlags(orgA.getId());
        assertEquals(false, orgAFlags.get("EXPENSES"));
        assertEquals(true, orgAFlags.get("ASSETS"));
    }
}