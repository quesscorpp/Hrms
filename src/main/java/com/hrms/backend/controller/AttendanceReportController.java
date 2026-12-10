
package com.hrms.backend.controller;

import com.hrms.backend.service.MonthlyAttendanceExcelExportService;

import org.springframework.format.annotation.NumberFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.time.DateTimeException;
import java.time.YearMonth;

@RestController
@RequestMapping("/api/v1/attendance/reports")
public class AttendanceReportController {

    private final MonthlyAttendanceExcelExportService excelExportService;

    public AttendanceReportController(
            MonthlyAttendanceExcelExportService excelExportService) {
        this.excelExportService = excelExportService;
    }

    @GetMapping("/monthly-excel")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<byte[]> downloadMonthlyAttendanceReport(
            @RequestParam int year,
            @RequestParam int month) throws IOException {

        try {
            YearMonth yearMonth = YearMonth.of(year, month);

            byte[] excelFile =
                    excelExportService.generateMonthlyAttendanceReport(
                            yearMonth.getYear(),
                            yearMonth.getMonthValue());

            String fileName = String.format(
                    "Monthly_Attendance_Report_%d_%02d.xlsx",
                    year,
                    month);

            HttpHeaders headers = new HttpHeaders();

            headers.setContentType(
                    MediaType.parseMediaType(
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));

            headers.setContentDispositionFormData(
                    "attachment",
                    fileName);

            headers.setContentLength(excelFile.length);

            return ResponseEntity.ok()
                    .headers(headers)
                    .body(excelFile);

        } catch (DateTimeException exception) {
            return ResponseEntity.badRequest().build();
        }
    }
}
