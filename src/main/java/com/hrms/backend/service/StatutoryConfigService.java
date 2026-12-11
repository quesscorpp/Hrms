package com.hrms.backend.service;

import com.hrms.backend.entity.ProfessionalTaxSlab;
import com.hrms.backend.entity.StatutoryConfig;
import com.hrms.backend.entity.TdsTaxSlab;
import com.hrms.backend.repository.ProfessionalTaxSlabRepository;
import com.hrms.backend.repository.StatutoryConfigRepository;
import com.hrms.backend.repository.TdsTaxSlabRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Service
public class StatutoryConfigService {

    private final StatutoryConfigRepository configRepository;
    private final ProfessionalTaxSlabRepository ptSlabRepository;
    private final TdsTaxSlabRepository tdsSlabRepository;

    @Autowired
    public StatutoryConfigService(
            StatutoryConfigRepository configRepository,
            ProfessionalTaxSlabRepository ptSlabRepository,
            TdsTaxSlabRepository tdsSlabRepository
    ) {
        this.configRepository = configRepository;
        this.ptSlabRepository = ptSlabRepository;
        this.tdsSlabRepository = tdsSlabRepository;
    }

    public StatutoryConfigService(
            StatutoryConfigRepository configRepository,
            ProfessionalTaxSlabRepository ptSlabRepository
    ) {
        this(configRepository, ptSlabRepository, null);
    }

    public StatutoryConfig getActiveConfig(LocalDate asOfDate) {
        return configRepository.findEffectiveConfig(asOfDate != null ? asOfDate : LocalDate.now())
                .orElseGet(() -> {
                    StatutoryConfig defaults = new StatutoryConfig();
                    defaults.setPfPercent(new BigDecimal("12.00"));
                    defaults.setPfWageCeiling(new BigDecimal("15000.00"));
                    defaults.setEsiPercent(new BigDecimal("1.75"));
                    defaults.setEsiGrossThreshold(new BigDecimal("21000.00"));
                    defaults.setEffectiveFrom(LocalDate.of(2020, 1, 1));
                    defaults.setActive(true);
                    return defaults;
                });
    }

    @Transactional
    public StatutoryConfig saveConfig(StatutoryConfig incoming) {
        if (incoming.getEffectiveFrom() == null) {
            incoming.setEffectiveFrom(LocalDate.now());
        }
        if (incoming.getEffectiveTo() != null && incoming.getEffectiveTo().isBefore(incoming.getEffectiveFrom())) {
            throw new IllegalArgumentException("effectiveTo cannot be before effectiveFrom");
        }
        validateNonNegative(incoming.getPfPercent(), "pfPercent");
        validateNonNegative(incoming.getPfWageCeiling(), "pfWageCeiling");
        validateNonNegative(incoming.getEsiPercent(), "esiPercent");
        validateNonNegative(incoming.getEsiGrossThreshold(), "esiGrossThreshold");

        incoming.setActive(true);
        return configRepository.save(incoming);
    }

    public List<ProfessionalTaxSlab> getSlabsByState(String state) {
        return (state == null || state.isBlank())
                ? ptSlabRepository.findAll()
                : ptSlabRepository.findByStateIgnoreCaseOrderByMinSalaryAsc(state);
    }

    @Transactional
    public ProfessionalTaxSlab saveSlab(ProfessionalTaxSlab slab) {
        if (slab.getEffectiveFrom() == null) {
            slab.setEffectiveFrom(LocalDate.now());
        }
        validateSlabFields(slab);
        validateNoOverlap(slab);
        return ptSlabRepository.save(slab);
    }

    @Transactional
    public ProfessionalTaxSlab updateSlab(Long id, ProfessionalTaxSlab updated) {
        ProfessionalTaxSlab existing = ptSlabRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("PT Slab not found: " + id));
        updated.setId(existing.getId());
        if (updated.getEffectiveFrom() == null) {
            updated.setEffectiveFrom(existing.getEffectiveFrom());
        }
        validateSlabFields(updated);
        validateNoOverlap(updated);
        return ptSlabRepository.save(updated);
    }

    @Transactional
    public void deleteSlab(Long id) {
        ptSlabRepository.deleteById(id);
    }

    public List<TdsTaxSlab> getEffectiveTdsSlabs(String regime, LocalDate asOfDate) {
        if (tdsSlabRepository == null) {
            return List.of();
        }
        String resolvedRegime = (regime == null || regime.isBlank()) ? "NEW_REGIME" : regime;
        LocalDate targetDate = (asOfDate != null) ? asOfDate : LocalDate.now();
        return tdsSlabRepository.findEffectiveSlabs(resolvedRegime, targetDate);
    }

    @Transactional
    public TdsTaxSlab saveTdsSlab(TdsTaxSlab slab) {
        if (slab.getEffectiveFrom() == null) {
            slab.setEffectiveFrom(LocalDate.now());
        }
        if (slab.getEffectiveTo() != null && slab.getEffectiveTo().isBefore(slab.getEffectiveFrom())) {
            throw new IllegalArgumentException("effectiveTo cannot be before effectiveFrom");
        }
        validateNonNegative(slab.getMinAnnualIncome(), "minAnnualIncome");
        validateNonNegative(slab.getMaxAnnualIncome(), "maxAnnualIncome");
        validateNonNegative(slab.getTaxRatePercent(), "taxRatePercent");
        return tdsSlabRepository.save(slab);
    }

    private void validateNonNegative(BigDecimal value, String fieldName) {
        if (value != null && value.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(fieldName + " cannot be negative");
        }
    }

    private void validateSlabFields(ProfessionalTaxSlab slab) {
        if (slab.getState() == null || slab.getState().isBlank()) {
            throw new IllegalArgumentException("state is required");
        }
        if (slab.getMinSalary() == null || slab.getMinSalary().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("minSalary must be zero or positive");
        }
        if (slab.getMaxSalary() != null && slab.getMaxSalary().compareTo(slab.getMinSalary()) < 0) {
            throw new IllegalArgumentException("maxSalary cannot be less than minSalary");
        }
        if (slab.getMonthlyTax() == null || slab.getMonthlyTax().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("monthlyTax must be zero or positive");
        }
        if (slab.getEffectiveTo() != null && slab.getEffectiveTo().isBefore(slab.getEffectiveFrom())) {
            throw new IllegalArgumentException("effectiveTo cannot be before effectiveFrom");
        }
    }

    // N-35: Overlap check considers BOTH effective date range and salary range
    private void validateNoOverlap(ProfessionalTaxSlab candidate) {
        List<ProfessionalTaxSlab> existingSlabs =
                ptSlabRepository.findByStateIgnoreCaseOrderByMinSalaryAsc(candidate.getState());

        LocalDate candFrom = candidate.getEffectiveFrom();
        LocalDate candTo = candidate.getEffectiveTo() != null ? candidate.getEffectiveTo() : LocalDate.MAX;
        BigDecimal candMax = candidate.getMaxSalary() != null
                ? candidate.getMaxSalary()
                : new BigDecimal("999999999");

        for (ProfessionalTaxSlab other : existingSlabs) {
            if (candidate.getId() != null && candidate.getId().equals(other.getId())) {
                continue;
            }

            LocalDate otherFrom = other.getEffectiveFrom() != null ? other.getEffectiveFrom() : LocalDate.MIN;
            LocalDate otherTo = other.getEffectiveTo() != null ? other.getEffectiveTo() : LocalDate.MAX;

            boolean datesOverlap = !candFrom.isAfter(otherTo) && !otherFrom.isAfter(candTo);
            if (!datesOverlap) {
                continue;
            }

            BigDecimal otherMax = other.getMaxSalary() != null
                    ? other.getMaxSalary()
                    : new BigDecimal("999999999");

            boolean salaryOverlaps = candidate.getMinSalary().compareTo(otherMax) <= 0
                    && other.getMinSalary().compareTo(candMax) <= 0;

            if (salaryOverlaps) {
                throw new IllegalArgumentException(
                        "PT slab overlaps with existing slab ID " + other.getId()
                                + " for state " + candidate.getState() + " within the same effective date range");
            }
        }
    }
}