
package com.hrms.backend.service;

import com.hrms.backend.entity.Attendance;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.repository.AttendanceRepository;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.List;

@Service
public class MonthlyAttendanceExcelExportService {

    private final AttendanceRepository attendanceRepository;

    public MonthlyAttendanceExcelExportService(
            AttendanceRepository attendanceRepository) {
        this.attendanceRepository = attendanceRepository;
    }

    public byte[] generateMonthlyAttendanceReport(int year, int month)
            throws IOException {

        YearMonth yearMonth = YearMonth.of(year, month);
        LocalDate startDate = yearMonth.atDay(1);
        LocalDate endDate = yearMonth.atEndOfMonth();

        List<Attendance> attendanceRecords =
                attendanceRepository.findByAttendanceDateBetween(
                        startDate, endDate);

        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {

            Sheet sheet = workbook.createSheet("Monthly Attendance");

            // Header style
            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(
                    IndexedColors.LIGHT_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerStyle.setBorderBottom(BorderStyle.THIN);

            String[] headers = {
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

            Row headerRow = sheet.createRow(0);

            for (int i = 0; i < headers.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(headers[i]);
                cell.setCellStyle(headerStyle);
            }

            // Attendance data
            int rowNum = 1;

            for (Attendance attendance : attendanceRecords) {
                Row row = sheet.createRow(rowNum++);

                Employee employee = attendance.getEmployee();

                row.createCell(0).setCellValue(
                        employee != null && employee.getId() != null
                                ? employee.getId()
                                : 0);

                row.createCell(1).setCellValue(
                        employee != null && employee.getEmployeeCode() != null
                                ? employee.getEmployeeCode()
                                : "");

                row.createCell(2).setCellValue(
                        employee != null
                                ? employee.getFullName()
                                : "");

                row.createCell(3).setCellValue(
                        employee != null && employee.getDepartment() != null
                                ? employee.getDepartment()
                                : "General");

                row.createCell(4).setCellValue(
                        attendance.getAttendanceDate() != null
                                ? attendance.getAttendanceDate().toString()
                                : "");

                row.createCell(5).setCellValue(
                        attendance.getCheckInTime() != null
                                ? attendance.getCheckInTime().toString()
                                : "");

                row.createCell(6).setCellValue(
                        attendance.getCheckOutTime() != null
                                ? attendance.getCheckOutTime().toString()
                                : "");

                row.createCell(7).setCellValue(
                        attendance.getWorkingMinutes() != null
                                ? attendance.getWorkingMinutes()
                                : 0L);

                row.createCell(8).setCellValue(
                        attendance.getStatus() != null
                                ? attendance.getStatus()
                                : "");

                row.createCell(9).setCellValue(
                        Boolean.TRUE.equals(attendance.getIsLate())
                                ? "Yes"
                                : "No");

                row.createCell(10).setCellValue(
                        Boolean.TRUE.equals(attendance.getIsEarlyExit())
                                ? "Yes"
                                : "No");
            }

            // Automatically adjust column widths
            for (int i = 0; i < headers.length; i++) {
                sheet.autoSizeColumn(i);
            }

            workbook.write(outputStream);
            return outputStream.toByteArray();
        }
    }
}
