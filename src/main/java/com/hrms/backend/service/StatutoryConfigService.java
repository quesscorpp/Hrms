package com.hrms.backend.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.hrms.backend.entity.ProfessionalTaxSlab;
import com.hrms.backend.entity.StatutoryConfig;
import com.hrms.backend.entity.TdsTaxSlab;
import com.hrms.backend.repository.ProfessionalTaxSlabRepository;
import com.hrms.backend.repository.StatutoryConfigRepository;
import com.hrms.backend.repository.TdsTaxSlabRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class StatutoryConfigService {

    private static final Duration TAX_CACHE_TTL = Duration.ofMinutes(15);
    private static final String CACHE_PREFIX = "hrms:taxrules:";

    private final StatutoryConfigRepository configRepository;
    private final ProfessionalTaxSlabRepository ptSlabRepository;
    private final TdsTaxSlabRepository tdsSlabRepository;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    // Fast L1 in-memory cache + fallback when Redis is offline
    private final Map<String, StatutoryConfig> localStatutoryCache = new ConcurrentHashMap<>();
    private final Map<String, List<ProfessionalTaxSlab>> localPtCache = new ConcurrentHashMap<>();
    private final Map<String, List<TdsTaxSlab>> localTdsCache = new ConcurrentHashMap<>();

    @Autowired
    public StatutoryConfigService(
            StatutoryConfigRepository configRepository,
            ProfessionalTaxSlabRepository ptSlabRepository,
            TdsTaxSlabRepository tdsSlabRepository,
            @Autowired(required = false) StringRedisTemplate redisTemplate
    ) {
        this.configRepository = configRepository;
        this.ptSlabRepository = ptSlabRepository;
        this.tdsSlabRepository = tdsSlabRepository;
        this.redisTemplate = redisTemplate;
        this.objectMapper = new ObjectMapper()
                .findAndRegisterModules()
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    public StatutoryConfigService(
            StatutoryConfigRepository configRepository,
            ProfessionalTaxSlabRepository ptSlabRepository
    ) {
        this(configRepository, ptSlabRepository, null, null);
    }

    public StatutoryConfig getActiveConfig(LocalDate asOfDate) {
        LocalDate target = (asOfDate != null) ? asOfDate : LocalDate.now();
        String cacheKey = CACHE_PREFIX + "statutory:" + target;

        StatutoryConfig l1 = localStatutoryCache.get(cacheKey);
        if (l1 != null) {
            return l1;
        }

        StatutoryConfig fromRedis = readFromRedis(cacheKey, StatutoryConfig.class);
        if (fromRedis != null) {
            localStatutoryCache.put(cacheKey, fromRedis);
            return fromRedis;
        }

        StatutoryConfig resolved = configRepository.findEffectiveConfig(target)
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

        localStatutoryCache.put(cacheKey, resolved);
        writeToRedis(cacheKey, resolved);
        return resolved;
    }

    public List<ProfessionalTaxSlab> getEffectivePtSlabs(String state, LocalDate asOfDate) {
        String effectiveState = (state == null || state.isBlank()) ? "Telangana" : state.trim();
        LocalDate target = (asOfDate != null) ? asOfDate : LocalDate.now();
        String cacheKey = CACHE_PREFIX + "pt:" + effectiveState.toLowerCase(Locale.ROOT) + ":" + target;

        List<ProfessionalTaxSlab> l1 = localPtCache.get(cacheKey);
        if (l1 != null) {
            return l1;
        }

        List<ProfessionalTaxSlab> fromRedis = readListFromRedis(cacheKey, new TypeReference<>() {});
        if (fromRedis != null) {
            localPtCache.put(cacheKey, fromRedis);
            return fromRedis;
        }

        List<ProfessionalTaxSlab> dbSlabs = ptSlabRepository.findEffectiveSlabs(effectiveState, target);
        List<ProfessionalTaxSlab> safeList = (dbSlabs != null) ? dbSlabs : List.of();
        localPtCache.put(cacheKey, safeList);
        writeToRedis(cacheKey, safeList);
        return safeList;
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
        StatutoryConfig saved = configRepository.save(incoming);
        evictTaxCaches();
        return saved;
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
        ProfessionalTaxSlab saved = ptSlabRepository.save(slab);
        evictTaxCaches();
        return saved;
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
        ProfessionalTaxSlab saved = ptSlabRepository.save(updated);
        evictTaxCaches();
        return saved;
    }

    @Transactional
    public void deleteSlab(Long id) {
        ptSlabRepository.deleteById(id);
        evictTaxCaches();
    }

    public List<TdsTaxSlab> getEffectiveTdsSlabs(String regime, LocalDate asOfDate) {
        if (tdsSlabRepository == null) {
            return List.of();
        }
        String resolvedRegime = (regime == null || regime.isBlank()) ? "NEW_REGIME" : regime;
        LocalDate targetDate = (asOfDate != null) ? asOfDate : LocalDate.now();
        String cacheKey = CACHE_PREFIX + "tds:" + resolvedRegime.toUpperCase(Locale.ROOT) + ":" + targetDate;

        List<TdsTaxSlab> l1 = localTdsCache.get(cacheKey);
        if (l1 != null) {
            return l1;
        }

        List<TdsTaxSlab> fromRedis = readListFromRedis(cacheKey, new TypeReference<>() {});
        if (fromRedis != null) {
            localTdsCache.put(cacheKey, fromRedis);
            return fromRedis;
        }

        List<TdsTaxSlab> slabs = tdsSlabRepository.findEffectiveSlabs(resolvedRegime, targetDate);
        List<TdsTaxSlab> safeList = (slabs != null) ? slabs : List.of();
        localTdsCache.put(cacheKey, safeList);
        writeToRedis(cacheKey, safeList);
        return safeList;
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
        TdsTaxSlab saved = tdsSlabRepository.save(slab);
        evictTaxCaches();
        return saved;
    }

    public void evictTaxCaches() {
        localStatutoryCache.clear();
        localPtCache.clear();
        localTdsCache.clear();
        if (redisTemplate != null) {
            try {
                var keys = redisTemplate.keys(CACHE_PREFIX + "*");
                if (keys != null && !keys.isEmpty()) {
                    redisTemplate.delete(keys);
                }
            } catch (Exception ignored) {
                // Safe no-op when Redis is unavailable locally
            }
        }
    }

    private <T> T readFromRedis(String key, Class<T> type) {
        if (redisTemplate == null) return null;
        try {
            String json = redisTemplate.opsForValue().get(key);
            return (json != null) ? objectMapper.readValue(json, type) : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private <T> List<T> readListFromRedis(String key, TypeReference<List<T>> typeRef) {
        if (redisTemplate == null) return null;
        try {
            String json = redisTemplate.opsForValue().get(key);
            return (json != null) ? objectMapper.readValue(json, typeRef) : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private void writeToRedis(String key, Object value) {
        if (redisTemplate == null || value == null) return;
        try {
            redisTemplate.opsForValue().set(key, objectMapper.writeValueAsString(value), TAX_CACHE_TTL);
        } catch (Exception ignored) {
            // Safe fallback when Redis is unavailable locally
        }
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