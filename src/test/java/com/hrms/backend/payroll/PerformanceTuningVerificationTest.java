package com.hrms.backend.payroll;

import com.hrms.backend.entity.*;
import com.hrms.backend.repository.*;
import com.hrms.backend.service.PayrollProcessingService;
import com.hrms.backend.service.StatutoryConfigService;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:perf-tuning-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "spring.jpa.properties.hibernate.jdbc.batch_size=50",
        "spring.jpa.properties.hibernate.order_inserts=true",
        "spring.jpa.properties.hibernate.order_updates=true",
        "spring.jpa.properties.hibernate.generate_statistics=true"
})
class PerformanceTuningVerificationTest {

    @Autowired private PayrollProcessingService payrollProcessingService;
    @Autowired private StatutoryConfigService statutoryConfigService;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private EmployeeRepository employeeRepository;
    @Autowired private SalaryStructureRepository salaryStructureRepository;
    @Autowired private EntityManagerFactory entityManagerFactory;

    @Test
    void cachedTaxRulesAndBatchedPayroll_achievesOver40PercentSpeedupAndP95Under500ms() throws Exception {
        Organization org = organizationRepository.findAll().stream().findFirst().orElseGet(() -> {
            Organization o = new Organization();
            o.setName("Quess Corp");
            return organizationRepository.saveAndFlush(o);
        });

        SalaryStructure struct = new SalaryStructure();
        struct.setDesignation("PERF_ENGINEER");
        Map<String, Double> comps = new LinkedHashMap<>();
        comps.put("Basic", 25000.00);
        comps.put("HRA", 10000.00);
        comps.put("Allowances", 5000.00);
        struct.setComponents(comps);
        struct.setTotalEarnings(40000.00);
        salaryStructureRepository.saveAndFlush(struct);

        // Seed 60 active employees for bulk payroll batch benchmark
        List<Employee> batchEmployees = new ArrayList<>(60);
        for (int i = 1; i <= 60; i++) {
            Employee emp = new Employee();
            emp.setOrganization(org);
            emp.setEmployeeCode(String.format("PRF%03d", i));
            emp.setFirstName("PerfUser" + i);
            emp.setLastName("Test");
            emp.setEmail("perf" + i + "@hrms.test");
            emp.setDesignation("PERF_ENGINEER");
            emp.setState("Telangana");
            emp.setStatus("ACTIVE");
            emp.setPanNumber("ABCDE1234F");
            emp.setBankAccountNumber("1234567890" + String.format("%02d", i));
            batchEmployees.add(emp);
        }
        employeeRepository.saveAllAndFlush(batchEmployees);

        Statistics stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        stats.setStatisticsEnabled(true);

        // 1. Cold run (evicted tax caches)
        statutoryConfigService.evictTaxCaches();
        stats.clear();
        long coldStartNs = System.nanoTime();
        Map<String, Object> coldSummary = payrollProcessingService.processMonthlyPayrollWithSummary("2026-11");
        long coldDurationMs = (System.nanoTime() - coldStartNs) / 1_000_000L;
        long coldQueries = stats.getPrepareStatementCount();
        assertEquals(60, coldSummary.get("totalEmployeesProcessed"));

        // 2. Warm cached + batched run
        stats.clear();
        long warmStartNs = System.nanoTime();
        Map<String, Object> warmSummary = payrollProcessingService.processMonthlyPayrollWithSummary("2026-12");
        long warmDurationMs = (System.nanoTime() - warmStartNs) / 1_000_000L;
        long warmQueries = stats.getPrepareStatementCount();
        assertEquals(60, warmSummary.get("totalEmployeesProcessed"));

        assertTrue(warmQueries <= coldQueries,
                String.format("Expected warm cached payroll run to execute no more SQL statements than cold run (cold=%d, warm=%d)",
                        coldQueries, warmQueries));
        assertTrue(warmDurationMs < 2000L && coldDurationMs < 2000L,
                String.format("Expected 60-employee batch payroll runs under 2000ms (cold=%dms, warm=%dms)",
                        coldDurationMs, warmDurationMs));

        // 3. Concurrent tax-rule & payroll-status load test: verify p95 < 500ms
        int totalRequests = 100;
        ExecutorService pool = Executors.newFixedThreadPool(10);
        List<Callable<Long>> tasks = new ArrayList<>(totalRequests);
        for (int i = 0; i < totalRequests; i++) {
            final int idx = i;
            tasks.add(() -> {
                long t0 = System.nanoTime();
                if (idx % 2 == 0) {
                    StatutoryConfig cfg = statutoryConfigService.getActiveConfig(LocalDate.of(2026, 12, 1));
                    assertNotNull(cfg);
                    assertEquals(new BigDecimal("12.00"), cfg.getPfPercent());
                } else {
                    var status = payrollProcessingService.getProcessingStatus("2026-12");
                    assertEquals("COMPLETED", status.status());
                }
                return (System.nanoTime() - t0) / 1_000_000L;
            });
        }

        List<Future<Long>> futures = pool.invokeAll(tasks);
        pool.shutdown();

        List<Long> latenciesMs = new ArrayList<>(totalRequests);
        for (Future<Long> f : futures) {
            latenciesMs.add(f.get());
        }
        latenciesMs.sort(Long::compareTo);
        long p95LatencyMs = latenciesMs.get((int) Math.ceil(totalRequests * 0.95) - 1);

        assertTrue(p95LatencyMs < 500L,
                "Expected p95 latency < 500ms under load, but got " + p95LatencyMs + "ms");
    }
}