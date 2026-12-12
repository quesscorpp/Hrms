package com.hrms.backend.service;

import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Payroll;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.PayrollRepository;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class DynamicReportService {

    private static final int STREAM_BATCH_SIZE = 500;

    private final EmployeeRepository employeeRepository;
    private final PayrollRepository payrollRepository;
    private final JdbcTemplate jdbcTemplate;

    public DynamicReportService(EmployeeRepository employeeRepository,
                                PayrollRepository payrollRepository) {
        this(employeeRepository, payrollRepository, null);
    }

    @Autowired
    public DynamicReportService(EmployeeRepository employeeRepository,
                                PayrollRepository payrollRepository,
                                JdbcTemplate jdbcTemplate) {
        this.employeeRepository = employeeRepository;
        this.payrollRepository = payrollRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> previewReport(String type,
                                             Long organizationId,
                                             String status,
                                             String department,
                                             String month,
                                             int page,
                                             int size) {
        return previewReport(type, organizationId, status, department, null, month, null, null, page, size);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> previewReport(String type,
                                             Long organizationId,
                                             String status,
                                             String department,
                                             Long departmentId,
                                             String month,
                                             LocalDate fromDate,
                                             LocalDate toDate,
                                             int page,
                                             int size) {
        String normalizedType = normalizeType(type);
        String resolvedDepartment = resolveDepartmentName(department, departmentId);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 200);

        List<Object> allMatching = new ArrayList<>();

        if ("EMPLOYEES".equals(normalizedType)) {
            int batchPage = 0;
            Page<Employee> batch;
            do {
                batch = employeeRepository.findAll(PageRequest.of(batchPage++, STREAM_BATCH_SIZE, Sort.by(Sort.Direction.ASC, "id")));
                for (Employee e : batch.getContent()) {
                    if (matchesEmployeeFilters(e, organizationId, status, resolvedDepartment, fromDate, toDate)) {
                        allMatching.add(toEmployeeRow(e));
                    }
                }
            } while (batch.hasNext());
        } else {
            Set<Long> allowedEmpIds = resolveEmployeeIdsForDepartment(organizationId, resolvedDepartment);
            int batchPage = 0;
            Page<Payroll> batch;
            do {
                batch = payrollRepository.findAll(PageRequest.of(batchPage++, STREAM_BATCH_SIZE, Sort.by(Sort.Direction.ASC, "id")));
                for (Payroll p : batch.getContent()) {
                    if (matchesPayrollFilters(p, month, fromDate, toDate, allowedEmpIds)) {
                        allMatching.add(toPayrollRow(p));
                    }
                }
            } while (batch.hasNext());
        }

        long totalElements = allMatching.size();
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / safeSize);
        int fromIdx = Math.min(safePage * safeSize, allMatching.size());
        int toIdx = Math.min(fromIdx + safeSize, allMatching.size());
        List<Object> pageRows = allMatching.subList(fromIdx, toIdx);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("reportType", normalizedType);
        result.put("page", safePage);
        result.put("size", safeSize);
        result.put("totalElements", totalElements);
        result.put("totalPages", totalPages);
        result.put("rowCount", pageRows.size());
        result.put("rows", pageRows);
        result.put("content", pageRows);
        return result;
    }

    @Transactional(readOnly = true)
    public void streamCsv(String type,
                          Long organizationId,
                          String status,
                          String department,
                          String month,
                          OutputStream outputStream) throws IOException {
        streamCsv(type, organizationId, status, department, null, month, null, null, outputStream);
    }

    @Transactional(readOnly = true)
    public void streamCsv(String type,
                          Long organizationId,
                          String status,
                          String department,
                          Long departmentId,
                          String month,
                          LocalDate fromDate,
                          LocalDate toDate,
                          OutputStream outputStream) throws IOException {
        String normalizedType = normalizeType(type);
        String resolvedDepartment = resolveDepartmentName(department, departmentId);
        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(outputStream, StandardCharsets.UTF_8));

        if ("EMPLOYEES".equals(normalizedType)) {
            writer.write("ID,EmployeeCode,FirstName,LastName,Email,Department,Designation,State,Status,JoiningDate");
            writer.newLine();
            int page = 0;
            Page<Employee> batch;
            do {
                batch = employeeRepository.findAll(PageRequest.of(page++, STREAM_BATCH_SIZE, Sort.by("id")));
                for (Employee e : batch.getContent()) {
                    if (!matchesEmployeeFilters(e, organizationId, status, resolvedDepartment, fromDate, toDate)) continue;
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
            Set<Long> allowedEmpIds = resolveEmployeeIdsForDepartment(organizationId, resolvedDepartment);
            writer.write("ID,EmployeeId,PayrollMonth,GrossSalary,TotalDeductions,NetSalary,Status");
            writer.newLine();
            int page = 0;
            Page<Payroll> batch;
            do {
                batch = payrollRepository.findAll(PageRequest.of(page++, STREAM_BATCH_SIZE, Sort.by("id")));
                for (Payroll p : batch.getContent()) {
                    if (!matchesPayrollFilters(p, month, fromDate, toDate, allowedEmpIds)) continue;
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
        streamXlsx(type, organizationId, status, department, null, month, null, null, outputStream);
    }

    @Transactional(readOnly = true)
    public void streamXlsx(String type,
                           Long organizationId,
                           String status,
                           String department,
                           Long departmentId,
                           String month,
                           LocalDate fromDate,
                           LocalDate toDate,
                           OutputStream outputStream) throws IOException {
        String normalizedType = normalizeType(type);
        String resolvedDepartment = resolveDepartmentName(department, departmentId);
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
                        if (!matchesEmployeeFilters(e, organizationId, status, resolvedDepartment, fromDate, toDate)) continue;
                        writeRow(sheet, rowIdx++,
                                str(e.getId()), str(e.getEmployeeCode()), str(e.getFirstName()), str(e.getLastName()),
                                str(e.getEmail()), str(e.getDepartment()), str(e.getDesignation()),
                                str(e.getState()), str(e.getStatus()), str(e.getJoiningDate()));
                    }
                } while (batch.hasNext());
            } else {
                Set<Long> allowedEmpIds = resolveEmployeeIdsForDepartment(organizationId, resolvedDepartment);
                writeRow(sheet, rowIdx++, "ID", "EmployeeId", "PayrollMonth", "GrossSalary", "TotalDeductions", "NetSalary", "Status");
                int page = 0;
                Page<Payroll> batch;
                do {
                    batch = payrollRepository.findAll(PageRequest.of(page++, STREAM_BATCH_SIZE, Sort.by("id")));
                    for (Payroll p : batch.getContent()) {
                        if (!matchesPayrollFilters(p, month, fromDate, toDate, allowedEmpIds)) continue;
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

    private String resolveDepartmentName(String department, Long departmentId) {
        if (department != null && !department.isBlank()) {
            return department.trim();
        }
        if (departmentId != null && jdbcTemplate != null) {
            try {
                return jdbcTemplate.queryForObject(
                        "SELECT name FROM departments WHERE id = ?", String.class, departmentId);
            } catch (Exception ignored) {
                return null;
            }
        }
        return null;
    }

    private Set<Long> resolveEmployeeIdsForDepartment(Long organizationId, String department) {
        if (organizationId == null && (department == null || department.isBlank())) {
            return null;
        }
        Set<Long> ids = new HashSet<>();
        int page = 0;
        Page<Employee> batch;
        do {
            batch = employeeRepository.findAll(PageRequest.of(page++, STREAM_BATCH_SIZE, Sort.by("id")));
            for (Employee e : batch.getContent()) {
                if (matchesEmployeeFilters(e, organizationId, null, department, null, null)) {
                    ids.add(e.getId());
                }
            }
        } while (batch.hasNext());
        return ids;
    }

    private String normalizeType(String type) {
        String resolved = (type == null || type.isBlank()) ? "EMPLOYEES" : type.trim().toUpperCase(Locale.ROOT);
        if (!"EMPLOYEES".equals(resolved) && !"PAYROLL".equals(resolved)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported report type: " + resolved + " (allowed: EMPLOYEES, PAYROLL)");
        }
        return resolved;
    }

    private boolean matchesEmployeeFilters(Employee e,
                                           Long organizationId,
                                           String status,
                                           String department,
                                           LocalDate fromDate,
                                           LocalDate toDate) {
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
        if (fromDate != null && (e.getJoiningDate() == null || e.getJoiningDate().isBefore(fromDate))) {
            return false;
        }
        if (toDate != null && (e.getJoiningDate() == null || e.getJoiningDate().isAfter(toDate))) {
            return false;
        }
        return true;
    }

    private boolean matchesPayrollFilters(Payroll p,
                                          String month,
                                          LocalDate fromDate,
                                          LocalDate toDate,
                                          Set<Long> allowedEmpIds) {
        if (allowedEmpIds != null && !allowedEmpIds.contains(p.getEmployeeId())) {
            return false;
        }
        if (month != null && !month.isBlank() && !month.trim().equalsIgnoreCase(p.getPayrollMonth())) {
            return false;
        }
        if (fromDate != null && p.getPayrollMonth() != null) {
            String fromYm = YearMonth.from(fromDate).toString();
            if (p.getPayrollMonth().compareTo(fromYm) < 0) return false;
        }
        if (toDate != null && p.getPayrollMonth() != null) {
            String toYm = YearMonth.from(toDate).toString();
            if (p.getPayrollMonth().compareTo(toYm) > 0) return false;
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