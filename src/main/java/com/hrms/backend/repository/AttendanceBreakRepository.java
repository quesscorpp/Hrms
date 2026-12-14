package com.hrms.backend.repository;

import com.hrms.backend.entity.AttendanceBreak;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AttendanceBreakRepository extends JpaRepository<AttendanceBreak, Long> {
    Optional<AttendanceBreak> findFirstByAttendanceIdAndBreakEndIsNullOrderByBreakStartDesc(Long attendanceId);
    List<AttendanceBreak> findByAttendanceIdOrderByBreakStartAsc(Long attendanceId);
}