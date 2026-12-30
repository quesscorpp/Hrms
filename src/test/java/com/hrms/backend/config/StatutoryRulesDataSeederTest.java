package com.hrms.backend.config;

import com.hrms.backend.entity.PayrollBatch;
import com.hrms.backend.entity.StatutoryConfig;
import com.hrms.backend.entity.TdsTaxSlab;
import com.hrms.backend.repository.PayrollBatchRepository;
import com.hrms.backend.repository.ProfessionalTaxSlabRepository;
import com.hrms.backend.repository.StatutoryConfigRepository;
import com.hrms.backend.repository.TdsTaxSlabRepository;
import com.hrms.backend.service.StatutoryConfigService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:hrms-seeder-test;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
class StatutoryRulesDataSeederTest {

    @Autowired
    private StatutoryConfigRepository configRepository;

    @Autowired
    private ProfessionalTaxSlabRepository ptSlabRepository;

    @Autowired
    private TdsTaxSlabRepository tdsSlabRepository;

    @Autowired
    private StatutoryConfigService statutoryConfigService;

    @Autowired
    private PayrollBatchRepository payrollBatchRepository;

    @Test
    void seedsDefaultPfEsiPtAndTdsRulesWithEffectiveDates() {
        assertThat(configRepository.count()).isGreaterThanOrEqualTo(2);
        assertThat(ptSlabRepository.count()).isGreaterThanOrEqualTo(20);
        assertThat(tdsSlabRepository.count()).isGreaterThanOrEqualTo(15);

        // Historical date (FY 2024-25) resolves historical PF ceiling (15,000) and FY24-25 TDS slabs
        StatutoryConfig fy24Config = statutoryConfigService.getActiveConfig(LocalDate.of(2024, 10, 15));
        assertThat(fy24Config.getPfWageCeiling()).isEqualByComparingTo("15000.00");
        assertThat(fy24Config.getEsiPercent()).isEqualByComparingTo("1.75");

        List<TdsTaxSlab> fy24Tds = statutoryConfigService.getEffectiveTdsSlabs("NEW_REGIME", LocalDate.of(2024, 10, 15));
        assertThat(fy24Tds).hasSize(6);
        assertThat(fy24Tds.get(0).getMaxAnnualIncome()).isEqualByComparingTo("300000.00");

        // Current date resolves updated PF ceiling (25,000), 1.75% ESI, and FY25-26+ TDS slabs
        StatutoryConfig currentConfig = statutoryConfigService.getActiveConfig(LocalDate.of(2026, 12, 1));
        assertThat(currentConfig.getPfWageCeiling()).isEqualByComparingTo("25000.00");
        assertThat(currentConfig.getEsiPercent()).isEqualByComparingTo("1.75");

        List<TdsTaxSlab> currentTds = statutoryConfigService.getEffectiveTdsSlabs("NEW_REGIME", LocalDate.of(2026, 12, 1));
        assertThat(currentTds).hasSize(7);
        assertThat(currentTds.get(0).getMaxAnnualIncome()).isEqualByComparingTo("400000.00");
    }

    @Test
    void addingNewEffectiveDatedRuleDoesNotAffectHistoricalPayrollBatches() {
        PayrollBatch historicalBatch = new PayrollBatch("2024-10", "SYSTEM");
        historicalBatch.setEffectiveFrom(LocalDate.of(2024, 10, 1));
        historicalBatch.setEffectiveTo(LocalDate.of(2024, 10, 31));
        historicalBatch.setTotalGross(100000.0);
        historicalBatch.setTotalDeductions(12000.0);
        historicalBatch.setTotalNet(88000.0);
        historicalBatch.setStatus(PayrollBatch.BatchStatus.LOCKED);
        PayrollBatch savedBatch = payrollBatchRepository.save(historicalBatch);

        // Introduce a future rule change effective 2027-04-01
        StatutoryConfig futureRule = new StatutoryConfig();
        futureRule.setPfPercent(new BigDecimal("13.00"));
        futureRule.setPfWageCeiling(new BigDecimal("30000.00"));
        futureRule.setEsiPercent(new BigDecimal("1.00"));
        futureRule.setEsiGrossThreshold(new BigDecimal("25000.00"));
        futureRule.setEffectiveFrom(LocalDate.of(2027, 4, 1));
        statutoryConfigService.saveConfig(futureRule);

        // Historical batch and historical statutory rule lookup remain untouched
        PayrollBatch reloadedBatch = payrollBatchRepository.findById(savedBatch.getId()).orElseThrow();
        assertThat(reloadedBatch.getTotalDeductions()).isEqualTo(12000.0);
        assertThat(reloadedBatch.getTotalNet()).isEqualTo(88000.0);

        StatutoryConfig historicalRuleForBatch = statutoryConfigService.getActiveConfig(reloadedBatch.getEffectiveFrom());
        assertThat(historicalRuleForBatch.getPfPercent()).isEqualByComparingTo("12.00");
    }
}