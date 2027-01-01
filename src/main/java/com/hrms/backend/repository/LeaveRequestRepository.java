package com.hrms.backend.repository;

import com.hrms.backend.entity.LeaveRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, Long> {
    List<LeaveRequest> findByEmployeeIdOrderByCreatedAtDesc(Long employeeId);
    List<LeaveRequest> findByStatusOrderByCreatedAtDesc(String status);
    List<LeaveRequest> findByEmployeeIdAndStatusAndStartDateGreaterThanEqualAndEndDateLessThanEqual(
            Long employeeId, String status, LocalDate startDate, LocalDate endDate);
    List<LeaveRequest> findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
            String status, LocalDate monthEnd, LocalDate monthStart);
    boolean existsByEmployeeId(Long employeeId);

    @Query("SELECT lr, e FROM LeaveRequest lr JOIN Employee e ON lr.employeeId = e.id " +
           "WHERE (:status IS NULL OR UPPER(lr.status) = UPPER(:status)) " +
           "ORDER BY lr.startDate ASC, lr.id DESC")
    List<Object[]> findLeavesWithEmployee(@Param("status") String status);
}