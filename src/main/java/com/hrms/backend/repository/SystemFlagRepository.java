package com.hrms.backend.repository;

import com.hrms.backend.entity.SystemFlag;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SystemFlagRepository extends JpaRepository<SystemFlag, Long> {
    Optional<SystemFlag> findByFlagKeyIgnoreCase(String flagKey);
}