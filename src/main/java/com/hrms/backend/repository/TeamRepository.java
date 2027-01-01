package com.hrms.backend.repository;

import com.hrms.backend.entity.Team;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TeamRepository extends JpaRepository<Team, Long> {
    List<Team> findAllByOrderByNameAsc();
    List<Team> findByDepartmentIdOrderByNameAsc(Long departmentId);
    List<Team> findByLeadEmployeeId(Long leadEmployeeId);
    boolean existsByNameIgnoreCase(String name);
    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);
}