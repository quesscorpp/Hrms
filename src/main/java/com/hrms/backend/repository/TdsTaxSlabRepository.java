package com.hrms.backend.repository;

import com.hrms.backend.entity.TdsTaxSlab;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface TdsTaxSlabRepository extends JpaRepository<TdsTaxSlab, Long> {

    List<TdsTaxSlab> findByRegimeIgnoreCaseOrderByMinAnnualIncomeAsc(String regime);

    @Query("""
        SELECT t FROM TdsTaxSlab t
        WHERE UPPER(t.regime) = UPPER(:regime)
          AND t.effectiveFrom <= :asOfDate
          AND (t.effectiveTo IS NULL OR t.effectiveTo >= :asOfDate)
        ORDER BY t.minAnnualIncome ASC
    """)
    List<TdsTaxSlab> findEffectiveSlabs(
            @Param("regime") String regime,
            @Param("asOfDate") LocalDate asOfDate
    );
}