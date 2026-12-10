package com.hrms.backend.controller;

import com.hrms.backend.service.PayslipService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/payslips")
@CrossOrigin(originPatterns = "*")
public class PayslipController {

    private final PayslipService payslipService;

    public PayslipController(PayslipService payslipService) {
        this.payslipService = payslipService;
    }

    @GetMapping
    public ResponseEntity<?> getPayslips(
            @RequestParam(required = false) Long employeeId,
            Authentication authentication) {
        return ResponseEntity.ok(payslipService.getPayslipList(employeeId, authentication));
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getPayslipById(
            @PathVariable Long id,
            Authentication authentication) {
        return ResponseEntity.ok(payslipService.getPayslipDetail(id, authentication));
    }

    @GetMapping("/{id}/file")
    public ResponseEntity<byte[]> downloadPayslipFile(
            @PathVariable Long id,
            Authentication authentication) {
        Map<String, Object> detail = payslipService.getPayslipDetail(id, authentication);
        String content = payslipService.generatePayslipFile(id, authentication);

        String empPart = String.valueOf(detail.get("employeeId")).replaceAll("[^a-zA-Z0-9_-]", "");
        String monthPart = String.valueOf(detail.get("month")).replaceAll("[^a-zA-Z0-9_-]", "");
        String filename = "payslip-" + empPart + "-" + monthPart + ".txt";

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.TEXT_PLAIN)
                .body(content.getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/{id}/pdf")
    public ResponseEntity<byte[]> downloadPayslipPdf(
            @PathVariable Long id,
            Authentication authentication) {
        Map<String, Object> detail = payslipService.getPayslipDetail(id, authentication);
        byte[] pdfBytes = payslipService.generatePayslipPdf(id, authentication);

        String empPart = String.valueOf(detail.get("employeeId")).replaceAll("[^a-zA-Z0-9_-]", "");
        String monthPart = String.valueOf(detail.get("month")).replaceAll("[^a-zA-Z0-9_-]", "");
        String filename = "payslip-" + empPart + "-" + monthPart + ".pdf";

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + filename + "\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdfBytes);
    }

    @GetMapping("/ytd")
    public ResponseEntity<?> getYtdSummary(
            @RequestParam(required = false) Long employeeId,
            @RequestParam(required = false) String financialYear,
            Authentication authentication) {
        return ResponseEntity.ok(payslipService.getYtdSummary(employeeId, financialYear, authentication));
    }
}