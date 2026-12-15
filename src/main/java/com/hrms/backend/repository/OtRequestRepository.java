package com.hrms.backend.repository;

import com.hrms.backend.entity.OtRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface OtRequestRepository extends JpaRepository<OtRequest, Long> {

    List<OtRequest> findByEmployee_IdAndOtDateBetween(Long employeeId, LocalDate start, LocalDate end);

    List<OtRequest> findByEmployee_IdAndStatusAndOtDateBetween(
            Long employeeId, String status, LocalDate start, LocalDate end);

    List<OtRequest> findByEmployee_IdAndStatusIgnoreCaseAndOtDateBetween(
            Long employeeId, String status, LocalDate startDate, LocalDate endDate);

    List<OtRequest> findByEmployee_IdOrderByOtDateDesc(Long employeeId);

    List<OtRequest> findByStatusAndOtDateBetween(String status, LocalDate start, LocalDate end);

    List<OtRequest> findByStatusOrderByCreatedAtDesc(String status);

    List<OtRequest> findByStatusIgnoreCaseOrderByCreatedAtDesc(String status);

    List<OtRequest> findAllByOrderByCreatedAtDesc();

    boolean existsByEmployee_IdAndOtDateAndStatusIn(
            Long employeeId, LocalDate otDate, List<String> statuses);
}