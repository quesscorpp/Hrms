package com.hrms.backend.repository;

import com.hrms.backend.entity.EmployeeSalaryOverride;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EmployeeSalaryOverrideRepository extends JpaRepository<EmployeeSalaryOverride, Long> {
    List<EmployeeSalaryOverride> findByEmployeeId(Long employeeId);
    Optional<EmployeeSalaryOverride> findByEmployeeIdAndComponentId(Long employeeId, Long componentId);
}