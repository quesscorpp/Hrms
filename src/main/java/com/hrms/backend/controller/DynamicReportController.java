package com.hrms.backend.controller;

import com.hrms.backend.service.DynamicReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/reports")
@CrossOrigin(originPatterns = "*")
@Tag(name = "Dynamic Reports Engine (N-8.1)", description = "Paginated preview and low-memory streaming CSV / SXSSF XLSX exports for 10,000+ rows")
public class DynamicReportController {

    private final DynamicReportService dynamicReportService;

    public DynamicReportController(DynamicReportService dynamicReportService) {
        this.dynamicReportService = dynamicReportService;
    }

    @Operation(summary = "Preview dynamic report with pagination and filters")
    @GetMapping({"", "/preview"})
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'FINANCE_ADMIN', 'MANAGER', 'SUPER_ADMIN')")
    public ResponseEntity<?> preview(@RequestParam(required = false) String type,
                                     @RequestParam(required = false) String reportType,
                                     @RequestParam(required = false) Long organizationId,
                                     @RequestParam(required = false) String status,
                                     @RequestParam(required = false) String department,
                                     @RequestParam(required = false) Long departmentId,
                                     @RequestParam(required = false) String month,
                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
                                     @RequestParam(defaultValue = "0") int page,
                                     @RequestParam(defaultValue = "50") int size) {
        String effectiveType = (reportType != null && !reportType.isBlank()) ? reportType : type;
        return ResponseEntity.ok(dynamicReportService.previewReport(
                effectiveType, organizationId, status, department, departmentId, month, fromDate, toDate, page, size));
    }

    @Operation(summary = "Stream dynamic report as CSV (handles 10,000+ rows without OOM)")
    @GetMapping(value = "/export/csv", produces = "text/csv")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'FINANCE_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<StreamingResponseBody> exportCsv(@RequestParam(required = false) String type,
                                                           @RequestParam(required = false) String reportType,
                                                           @RequestParam(required = false) Long organizationId,
                                                           @RequestParam(required = false) String status,
                                                           @RequestParam(required = false) String department,
                                                           @RequestParam(required = false) Long departmentId,
                                                           @RequestParam(required = false) String month,
                                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
                                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate) {
        String effectiveType = (reportType != null && !reportType.isBlank()) ? reportType : (type != null ? type : "EMPLOYEES");
        StreamingResponseBody body = out -> dynamicReportService.streamCsv(
                effectiveType, organizationId, status, department, departmentId, month, fromDate, toDate, out);
        String filename = effectiveType.toLowerCase() + "-report.csv";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(body);
    }

    @Operation(summary = "Stream dynamic report as XLSX using Apache POI SXSSFWorkbook")
    @GetMapping(value = "/export/xlsx", produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'FINANCE_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<StreamingResponseBody> exportXlsx(@RequestParam(required = false) String type,
                                                            @RequestParam(required = false) String reportType,
                                                            @RequestParam(required = false) Long organizationId,
                                                            @RequestParam(required = false) String status,
                                                            @RequestParam(required = false) String department,
                                                            @RequestParam(required = false) Long departmentId,
                                                            @RequestParam(required = false) String month,
                                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
                                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate) {
        String effectiveType = (reportType != null && !reportType.isBlank()) ? reportType : (type != null ? type : "EMPLOYEES");
        StreamingResponseBody body = out -> dynamicReportService.streamXlsx(
                effectiveType, organizationId, status, department, departmentId, month, fromDate, toDate, out);
        String filename = effectiveType.toLowerCase() + "-report.xlsx";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(body);
    }
}