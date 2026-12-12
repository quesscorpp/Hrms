package com.hrms.backend.repository;

import com.hrms.backend.entity.DataRetentionPolicy;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DataRetentionPolicyRepository extends JpaRepository<DataRetentionPolicy, Long> {
    List<DataRetentionPolicy> findByOrganizationIdOrderByDataCategoryAsc(Long organizationId);
    Optional<DataRetentionPolicy> findByOrganizationIdAndDataCategoryIgnoreCase(Long organizationId, String dataCategory);
}