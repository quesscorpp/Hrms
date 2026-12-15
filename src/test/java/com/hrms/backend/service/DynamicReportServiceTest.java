package com.hrms.backend.service;

import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.entity.Payroll;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.PayrollRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DynamicReportServiceTest {

    @Mock private EmployeeRepository employeeRepository;
    @Mock private PayrollRepository payrollRepository;
    @Mock private JdbcTemplate jdbcTemplate;

    private DynamicReportService service;

    @BeforeEach
    void setUp() {
        service = new DynamicReportService(employeeRepository, payrollRepository, jdbcTemplate);
    }

    private Employee sampleEmp() {
        Organization org = new Organization();
        org.setId(1L);
        Employee e = new Employee();
        e.setId(10L);
        e.setEmployeeCode("EMP010");
        e.setFirstName("Varma");
        e.setLastName("N");
        e.setEmail("varma@hrms.test");
        e.setDepartment("Engineering");
        e.setDesignation("Backend Dev");
        e.setState("Telangana");
        e.setStatus("ACTIVE");
        e.setJoiningDate(LocalDate.of(2026, 2, 1));
        e.setOrganization(org);
        return e;
    }

    private Payroll samplePayroll() {
        Payroll p = new Payroll();
        p.setId(100L);
        p.setEmployeeId(10L);
        p.setPayrollMonth("2026-11");
        p.setGrossSalary(60000.0);
        p.setTotalDeductions(5000.0);
        p.setNetSalary(55000.0);
        p.setStatus("PROCESSED");
        return p;
    }

    @Test
    void previewCsvAndXlsx_forEmployeesAndPayroll() throws Exception {
        assertThrows(ResponseStatusException.class,
                () -> service.previewReport("INVALID_TYPE", null, null, null, null, 0, 10));

        when(jdbcTemplate.queryForObject(anyString(), eq(String.class), eq(2L))).thenReturn("Engineering");
        when(employeeRepository.findAll(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(sampleEmp())));

        Map<String, Object> empPreview = service.previewReport(
                "EMPLOYEES", 1L, "ACTIVE", null, 2L, null,
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), 0, 10);
        assertEquals(1L, empPreview.get("totalElements"));

        ByteArrayOutputStream empCsvOut = new ByteArrayOutputStream();
        service.streamCsv("EMPLOYEES", 1L, "ACTIVE", "Engineering", null, empCsvOut);
        String empCsv = empCsvOut.toString(StandardCharsets.UTF_8);
        assertTrue(empCsv.contains("EMP010"));

        ByteArrayOutputStream empXlsxOut = new ByteArrayOutputStream();
        service.streamXlsx("EMPLOYEES", 1L, "ACTIVE", "Engineering", null, empXlsxOut);
        assertTrue(empXlsxOut.size() > 0);

        when(payrollRepository.findAll(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(samplePayroll())));

        Map<String, Object> payPreview = service.previewReport(
                "PAYROLL", 1L, null, "Engineering", null, "2026-11",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), 0, 10);
        assertEquals(1L, payPreview.get("totalElements"));

        ByteArrayOutputStream payCsvOut = new ByteArrayOutputStream();
        service.streamCsv("PAYROLL", 1L, null, "Engineering", "2026-11", payCsvOut);
        assertTrue(payCsvOut.toString(StandardCharsets.UTF_8).contains("2026-11"));

        ByteArrayOutputStream payXlsxOut = new ByteArrayOutputStream();
        service.streamXlsx("PAYROLL", 1L, null, "Engineering", "2026-11", payXlsxOut);
        assertTrue(payXlsxOut.size() > 0);
    }
}