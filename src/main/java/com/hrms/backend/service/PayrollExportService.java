package com.hrms.backend.service;

import com.hrms.backend.entity.Payroll;
import com.hrms.backend.repository.PayrollRepository;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@Service
public class PayrollExportService {

    private final PayrollRepository payrollRepository;

    public PayrollExportService(PayrollRepository payrollRepository) {
        this.payrollRepository = payrollRepository;
    }

    public ExportResult exportPayrollBatch(Long batchId, String format) {

        List<Payroll> payrolls =
                payrollRepository.findByBatchId(batchId);

        if (payrolls.isEmpty()) {
            return ExportResult.error(
                    HttpStatus.NOT_FOUND,
                    "No payroll records found for batch " + batchId
            );
        }

        String normalizedFormat = format.trim().toLowerCase();

        if (!normalizedFormat.equals("csv")
                && !normalizedFormat.equals("xlsx")) {
            return ExportResult.error(
                    HttpStatus.BAD_REQUEST,
                    "Unsupported format. Use csv or xlsx."
            );
        }

        List<String[]> rows = new ArrayList<>();

        rows.add(new String[]{
                "Employee ID",
                "Employee Name",
                "Payroll Month",
                "Basic Salary",
                "HRA",
                "Allowances",
                "Employee PF",
                "Employee ESI",
                "Professional Tax",
                "LOP Deduction",
                "Gross Salary",
                "Total Deductions",
                "Net Salary",
                "Status"
        });

        double totalGross = 0.0;
        double totalDeductions = 0.0;
        double totalNet = 0.0;

        for (Payroll payroll : payrolls) {

            double basic = getPayrollItemAmount(
                    payroll, "Basic Salary", "Basic");

            double hra = getPayrollItemAmount(
                    payroll, "HRA");

            double allowances = getPayrollItemAmount(
                    payroll, "Allowances",
                    "Special Allowance", "Allowance");

            double pf = getPayrollItemAmount(
                    payroll, "Employee PF",
                    "Employee PF (12%)");

            double esi = getPayrollItemAmount(
                    payroll, "Employee ESI",
                    "Employee ESI (1.75%)");

            double professionalTax = getPayrollItemAmount(
                    payroll, "Professional Tax");

            totalGross += payroll.getGrossSalary();
            totalDeductions += payroll.getTotalDeductions();
            totalNet += payroll.getNetSalary();

            rows.add(new String[]{
                    String.valueOf(payroll.getEmployeeId()),
                    payroll.getEmployeeName(),
                    payroll.getPayrollMonth(),
                    String.valueOf(basic),
                    String.valueOf(hra),
                    String.valueOf(allowances),
                    String.valueOf(pf),
                    String.valueOf(esi),
                    String.valueOf(professionalTax),
                    String.valueOf(payroll.getLopDeduction()),
                    String.valueOf(payroll.getGrossSalary()),
                    String.valueOf(payroll.getTotalDeductions()),
                    String.valueOf(payroll.getNetSalary()),
                    payroll.getStatus()
            });
        }

        String[] totalsRow = new String[14];

        totalsRow[0] = "TOTAL";
        totalsRow[10] = String.valueOf(totalGross);
        totalsRow[11] = String.valueOf(totalDeductions);
        totalsRow[12] = String.valueOf(totalNet);

        rows.add(totalsRow);

        try {
            byte[] fileBytes;

            if (normalizedFormat.equals("csv")) {

                StringBuilder csv = new StringBuilder("\uFEFF");

                for (String[] row : rows) {
                    for (int i = 0; i < row.length; i++) {

                        if (i > 0) {
                            csv.append(",");
                        }

                        String value =
                                row[i] != null ? row[i] : "";

                        csv.append("\"")
                                .append(value.replace("\"", "\"\""))
                                .append("\"");
                    }

                    csv.append("\r\n");
                }

                fileBytes = csv.toString()
                        .getBytes(StandardCharsets.UTF_8);

            } else {

                try (Workbook workbook = new XSSFWorkbook();
                     ByteArrayOutputStream output =
                             new ByteArrayOutputStream()) {

                    Sheet sheet = workbook.createSheet("Payroll");

                    CellStyle headerStyle =
                            workbook.createCellStyle();

                    Font headerFont = workbook.createFont();
                    headerFont.setBold(true);
                    headerStyle.setFont(headerFont);

                    for (int r = 0; r < rows.size(); r++) {

                        Row excelRow = sheet.createRow(r);

                        for (int c = 0;
                             c < rows.get(r).length; c++) {

                            Cell cell = excelRow.createCell(c);

                            String value = rows.get(r)[c];

                            if (value != null) {
                                cell.setCellValue(value);
                            }

                            if (r == 0) {
                                cell.setCellStyle(headerStyle);
                            }
                        }
                    }

                    for (int c = 0; c < 14; c++) {
                        sheet.autoSizeColumn(c);
                    }

                    workbook.write(output);
                    fileBytes = output.toByteArray();
                }
            }

            String extension =
                    normalizedFormat.equals("csv")
                            ? "csv" : "xlsx";

            String contentType =
                    normalizedFormat.equals("csv")
                            ? "text/csv; charset=UTF-8"
                            : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

            String filename =
                    "payroll-batch-" + batchId + "." + extension;

            return ExportResult.success(
                    fileBytes,
                    contentType,
                    filename
            );

        } catch (IOException e) {

            return ExportResult.error(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Failed to generate payroll export"
            );
        }
    }

    private double getPayrollItemAmount(
            Payroll payroll, String... componentNames) {

        return payroll.getItems().stream()
                .filter(item -> item.getComponentName() != null)
                .filter(item -> {
                    for (String name : componentNames) {
                        if (item.getComponentName()
                                .equalsIgnoreCase(name)) {
                            return true;
                        }
                    }
                    return false;
                })
                .mapToDouble(item -> item.getAmount() != null
                        ? item.getAmount()
                        : 0.0)
                .sum();
    }

    public static class ExportResult {

        private final HttpStatus status;
        private final byte[] fileBytes;
        private final String contentType;
        private final String filename;
        private final String message;

        private ExportResult(
                HttpStatus status,
                byte[] fileBytes,
                String contentType,
                String filename,
                String message) {

            this.status = status;
            this.fileBytes = fileBytes;
            this.contentType = contentType;
            this.filename = filename;
            this.message = message;
        }

        public static ExportResult success(
                byte[] fileBytes,
                String contentType,
                String filename) {

            return new ExportResult(
                    HttpStatus.OK,
                    fileBytes,
                    contentType,
                    filename,
                    null
            );
        }

        public static ExportResult error(
                HttpStatus status,
                String message) {

            return new ExportResult(
                    status,
                    null,
                    null,
                    null,
                    message
            );
        }

        public HttpStatus getStatus() {
            return status;
        }

        public byte[] getFileBytes() {
            return fileBytes;
        }

        public String getContentType() {
            return contentType;
        }

        public String getFilename() {
            return filename;
        }

        public String getMessage() {
            return message;
        }
    }
}