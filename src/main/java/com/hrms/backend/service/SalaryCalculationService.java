package com.hrms.backend.service;

import com.hrms.backend.entity.ProfessionalTaxSlab;
import com.hrms.backend.entity.SalaryComponent;
import com.hrms.backend.entity.SalaryStructure;
import com.hrms.backend.entity.StatutoryConfig;
import com.hrms.backend.repository.ProfessionalTaxSlabRepository;
import com.hrms.backend.repository.SalaryComponentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class SalaryCalculationService {

    public static final double PF_RATE = 0.12;
    public static final double PF_WAGE_CEILING = 15000.0;
    public static final double ESI_RATE = 0.0175;
    public static final double ESI_GROSS_THRESHOLD = 21000.0;
    public static final double OT_MULTIPLIER = 2.0;
    public static final int STANDARD_SHIFT_HOURS = 8;

    private static final int CURRENCY_SCALE = 2;
    private static final RoundingMode ROUNDING_MODE = RoundingMode.HALF_UP;

    private final DynamicFormulaEngine formulaEngine;
    private final ArrearsCalculationService arrearsCalculationService;
    private final StatutoryConfigService statutoryConfigService;
    private final ProfessionalTaxSlabRepository ptSlabRepository;
    private final SalaryComponentRepository salaryComponentRepository;

    // Preserved for standalone JUnit tests
    public SalaryCalculationService() {
        this.formulaEngine = new DynamicFormulaEngine();
        this.arrearsCalculationService = new ArrearsCalculationService();
        this.statutoryConfigService = null;
        this.ptSlabRepository = null;
        this.salaryComponentRepository = null;
    }

    @Autowired
    public SalaryCalculationService(
            DynamicFormulaEngine formulaEngine,
            ArrearsCalculationService arrearsCalculationService,
            StatutoryConfigService statutoryConfigService,
            ProfessionalTaxSlabRepository ptSlabRepository,
            SalaryComponentRepository salaryComponentRepository
    ) {
        this.formulaEngine = formulaEngine;
        this.arrearsCalculationService = arrearsCalculationService;
        this.statutoryConfigService = statutoryConfigService;
        this.ptSlabRepository = ptSlabRepository;
        this.salaryComponentRepository = salaryComponentRepository;
    }

    private BigDecimal toBigDecimal(double value) {
        return BigDecimal.valueOf(value);
    }

    private BigDecimal roundCurrency(BigDecimal value) {
        return value.setScale(CURRENCY_SCALE, ROUNDING_MODE);
    }

    private double round2(double value) {
        return roundCurrency(toBigDecimal(value)).doubleValue();
    }

    public double calculateGrossSalary(double basic, double hra, double allowances) {
        BigDecimal safeBasic = toBigDecimal(Math.max(0.0, basic));
        BigDecimal safeHra = toBigDecimal(Math.max(0.0, hra));
        BigDecimal safeAllowances = toBigDecimal(Math.max(0.0, allowances));

        BigDecimal gross = safeBasic
                .add(safeHra)
                .add(safeAllowances);

        return roundCurrency(gross).doubleValue();
    }

    public double calculateNetSalary(double grossSalary, double totalDeductions) {
        BigDecimal gross = toBigDecimal(Math.max(0.0, grossSalary));
        BigDecimal deductions = toBigDecimal(Math.max(0.0, totalDeductions));

        BigDecimal net = gross.subtract(deductions);

        if (net.compareTo(BigDecimal.ZERO) < 0) {
            net = BigDecimal.ZERO;
        }

        return roundCurrency(net).doubleValue();
    }

    // Overtime Pay = (Basic / (workingDays * 8)) * 2.0 * approvedOtHours
    public double calculateOvertimePay(double basicSalary, double approvedOtHours, int totalWorkingDays) {
        if (basicSalary <= 0.0 || approvedOtHours <= 0.0 || totalWorkingDays <= 0) {
            return 0.0;
        }
        BigDecimal totalMonthHours = BigDecimal.valueOf((long) totalWorkingDays * STANDARD_SHIFT_HOURS);
        BigDecimal hourlyRate = toBigDecimal(basicSalary).divide(totalMonthHours, MathContext.DECIMAL128);
        BigDecimal otPay = hourlyRate
                .multiply(BigDecimal.valueOf(OT_MULTIPLIER))
                .multiply(toBigDecimal(approvedOtHours));
        return roundCurrency(otPay).doubleValue();
    }

    public double calculatePF(double basicSalary) {
        if (basicSalary <= 0.0) {
            return 0.0;
        }

        double pfRate = PF_RATE;
        double ceiling = PF_WAGE_CEILING;

        if (statutoryConfigService != null) {
            StatutoryConfig cfg = statutoryConfigService.getActiveConfig(LocalDate.now());

            if (cfg != null) {
                if (cfg.getPfPercent() != null) {
                    pfRate = cfg.getPfPercent().doubleValue() / 100.0;
                }

                if (cfg.getPfWageCeiling() != null && cfg.getPfWageCeiling().doubleValue() > 0) {
                    ceiling = cfg.getPfWageCeiling().doubleValue();
                }
            }
        }

        double pfWage = Math.min(basicSalary, ceiling);
        return round2(pfWage * pfRate);
    }

    public double calculateESI(double grossSalary) {
        if (grossSalary <= 0.0) {
            return 0.0;
        }

        double esiRate = ESI_RATE;
        double threshold = ESI_GROSS_THRESHOLD;

        if (statutoryConfigService != null) {
            StatutoryConfig cfg = statutoryConfigService.getActiveConfig(LocalDate.now());

            if (cfg != null) {
                if (cfg.getEsiPercent() != null) {
                    esiRate = cfg.getEsiPercent().doubleValue() / 100.0;
                }

                if (cfg.getEsiGrossThreshold() != null && cfg.getEsiGrossThreshold().doubleValue() > 0) {
                    threshold = cfg.getEsiGrossThreshold().doubleValue();
                }
            }
        }

        if (grossSalary >= threshold) {
            return 0.0;
        }

        return round2(grossSalary * esiRate);
    }

    public double calculateProfessionalTax(double grossSalary, String state) {
        if (grossSalary <= 0.0) {
            return 0.0;
        }

        String effectiveState = (state == null || state.isBlank()) ? "Telangana" : state.trim();

        List<ProfessionalTaxSlab> dbSlabs = null;
        if (statutoryConfigService != null) {
            dbSlabs = statutoryConfigService.getEffectivePtSlabs(effectiveState, LocalDate.now());
        } else if (ptSlabRepository != null) {
            dbSlabs = ptSlabRepository.findEffectiveSlabs(effectiveState, LocalDate.now());
        }

        if (dbSlabs != null && !dbSlabs.isEmpty()) {
            BigDecimal grossBd = BigDecimal.valueOf(grossSalary);

            for (ProfessionalTaxSlab slab : dbSlabs) {
                boolean aboveMin = grossBd.compareTo(slab.getMinSalary()) >= 0;
                boolean belowMax = slab.getMaxSalary() == null
                        || grossBd.compareTo(slab.getMaxSalary()) <= 0;

                if (aboveMin && belowMax) {
                    return round2(slab.getMonthlyTax().doubleValue());
                }
            }

            return 0.0;
        }

        String normalizedState = effectiveState.toUpperCase();

        return switch (normalizedState) {
            case "TELANGANA", "ANDHRA PRADESH", "AP", "TS" -> {
                if (grossSalary <= 15000.0) yield 0.0;
                else if (grossSalary <= 20000.0) yield 150.0;
                else yield 200.0;
            }
            case "MAHARASHTRA", "MH" -> {
                if (grossSalary <= 7500.0) yield 0.0;
                else if (grossSalary <= 10000.0) yield 175.0;
                else yield 200.0;
            }
            case "KARNATAKA", "KA" -> (grossSalary < 25000.0) ? 0.0 : 200.0;
            case "TAMIL NADU", "TN" -> {
                if (grossSalary <= 21000.0) yield 0.0;
                else if (grossSalary <= 30000.0) yield 135.0;
                else if (grossSalary <= 45000.0) yield 180.0;
                else yield 208.0;
            }
            case "GUJARAT", "GJ" -> (grossSalary < 12000.0) ? 0.0 : 200.0;
            case "WEST BENGAL", "WB" -> {
                if (grossSalary <= 10000.0) yield 0.0;
                else if (grossSalary <= 15000.0) yield 110.0;
                else if (grossSalary <= 25000.0) yield 130.0;
                else if (grossSalary <= 40000.0) yield 150.0;
                else yield 200.0;
            }
            default -> (grossSalary <= 15000.0) ? 0.0 : 200.0;
        };
    }

    public double evaluateFormulaComponent(
            String formulaString,
            double fixedAmount,
            Map<String, Double> contextVars) {

        Map<String, BigDecimal> bdVars = new LinkedHashMap<>();

        if (contextVars != null) {
            contextVars.forEach((k, v) ->
                    bdVars.put(k, BigDecimal.valueOf(v != null ? v : 0.0)));
        }

        return formulaEngine.evaluate(
                formulaString,
                BigDecimal.valueOf(fixedAmount),
                bdVars
        ).doubleValue();
    }

    public double calculateMidMonthArrears(
            YearMonth payrollMonth,
            LocalDate revisionEffectiveDate,
            double oldMonthlyGross,
            double newMonthlyGross) {

        return arrearsCalculationService.calculateMidMonthArrears(
                payrollMonth,
                revisionEffectiveDate,
                BigDecimal.valueOf(oldMonthlyGross),
                BigDecimal.valueOf(newMonthlyGross)
        ).doubleValue();
    }

    public double calculateLopDeduction(
            double grossSalary,
            int lopDays,
            int totalWorkingDays) {

        if (grossSalary <= 0.0 || lopDays <= 0 || totalWorkingDays <= 0) {
            return 0.0;
        }

        int effectiveLop = Math.min(lopDays, totalWorkingDays);

        BigDecimal gross = toBigDecimal(grossSalary);
        BigDecimal dailySalary = gross.divide(
                BigDecimal.valueOf(totalWorkingDays),
                MathContext.DECIMAL128
        );
        BigDecimal lopDeduction = dailySalary.multiply(BigDecimal.valueOf(effectiveLop));

        return roundCurrency(lopDeduction).doubleValue();
    }

    public Map<String, Object> calculateSalaryBreakdown(
            double basic,
            double hra,
            double allowances,
            double otherDeductions,
            int lopDays,
            int totalWorkingDays,
            String state) {

        return calculateSalaryBreakdownWithArrearsAndOt(
                basic,
                hra,
                allowances,
                0.0,
                0.0,
                otherDeductions,
                lopDays,
                totalWorkingDays,
                state
        );
    }

    public Map<String, Object> calculateSalaryBreakdownWithArrears(
            double basic,
            double hra,
            double allowances,
            double arrears,
            double otherDeductions,
            int lopDays,
            int totalWorkingDays,
            String state) {

        return calculateSalaryBreakdownWithArrearsAndOt(
                basic,
                hra,
                allowances,
                arrears,
                0.0,
                otherDeductions,
                lopDays,
                totalWorkingDays,
                state
        );
    }

    public Map<String, Object> calculateSalaryBreakdownWithArrearsAndOt(
            double basic,
            double hra,
            double allowances,
            double arrears,
            double approvedOtHours,
            double otherDeductions,
            int lopDays,
            int totalWorkingDays,
            String state) {

        double safeBasic = Math.max(0.0, basic);
        double safeHra = Math.max(0.0, hra);
        double safeAllowances = Math.max(0.0, allowances);
        double safeArrears = Math.max(0.0, arrears);
        double safeOtHours = Math.max(0.0, approvedOtHours);
        double safeOtherDeductions = Math.max(0.0, otherDeductions);

        double otPay = calculateOvertimePay(safeBasic, safeOtHours, totalWorkingDays);
        double baseGross = calculateGrossSalary(safeBasic, safeHra, safeAllowances);

        double grossSalary = roundCurrency(
                toBigDecimal(baseGross)
                        .add(toBigDecimal(safeArrears))
                        .add(toBigDecimal(otPay))
        ).doubleValue();

        double pf = calculatePF(safeBasic);
        double esi = calculateESI(grossSalary);
        double pt = calculateProfessionalTax(grossSalary, state);
        double lopDeduction = calculateLopDeduction(baseGross + safeArrears, lopDays, totalWorkingDays);

        BigDecimal totalDeductions = toBigDecimal(pf)
                .add(toBigDecimal(esi))
                .add(toBigDecimal(pt))
                .add(toBigDecimal(lopDeduction))
                .add(toBigDecimal(safeOtherDeductions));

        double roundedTotalDeductions = roundCurrency(totalDeductions).doubleValue();
        double netSalary = calculateNetSalary(grossSalary, roundedTotalDeductions);

        boolean zeroNetPayTriggered = (grossSalary - roundedTotalDeductions) <= 0.0 && grossSalary > 0.0;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("basic", round2(safeBasic));
        result.put("hra", round2(safeHra));
        result.put("allowances", round2(safeAllowances));
        result.put("arrears", round2(safeArrears));
        result.put("approvedOtHours", round2(safeOtHours));
        result.put("otPay", otPay);
        result.put("grossSalary", grossSalary);
        result.put("pf", pf);
        result.put("esi", esi);
        result.put("professionalTax", pt);
        result.put("lopDays", Math.max(0, lopDays));
        result.put("lopDeduction", lopDeduction);
        result.put("otherDeductions", round2(safeOtherDeductions));
        result.put("totalDeductions", roundedTotalDeductions);
        result.put("netSalary", netSalary);
        result.put("zeroNetPayTriggered", zeroNetPayTriggered);
        result.put("state", (state == null || state.isBlank()) ? "Telangana" : state);

        return result;
    }

    public Map<String, Object> calculateFromStructure(
            SalaryStructure structure,
            int lopDays,
            int totalWorkingDays,
            double otherDeductions,
            String state) {
        return calculateFromStructureWithArrearsAndOt(
                structure, 0.0, 0.0, lopDays, totalWorkingDays, otherDeductions, state, LocalDate.now());
    }

    public Map<String, Object> calculateFromStructureWithArrears(
            SalaryStructure structure,
            double arrears,
            int lopDays,
            int totalWorkingDays,
            double otherDeductions,
            String state,
            LocalDate asOfDate) {
        return calculateFromStructureWithArrearsAndOt(
                structure, arrears, 0.0, lopDays, totalWorkingDays, otherDeductions, state, asOfDate);
    }

    public Map<String, Object> calculateFromStructureWithArrearsAndOt(
            SalaryStructure structure,
            double arrears,
            double approvedOtHours,
            int lopDays,
            int totalWorkingDays,
            double otherDeductions,
            String state,
            LocalDate asOfDate) {

        double basic = 0.0;
        double hra = 0.0;
        double allowances = 0.0;
        LocalDate effectiveDate = (asOfDate != null) ? asOfDate : LocalDate.now();

        if (structure != null && structure.getComponents() != null) {
            Map<String, BigDecimal> formulaVars = new HashMap<>();
            for (Map.Entry<String, Double> entry : structure.getComponents().entrySet()) {
                if (entry.getKey() == null) continue;
                String rawKey = entry.getKey().trim();
                String normalized = rawKey.toLowerCase();
                double val = entry.getValue() == null ? 0.0 : Math.max(0.0, entry.getValue());

                formulaVars.put(rawKey, BigDecimal.valueOf(val));
                formulaVars.put(rawKey.replace(" ", "_"), BigDecimal.valueOf(val));

                if (normalized.equals("basic")
                        || normalized.equals("basic salary")
                        || normalized.equals("basic pay")) {
                    basic += val;
                }
            }
            formulaVars.put("Basic", BigDecimal.valueOf(basic));
            formulaVars.put("basic", BigDecimal.valueOf(basic));

            Map<String, SalaryComponent> activeFormulaComponents = new HashMap<>();
            if (salaryComponentRepository != null) {
                for (SalaryComponent sc : salaryComponentRepository.findAll()) {
                    if (sc.getName() != null
                            && sc.getFormulaString() != null
                            && !sc.getFormulaString().isBlank()) {
                        boolean afterStart = sc.getEffectiveFrom() == null
                                || !effectiveDate.isBefore(sc.getEffectiveFrom());
                        boolean beforeEnd = sc.getEffectiveTo() == null
                                || !effectiveDate.isAfter(sc.getEffectiveTo());
                        if (afterStart && beforeEnd) {
                            activeFormulaComponents.put(sc.getName().trim().toLowerCase(), sc);
                        }
                    }
                }
            }

            for (Map.Entry<String, Double> entry : structure.getComponents().entrySet()) {
                if (entry.getKey() == null) continue;
                String rawKey = entry.getKey().trim();
                String normalized = rawKey.toLowerCase();
                if (normalized.equals("basic")
                        || normalized.equals("basic salary")
                        || normalized.equals("basic pay")) {
                    continue;
                }

                double fixedVal = entry.getValue() == null ? 0.0 : Math.max(0.0, entry.getValue());
                SalaryComponent formulaComp = activeFormulaComponents.get(normalized);
                double resolvedVal = fixedVal;

                if (formulaComp != null) {
                    resolvedVal = formulaEngine.evaluate(
                            formulaComp.getFormulaString(),
                            BigDecimal.valueOf(fixedVal),
                            formulaVars
                    ).doubleValue();
                    formulaVars.put(rawKey, BigDecimal.valueOf(resolvedVal));
                }

                if (normalized.equals("hra") || normalized.contains("house rent")) {
                    hra += resolvedVal;
                } else {
                    allowances += resolvedVal;
                }
            }
        }

        return calculateSalaryBreakdownWithArrearsAndOt(
                basic,
                hra,
                allowances,
                arrears,
                approvedOtHours,
                otherDeductions,
                lopDays,
                totalWorkingDays,
                state
        );
    }

    public Map<String, Object> calculateMidMonthJoinerBreakdown(
            YearMonth payrollMonth,
            LocalDate joiningDate,
            double fullMonthlyBasic,
            double fullMonthlyHra,
            double fullMonthlyAllowances,
            double otherDeductions,
            int lopDays,
            int totalWorkingDays,
            String state) {

        double effectiveBasic = Math.max(0.0, fullMonthlyBasic);
        double effectiveHra = Math.max(0.0, fullMonthlyHra);
        double effectiveAllowances = Math.max(0.0, fullMonthlyAllowances);

        if (payrollMonth != null && joiningDate != null && YearMonth.from(joiningDate).equals(payrollMonth)) {
            int daysInMonth = payrollMonth.lengthOfMonth();
            int activeDays = Math.max(0, daysInMonth - joiningDate.getDayOfMonth() + 1);
            BigDecimal ratio = BigDecimal.valueOf(activeDays)
                    .divide(BigDecimal.valueOf(daysInMonth), MathContext.DECIMAL128);

            effectiveBasic = roundCurrency(toBigDecimal(effectiveBasic).multiply(ratio)).doubleValue();
            effectiveHra = roundCurrency(toBigDecimal(effectiveHra).multiply(ratio)).doubleValue();
            effectiveAllowances = roundCurrency(toBigDecimal(effectiveAllowances).multiply(ratio)).doubleValue();
        }

        return calculateSalaryBreakdown(
                effectiveBasic,
                effectiveHra,
                effectiveAllowances,
                otherDeductions,
                lopDays,
                totalWorkingDays,
                state
        );
    }

    // Task N-04: Paid OT requires manager-approved OT hours; unapproved hours earn 0.00 paid OT (logged as Comp-Off)
    public double calculateApprovedOvertimePay(double monthlyBasicSalary,
                                               int totalWorkingDays,
                                               BigDecimal approvedOvertimeHours,
                                               double overtimeMultiplier) {
        if (monthlyBasicSalary <= 0.0 || totalWorkingDays <= 0
                || approvedOvertimeHours == null || approvedOvertimeHours.compareTo(BigDecimal.ZERO) <= 0) {
            return 0.0;
        }
        double effectiveMultiplier = overtimeMultiplier > 0.0 ? overtimeMultiplier : 1.5;
        BigDecimal hourlyRate = toBigDecimal(monthlyBasicSalary)
                .divide(BigDecimal.valueOf((long) totalWorkingDays * 8L), 6, RoundingMode.HALF_UP);
        BigDecimal otPay = hourlyRate
                .multiply(approvedOvertimeHours)
                .multiply(BigDecimal.valueOf(effectiveMultiplier));
        return roundCurrency(otPay).doubleValue();
    }
}