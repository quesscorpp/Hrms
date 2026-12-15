package com.hrms.backend.controller;

import com.hrms.backend.dto.ReconciliationReportDto;
import com.hrms.backend.entity.*;
import com.hrms.backend.repository.*;
import com.hrms.backend.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PayrollControllerTest {

    @Mock private SalaryComponentRepository componentRepository;
    @Mock private SalaryStructureRepository structureRepository;
    @Mock private PayrollRepository payrollRepository;
    @Mock private PayrollBatchRepository payrollBatchRepository;
    @Mock private PayrollBatchService payrollBatchService;
    @Mock private AuditTrailService auditTrailService;
    @Mock private PayrollProcessingService payrollService;
    @Mock private PayrollAuditService payrollAuditService;
    @Mock private PayrollAuditLogRepository payrollAuditLogRepository;
    @Mock private PayrollReconciliationService payrollReconciliationService;
    @Mock private DynamicFormulaEngine dynamicFormulaEngine;
    @Mock private ArrearsCalculationService arrearsCalculationService;
    @Mock private SalaryRevisionRepository salaryRevisionRepository;

    private PayrollController controller;
    private Authentication auth;

    @BeforeEach
    void setUp() {
        controller = new PayrollController(
                componentRepository, structureRepository, payrollRepository,
                payrollBatchRepository, payrollBatchService, auditTrailService,
                payrollService, payrollAuditService, payrollAuditLogRepository,
                payrollReconciliationService, dynamicFormulaEngine,
                arrearsCalculationService, salaryRevisionRepository);
        auth = new UsernamePasswordAuthenticationToken("finance@hrms.test", "pw", List.of());
    }

    @Test
    void componentsAndStructures_crudAndValidationFlows() {
        SalaryComponent blankComp = new SalaryComponent();
        assertEquals(HttpStatus.BAD_REQUEST, controller.createComponent(blankComp).getStatusCode());

        SalaryComponent comp = new SalaryComponent();
        comp.setName("HRA");
        comp.setType("EARNING");
        comp.setCalculationType("PERCENTAGE");
        comp.setDefaultValue(40.0);

        when(componentRepository.existsByNameIgnoreCase("HRA")).thenReturn(true);
        assertEquals(HttpStatus.CONFLICT, controller.createComponent(comp).getStatusCode());

        when(componentRepository.existsByNameIgnoreCase("HRA")).thenReturn(false);
        when(componentRepository.save(any(SalaryComponent.class))).thenAnswer(inv -> {
            SalaryComponent c = inv.getArgument(0);
            c.setId(1L);
            return c;
        });
        assertEquals(HttpStatus.CREATED, controller.createComponent(comp).getStatusCode());
        when(componentRepository.findAll()).thenReturn(List.of(comp));
        assertEquals(HttpStatus.OK, controller.getAllComponents().getStatusCode());

        SalaryStructure invalidStruct = new SalaryStructure();
        assertEquals(HttpStatus.BAD_REQUEST, controller.saveSalaryStructure(invalidStruct).getStatusCode());

        invalidStruct.setDesignation("Developer");
        assertEquals(HttpStatus.BAD_REQUEST, controller.saveSalaryStructure(invalidStruct).getStatusCode());

        invalidStruct.setComponents(Map.of("BASIC", 30000.0, "HRA", 12000.0));
        invalidStruct.setTotalEarnings(50000.0);
        assertEquals(HttpStatus.BAD_REQUEST, controller.saveSalaryStructure(invalidStruct).getStatusCode());

        SalaryStructure validStruct = new SalaryStructure();
        validStruct.setDesignation("Developer");
        validStruct.setComponents(Map.of("BASIC", 30000.0, "HRA", 12000.0));

        when(structureRepository.findByDesignationIgnoreCase("Developer")).thenReturn(Optional.empty());
        when(structureRepository.save(any(SalaryStructure.class))).thenAnswer(inv -> {
            SalaryStructure s = inv.getArgument(0);
            s.setId(10L);
            return s;
        });
        ResponseEntity<?> createdStruct = controller.saveSalaryStructure(validStruct);
        assertEquals(HttpStatus.CREATED, createdStruct.getStatusCode());

        SalaryStructure existing = (SalaryStructure) createdStruct.getBody();
        when(structureRepository.findByDesignationIgnoreCase("Developer")).thenReturn(Optional.of(existing));
        assertEquals(HttpStatus.OK, controller.saveSalaryStructure(validStruct).getStatusCode());

        when(structureRepository.findAll()).thenReturn(List.of(existing));
        assertEquals(HttpStatus.OK, controller.getAllStructures().getStatusCode());
        assertEquals(HttpStatus.OK, controller.getStructureByDesignation("Developer").getStatusCode());

        when(structureRepository.findByDesignationIgnoreCase("QA")).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, controller.getStructureByDesignation("QA").getStatusCode());

        when(structureRepository.findById(99L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, controller.updateSalaryStructure(99L, validStruct).getStatusCode());

        when(structureRepository.findById(10L)).thenReturn(Optional.of(existing));
        assertEquals(HttpStatus.OK, controller.updateSalaryStructure(10L, validStruct).getStatusCode());
    }

    @Test
    void processDraftBatchAndManualAdjustmentFlows() {
        when(payrollService.processMonthlyPayrollWithSummary("2026-11")).thenReturn(null);
        assertEquals(HttpStatus.OK, controller.processPayroll("2026-11").getStatusCode());

        when(payrollService.getProcessingStatus("2026-11")).thenReturn(null);
        assertEquals(HttpStatus.OK, controller.getPayrollProcessStatus("2026-11").getStatusCode());

        when(payrollService.getProcessingErrorsForMonth("2026-11")).thenReturn(List.of());
        assertEquals(HttpStatus.OK, controller.getPayrollProcessErrors("2026-11").getStatusCode());

        PayrollBatch batch = new PayrollBatch();
        batch.setId(5L);
        when(payrollBatchRepository.findTopByPayrollMonthOrderByVersionDesc("2026-11")).thenReturn(Optional.of(batch));
        when(payrollRepository.findByBatchId(5L)).thenReturn(List.of());
        assertEquals(HttpStatus.OK, controller.getDraftPayrolls("2026-11").getStatusCode());
        assertEquals(HttpStatus.OK, controller.getPayrollsByBatch(5L).getStatusCode());

        when(payrollRepository.findById(404L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, controller.manualAdjustment(404L, Map.of(), auth).getStatusCode());

        Payroll payroll = new Payroll();
        payroll.setId(20L);
        payroll.setEmployeeId(3L);
        payroll.setPayrollMonth("2026-11");
        payroll.setGrossSalary(50000.0);
        payroll.setTotalDeductions(5000.0);
        payroll.setNetSalary(45000.0);

        when(payrollRepository.findById(20L)).thenReturn(Optional.of(payroll));
        assertEquals(HttpStatus.BAD_REQUEST,
                controller.manualAdjustment(20L, Map.of("grossSalary", -100), auth).getStatusCode());

        when(payrollRepository.save(any(Payroll.class))).thenAnswer(inv -> inv.getArgument(0));
        ResponseEntity<?> adjusted = controller.manualAdjustment(
                20L, Map.of("grossSalary", 52000, "totalDeductions", 5500, "reason", "Bonus"), auth);
        assertEquals(HttpStatus.OK, adjusted.getStatusCode());
        assertEquals(46500.0, ((Payroll) adjusted.getBody()).getNetSalary());
        verify(payrollAuditService, times(3)).logChange(eq(20L), isNull(), eq(3L), eq("2026-11"), anyString(), anyDouble(), anyDouble(), eq("finance@hrms.test"), eq("Bonus"));
    }

    @Test
    void auditLogsReconcileFormulaArrearsAndRevisionsFlows() {
        when(payrollAuditLogRepository.findByPayrollMonthOrderByChangedAtDesc("2026-11")).thenReturn(List.of());
        assertEquals(HttpStatus.OK, controller.getPayrollAuditLogs("2026-11").getStatusCode());

        when(payrollRepository.existsById(20L)).thenReturn(false);
        assertEquals(HttpStatus.NOT_FOUND, controller.getPayrollRowAuditLog(20L).getStatusCode());

        when(payrollRepository.existsById(20L)).thenReturn(true);
        when(payrollAuditLogRepository.findByPayrollIdOrderByChangedAtDesc(20L)).thenReturn(List.of());
        assertEquals(HttpStatus.OK, controller.getPayrollRowAuditLog(20L).getStatusCode());

        ReconciliationReportDto report = mock(ReconciliationReportDto.class);
        when(payrollReconciliationService.reconcileMonth("2026-11")).thenReturn(report);
        assertEquals(HttpStatus.OK, controller.reconcilePayroll("2026-11").getStatusCode());

        when(dynamicFormulaEngine.evaluate(eq("BASIC * 0.4"), eq(BigDecimal.ZERO), anyMap()))
                .thenReturn(new BigDecimal("12000.00"));
        ResponseEntity<?> formulaRes = controller.evaluateFormula(
                Map.of("formula", "BASIC * 0.4", "variables", Map.of("BASIC", 30000)));
        assertEquals(HttpStatus.OK, formulaRes.getStatusCode());

        when(arrearsCalculationService.calculateMidMonthArrears(
                YearMonth.of(2026, 11), LocalDate.of(2026, 11, 16),
                new BigDecimal("40000"), new BigDecimal("50000")))
                .thenReturn(new BigDecimal("5000.00"));
        ResponseEntity<?> arrearsRes = controller.calculateArrears(Map.of(
                "payrollMonth", "2026-11",
                "revisionEffectiveDate", "2026-11-16",
                "oldMonthlyGross", "40000",
                "newMonthlyGross", "50000"));
        assertEquals(HttpStatus.OK, arrearsRes.getStatusCode());

        SalaryRevision invalidRev = new SalaryRevision();
        assertEquals(HttpStatus.BAD_REQUEST, controller.createSalaryRevision(invalidRev).getStatusCode());

        SalaryRevision rev = new SalaryRevision();
        rev.setEmployeeId(3L);
        rev.setEffectiveDate(LocalDate.of(2026, 11, 16));
        rev.setOldMonthlyGross(new BigDecimal("40000"));
        rev.setNewMonthlyGross(new BigDecimal("50000"));
        when(salaryRevisionRepository.save(any(SalaryRevision.class))).thenAnswer(inv -> {
            SalaryRevision r = inv.getArgument(0);
            r.setId(8L);
            return r;
        });
        assertEquals(HttpStatus.CREATED, controller.createSalaryRevision(rev).getStatusCode());

        when(salaryRevisionRepository.findByEmployeeIdOrderByEffectiveDateDesc(3L)).thenReturn(List.of(rev));
        assertEquals(HttpStatus.OK, controller.getEmployeeRevisions(3L).getStatusCode());
    }
}