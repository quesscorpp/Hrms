package com.hrms.backend.repository;

import com.hrms.backend.entity.PayslipTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PayslipTemplateRepository extends JpaRepository<PayslipTemplate, Long> {
    Optional<PayslipTemplate> findByTemplateKey(String templateKey);
}