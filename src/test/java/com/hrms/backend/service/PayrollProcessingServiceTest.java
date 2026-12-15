package com.hrms.backend.service;

import com.hrms.backend.entity.*;
import com.hrms.backend.exception.PayrollValidationException;
import com.hrms.backend.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PayrollProcessingServiceTest {

    @Mock private EmployeeRepository employeeRepository;
    @Mock private SalaryStructureRepository structureRepository;
    @Mock private LeaveRequestRepository leaveRequestRepository;
    @Mock private OtRequestRepository otRequestRepository;
    @Mock private PayrollRepository payrollRepository;
    @Mock private PayrollBatchRepository payrollBatchRepository;
    @Mock private PayrollBatchService payrollBatchService;
    @Mock private SalaryCalculationService salaryCalculationService;
    @Mock private PayrollValidationService payrollValidationService;
    @Mock private PayrollBulkInsertService payrollBulkInsertService;
    @Mock private SalaryRevisionRepository salaryRevisionRepository;
    @Mock private ArrearsCalculationService arrearsCalculationService;
    @Mock private PayrollProcessingErrorRepository payrollProcessingErrorRepository;

    private PayrollProcessingService service;

    @BeforeEach
    void setUp() {
        service = new PayrollProcessingService(
                employeeRepository,
                structureRepository,
                leaveRequestRepository,
                otRequestRepository,
                payrollRepository,
                payrollBatchRepository,
                payrollBatchService,
                salaryCalculationService,
                payrollValidationService,
                payrollBulkInsertService,
                salaryRevisionRepository,
                arrearsCalculationService,
                payrollProcessingErrorRepository
        );
    }

    @Test
    void processMonthlyPayrollWithSummary_successWithStructureLopArrearsAndOt() {
        String month = "2026-12";
        YearMonth ym = YearMonth.parse(month);

        PayrollBatch batch = new PayrollBatch();
        batch.setId(50L);
        batch.setPayrollMonth(month);
        batch.setVersion(1);
        when(payrollBatchService.createNextVersionBatch(month, "SYSTEM")).thenReturn(batch);

        Employee activeEmp = new Employee();
        activeEmp.setId(10L);
        activeEmp.setFirstName("Varma");
        activeEmp.setLastName("Dev");
        activeEmp.setStatus("ACTIVE");
        activeEmp.setDesignation("Backend Engineer");
        activeEmp.setBankAccountNumber("1234567890");
        activeEmp.setPanNumber("ABCDE1234F");
        activeEmp.setState("Telangana");

        Employee inactiveEmp = new Employee();
        inactiveEmp.setId(11L);
        inactiveEmp.setStatus("INACTIVE");

        Employee invalidEmp = new Employee();
        invalidEmp.setId(12L);
        invalidEmp.setFirstName("Bad");
        invalidEmp.setLastName("Data");
        invalidEmp.setStatus("ACTIVE");

        when(employeeRepository.findAll()).thenReturn(List.of(activeEmp, inactiveEmp, invalidEmp));

        SalaryStructure struct = new SalaryStructure();
        struct.setDesignation("Backend Engineer");
        struct.setComponents(new LinkedHashMap<>(Map.of("Basic", 30000.0)));
        when(structureRepository.findAll()).thenReturn(List.of(struct));

        LeaveRequest lopLeave = new LeaveRequest();
        lopLeave.setEmployeeId(10L);
        lopLeave.setLeaveType("LOP");
        lopLeave.setStartDate(LocalDate.of(2026, 12, 10));
        lopLeave.setEndDate(LocalDate.of(2026, 12, 10));
        lopLeave.setTotalDays(1.0);
        when(leaveRequestRepository.findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                eq("APPROVED"), eq(ym.atEndOfMonth()), eq(ym.atDay(1))))
                .thenReturn(List.of(lopLeave));

        BigDecimal oldGross = new BigDecimal("50000.00");
        BigDecimal newGross = new BigDecimal("60000.00");
        SalaryRevision rev = new SalaryRevision();
        rev.setEmployeeId(10L);
        rev.setEffectiveDate(LocalDate.of(2026, 12, 16));
        rev.setOldMonthlyGross(oldGross);
        rev.setNewMonthlyGross(newGross);
        when(salaryRevisionRepository.findByEffectiveDateBetweenOrderByEffectiveDateAsc(ym.atDay(1), ym.atEndOfMonth()))
                .thenReturn(List.of(rev));
        when(arrearsCalculationService.calculateMidMonthArrears(ym, rev.getEffectiveDate(), oldGross, newGross))
                .thenReturn(new BigDecimal("2500.00"));

        OtRequest ot = new OtRequest();
        ot.setEmployee(activeEmp);
        ot.setOtHours(new BigDecimal("4.0"));
        when(otRequestRepository.findByStatusAndOtDateBetween("APPROVED", ym.atDay(1), ym.atEndOfMonth()))
                .thenReturn(List.of(ot));

        doNothing().when(payrollValidationService)
                .validateEmployeeForPayroll(eq(10L), any(), any(), anyInt(), eq(26));
        PayrollValidationException valEx = mock(PayrollValidationException.class);
        when(valEx.getErrorCode()).thenReturn("MISSING_PAN");
        when(valEx.getMessage()).thenReturn("PAN required");
        doThrow(valEx).when(payrollValidationService)
                .validateEmployeeForPayroll(eq(12L), any(), any(), anyInt(), eq(26));

        Map<String, Object> calcResult = new LinkedHashMap<>();
        calcResult.put("basic", 30000.0);
        calcResult.put("hra", 12000.0);
        calcResult.put("allowances", 5000.0);
        calcResult.put("arrears", 2500.0);
        calcResult.put("otPay", 1000.0);
        calcResult.put("pf", 1800.0);
        calcResult.put("esi", 0.0);
        calcResult.put("professionalTax", 200.0);
        calcResult.put("lopDeduction", 1500.0);
        calcResult.put("grossSalary", 50500.0);
        calcResult.put("totalDeductions", 3500.0);
        calcResult.put("netSalary", 47000.0);

        when(salaryCalculationService.calculateFromStructureWithArrearsAndOt(
                eq(struct), eq(2500.0), eq(4.0), eq(1), eq(26), eq(0.0), eq("Telangana"), eq(ym.atEndOfMonth())))
                .thenReturn(calcResult);

        when(payrollRepository.saveAllAndFlush(any())).thenAnswer(inv -> {
            List<Payroll> list = inv.getArgument(0);
            list.get(0).setId(901L);
            return list;
        });

        Map<String, Object> summary = service.processMonthlyPayrollWithSummary(month);
        assertEquals("Payroll processed", summary.get("message"));
        assertEquals(50L, summary.get("batchId"));
        assertEquals(1, summary.get("totalEmployeesProcessed"));
        assertEquals(50500.0, summary.get("totalGross"));
        assertEquals(47000.0, summary.get("totalNet"));
        assertEquals("COMPLETED", service.getProcessingStatus(month).status());

        verify(payrollBulkInsertService).batchInsertPayrollItems(any());
        verify(payrollProcessingErrorRepository).saveAll(any());

        when(payrollBatchRepository.findTopByPayrollMonthOrderByVersionDesc(month)).thenReturn(Optional.of(batch));
        PayrollProcessingError errEntity = new PayrollProcessingError(50L, month, 12L, "Bad Data", "MISSING_PAN", "PAN required");
        when(payrollProcessingErrorRepository.findByBatchIdOrderByIdAsc(50L)).thenReturn(List.of(errEntity));
        assertEquals(1, service.getProcessingErrorsForMonth(month).size());
    }

    @Test
    void processMonthlyPayroll_invalidMonthAndFallbackCalculation() {
        assertThrows(IllegalArgumentException.class, () -> service.processMonthlyPayroll("bad-month"));
        assertEquals("NOT_STARTED", service.getProcessingStatus("2025-01").status());

        PayrollBatch batch = new PayrollBatch();
        batch.setId(51L);
        when(payrollBatchService.createNextVersionBatch("2026-11", "SYSTEM")).thenReturn(batch);

        Employee emp = new Employee();
        emp.setId(20L);
        emp.setFirstName("Rao");
        emp.setStatus("ACTIVE");
        when(employeeRepository.findAll()).thenReturn(List.of(emp));
        when(structureRepository.findAll()).thenReturn(List.of());
        when(leaveRequestRepository.findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(any(), any(), any()))
                .thenReturn(List.of());
        when(salaryRevisionRepository.findByEffectiveDateBetweenOrderByEffectiveDateAsc(any(), any()))
                .thenReturn(List.of());
        when(otRequestRepository.findByStatusAndOtDateBetween(any(), any(), any()))
                .thenReturn(List.of());

        Map<String, Object> calc = Map.of(
                "grossSalary", 25000.0,
                "totalDeductions", 2000.0,
                "lopDeduction", 0.0,
                "netSalary", 23000.0
        );
        when(salaryCalculationService.calculateSalaryBreakdownWithArrearsAndOt(
                eq(15000.0), eq(6000.0), eq(4000.0), eq(0.0), eq(0.0), eq(0.0), eq(0), eq(26), isNull()))
                .thenReturn(calc);
        when(payrollRepository.saveAllAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(payrollRepository.findByBatchId(51L)).thenReturn(List.of(new Payroll()));

        assertEquals(1, service.processMonthlyPayroll("2026-11").size());
    }
}