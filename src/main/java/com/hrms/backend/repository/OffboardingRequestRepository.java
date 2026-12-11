package com.hrms.backend.repository;

import com.hrms.backend.entity.OffboardingRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OffboardingRequestRepository extends JpaRepository<OffboardingRequest, Long> {
    List<OffboardingRequest> findAllByOrderByCreatedAtDesc();
    List<OffboardingRequest> findByStatusIgnoreCaseOrderByCreatedAtDesc(String status);
    Optional<OffboardingRequest> findTopByEmployeeIdOrderByCreatedAtDesc(Long employeeId);
    boolean existsByEmployeeIdAndStatusNotIn(Long employeeId, List<String> terminalStatuses);
}