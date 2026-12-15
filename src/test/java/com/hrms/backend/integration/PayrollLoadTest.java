package com.hrms.backend.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.entity.Payroll;
import com.hrms.backend.entity.SalaryStructure;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OrganizationRepository;
import com.hrms.backend.repository.PayrollRepository;
import com.hrms.backend.repository.SalaryStructureRepository;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:hrms-v30;DB_CLOSE_DELAY=-1",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.flyway.enabled=false",
    "spring.data.redis.repositories.enabled=false"
})
@AutoConfigureMockMvc(addFilters = false)
class PayrollLoadTest {

    private static final int EMPLOYEE_COUNT = 500;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EmployeeRepository employeeRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private SalaryStructureRepository salaryStructureRepository;

    @Autowired
    private PayrollRepository payrollRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void testPayrollProcessingFor500Employees() throws Exception {

        // 1. Create test organization
        Organization organization = new Organization();
        organization.setName("V30 Load Test Organization");
        organization = organizationRepository.save(organization);

        // 2. Create salary structure
        SalaryStructure structure = new SalaryStructure();
        structure.setDesignation("V30 Test Engineer");
        structure.setTotalEarnings(30000.0);

        Map<String, Double> components = new HashMap<>();
        components.put("Basic", 15000.0);
        components.put("HRA", 7500.0);
        components.put("Allowances", 7500.0);

        structure.setComponents(components);
        salaryStructureRepository.save(structure);

        // 3. Generate 500 valid active employees
        List<Employee> employees = new ArrayList<>();

        for (int i = 1; i <= EMPLOYEE_COUNT; i++) {

            Employee employee = new Employee();

            employee.setEmployeeCode("V30-EMP-" + i);
            employee.setFirstName("LoadTest");
            employee.setLastName("Employee" + i);
            employee.setDesignation("V30 Test Engineer");
            employee.setDepartment("Engineering");
            employee.setStatus("ACTIVE");
            employee.setState("Telangana");

            employee.setBankAccountNumber(
                    "100000000000" + i
            );

            employee.setPanNumber(
                    "ABCDE" + String.format("%04d", i) + "F"
            );

            employee.setOrganization(organization);

            employees.add(employee);
        }

        // 4. Insert all employees
        employeeRepository.saveAll(employees);
        employeeRepository.flush();

        assertEquals(
                EMPLOYEE_COUNT,
                employeeRepository.findByStatusIgnoreCase("ACTIVE").size()
        );

        // 5. Measure approximate memory before processing
        Runtime runtime = Runtime.getRuntime();
        System.gc();

        long memoryBefore =
                runtime.totalMemory() - runtime.freeMemory();

        // 6. Measure payroll processing time
        long startTime = System.nanoTime();

        mockMvc.perform(
                post("/api/v1/payroll/process/2026-11")
        )
        .andExpect(status().isOk())
        .andExpect(
                jsonPath("$.totalEmployeesProcessed")
                        .value(EMPLOYEE_COUNT)
        );

        long endTime = System.nanoTime();

        long memoryAfter =
                runtime.totalMemory() - runtime.freeMemory();

        // 7. Verify generated payroll records inside a transaction so LAZY items initialize
        Integer processedCount = transactionTemplate.execute(status -> {
            List<Payroll> payrolls =
                    payrollRepository.findByPayrollMonth("2026-11");

            assertEquals(EMPLOYEE_COUNT, payrolls.size());

            for (Payroll payroll : payrolls) {
                assertFalse(payroll.getItems().isEmpty());
            }

            return payrolls.size();
        });

        // 8. Print performance results
        double executionTimeSeconds =
                (endTime - startTime) / 1_000_000_000.0;

        double memoryUsedMB =
                (memoryAfter - memoryBefore) / (1024.0 * 1024.0);

        System.out.println("========== V-30 LOAD TEST RESULTS ==========");
        System.out.println("Employees processed: " + processedCount);
        System.out.println(
                "Execution time: " + executionTimeSeconds + " seconds"
        );
        System.out.println(
                "Approximate memory change: " + memoryUsedMB + " MB"
        );
        System.out.println("============================================");
    }
}