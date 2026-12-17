package com.hrms.backend.repository;

import com.hrms.backend.entity.Payroll;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PayrollRepository extends JpaRepository<Payroll, Long> {

    @EntityGraph(attributePaths = "items")
    List<Payroll> findByPayrollMonth(String payrollMonth);

    @EntityGraph(attributePaths = "items")
    List<Payroll> findByBatchId(Long batchId);

    @EntityGraph(attributePaths = "items")
    Optional<Payroll> findByEmployeeIdAndPayrollMonth(Long employeeId, String payrollMonth);

    @EntityGraph(attributePaths = "items")
    List<Payroll> findByEmployeeIdOrderByPayrollMonthDescIdDesc(Long employeeId);

    boolean existsByEmployeeId(Long employeeId);
}