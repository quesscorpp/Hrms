package com.hrms.backend.service;

import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Payroll;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.PayrollRepository;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class DynamicReportService {

    private static final int STREAM_BATCH_SIZE = 500;

    private final EmployeeRepository employeeRepository;
    private final PayrollRepository payrollRepository;

    public DynamicReportService(EmployeeRepository employeeRepository,
                                PayrollRepository payrollRepository) {
        this.employeeRepository = employeeRepository;
        this.payrollRepository = payrollRepository;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> previewReport(String type,
                                             Long organizationId,
                                             String status,
                                             String department,
                                             String month,
                                             int page,
                                             int size) {
        String normalizedType = normalizeType(type);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 200);
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.ASC, "id"));

        List<Object> rows = new ArrayList<>();
        long totalElements;
        int totalPages;

        if ("EMPLOYEES".equals(normalizedType)) {
            Page<Employee> empPage = employeeRepository.findAll(pageable);
            totalElements = empPage.getTotalElements();
            totalPages = empPage.getTotalPages();
            for (Employee e : empPage.getContent()) {
                if (matchesEmployeeFilters(e, organizationId, status, department)) {
                    rows.add(toEmployeeRow(e));
                }
            }
        } else {
            Page<Payroll> payPage = payrollRepository.findAll(pageable);
            totalElements = payPage.getTotalElements();
            totalPages = payPage.getTotalPages();
            for (Payroll p : payPage.getContent()) {
                if (matchesPayrollFilters(p, month)) {
                    rows.add(toPayrollRow(p));
                }
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("reportType", normalizedType);
        result.put("page", safePage);
        result.put("size", safeSize);
        result.put("totalElements", totalElements);
        result.put("totalPages", totalPages);
        result.put("rowCount", rows.size());
        result.put("rows", rows);
        return result;
    }

    @Transactional(readOnly = true)
    public void streamCsv(String type,
                          Long organizationId,
                          String status,
                          String department,
                          String month,
                          OutputStream outputStream) throws IOException {
        String normalizedType = normalizeType(type);
        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(outputStream, StandardCharsets.UTF_8));

        if ("EMPLOYEES".equals(normalizedType)) {
            writer.write("ID,EmployeeCode,FirstName,LastName,Email,Department,Designation,State,Status,JoiningDate");
            writer.newLine();
            int page = 0;
            Page<Employee> batch;
            do {
                batch = employeeRepository.findAll(PageRequest.of(page++, STREAM_BATCH_SIZE, Sort.by("id")));
                for (Employee e : batch.getContent()) {
                    if (!matchesEmployeeFilters(e, organizationId, status, department)) continue;
                    writer.write(String.join(",",
                            csv(e.getId()),
                            csv(e.getEmployeeCode()),
                            csv(e.getFirstName()),
                            csv(e.getLastName()),
                            csv(e.getEmail()),
                            csv(e.getDepartment()),
                            csv(e.getDesignation()),
                            csv(e.getState()),
                            csv(e.getStatus()),
                            csv(e.getJoiningDate())));
                    writer.newLine();
                }
                writer.flush();
            } while (batch.hasNext());
        } else {
            writer.write("ID,EmployeeId,PayrollMonth,GrossSalary,TotalDeductions,NetSalary,Status");
            writer.newLine();
            int page = 0;
            Page<Payroll> batch;
            do {
                batch = payrollRepository.findAll(PageRequest.of(page++, STREAM_BATCH_SIZE, Sort.by("id")));
                for (Payroll p : batch.getContent()) {
                    if (!matchesPayrollFilters(p, month)) continue;
                    writer.write(String.join(",",
                            csv(p.getId()),
                            csv(p.getEmployeeId()),
                            csv(p.getPayrollMonth()),
                            csv(p.getGrossSalary()),
                            csv(p.getTotalDeductions()),
                            csv(p.getNetSalary()),
                            csv(p.getStatus())));
                    writer.newLine();
                }
                writer.flush();
            } while (batch.hasNext());
        }
        writer.flush();
    }

    @Transactional(readOnly = true)
    public void streamXlsx(String type,
                           Long organizationId,
                           String status,
                           String department,
                           String month,
                           OutputStream outputStream) throws IOException {
        String normalizedType = normalizeType(type);
        try (SXSSFWorkbook workbook = new SXSSFWorkbook(100)) {
            workbook.setCompressTempFiles(true);
            Sheet sheet = workbook.createSheet(normalizedType);
            int rowIdx = 0;

            if ("EMPLOYEES".equals(normalizedType)) {
                writeRow(sheet, rowIdx++, "ID", "EmployeeCode", "FirstName", "LastName", "Email", "Department", "Designation", "State", "Status", "JoiningDate");
                int page = 0;
                Page<Employee> batch;
                do {
                    batch = employeeRepository.findAll(PageRequest.of(page++, STREAM_BATCH_SIZE, Sort.by("id")));
                    for (Employee e : batch.getContent()) {
                        if (!matchesEmployeeFilters(e, organizationId, status, department)) continue;
                        writeRow(sheet, rowIdx++,
                                str(e.getId()), str(e.getEmployeeCode()), str(e.getFirstName()), str(e.getLastName()),
                                str(e.getEmail()), str(e.getDepartment()), str(e.getDesignation()),
                                str(e.getState()), str(e.getStatus()), str(e.getJoiningDate()));
                    }
                } while (batch.hasNext());
            } else {
                writeRow(sheet, rowIdx++, "ID", "EmployeeId", "PayrollMonth", "GrossSalary", "TotalDeductions", "NetSalary", "Status");
                int page = 0;
                Page<Payroll> batch;
                do {
                    batch = payrollRepository.findAll(PageRequest.of(page++, STREAM_BATCH_SIZE, Sort.by("id")));
                    for (Payroll p : batch.getContent()) {
                        if (!matchesPayrollFilters(p, month)) continue;
                        writeRow(sheet, rowIdx++,
                                str(p.getId()), str(p.getEmployeeId()), str(p.getPayrollMonth()),
                                str(p.getGrossSalary()), str(p.getTotalDeductions()), str(p.getNetSalary()), str(p.getStatus()));
                    }
                } while (batch.hasNext());
            }

            workbook.write(outputStream);
            outputStream.flush();
            workbook.dispose();
        }
    }

    private String normalizeType(String type) {
        String resolved = (type == null || type.isBlank()) ? "EMPLOYEES" : type.trim().toUpperCase(Locale.ROOT);
        if (!"EMPLOYEES".equals(resolved) && !"PAYROLL".equals(resolved)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported report type: " + resolved + " (allowed: EMPLOYEES, PAYROLL)");
        }
        return resolved;
    }

    private boolean matchesEmployeeFilters(Employee e, Long organizationId, String status, String department) {
        if (organizationId != null) {
            Long empOrgId = e.getOrganization() != null ? e.getOrganization().getId() : null;
            if (!organizationId.equals(empOrgId)) return false;
        }
        if (status != null && !status.isBlank() && (e.getStatus() == null || !status.trim().equalsIgnoreCase(e.getStatus()))) {
            return false;
        }
        if (department != null && !department.isBlank() && (e.getDepartment() == null || !department.trim().equalsIgnoreCase(e.getDepartment()))) {
            return false;
        }
        return true;
    }

    private boolean matchesPayrollFilters(Payroll p, String month) {
        if (month != null && !month.isBlank()) {
            return month.trim().equalsIgnoreCase(p.getPayrollMonth());
        }
        return true;
    }

    private Map<String, Object> toEmployeeRow(Employee e) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", e.getId());
        row.put("employeeCode", e.getEmployeeCode());
        row.put("firstName", e.getFirstName());
        row.put("lastName", e.getLastName());
        row.put("email", e.getEmail());
        row.put("department", e.getDepartment());
        row.put("designation", e.getDesignation());
        row.put("state", e.getState());
        row.put("status", e.getStatus());
        row.put("joiningDate", e.getJoiningDate());
        return row;
    }

    private Map<String, Object> toPayrollRow(Payroll p) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", p.getId());
        row.put("employeeId", p.getEmployeeId());
        row.put("payrollMonth", p.getPayrollMonth());
        row.put("grossSalary", p.getGrossSalary());
        row.put("totalDeductions", p.getTotalDeductions());
        row.put("netSalary", p.getNetSalary());
        row.put("status", p.getStatus());
        return row;
    }

    private void writeRow(Sheet sheet, int rowIdx, String... values) {
        Row row = sheet.createRow(rowIdx);
        for (int i = 0; i < values.length; i++) {
            row.createCell(i).setCellValue(values[i] != null ? values[i] : "");
        }
    }

    private String csv(Object val) {
        if (val == null) return "";
        String s = val.toString();
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    private String str(Object val) {
        return val == null ? "" : val.toString();
    }
}