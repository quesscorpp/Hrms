
package com.hrms.backend.service;

import com.hrms.backend.entity.Payroll;
import com.hrms.backend.entity.PayrollItem;
import com.hrms.backend.repository.PayrollRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PayrollExportServiceTest {

    @Mock
    private PayrollRepository payrollRepository;

    @InjectMocks
    private PayrollExportService payrollExportService;

    private Payroll payroll;

    @BeforeEach
    void setUp() {

        payroll = new Payroll();

        payroll.setBatchId(1L);
        payroll.setEmployeeId(101L);
        payroll.setEmployeeName("Test Employee");
        payroll.setPayrollMonth("2026-10");

        payroll.setGrossSalary(30000.0);
        payroll.setTotalDeductions(3000.0);
        payroll.setLopDeduction(500.0);
        payroll.setNetSalary(27000.0);
        payroll.setStatus("Processed");

        payroll.addItem(new PayrollItem(
                "Basic Salary", "EARNING", 15000.0));

        payroll.addItem(new PayrollItem(
                "HRA", "EARNING", 5000.0));

        payroll.addItem(new PayrollItem(
                "Allowances", "EARNING", 10000.0));

        payroll.addItem(new PayrollItem(
                "Employee PF", "DEDUCTION", 1800.0));

        payroll.addItem(new PayrollItem(
                "Employee ESI", "DEDUCTION", 500.0));

        payroll.addItem(new PayrollItem(
                "Professional Tax", "DEDUCTION", 200.0));
    }

    @Test
    void testExportPayrollBatchAsCsv() {

        when(payrollRepository.findByBatchId(1L))
                .thenReturn(List.of(payroll));

        PayrollExportService.ExportResult result =
                payrollExportService.exportPayrollBatch(1L, "csv");

        assertEquals(HttpStatus.OK, result.getStatus());

        assertNotNull(result.getFileBytes());

        assertEquals(
                "text/csv; charset=UTF-8",
                result.getContentType());

        assertEquals(
                "payroll-batch-1.csv",
                result.getFilename());

        String csv = new String(
                result.getFileBytes(),
                StandardCharsets.UTF_8);

        assertTrue(csv.startsWith("\uFEFF"));
        assertTrue(csv.contains("Employee ID"));
        assertTrue(csv.contains("Test Employee"));
        assertTrue(csv.contains("2026-10"));
        assertTrue(csv.contains("TOTAL"));

        verify(payrollRepository, times(1))
                .findByBatchId(1L);
    }

    @Test
    void testExportPayrollBatchAsXlsx() throws Exception {

        when(payrollRepository.findByBatchId(1L))
                .thenReturn(List.of(payroll));

        PayrollExportService.ExportResult result =
                payrollExportService.exportPayrollBatch(1L, "xlsx");

        assertEquals(HttpStatus.OK, result.getStatus());

        assertNotNull(result.getFileBytes());

        assertEquals(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                result.getContentType());

        assertEquals(
                "payroll-batch-1.xlsx",
                result.getFilename());

        try (Workbook workbook = WorkbookFactory.create(
                new ByteArrayInputStream(result.getFileBytes()))) {

            assertEquals(1, workbook.getNumberOfSheets());

            assertEquals(
                    "Payroll",
                    workbook.getSheetAt(0).getSheetName());

            assertEquals(
                    "Employee ID",
                    workbook.getSheetAt(0)
                            .getRow(0)
                            .getCell(0)
                            .getStringCellValue());

            assertEquals(
                    "Test Employee",
                    workbook.getSheetAt(0)
                            .getRow(1)
                            .getCell(1)
                            .getStringCellValue());
        }

        verify(payrollRepository, times(1))
                .findByBatchId(1L);
    }

    @Test
    void testExportPayrollBatchWhenNoRecordsFound() {

        when(payrollRepository.findByBatchId(1L))
                .thenReturn(List.of());

        PayrollExportService.ExportResult result =
                payrollExportService.exportPayrollBatch(1L, "csv");

        assertEquals(
                HttpStatus.NOT_FOUND,
                result.getStatus());

        assertEquals(
                "No payroll records found for batch 1",
                result.getMessage());

        assertNull(result.getFileBytes());

        verify(payrollRepository, times(1))
                .findByBatchId(1L);
    }

    @Test
    void testExportPayrollBatchWithUnsupportedFormat() {

        when(payrollRepository.findByBatchId(1L))
                .thenReturn(List.of(payroll));

        PayrollExportService.ExportResult result =
                payrollExportService.exportPayrollBatch(1L, "pdf");

        assertEquals(
                HttpStatus.BAD_REQUEST,
                result.getStatus());

        assertEquals(
                "Unsupported format. Use csv or xlsx.",
                result.getMessage());

        assertNull(result.getFileBytes());

        verify(payrollRepository, times(1))
                .findByBatchId(1L);
    }

    @Test
    void testExportPayrollBatchWithUppercaseFormat() {

        when(payrollRepository.findByBatchId(1L))
                .thenReturn(List.of(payroll));

        PayrollExportService.ExportResult result =
                payrollExportService.exportPayrollBatch(1L, "CSV");

        assertEquals(
                HttpStatus.OK,
                result.getStatus());

        assertEquals(
                "payroll-batch-1.csv",
                result.getFilename());

        assertNotNull(result.getFileBytes());

        verify(payrollRepository, times(1))
                .findByBatchId(1L);
    }
}
