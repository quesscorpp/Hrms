package com.hrms.backend.service;

import com.hrms.backend.dto.PayslipFieldDto;
import com.hrms.backend.dto.PayslipTemplateDto;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Payroll;
import com.hrms.backend.entity.PayrollItem;
import com.hrms.backend.entity.StatutoryConfig;
import com.hrms.backend.exception.EmployeeNotLinkedException;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.PayrollRepository;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
@Transactional(readOnly = true)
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
    private final PayslipTemplateService payslipTemplateService;

    public PayslipService(PayrollRepository payrollRepository,
                          EmployeeRepository employeeRepository,
                          StatutoryConfigService statutoryConfigService,
                          PayslipTemplateService payslipTemplateService) {
        this.payrollRepository = payrollRepository;
        this.employeeRepository = employeeRepository;
        this.statutoryConfigService = statutoryConfigService;
        this.payslipTemplateService = payslipTemplateService;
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

        Long empId = (Long) detail.get("employeeId");
        Employee employee = empId != null ? employeeRepository.findById(empId).orElse(null) : null;

        PayslipTemplateDto template = payslipTemplateService.getDefaultTemplate();
        List<PayslipFieldDto> fields = (template != null && template.getFields() != null)
                ? template.getFields()
                : PayslipTemplateService.defaultFields();

        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 0, 0, 0, 0);
            PdfWriter writer = PdfWriter.getInstance(document, baos);
            document.open();
            writer.setPageEmpty(false);

            float pageWidth = PageSize.A4.getWidth();
            float pageHeight = PageSize.A4.getHeight();

            Font companyFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 15, Color.BLACK);
            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12, Color.DARK_GRAY);
            Font boldFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, Color.BLACK);
            Font regularFont = FontFactory.getFont(FontFactory.HELVETICA, 9, Color.BLACK);
            Font netPayFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11, Color.BLACK);

            @SuppressWarnings("unchecked")
            List<SalaryLineItem> earnings = (List<SalaryLineItem>) detail.get("earnings");
            @SuppressWarnings("unchecked")
            List<SalaryLineItem> deductions = (List<SalaryLineItem>) detail.get("deductions");

            for (PayslipFieldDto field : fields) {
                if (field == null || field.getKey() == null || Boolean.FALSE.equals(field.getVisible())) {
                    continue;
                }

                float[] box = resolveFieldBox(field, pageWidth, pageHeight);
                float llx = box[0];
                float lly = box[1];
                float urx = box[2];
                float ury = box[3];

                ColumnText ct = new ColumnText(writer.getDirectContent());
                ct.setSimpleColumn(llx, lly, urx, ury);

                switch (field.getKey()) {
                    case "logo" -> {
                        PdfPTable logoBox = new PdfPTable(1);
                        logoBox.setWidthPercentage(100);
                        PdfPCell cell = new PdfPCell(new Phrase("LOGO", titleFont));
                        cell.setHorizontalAlignment(Element.ALIGN_CENTER);
                        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
                        cell.setMinimumHeight(42f);
                        cell.setBorderColor(Color.LIGHT_GRAY);
                        logoBox.addCell(cell);
                        ct.addElement(logoBox);
                    }
                    case "companyName" -> ct.addElement(new Paragraph("Your Company Pvt Ltd", companyFont));
                    case "payslipTitle" -> ct.addElement(new Paragraph(
                            "Payslip - " + formatPayrollMonth(String.valueOf(detail.get("month"))), titleFont));
                    case "employeeName" -> ct.addElement(new Paragraph(
                            "Name: " + String.valueOf(detail.get("employeeName")), regularFont));
                    case "employeeId" -> {
                        String empCode = (employee != null && employee.getEmployeeCode() != null && !employee.getEmployeeCode().isBlank())
                                ? employee.getEmployeeCode()
                                : String.valueOf(detail.get("employeeId"));
                        ct.addElement(new Paragraph("Employee ID: " + empCode, regularFont));
                    }
                    case "designation" -> {
                        String desig = (employee != null && employee.getDesignation() != null && !employee.getDesignation().isBlank())
                                ? employee.getDesignation()
                                : "-";
                        ct.addElement(new Paragraph("Designation: " + desig, regularFont));
                    }
                    case "bankDetails" -> ct.addElement(new Paragraph(formatBankDetails(employee), regularFont));
                    case "earnings" -> {
                        ct.addElement(new Paragraph("Earnings", boldFont));
                        ct.addElement(createLineItemTable(earnings, boldFont, regularFont));
                    }
                    case "deductions" -> {
                        ct.addElement(new Paragraph("Deductions", boldFont));
                        ct.addElement(createLineItemTable(deductions, boldFont, regularFont));
                    }
                    case "netPay" -> {
                        PdfPTable netBox = new PdfPTable(2);
                        netBox.setWidthPercentage(100);
                        addAmountRow(netBox, "Gross Salary", safeDouble((Double) detail.get("grossSalary")), regularFont, regularFont);
                        addAmountRow(netBox, "Total Deductions", safeDouble((Double) detail.get("totalDeductions")), regularFont, regularFont);
                        addAmountRow(netBox, "Net Pay (INR)", safeDouble((Double) detail.get("netSalary")), netPayFont, netPayFont);
                        ct.addElement(netBox);
                    }
                    case "signature" -> {
                        PdfPTable sigBox = new PdfPTable(1);
                        sigBox.setWidthPercentage(100);
                        PdfPCell lineCell = new PdfPCell(new Phrase("Authorised Signatory", regularFont));
                        lineCell.setBorder(Rectangle.TOP);
                        lineCell.setBorderColorTop(Color.DARK_GRAY);
                        lineCell.setPaddingTop(6f);
                        lineCell.setHorizontalAlignment(Element.ALIGN_CENTER);
                        sigBox.addCell(lineCell);
                        ct.addElement(sigBox);
                    }
                    default -> {
                        continue;
                    }
                }
                ct.go();
            }

            document.close();
            return baos.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException("Failed to generate payslip PDF", e);
        }
    }

    private float[] resolveFieldBox(PayslipFieldDto field, float pageWidth, float pageHeight) {
        double wPct = switch (field.getKey()) {
            case "logo" -> 22.0;
            case "companyName", "bankDetails" -> 46.0;
            case "payslipTitle", "designation", "netPay" -> 40.0;
            case "employeeName", "earnings", "deductions" -> 44.0;
            case "employeeId" -> 36.0;
            case "signature" -> 30.0;
            default -> 40.0;
        };
        double hPct = switch (field.getKey()) {
            case "logo", "bankDetails" -> 9.0;
            case "companyName" -> 6.0;
            case "payslipTitle", "employeeName", "employeeId", "designation" -> 5.0;
            case "earnings", "deductions" -> 24.0;
            case "netPay" -> 11.0;
            case "signature" -> 8.0;
            default -> 8.0;
        };

        double x = field.getX() != null ? field.getX() : 0.0;
        double y = field.getY() != null ? field.getY() : 0.0;

        float llx = (float) ((x / 100.0) * pageWidth);
        float urx = Math.min(pageWidth - 10f, (float) (((x + wPct) / 100.0) * pageWidth));
        float ury = (float) (pageHeight - ((y / 100.0) * pageHeight));
        float lly = Math.max(15f, (float) (pageHeight - (((y + hPct) / 100.0) * pageHeight)));

        if (urx <= llx + 20f) {
            urx = Math.min(pageWidth - 10f, llx + 120f);
        }
        if (ury <= lly + 15f) {
            lly = Math.max(15f, ury - 40f);
        }
        return new float[]{llx, lly, urx, ury};
    }

    private String formatPayrollMonth(String rawMonth) {
        try {
            YearMonth ym = YearMonth.parse(rawMonth);
            return ym.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH));
        } catch (Exception e) {
            return rawMonth != null ? rawMonth : "";
        }
    }

    private String formatBankDetails(Employee employee) {
        if (employee == null) {
            return "Bank: -\nA/c: -";
        }
        String bankName = (employee.getBankName() != null && !employee.getBankName().isBlank())
                ? employee.getBankName()
                : "-";
        String acc = employee.getBankAccountNumber();
        String maskedAcc = "-";
        if (acc != null && !acc.isBlank()) {
            String trimmed = acc.trim();
            maskedAcc = trimmed.length() > 4
                    ? "XXXX " + trimmed.substring(trimmed.length() - 4)
                    : trimmed;
        }
        return "Bank: " + bankName + "\nA/c: " + maskedAcc;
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