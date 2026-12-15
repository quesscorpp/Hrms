package com.hrms.backend.service;

import com.hrms.backend.entity.Attendance;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Payroll;
import com.hrms.backend.entity.PayrollBatch;
import com.hrms.backend.entity.SalaryStructure;
import com.hrms.backend.repository.AttendanceRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.PayrollBatchRepository;
import com.hrms.backend.repository.PayrollRepository;
import com.hrms.backend.repository.SalaryStructureRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BulkPayrollAndExcelExportTest {

    @Mock private EmployeeRepository employeeRepository;
    @Mock private SalaryStructureRepository structureRepository;
    @Mock private PayrollRepository payrollRepository;
    @Mock private PayrollBatchRepository payrollBatchRepository;
    @Mock private PayrollBatchService payrollBatchService;
    @Mock private SalaryCalculationService salaryCalculationService;
    @Mock private LeaveDataService leaveDataService;
    @Mock private AttendanceRepository attendanceRepository;

    private BulkPayrollProcessor bulkPayrollProcessor;
    private MonthlyAttendanceExcelExportService excelExportService;

    @BeforeEach
    void setUp() {
        bulkPayrollProcessor = new BulkPayrollProcessor(
                employeeRepository, structureRepository, payrollRepository,
                payrollBatchRepository, payrollBatchService, salaryCalculationService, leaveDataService);
        excelExportService = new MonthlyAttendanceExcelExportService(attendanceRepository, employeeRepository);
    }

    @Test
    void processMonthlyPayroll_computesAndSavesBatch() {
        Employee emp = new Employee();
        emp.setId(1L);
        emp.setFirstName("Varma");
        emp.setLastName("Dev");
        emp.setEmployeeCode("EMP001");
        emp.setDesignation("Backend Engineer");
        emp.setState("Telangana");
        emp.setStatus("ACTIVE");

        SalaryStructure structure = new SalaryStructure();
        structure.setDesignation("Backend Engineer");

        PayrollBatch batch = new PayrollBatch();
        batch.setId(10L);
        batch.setPayrollMonth("2026-07");

        when(payrollBatchRepository.findByPayrollMonth("2026-07")).thenReturn(Optional.of(batch));
        when(payrollBatchRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(employeeRepository.findByStatusIgnoreCase("ACTIVE")).thenReturn(List.of(emp));
        when(leaveDataService.getLopDaysForAllEmployees(YearMonth.of(2026, 7))).thenReturn(Map.of(1L, 1.0));
        when(structureRepository.findByDesignationIgnoreCase("Backend Engineer")).thenReturn(Optional.of(structure));

        Map<String, Object> calc = Map.of(
                "basic", 40000.0,
                "hra", 16000.0,
                "allowances", 4000.0,
                "grossSalary", 60000.0,
                "pf", 1800.0,
                "esi", 0.0,
                "professionalTax", 200.0,
                "lopDeduction", 2307.69,
                "totalDeductions", 4307.69,
                "netSalary", 55692.31
        );
        when(salaryCalculationService.calculateFromStructure(structure, 1, 26, 0.0, "Telangana")).thenReturn(calc);
        when(payrollRepository.findByEmployeeIdAndPayrollMonth(1L, "2026-07")).thenReturn(Optional.empty());
        when(payrollRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        List<Payroll> results = bulkPayrollProcessor.processMonthlyPayroll("2026-07");
        assertEquals(1, results.size());
        assertEquals(60000.0, results.get(0).getGrossSalary());
        assertEquals(55692.31, results.get(0).getNetSalary());
        assertEquals(1, batch.getTotalEmployees());

        // Invalid month format throws IllegalArgumentException
        assertThrows(IllegalArgumentException.class, () -> bulkPayrollProcessor.processMonthlyPayroll("bad-month"));
    }

    @Test
    void generateMonthlyAttendanceReport_buildsTwoSheetWorkbook() throws Exception {
        Employee emp = new Employee();
        emp.setId(1L);
        emp.setFirstName("Varma");
        emp.setLastName("Dev");
        emp.setEmployeeCode("EMP001");
        emp.setDepartment("Engineering");

        Attendance present = new Attendance();
        present.setEmployee(emp);
        present.setAttendanceDate(LocalDate.of(2026, 7, 1));
        present.setCheckInTime(LocalTime.of(9, 5));
        present.setCheckOutTime(LocalTime.of(18, 15));
        present.setWorkingMinutes(550L);
        present.setStatus("PRESENT");
        present.setIsLate(false);
        present.setIsEarlyExit(false);

        Attendance late = new Attendance();
        late.setEmployee(emp);
        late.setAttendanceDate(LocalDate.of(2026, 7, 2));
        late.setStatus("LATE");
        late.setIsLate(true);

        Attendance absent = new Attendance();
        absent.setEmployee(emp);
        absent.setAttendanceDate(LocalDate.of(2026, 7, 3));
        absent.setStatus("ABSENT");

        when(employeeRepository.findAll()).thenReturn(List.of(emp));
        when(attendanceRepository.findByAttendanceDateBetween(
                LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 31)))
                .thenReturn(List.of(present, late, absent));

        byte[] xlsx = excelExportService.generateMonthlyAttendanceReport(2026, 7);
        assertNotNull(xlsx);
        assertTrue(xlsx.length > 500);
    }
}