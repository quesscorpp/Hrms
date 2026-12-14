package com.hrms.backend.repository;

import com.hrms.backend.entity.OtRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface OtRequestRepository extends JpaRepository<OtRequest, Long> {
    List<OtRequest> findByEmployeeIdAndOtDateBetween(Long employeeId, LocalDate start, LocalDate end);
    List<OtRequest> findByEmployeeIdAndStatusAndOtDateBetween(Long employeeId, String status, LocalDate start, LocalDate end);
    List<OtRequest> findByStatusOrderByCreatedAtDesc(String status);
}