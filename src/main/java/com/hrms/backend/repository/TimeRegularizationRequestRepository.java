package com.hrms.backend.repository;

import com.hrms.backend.entity.TimeRegularizationRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface TimeRegularizationRequestRepository extends JpaRepository<TimeRegularizationRequest, Long> {
    List<TimeRegularizationRequest> findByEmployeeIdOrderByAttendanceDateDesc(Long employeeId);
    List<TimeRegularizationRequest> findByStatusIgnoreCaseOrderByCreatedAtDesc(String status);
    List<TimeRegularizationRequest> findAllByOrderByCreatedAtDesc();
    boolean existsByEmployeeIdAndAttendanceDateAndStatusIn(
            Long employeeId, LocalDate attendanceDate, List<String> statuses);
}