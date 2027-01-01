package com.hrms.backend.repository;

import com.hrms.backend.entity.TeamMember;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TeamMemberRepository extends JpaRepository<TeamMember, Long> {
    List<TeamMember> findByTeamId(Long teamId);
    List<TeamMember> findByTeamIdIn(Collection<Long> teamIds);
    List<TeamMember> findByEmployeeId(Long employeeId);
    boolean existsByTeamIdAndEmployeeId(Long teamId, Long employeeId);
    Optional<TeamMember> findByTeamIdAndEmployeeId(Long teamId, Long employeeId);
    void deleteByTeamId(Long teamId);
}