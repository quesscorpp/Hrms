package com.hrms.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hrms.backend.entity.ProfessionalTaxSlab;
import com.hrms.backend.entity.StatutoryConfig;
import com.hrms.backend.entity.TdsTaxSlab;
import com.hrms.backend.repository.ProfessionalTaxSlabRepository;
import com.hrms.backend.repository.StatutoryConfigRepository;
import com.hrms.backend.repository.TdsTaxSlabRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StatutoryConfigServiceTest {

    @Mock private StatutoryConfigRepository configRepository;
    @Mock private ProfessionalTaxSlabRepository ptSlabRepository;
    @Mock private TdsTaxSlabRepository tdsSlabRepository;
    @Mock private StringRedisTemplate redisTemplate;
    @Mock private ValueOperations<String, String> valueOperations;

    private StatutoryConfigService service;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        service = new StatutoryConfigService(configRepository, ptSlabRepository, tdsSlabRepository, redisTemplate);
        objectMapper = new ObjectMapper().findAndRegisterModules();
    }

    @Test
    void activeConfigAndSaveConfig_flowsWithRedisCache() throws Exception {
        LocalDate date = LocalDate.of(2026, 6, 1);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("hrms:taxrules:statutory:" + date)).thenReturn(null);
        when(configRepository.findEffectiveConfig(date)).thenReturn(Optional.empty());

        StatutoryConfig defaults = service.getActiveConfig(date);
        assertEquals(new BigDecimal("12.00"), defaults.getPfPercent());
        verify(valueOperations).set(eq("hrms:taxrules:statutory:" + date), anyString(), eq(Duration.ofMinutes(15)));

        // Second call hits L1 cache
        assertSame(defaults, service.getActiveConfig(date));

        StatutoryConfig badDates = new StatutoryConfig();
        badDates.setEffectiveFrom(LocalDate.of(2026, 6, 10));
        badDates.setEffectiveTo(LocalDate.of(2026, 6, 1));
        assertThrows(IllegalArgumentException.class, () -> service.saveConfig(badDates));

        StatutoryConfig negativePf = new StatutoryConfig();
        negativePf.setPfPercent(new BigDecimal("-1.00"));
        assertThrows(IllegalArgumentException.class, () -> service.saveConfig(negativePf));

        StatutoryConfig valid = new StatutoryConfig();
        valid.setPfPercent(new BigDecimal("12.00"));
        valid.setPfWageCeiling(new BigDecimal("15000.00"));
        valid.setEsiPercent(new BigDecimal("0.75"));
        valid.setEsiGrossThreshold(new BigDecimal("21000.00"));
        when(configRepository.save(any(StatutoryConfig.class))).thenAnswer(inv -> inv.getArgument(0));
        when(redisTemplate.keys("hrms:taxrules:*")).thenReturn(Set.of("hrms:taxrules:statutory:" + date));

        StatutoryConfig saved = service.saveConfig(valid);
        assertTrue(saved.isActive());
        verify(redisTemplate).delete(anySet());
    }

    @Test
    void ptSlabsAndTdsSlabs_validationCrudAndRedisRead() throws Exception {
        LocalDate date = LocalDate.of(2026, 6, 1);
        ProfessionalTaxSlab slab1 = new ProfessionalTaxSlab();
        slab1.setId(1L);
        slab1.setState("Telangana");
        slab1.setMinSalary(new BigDecimal("15001"));
        slab1.setMaxSalary(new BigDecimal("20000"));
        slab1.setMonthlyTax(new BigDecimal("150"));
        slab1.setEffectiveFrom(LocalDate.of(2025, 1, 1));

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("hrms:taxrules:pt:telangana:" + date))
                .thenReturn(objectMapper.writeValueAsString(List.of(slab1)));

        assertEquals(1, service.getEffectivePtSlabs(null, date).size());
        verify(ptSlabRepository, never()).findEffectiveSlabs(any(), any());

        assertThrows(IllegalArgumentException.class, () -> service.saveSlab(new ProfessionalTaxSlab()));

        ProfessionalTaxSlab overlapping = new ProfessionalTaxSlab();
        overlapping.setState("Telangana");
        overlapping.setMinSalary(new BigDecimal("18000"));
        overlapping.setMaxSalary(new BigDecimal("25000"));
        overlapping.setMonthlyTax(new BigDecimal("200"));
        overlapping.setEffectiveFrom(LocalDate.of(2026, 1, 1));
        when(ptSlabRepository.findByStateIgnoreCaseOrderByMinSalaryAsc("Telangana")).thenReturn(List.of(slab1));
        assertThrows(IllegalArgumentException.class, () -> service.saveSlab(overlapping));

        ProfessionalTaxSlab nonOverlapping = new ProfessionalTaxSlab();
        nonOverlapping.setState("Telangana");
        nonOverlapping.setMinSalary(new BigDecimal("20001"));
        nonOverlapping.setMaxSalary(null);
        nonOverlapping.setMonthlyTax(new BigDecimal("200"));
        when(ptSlabRepository.save(any(ProfessionalTaxSlab.class))).thenAnswer(inv -> {
            ProfessionalTaxSlab s = inv.getArgument(0);
            s.setId(2L);
            return s;
        });

        ProfessionalTaxSlab savedPt = service.saveSlab(nonOverlapping);
        assertEquals(2L, savedPt.getId());

        when(ptSlabRepository.findById(404L)).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> service.updateSlab(404L, savedPt));

        when(ptSlabRepository.findById(2L)).thenReturn(Optional.of(savedPt));
        assertEquals(2L, service.updateSlab(2L, savedPt).getId());
        assertEquals(1, service.getSlabsByState("Telangana").size());

        service.deleteSlab(2L);
        verify(ptSlabRepository).deleteById(2L);

        TdsTaxSlab badTds = new TdsTaxSlab();
        badTds.setMinAnnualIncome(new BigDecimal("-100"));
        assertThrows(IllegalArgumentException.class, () -> service.saveTdsSlab(badTds));

        TdsTaxSlab tds = new TdsTaxSlab();
        tds.setMinAnnualIncome(BigDecimal.ZERO);
        tds.setMaxAnnualIncome(new BigDecimal("400000"));
        tds.setTaxRatePercent(BigDecimal.ZERO);
        when(tdsSlabRepository.save(any(TdsTaxSlab.class))).thenAnswer(inv -> inv.getArgument(0));
        assertNotNull(service.saveTdsSlab(tds));

        when(valueOperations.get("hrms:taxrules:tds:NEW_REGIME:" + date)).thenReturn(null);
        when(tdsSlabRepository.findEffectiveSlabs("NEW_REGIME", date)).thenReturn(List.of(tds));
        assertEquals(1, service.getEffectiveTdsSlabs(null, date).size());
    }
}