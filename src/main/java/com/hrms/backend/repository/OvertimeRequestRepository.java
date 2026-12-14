package com.hrms.backend.repository;

import com.hrms.backend.entity.OvertimeRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface OvertimeRequestRepository extends JpaRepository<OvertimeRequest, Long> {
    List<OvertimeRequest> findByEmployeeIdOrderByOtDateDesc(Long employeeId);
    List<OvertimeRequest> findByStatusIgnoreCaseOrderByCreatedAtDesc(String status);
    List<OvertimeRequest> findAllByOrderByCreatedAtDesc();
    List<OvertimeRequest> findByEmployeeIdAndStatusIgnoreCaseAndOtDateBetween(
            Long employeeId, String status, LocalDate startDate, LocalDate endDate);
    boolean existsByEmployeeIdAndOtDateAndStatusIn(Long employeeId, LocalDate otDate, List<String> statuses);
}