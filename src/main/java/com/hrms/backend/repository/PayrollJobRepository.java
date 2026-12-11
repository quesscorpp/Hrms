package com.hrms.backend.repository;

import com.hrms.backend.entity.PayrollJob;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PayrollJobRepository extends JpaRepository<PayrollJob, Long> {
    Optional<PayrollJob> findByJobId(String jobId);
    List<PayrollJob> findTop20ByOrderByQueuedAtDesc();
    List<PayrollJob> findByPayrollMonthOrderByQueuedAtDesc(String payrollMonth);
}