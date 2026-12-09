package com.hrms.backend.repository;

import com.hrms.backend.entity.SalaryOverrideAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SalaryOverrideAuditLogRepository extends JpaRepository<SalaryOverrideAuditLog, Long> {
    List<SalaryOverrideAuditLog> findByEmployeeIdOrderByChangedAtDescIdDesc(Long employeeId);
}