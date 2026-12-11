package com.hrms.backend.controller;

import com.hrms.backend.service.MonthlyAttendanceExcelExportService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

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

@Tag(name = "Attendance Reports", description = "Monthly attendance Excel export APIs for HR")
@RestController
@RequestMapping("/api/v1/attendance/reports")
public class AttendanceReportController {

    private final MonthlyAttendanceExcelExportService excelExportService;

    public AttendanceReportController(
            MonthlyAttendanceExcelExportService excelExportService) {
        this.excelExportService = excelExportService;
    }

    @Operation(
            summary = "Download monthly attendance Excel report",
            description = "Generates and downloads an .xlsx report with employee monthly summary (ID, Employee Name, Total Days, Present, Absent, Late) and daily attendance logs"
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Monthly attendance .xlsx file generated successfully",
                    content = @Content(
                            mediaType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            schema = @Schema(type = "string", format = "binary")
                    )
            ),
            @ApiResponse(responseCode = "400", description = "Invalid year or month parameter"),
            @ApiResponse(responseCode = "403", description = "Access denied (requires HR_ADMIN or SUPER_ADMIN)")
    })
    @GetMapping("/monthly-excel")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<byte[]> downloadMonthlyAttendanceReport(
            @Parameter(description = "Report year", example = "2026") @RequestParam int year,
            @Parameter(description = "Report month (1-12)", example = "12") @RequestParam int month) throws IOException {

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