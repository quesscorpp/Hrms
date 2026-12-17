package com.hrms.backend.service;

import com.hrms.backend.dto.PayslipTemplateDto;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Payroll;
import com.hrms.backend.entity.PayrollItem;
import com.hrms.backend.entity.StatutoryConfig;
import com.hrms.backend.exception.EmployeeNotLinkedException;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.PayrollRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PayslipServiceTest {

    @Mock private PayrollRepository payrollRepository;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private StatutoryConfigService statutoryConfigService;
    @Mock private PayslipTemplateService payslipTemplateService;

    private PayslipService payslipService;
    private Employee selfEmp;
    private Authentication empAuth;
    private Authentication hrAuth;
    private Payroll samplePayroll;

    @BeforeEach
    void setUp() {
        payslipService = new PayslipService(
                payrollRepository,
                employeeRepository,
                statutoryConfigService,
                payslipTemplateService
        );

        selfEmp = new Employee();
        selfEmp.setId(5L);
        selfEmp.setEmployeeCode("EMP005");
        selfEmp.setDesignation("Software Developer");
        selfEmp.setBankName("HDFC Bank");
        selfEmp.setBankAccountNumber("123456784321");
        selfEmp.setEmail("dev@hrms.test");

        empAuth = new UsernamePasswordAuthenticationToken("dev@hrms.test", "N/A",
                List.of(new SimpleGrantedAuthority("ROLE_EMPLOYEE")));
        hrAuth = new UsernamePasswordAuthenticationToken("hr@hrms.test", "N/A",
                List.of(new SimpleGrantedAuthority("ROLE_HR_ADMIN")));

        PayrollItem basic = new PayrollItem();
        basic.setComponentName("Basic");
        basic.setComponentType("EARNING");
        basic.setAmount(50000.0);

        PayrollItem pf = new PayrollItem();
        pf.setComponentName("PF Contribution");
        pf.setComponentType("DEDUCTION");
        pf.setAmount(1800.0);

        PayrollItem tds = new PayrollItem();
        tds.setComponentName("TDS Tax");
        tds.setComponentType("DEDUCTION");
        tds.setAmount(2500.0);

        samplePayroll = new Payroll();
        samplePayroll.setId(90L);
        samplePayroll.setEmployeeId(5L);
        samplePayroll.setEmployeeName("Varma");
        samplePayroll.setPayrollMonth("2026-06");
        samplePayroll.setGrossSalary(50000.0);
        samplePayroll.setTotalDeductions(4300.0);
        samplePayroll.setNetSalary(45700.0);
        samplePayroll.setProcessedAt(LocalDateTime.now());
        samplePayroll.setItems(List.of(basic, pf, tds));
    }

    @Test
    void getPayslipListDetailTextAndPdf() {
        when(employeeRepository.findFirstByEmailIgnoreCase("dev@hrms.test")).thenReturn(Optional.of(selfEmp));
        when(employeeRepository.findById(5L)).thenReturn(Optional.of(selfEmp));
        when(payrollRepository.findByEmployeeIdOrderByPayrollMonthDescIdDesc(5L)).thenReturn(List.of(samplePayroll));
        when(payrollRepository.findById(90L)).thenReturn(Optional.of(samplePayroll));
        when(payslipTemplateService.getDefaultTemplate())
                .thenReturn(new PayslipTemplateDto(PayslipTemplateService.defaultFields()));

        // List own payslips
        List<PayslipService.PayslipSummaryItem> list = payslipService.getPayslipList(null, empAuth);
        assertEquals(1, list.size());
        assertEquals(45700.0, list.get(0).netSalary());

        // Forbidden for another employee's payslips
        assertThrows(ResponseStatusException.class, () -> payslipService.getPayslipList(99L, empAuth));

        // Text statement & PDF bytes generation
        String text = payslipService.generatePayslipFile(90L, empAuth);
        assertTrue(text.contains("PAYSLIP STATEMENT"));
        assertTrue(text.contains("Basic"));

        byte[] pdf = payslipService.generatePayslipPdf(90L, hrAuth);
        assertNotNull(pdf);
        assertTrue(pdf.length > 200);
        verify(payslipTemplateService).getDefaultTemplate();
    }

    @Test
    void getYtdSummaryAndUnlinkedUser() {
        when(employeeRepository.findFirstByEmailIgnoreCase("dev@hrms.test")).thenReturn(Optional.of(selfEmp));
        when(payrollRepository.findByEmployeeIdOrderByPayrollMonthDescIdDesc(5L)).thenReturn(List.of(samplePayroll));

        StatutoryConfig cfg = new StatutoryConfig();
        cfg.setPfWageCeiling(new BigDecimal("15000"));
        cfg.setPfPercent(new BigDecimal("12"));
        cfg.setEsiGrossThreshold(new BigDecimal("21000"));
        cfg.setEsiPercent(new BigDecimal("1.75"));
        when(statutoryConfigService.getActiveConfig(any())).thenReturn(cfg);

        Map<String, Object> ytd = payslipService.getYtdSummary(null, "2026-27", empAuth);
        assertEquals(1, ytd.get("monthsProcessed"));
        assertEquals(50000.0, ytd.get("ytdGross"));
        assertEquals(1800.0, ytd.get("ytdPf"));
        assertEquals(2500.0, ytd.get("ytdTax"));

        // Unlinked employee throws EmployeeNotLinkedException
        when(employeeRepository.findFirstByEmailIgnoreCase("dev@hrms.test")).thenReturn(Optional.empty());
        assertThrows(EmployeeNotLinkedException.class, () -> payslipService.getPayslipList(null, empAuth));
    }
}