package com.hrms.backend.repository;

import com.hrms.backend.entity.OrganizationFeatureFlag;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OrganizationFeatureFlagRepository extends JpaRepository<OrganizationFeatureFlag, Long> {
    List<OrganizationFeatureFlag> findByOrganizationIdOrderByFlagKeyAsc(Long organizationId);
    Optional<OrganizationFeatureFlag> findByOrganizationIdAndFlagKeyIgnoreCase(Long organizationId, String flagKey);
}