package com.hrms.backend.repository;

import com.hrms.backend.entity.OfficeGeofenceConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface OfficeGeofenceConfigRepository extends JpaRepository<OfficeGeofenceConfig, Long> {
    Optional<OfficeGeofenceConfig> findByOrganizationId(Long organizationId);
}