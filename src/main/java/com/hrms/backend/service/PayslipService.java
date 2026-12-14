package com.hrms.backend.service;

import com.hrms.backend.entity.Employee;
import com.hrms.backend.exception.EmployeeNotLinkedException;
import com.hrms.backend.entity.Payroll;
import com.hrms.backend.entity.PayrollItem;
import com.hrms.backend.entity.StatutoryConfig;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.PayrollRepository;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class PayslipService {

    public record PayslipSummaryItem(
            Long id,
            String month,
            Double grossSalary,
            Double totalDeductions,
            Double netSalary,
            LocalDateTime generatedAt
    ) {}

    public record SalaryLineItem(
            String name,
            Double amount
    ) {}

    private final PayrollRepository payrollRepository;
    private final EmployeeRepository employeeRepository;
    private final StatutoryConfigService statutoryConfigService;

    public PayslipService(PayrollRepository payrollRepository,
                          EmployeeRepository employeeRepository,
                          StatutoryConfigService statutoryConfigService) {
        this.payrollRepository = payrollRepository;
        this.employeeRepository = employeeRepository;
        this.statutoryConfigService = statutoryConfigService;
    }

    public List<PayslipSummaryItem> getPayslipList(Long requestedEmployeeId, Authentication auth) {
        Long targetEmployeeId = resolveAuthorizedEmployeeId(requestedEmployeeId, auth);

        List<Payroll> all = payrollRepository.findByEmployeeIdOrderByPayrollMonthDescIdDesc(targetEmployeeId);
        Map<String, Payroll> latestByMonth = deduplicateByMonth(all);

        List<PayslipSummaryItem> result = new ArrayList<>();
        for (Payroll p : latestByMonth.values()) {
            result.add(new PayslipSummaryItem(
                    p.getId(),
                    p.getPayrollMonth(),
                    round2(p.getGrossSalary()),
                    round2(p.getTotalDeductions()),
                    round2(p.getNetSalary()),
                    p.getProcessedAt()
            ));
        }
        return result;
    }

    public Map<String, Object> getPayslipDetail(Long payslipId, Authentication auth) {
        Payroll payroll = payrollRepository.findById(payslipId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Payslip not found with id: " + payslipId));

        assertCanAccessEmployee(payroll.getEmployeeId(), auth);

        List<SalaryLineItem> earnings = new ArrayList<>();
        List<SalaryLineItem> deductions = new ArrayList<>();

        if (payroll.getItems() != null) {
            for (PayrollItem item : payroll.getItems()) {
                SalaryLineItem line = new SalaryLineItem(item.getComponentName(), round2(item.getAmount()));
                if ("EARNING".equalsIgnoreCase(item.getComponentType())) {
                    earnings.add(line);
                } else if ("DEDUCTION".equalsIgnoreCase(item.getComponentType())) {
                    deductions.add(line);
                }
            }
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("id", payroll.getId());
        detail.put("month", payroll.getPayrollMonth());
        detail.put("employeeId", payroll.getEmployeeId());
        detail.put("employeeName", payroll.getEmployeeName());
        detail.put("grossSalary", round2(payroll.getGrossSalary()));
        detail.put("totalDeductions", round2(payroll.getTotalDeductions()));
        detail.put("netSalary", round2(payroll.getNetSalary()));
        detail.put("earnings", earnings);
        detail.put("deductions", deductions);
        return detail;
    }

    public String generatePayslipFile(Long payslipId, Authentication auth) {
        Map<String, Object> detail = getPayslipDetail(payslipId, auth);

        StringBuilder sb = new StringBuilder();
        sb.append("========================================\n");
        sb.append("               PAYSLIP STATEMENT        \n");
        sb.append("========================================\n");
        sb.append("Payslip ID   : ").append(detail.get("id")).append("\n");
        sb.append("Month        : ").append(detail.get("month")).append("\n");
        sb.append("Employee ID  : ").append(detail.get("employeeId")).append("\n");
        sb.append("Employee Name: ").append(detail.get("employeeName")).append("\n");
        sb.append("----------------------------------------\n");
        sb.append("EARNINGS\n");

        @SuppressWarnings("unchecked")
        List<SalaryLineItem> earnings = (List<SalaryLineItem>) detail.get("earnings");
        if (earnings == null || earnings.isEmpty()) {
            sb.append("  (None)\n");
        } else {
            for (SalaryLineItem item : earnings) {
                sb.append(String.format("  %-24s %10.2f%n", item.name(), safeDouble(item.amount())));
            }
        }

        sb.append("----------------------------------------\n");
        sb.append("DEDUCTIONS\n");

        @SuppressWarnings("unchecked")
        List<SalaryLineItem> deductions = (List<SalaryLineItem>) detail.get("deductions");
        if (deductions == null || deductions.isEmpty()) {
            sb.append("  (None)\n");
        } else {
            for (SalaryLineItem item : deductions) {
                sb.append(String.format("  %-24s %10.2f%n", item.name(), safeDouble(item.amount())));
            }
        }

        sb.append("----------------------------------------\n");
        sb.append(String.format("Gross Salary     : %10.2f%n", safeDouble((Double) detail.get("grossSalary"))));
        sb.append(String.format("Total Deductions : %10.2f%n", safeDouble((Double) detail.get("totalDeductions"))));
        sb.append(String.format("Net Salary       : %10.2f%n", safeDouble((Double) detail.get("netSalary"))));
        sb.append("========================================\n");
        return sb.toString();
    }

    public byte[] generatePayslipPdf(Long payslipId, Authentication auth) {
        Map<String, Object> detail = getPayslipDetail(payslipId, auth);

        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 40, 40, 40, 40);
            PdfWriter.getInstance(document, baos);
            document.open();

            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, Color.BLACK);
            Font sectionFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11, Color.DARK_GRAY);
            Font boldFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.BLACK);
            Font regularFont = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.BLACK);

            Paragraph title = new Paragraph("PAYSLIP STATEMENT", titleFont);
            title.setAlignment(Element.ALIGN_CENTER);
            title.setSpacingAfter(14f);
            document.add(title);

            PdfPTable metaTable = new PdfPTable(2);
            metaTable.setWidthPercentage(100);
            metaTable.setSpacingAfter(14f);
            addMetaRow(metaTable, "Employee Name", String.valueOf(detail.get("employeeName")), boldFont, regularFont);
            addMetaRow(metaTable, "Employee ID", String.valueOf(detail.get("employeeId")), boldFont, regularFont);
            addMetaRow(metaTable, "Payroll Month", String.valueOf(detail.get("month")), boldFont, regularFont);
            addMetaRow(metaTable, "Payslip ID", String.valueOf(detail.get("id")), boldFont, regularFont);
            document.add(metaTable);

            @SuppressWarnings("unchecked")
            List<SalaryLineItem> earnings = (List<SalaryLineItem>) detail.get("earnings");
            document.add(createSectionHeading("Earnings", sectionFont));
            document.add(createLineItemTable(earnings, boldFont, regularFont));

            @SuppressWarnings("unchecked")
            List<SalaryLineItem> deductions = (List<SalaryLineItem>) detail.get("deductions");
            document.add(createSectionHeading("Deductions", sectionFont));
            document.add(createLineItemTable(deductions, boldFont, regularFont));

            document.add(createSectionHeading("Summary", sectionFont));
            PdfPTable summaryTable = new PdfPTable(2);
            summaryTable.setWidthPercentage(100);
            addAmountRow(summaryTable, "Gross Salary", safeDouble((Double) detail.get("grossSalary")), boldFont, boldFont);
            addAmountRow(summaryTable, "Total Deductions", safeDouble((Double) detail.get("totalDeductions")), boldFont, boldFont);
            addAmountRow(summaryTable, "Net Pay", safeDouble((Double) detail.get("netSalary")), boldFont, boldFont);
            document.add(summaryTable);

            document.close();
            return baos.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException("Failed to generate payslip PDF", e);
        }
    }

    private Paragraph createSectionHeading(String text, Font font) {
        Paragraph p = new Paragraph(text, font);
        p.setSpacingBefore(8f);
        p.setSpacingAfter(6f);
        return p;
    }

    private PdfPTable createLineItemTable(List<SalaryLineItem> items, Font boldFont, Font regularFont) {
        PdfPTable table = new PdfPTable(2);
        table.setWidthPercentage(100);
        table.setSpacingAfter(10f);

        PdfPCell h1 = new PdfPCell(new Phrase("Component", boldFont));
        PdfPCell h2 = new PdfPCell(new Phrase("Amount (INR)", boldFont));
        h1.setBackgroundColor(new Color(240, 240, 240));
        h2.setBackgroundColor(new Color(240, 240, 240));
        h2.setHorizontalAlignment(Element.ALIGN_RIGHT);
        h1.setPadding(6f);
        h2.setPadding(6f);
        table.addCell(h1);
        table.addCell(h2);

        if (items == null || items.isEmpty()) {
            PdfPCell empty = new PdfPCell(new Phrase("None", regularFont));
            empty.setColspan(2);
            empty.setPadding(6f);
            table.addCell(empty);
        } else {
            for (SalaryLineItem item : items) {
                addAmountRow(table, item.name(), safeDouble(item.amount()), regularFont, regularFont);
            }
        }
        return table;
    }

    private void addMetaRow(PdfPTable table, String label, String value, Font labelFont, Font valueFont) {
        PdfPCell c1 = new PdfPCell(new Phrase(label, labelFont));
        PdfPCell c2 = new PdfPCell(new Phrase(value != null ? value : "-", valueFont));
        c1.setPadding(5f);
        c2.setPadding(5f);
        table.addCell(c1);
        table.addCell(c2);
    }

    private void addAmountRow(PdfPTable table, String label, double amount, Font labelFont, Font valueFont) {
        PdfPCell c1 = new PdfPCell(new Phrase(label, labelFont));
        PdfPCell c2 = new PdfPCell(new Phrase(String.format("%.2f", amount), valueFont));
        c1.setPadding(5f);
        c2.setPadding(5f);
        c2.setHorizontalAlignment(Element.ALIGN_RIGHT);
        table.addCell(c1);
        table.addCell(c2);
    }

    public Map<String, Object> getYtdSummary(Long requestedEmployeeId, String financialYear, Authentication auth) {
        Long targetEmployeeId = resolveAuthorizedEmployeeId(requestedEmployeeId, auth);

        String fy = (financialYear == null || financialYear.isBlank())
                ? currentIndianFinancialYear()
                : financialYear.trim();

        int startYear = parseFinancialYearStart(fy);
        String fyStartMonth = startYear + "-04";
        String fyEndMonth = (startYear + 1) + "-03";

        List<Payroll> all = payrollRepository.findByEmployeeIdOrderByPayrollMonthDescIdDesc(targetEmployeeId);
        Map<String, Payroll> latestByMonth = deduplicateByMonth(all);

        int monthsProcessed = 0;
        double ytdGross = 0.0;
        double ytdTax = 0.0;
        double ytdPf = 0.0;
        double ytdEsi = 0.0;

        for (Payroll p : latestByMonth.values()) {
            String m = p.getPayrollMonth();
            if (m == null || m.compareTo(fyStartMonth) < 0 || m.compareTo(fyEndMonth) > 0) {
                continue;
            }
            monthsProcessed++;
            ytdGross += safeDouble(p.getGrossSalary());

            if (p.getItems() != null) {
                for (PayrollItem item : p.getItems()) {
                    if (!"DEDUCTION".equalsIgnoreCase(item.getComponentType()) || item.getComponentName() == null) {
                        continue;
                    }
                    String name = item.getComponentName().toLowerCase(Locale.ROOT);
                    double amt = safeDouble(item.getAmount());

                    if (name.contains("pf") || name.contains("provident")) {
                        ytdPf += amt;
                    } else if (name.contains("esi")) {
                        ytdEsi += amt;
                    } else if (name.contains("tax") || name.contains("tds")) {
                        ytdTax += amt;
                    }
                }
            }
        }

        StatutoryConfig config = statutoryConfigService.getActiveConfig(LocalDate.now());
        double pfCeiling = config.getPfWageCeiling() != null ? config.getPfWageCeiling().doubleValue() : 15000.0;
        double pfPercent = config.getPfPercent() != null ? config.getPfPercent().doubleValue() : 12.0;
        double annualPfLimit = round2(pfCeiling * (pfPercent / 100.0) * 12.0);

        double esiThreshold = config.getEsiGrossThreshold() != null ? config.getEsiGrossThreshold().doubleValue() : 21000.0;
        double esiPercent = config.getEsiPercent() != null ? config.getEsiPercent().doubleValue() : 1.75;
        double avgMonthlyGross = monthsProcessed > 0 ? (ytdGross / monthsProcessed) : 0.0;
        double annualEsiLimit = (ytdEsi > 0.0 || (monthsProcessed > 0 && avgMonthlyGross <= esiThreshold))
                ? round2(esiThreshold * (esiPercent / 100.0) * 12.0)
                : 0.0;

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("financialYear", fy);
        summary.put("monthsProcessed", monthsProcessed);
        summary.put("ytdGross", round2(ytdGross));
        summary.put("ytdTax", round2(ytdTax));
        summary.put("ytdPf", round2(ytdPf));
        summary.put("ytdEsi", round2(ytdEsi));
        double projectedAnnualTax = monthsProcessed > 0 ? round2((ytdTax / monthsProcessed) * 12.0) : 0.0;
        double annualTaxLimit = Math.max(2500.0, projectedAnnualTax);
        summary.put("annualTaxLimit", annualTaxLimit);
        summary.put("annualPfLimit", annualPfLimit);
        summary.put("annualEsiLimit", annualEsiLimit);
        return summary;
    }

    private Long resolveAuthorizedEmployeeId(Long requestedEmployeeId, Authentication auth) {
        if (isPrivileged(auth)) {
            if (requestedEmployeeId != null) {
                return requestedEmployeeId;
            }
            return findLoggedInEmployee(auth)
                    .map(Employee::getId)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.BAD_REQUEST, "employeeId query parameter is required"));
        }

        Employee self = findLoggedInEmployee(auth)
                .orElseThrow(() -> new EmployeeNotLinkedException("No employee profile is linked to your account"));

        if (requestedEmployeeId != null && !requestedEmployeeId.equals(self.getId())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "You are only allowed to view your own payslips");
        }
        return self.getId();
    }

    private void assertCanAccessEmployee(Long targetEmployeeId, Authentication auth) {
        if (isPrivileged(auth)) {
            return;
        }
        Employee self = findLoggedInEmployee(auth)
                .orElseThrow(() -> new EmployeeNotLinkedException("No employee profile is linked to your account"));

        if (!self.getId().equals(targetEmployeeId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "You are only allowed to view your own payslips");
        }
    }

    private boolean isPrivileged(Authentication auth) {
        if (auth == null || auth.getAuthorities() == null) {
            return false;
        }
        return auth.getAuthorities().stream().anyMatch(a -> {
            String role = a.getAuthority();
            return "ROLE_HR_ADMIN".equals(role)
                    || "ROLE_FINANCE_ADMIN".equals(role)
                    || "ROLE_SUPER_ADMIN".equals(role);
        });
    }

    private Optional<Employee> findLoggedInEmployee(Authentication auth) {
        if (auth == null || auth.getName() == null || auth.getName().isBlank()) {
            return Optional.empty();
        }
        return employeeRepository.findFirstByEmailIgnoreCase(auth.getName());
    }

    private Map<String, Payroll> deduplicateByMonth(List<Payroll> sortedPayrolls) {
        Map<String, Payroll> latestByMonth = new LinkedHashMap<>();
        for (Payroll p : sortedPayrolls) {
            if (p.getPayrollMonth() != null) {
                latestByMonth.putIfAbsent(p.getPayrollMonth(), p);
            }
        }
        return latestByMonth;
    }

    private int parseFinancialYearStart(String fy) {
        try {
            String[] parts = fy.split("-");
            return Integer.parseInt(parts[0].trim());
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid financialYear format. Expected YYYY-YY (e.g., 2026-27)");
        }
    }

    private String currentIndianFinancialYear() {
        LocalDate now = LocalDate.now();
        int startYear = (now.getMonthValue() >= 4) ? now.getYear() : now.getYear() - 1;
        return startYear + "-" + String.format("%02d", (startYear + 1) % 100);
    }

    private double safeDouble(Double value) {
        return value != null ? value : 0.0;
    }

    private double round2(Double value) {
        return BigDecimal.valueOf(safeDouble(value)).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}