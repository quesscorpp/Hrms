package com.hrms.backend.service;

import com.hrms.backend.entity.Attendance;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.repository.AttendanceRepository;
import com.hrms.backend.repository.EmployeeRepository;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class MonthlyAttendanceExcelExportService {

    private final AttendanceRepository attendanceRepository;
    private final EmployeeRepository employeeRepository;

    public MonthlyAttendanceExcelExportService(
            AttendanceRepository attendanceRepository,
            EmployeeRepository employeeRepository) {
        this.attendanceRepository = attendanceRepository;
        this.employeeRepository = employeeRepository;
    }

    public byte[] generateMonthlyAttendanceReport(int year, int month)
            throws IOException {

        YearMonth yearMonth = YearMonth.of(year, month);
        LocalDate startDate = yearMonth.atDay(1);
        LocalDate endDate = yearMonth.atEndOfMonth();
        int totalDaysInMonth = yearMonth.lengthOfMonth();

        List<Employee> employees = employeeRepository.findAll();
        List<Attendance> attendanceRecords =
                attendanceRepository.findByAttendanceDateBetween(startDate, endDate);

        Map<Long, EmployeeMonthlySummary> summaryByEmpId = new LinkedHashMap<>();
        for (Employee emp : employees) {
            if (emp.getId() != null) {
                summaryByEmpId.put(emp.getId(), new EmployeeMonthlySummary(
                        emp.getEmployeeCode() != null ? emp.getEmployeeCode() : String.valueOf(emp.getId()),
                        emp.getFullName(),
                        totalDaysInMonth
                ));
            }
        }

        for (Attendance att : attendanceRecords) {
            Employee emp = att.getEmployee();
            if (emp == null || emp.getId() == null) {
                continue;
            }
            EmployeeMonthlySummary summary = summaryByEmpId.computeIfAbsent(
                    emp.getId(),
                    id -> new EmployeeMonthlySummary(
                            emp.getEmployeeCode() != null ? emp.getEmployeeCode() : String.valueOf(id),
                            emp.getFullName(),
                            totalDaysInMonth
                    )
            );

            String status = att.getStatus() != null ? att.getStatus().toUpperCase(Locale.ROOT) : "";
            boolean isLate = Boolean.TRUE.equals(att.getIsLate()) || "LATE".equals(status);

            if ("ABSENT".equals(status)) {
                summary.absentDays++;
            } else if ("PRESENT".equals(status) || "LATE".equals(status) || "HALF_DAY".equals(status)) {
                summary.presentDays++;
            }

            if (isLate) {
                summary.lateDays++;
            }
        }

        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {

            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.LIGHT_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerStyle.setBorderBottom(BorderStyle.THIN);

            // Sheet 1: Monthly Summary (Task V-06 required columns)
            Sheet summarySheet = workbook.createSheet("Monthly Attendance");
            String[] summaryHeaders = {
                    "ID",
                    "Employee Name",
                    "Total Days",
                    "Present",
                    "Absent",
                    "Late"
            };

            Row summaryHeaderRow = summarySheet.createRow(0);
            for (int i = 0; i < summaryHeaders.length; i++) {
                Cell cell = summaryHeaderRow.createCell(i);
                cell.setCellValue(summaryHeaders[i]);
                cell.setCellStyle(headerStyle);
            }

            int summaryRowNum = 1;
            for (EmployeeMonthlySummary s : summaryByEmpId.values()) {
                Row row = summarySheet.createRow(summaryRowNum++);
                row.createCell(0).setCellValue(s.employeeId);
                row.createCell(1).setCellValue(s.employeeName);
                row.createCell(2).setCellValue(s.totalDays);
                row.createCell(3).setCellValue(s.presentDays);
                row.createCell(4).setCellValue(s.absentDays);
                row.createCell(5).setCellValue(s.lateDays);
            }

            for (int i = 0; i < summaryHeaders.length; i++) {
                summarySheet.autoSizeColumn(i);
            }

            // Sheet 2: Detailed Daily Logs
            Sheet detailSheet = workbook.createSheet("Daily Logs");
            String[] detailHeaders = {
                    "Employee ID",
                    "Employee Code",
                    "Employee Name",
                    "Department",
                    "Attendance Date",
                    "Check-In Time",
                    "Check-Out Time",
                    "Working Minutes",
                    "Status",
                    "Late",
                    "Early Exit"
            };

            Row detailHeaderRow = detailSheet.createRow(0);
            for (int i = 0; i < detailHeaders.length; i++) {
                Cell cell = detailHeaderRow.createCell(i);
                cell.setCellValue(detailHeaders[i]);
                cell.setCellStyle(headerStyle);
            }

            int detailRowNum = 1;
            for (Attendance attendance : attendanceRecords) {
                Row row = detailSheet.createRow(detailRowNum++);
                Employee employee = attendance.getEmployee();

                row.createCell(0).setCellValue(employee != null && employee.getId() != null ? employee.getId() : 0);
                row.createCell(1).setCellValue(employee != null && employee.getEmployeeCode() != null ? employee.getEmployeeCode() : "");
                row.createCell(2).setCellValue(employee != null ? employee.getFullName() : "");
                row.createCell(3).setCellValue(employee != null && employee.getDepartment() != null ? employee.getDepartment() : "General");
                row.createCell(4).setCellValue(attendance.getAttendanceDate() != null ? attendance.getAttendanceDate().toString() : "");
                row.createCell(5).setCellValue(attendance.getCheckInTime() != null ? attendance.getCheckInTime().toString() : "");
                row.createCell(6).setCellValue(attendance.getCheckOutTime() != null ? attendance.getCheckOutTime().toString() : "");
                row.createCell(7).setCellValue(attendance.getWorkingMinutes() != null ? attendance.getWorkingMinutes() : 0L);
                row.createCell(8).setCellValue(attendance.getStatus() != null ? attendance.getStatus() : "");
                row.createCell(9).setCellValue(Boolean.TRUE.equals(attendance.getIsLate()) ? "Yes" : "No");
                row.createCell(10).setCellValue(Boolean.TRUE.equals(attendance.getIsEarlyExit()) ? "Yes" : "No");
            }

            for (int i = 0; i < detailHeaders.length; i++) {
                detailSheet.autoSizeColumn(i);
            }

            workbook.write(outputStream);
            return outputStream.toByteArray();
        }
    }

    private static class EmployeeMonthlySummary {
        final String employeeId;
        final String employeeName;
        final int totalDays;
        int presentDays = 0;
        int absentDays = 0;
        int lateDays = 0;

        EmployeeMonthlySummary(String employeeId, String employeeName, int totalDays) {
            this.employeeId = employeeId;
            this.employeeName = employeeName;
            this.totalDays = totalDays;
        }
    }
}