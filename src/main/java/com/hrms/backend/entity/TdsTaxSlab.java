package com.hrms.backend.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "tds_tax_slabs")
public class TdsTaxSlab {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 30)
    private String regime; // NEW_REGIME or OLD_REGIME

    @Column(name = "min_annual_income", nullable = false, precision = 14, scale = 2)
    private BigDecimal minAnnualIncome;

    @Column(name = "max_annual_income", precision = 14, scale = 2)
    private BigDecimal maxAnnualIncome;

    @Column(name = "tax_rate_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal taxRatePercent;

    @Column(name = "standard_deduction", nullable = false, precision = 12, scale = 2)
    private BigDecimal standardDeduction = new BigDecimal("75000.00");

    @Column(name = "cess_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal cessPercent = new BigDecimal("4.00");

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_to")
    private LocalDate effectiveTo;

    public TdsTaxSlab() {
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getRegime() { return regime; }
    public void setRegime(String regime) { this.regime = regime; }

    public BigDecimal getMinAnnualIncome() { return minAnnualIncome; }
    public void setMinAnnualIncome(BigDecimal minAnnualIncome) { this.minAnnualIncome = minAnnualIncome; }

    public BigDecimal getMaxAnnualIncome() { return maxAnnualIncome; }
    public void setMaxAnnualIncome(BigDecimal maxAnnualIncome) { this.maxAnnualIncome = maxAnnualIncome; }

    public BigDecimal getTaxRatePercent() { return taxRatePercent; }
    public void setTaxRatePercent(BigDecimal taxRatePercent) { this.taxRatePercent = taxRatePercent; }

    public BigDecimal getStandardDeduction() { return standardDeduction; }
    public void setStandardDeduction(BigDecimal standardDeduction) { this.standardDeduction = standardDeduction; }

    public BigDecimal getCessPercent() { return cessPercent; }
    public void setCessPercent(BigDecimal cessPercent) { this.cessPercent = cessPercent; }

    public LocalDate getEffectiveFrom() { return effectiveFrom; }
    public void setEffectiveFrom(LocalDate effectiveFrom) { this.effectiveFrom = effectiveFrom; }

    public LocalDate getEffectiveTo() { return effectiveTo; }
    public void setEffectiveTo(LocalDate effectiveTo) { this.effectiveTo = effectiveTo; }
}