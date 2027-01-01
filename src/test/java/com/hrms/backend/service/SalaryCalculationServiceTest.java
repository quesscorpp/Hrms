package com.hrms.backend.service;

import com.hrms.backend.entity.ProfessionalTaxSlab;
import com.hrms.backend.entity.SalaryComponent;
import com.hrms.backend.entity.SalaryStructure;
import com.hrms.backend.entity.StatutoryConfig;
import com.hrms.backend.repository.ProfessionalTaxSlabRepository;
import com.hrms.backend.repository.SalaryComponentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SalaryCalculationServiceTest {

    private SalaryCalculationService service;

    @BeforeEach
    void setUp() {
        service = new SalaryCalculationService();
    }

    // PF Test 1: Standard
    @Test
    void testPFStandard() {
        assertEquals(1200.0, service.calculatePF(10000), 0.001);
    }

    // PF Test 2: Ceiling Limit
    @Test
    void testPFCeilingLimit() {
        assertEquals(1800.0, service.calculatePF(20000), 0.001);
    }

    // PF Test 3: Zero Basic
    @Test
    void testPFZeroBasic() {
        assertEquals(0.0, service.calculatePF(0), 0.001);
    }

    // ESI Test 4: Below Threshold (1.75%)
    @Test
    void testESIBelowThreshold() {
        assertEquals(350.0, service.calculateESI(20000), 0.001);
    }

    // ESI Test 5: Above Threshold
    @Test
    void testESIAboveThreshold() {
        assertEquals(0.0, service.calculateESI(22000), 0.001);
    }

    // HRMS-34: Comprehensive 1.75% ESI rate, rounding, boundary, and DB-config checks
    @Test
    void testEsiAt175Percent_roundingBoundariesAndStatutoryConfig() {
        assertEquals(0.0175, SalaryCalculationService.ESI_RATE, 0.000001);

        // Exact 1.75% calculations below the 21,000 gross ceiling
        assertEquals(175.00, service.calculateESI(10000.0), 0.001);
        assertEquals(262.50, service.calculateESI(15000.0), 0.001);
        assertEquals(350.00, service.calculateESI(20000.0), 0.001);
        // 20999 * 0.0175 = 367.4825 -> HALF_UP = 367.48
        assertEquals(367.48, service.calculateESI(20999.0), 0.001);

        // Boundary & non-positive gross values
        assertEquals(0.0, service.calculateESI(21000.0), 0.001);
        assertEquals(0.0, service.calculateESI(21001.0), 0.001);
        assertEquals(0.0, service.calculateESI(0.0), 0.001);
        assertEquals(0.0, service.calculateESI(-5000.0), 0.001);

        // Full breakdown reflects 1.75% ESI for gross = 20,000
        Map<String, Object> breakdown = service.calculateSalaryBreakdown(
                12000.0, 5000.0, 3000.0, 0.0, 0, 30, "Telangana");
        assertEquals(20000.0, ((Number) breakdown.get("grossSalary")).doubleValue(), 0.001);
        assertEquals(350.0, ((Number) breakdown.get("esi")).doubleValue(), 0.001);

        // Active StatutoryConfig seeded at 1.75% / 21,000 ceiling
        StatutoryConfigService cfgService = mock(StatutoryConfigService.class);
        StatutoryConfig cfg = new StatutoryConfig();
        cfg.setEsiPercent(new BigDecimal("1.75"));
        cfg.setEsiGrossThreshold(new BigDecimal("21000.00"));
        when(cfgService.getActiveConfig(any())).thenReturn(cfg);

        SalaryCalculationService configuredService = new SalaryCalculationService(
                new DynamicFormulaEngine(), new ArrearsCalculationService(), cfgService, null, null);
        assertEquals(350.00, configuredService.calculateESI(20000.0), 0.001);
        assertEquals(0.0, configuredService.calculateESI(21000.0), 0.001);
    }

    // V-28 Test 6: HALF_UP rounding - 10.005
    @Test
    void testRoundHalfUpForTen() {
        assertEquals(10.01,
                service.calculateGrossSalary(10.005, 0, 0), 0.001);
    }

    // V-28 Test 7: HALF_UP rounding - 50.025
    @Test
    void testRoundHalfUpForFifty() {
        assertEquals(50.03,
                service.calculateGrossSalary(50.025, 0, 0), 0.001);
    }

    // V-28 Test 8: Round down when third decimal is below 5
    @Test
    void testRoundDownBelowHalf() {
        assertEquals(100.00,
                service.calculateGrossSalary(100.004, 0, 0), 0.001);
    }

    // V-28 Test 9: Round up when third decimal is above 5
    @Test
    void testRoundUpAboveHalf() {
        assertEquals(101.00,
                service.calculateGrossSalary(100.999, 0, 0), 0.001);
    }

    @Test
    void testNetSalaryOvertimeAndLop() {
        assertEquals(15000.0, service.calculateNetSalary(20000.0, 5000.0), 0.001);
        assertEquals(0.0, service.calculateNetSalary(10000.0, 15000.0), 0.001);
        assertEquals(0.0, service.calculateNetSalary(-500.0, 1000.0), 0.001);

        // (30000 / (30 * 8)) * 2.0 * 10 = 125 * 20 = 2500.0
        assertEquals(2500.0, service.calculateOvertimePay(30000.0, 10.0, 30), 0.001);
        assertEquals(0.0, service.calculateOvertimePay(0.0, 10.0, 30), 0.001);

        // LOP deduction: (30000 / 30) * 3 = 3000.0, clamped to totalWorkingDays
        assertEquals(3000.0, service.calculateLopDeduction(30000.0, 3, 30), 0.001);
        assertEquals(30000.0, service.calculateLopDeduction(30000.0, 45, 30), 0.001);
        assertEquals(0.0, service.calculateLopDeduction(30000.0, 0, 30), 0.001);
    }

    @Test
    void testProfessionalTaxStatesAndDbSlabs() {
        assertEquals(0.0, service.calculateProfessionalTax(15000.0, "Telangana"), 0.001);
        assertEquals(150.0, service.calculateProfessionalTax(18000.0, "AP"), 0.001);
        assertEquals(200.0, service.calculateProfessionalTax(25000.0, "TS"), 0.001);
        assertEquals(175.0, service.calculateProfessionalTax(9000.0, "MH"), 0.001);
        assertEquals(200.0, service.calculateProfessionalTax(26000.0, "KA"), 0.001);
        assertEquals(135.0, service.calculateProfessionalTax(25000.0, "TN"), 0.001);
        assertEquals(200.0, service.calculateProfessionalTax(15000.0, "GJ"), 0.001);
        assertEquals(130.0, service.calculateProfessionalTax(22000.0, "WB"), 0.001);

        StatutoryConfigService cfgService = mock(StatutoryConfigService.class);
        ProfessionalTaxSlabRepository ptRepo = mock(ProfessionalTaxSlabRepository.class);
        SalaryComponentRepository compRepo = mock(SalaryComponentRepository.class);

        StatutoryConfig cfg = new StatutoryConfig();
        cfg.setPfPercent(BigDecimal.valueOf(10));
        cfg.setPfWageCeiling(BigDecimal.valueOf(12000));
        cfg.setEsiPercent(BigDecimal.valueOf(1));
        cfg.setEsiGrossThreshold(BigDecimal.valueOf(25000));
        when(cfgService.getActiveConfig(any())).thenReturn(cfg);

        ProfessionalTaxSlab slab = new ProfessionalTaxSlab();
        slab.setMinSalary(BigDecimal.valueOf(10000));
        slab.setMaxSalary(BigDecimal.valueOf(50000));
        slab.setMonthlyTax(BigDecimal.valueOf(175));
        when(cfgService.getEffectivePtSlabs(eq("Karnataka"), any())).thenReturn(List.of(slab));

        SalaryCalculationService customService = new SalaryCalculationService(
                new DynamicFormulaEngine(), new ArrearsCalculationService(), cfgService, ptRepo, compRepo);

        assertEquals(1200.0, customService.calculatePF(20000.0), 0.001);
        assertEquals(200.0, customService.calculateESI(20000.0), 0.001);
        assertEquals(175.0, customService.calculateProfessionalTax(30000.0, "Karnataka"), 0.001);
    }

    @Test
    void testBreakdownsArrearsMidMonthJoinerAndFormulaStructure() {
        Map<String, Object> breakdown = service.calculateSalaryBreakdownWithArrearsAndOt(
                20000.0, 10000.0, 5000.0, 2000.0, 4.0, 500.0, 0, 30, "Telangana");
        assertNotNull(breakdown.get("grossSalary"));
        assertNotNull(breakdown.get("netSalary"));

        Map<String, Object> zeroNet = service.calculateSalaryBreakdown(
                10000.0, 2000.0, 0.0, 15000.0, 0, 30, "Telangana");
        assertEquals(true, zeroNet.get("zeroNetPayTriggered"));
        assertEquals(0.0, zeroNet.get("netSalary"));

        YearMonth dec2026 = YearMonth.of(2026, 12);
        double arrears = service.calculateMidMonthArrears(
                dec2026, LocalDate.of(2026, 12, 16), 30000.0, 36000.0);
        assertTrue(arrears >= 0.0);

        Map<String, Object> midJoiner = service.calculateMidMonthJoinerBreakdown(
                dec2026, LocalDate.of(2026, 12, 17), 31000.0, 15500.0, 0.0, 0.0, 0, 31, "Telangana");
        assertTrue(((double) midJoiner.get("basic")) < 31000.0);

        SalaryComponentRepository compRepo = mock(SalaryComponentRepository.class);
        SalaryComponent hraFormula = new SalaryComponent();
        hraFormula.setName("HRA");
        hraFormula.setFormulaString("basic * 0.4");
        when(compRepo.findAll()).thenReturn(List.of(hraFormula));

        SalaryCalculationService formulaService = new SalaryCalculationService(
                new DynamicFormulaEngine(), new ArrearsCalculationService(), null, null, compRepo);

        SalaryStructure structure = new SalaryStructure();
        structure.setComponents(Map.of("Basic", 20000.0, "HRA", 0.0, "Special Allowance", 5000.0));
        Map<String, Object> fromStruct = formulaService.calculateFromStructure(
                structure, 0, 30, 0.0, "Telangana");
        assertEquals(8000.0, ((double) fromStruct.get("hra")), 0.001);
        assertEquals(33000.0, ((double) fromStruct.get("grossSalary")), 0.001);

        assertEquals(0.0, service.calculateApprovedOvertimePay(30000.0, 30, BigDecimal.ZERO, 2.0), 0.001);
        assertTrue(service.calculateApprovedOvertimePay(30000.0, 30, BigDecimal.valueOf(2), 2.0) > 0.0);
    }
}