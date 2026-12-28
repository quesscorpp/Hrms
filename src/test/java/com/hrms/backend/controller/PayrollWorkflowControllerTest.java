package com.hrms.backend.controller;

import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.PayrollBatch;
import com.hrms.backend.entity.PayrollBatch.BatchStatus;
import com.hrms.backend.entity.SalaryStructure;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.SalaryStructureRepository;
import com.hrms.backend.service.PayrollBatchService;
import com.hrms.backend.service.SalaryCalculationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PayrollWorkflowControllerTest {

    @Mock private PayrollBatchService payrollBatchService;
    @Mock private SalaryCalculationService salaryCalculationService;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private SalaryStructureRepository salaryStructureRepository;

    private PayrollWorkflowController controller;
    private PayrollBatch batch;
    private Employee employee;

    @BeforeEach
    void setUp() {
        controller = new PayrollWorkflowController(
                payrollBatchService,
                salaryCalculationService,
                employeeRepository,
                salaryStructureRepository
        );

        batch = new PayrollBatch();
        batch.setId(1L);
        batch.setPayrollMonth("2026-12");
        batch.setStatus(BatchStatus.DRAFT);

        employee = new Employee();
        employee.setId(10L);
        employee.setEmployeeCode("EMP010");
        employee.setFirstName("Varma");
        employee.setLastName("Dev");
        employee.setDesignation("Software Engineer");
        employee.setState("Telangana");
    }

    @Test
    void batchAndSingleCalculationFlows() {
        when(payrollBatchService.getAllBatches()).thenReturn(List.of(batch));
        assertEquals(HttpStatus.OK, controller.listBatches().getStatusCode());

        when(payrollBatchService.getBatchByMonth("2026-12")).thenReturn(batch);
        assertEquals(HttpStatus.OK, controller.getBatchByMonth("2026-12").getStatusCode());

        when(payrollBatchService.getBatchVersions("2026-12")).thenReturn(List.of(batch));
        assertEquals(HttpStatus.OK, controller.getBatchVersions("2026-12").getStatusCode());

        when(payrollBatchService.createBatch("2026-12", "hr@hrms.test")).thenReturn(batch);
        Authentication hrAuth = new UsernamePasswordAuthenticationToken(
                "hr@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_HR_ADMIN")));
        assertEquals(HttpStatus.CREATED,
                controller.createBatch(Map.of("payrollMonth", "2026-12"), hrAuth).getStatusCode());

        assertEquals(HttpStatus.BAD_REQUEST,
                controller.updateBatchStatus(1L, Map.of("status", "INVALID"), hrAuth).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN,
                controller.updateBatchStatus(1L, Map.of("status", "APPROVED"), hrAuth).getStatusCode());

        Authentication finAuth = new UsernamePasswordAuthenticationToken(
                "fin@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_FINANCE_ADMIN")));
        when(payrollBatchService.transitionStatus(1L, BatchStatus.APPROVED, "fin@hrms.test")).thenReturn(batch);
        assertEquals(HttpStatus.OK,
                controller.updateBatchStatus(1L, Map.of("status", "APPROVED"), finAuth).getStatusCode());
        assertEquals(HttpStatus.OK, controller.approveBatch(1L, Map.of(), finAuth).getStatusCode());
        when(payrollBatchService.transitionStatus(1L, BatchStatus.LOCKED, "fin@hrms.test")).thenReturn(batch);
        assertEquals(HttpStatus.OK, controller.lockBatch(1L, Map.of(), finAuth).getStatusCode());

        when(employeeRepository.findById(99L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, controller.calculateSingleEmployee(99L, Map.of()).getStatusCode());

        SalaryStructure structure = new SalaryStructure();
        structure.setDesignation("Software Engineer");
        when(employeeRepository.findById(10L)).thenReturn(Optional.of(employee));
        when(salaryStructureRepository.findAll()).thenReturn(List.of(structure));
        when(salaryCalculationService.calculateFromStructure(eq(structure), eq(0), eq(30), eq(0.0), eq("Telangana")))
                .thenReturn(Map.of("netPay", 50000.0));

        ResponseEntity<?> calcRes = controller.calculateSingleEmployee(10L, Map.of("payrollMonth", "2026-12"));
        assertEquals(HttpStatus.OK, calcRes.getStatusCode());
        assertEquals("SALARY_STRUCTURE", ((Map<?, ?>) calcRes.getBody()).get("calculationSource"));

        when(salaryCalculationService.calculateSalaryBreakdown(20000.0, 10000.0, 5000.0, 0.0, 0, 30, "Telangana"))
                .thenReturn(Map.of("netPay", 35000.0));
        ResponseEntity<?> overrideRes = controller.calculateSingleEmployee(
                10L, Map.of("basic", 20000.0, "hra", 10000.0, "allowances", 5000.0));
        assertEquals("MANUAL_OVERRIDE", ((Map<?, ?>) overrideRes.getBody()).get("calculationSource"));
    }

    @Test
    void unlockBatchRequiresSuperAdminAndReason() {
        Authentication hrAuth = new UsernamePasswordAuthenticationToken(
                "hr@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_HR_ADMIN")));
        Authentication finAuth = new UsernamePasswordAuthenticationToken(
                "fin@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_FINANCE_ADMIN")));
        Authentication superAdminAuth = new UsernamePasswordAuthenticationToken(
                "super@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN")));

        assertEquals(HttpStatus.FORBIDDEN,
                controller.unlockBatch(1L, Map.of("reason", "Staging fix"), null).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN,
                controller.unlockBatch(1L, Map.of("reason", "Staging fix"), hrAuth).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN,
                controller.unlockBatch(1L, Map.of("reason", "Staging fix"), finAuth).getStatusCode());

        assertEquals(HttpStatus.BAD_REQUEST,
                controller.unlockBatch(1L, Map.of(), superAdminAuth).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST,
                controller.unlockBatch(1L, Map.of("reason", "   "), superAdminAuth).getStatusCode());

        when(payrollBatchService.unlockBatch(1L, "Revert premature Dec 2026 lock", "super@hrms.test"))
                .thenReturn(batch);
        ResponseEntity<?> okRes = controller.unlockBatch(
                1L, Map.of("reason", "Revert premature Dec 2026 lock"), superAdminAuth);
        assertEquals(HttpStatus.OK, okRes.getStatusCode());
        assertSame(batch, okRes.getBody());
        verify(payrollBatchService).unlockBatch(1L, "Revert premature Dec 2026 lock", "super@hrms.test");
    }
}