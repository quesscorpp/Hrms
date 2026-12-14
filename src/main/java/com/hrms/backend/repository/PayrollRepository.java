package com.hrms.backend.repository;

import com.hrms.backend.entity.Payroll;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PayrollRepository extends JpaRepository<Payroll, Long> {
    List<Payroll> findByPayrollMonth(String payrollMonth);
    List<Payroll> findByBatchId(Long batchId);
    Optional<Payroll> findByEmployeeIdAndPayrollMonth(Long employeeId, String payrollMonth);
    List<Payroll> findByEmployeeIdOrderByPayrollMonthDescIdDesc(Long employeeId);
    boolean existsByEmployeeId(Long employeeId);
}