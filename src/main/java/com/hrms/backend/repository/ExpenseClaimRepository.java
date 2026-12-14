package com.hrms.backend.repository;

import com.hrms.backend.entity.ExpenseClaim;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExpenseClaimRepository extends JpaRepository<ExpenseClaim, Long> {
    List<ExpenseClaim> findByEmployeeIdOrderByCreatedAtDesc(Long employeeId);
    List<ExpenseClaim> findByStatusIgnoreCaseOrderByCreatedAtDesc(String status);
    List<ExpenseClaim> findAllByOrderByCreatedAtDesc();
}