package com.hrms.backend.repository;

import com.hrms.backend.entity.LeaveBalance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface LeaveBalanceRepository extends JpaRepository<LeaveBalance, Long> {
    List<LeaveBalance> findByEmployeeIdAndYear(Long employeeId, Integer year);
    Optional<LeaveBalance> findByEmployeeIdAndLeaveTypeIgnoreCaseAndYear(Long employeeId, String leaveType, Integer year);
    boolean existsByLeaveTypeIgnoreCase(String leaveType);
    void deleteByEmployeeId(Long employeeId);
}