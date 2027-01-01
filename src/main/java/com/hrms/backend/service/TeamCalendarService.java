package com.hrms.backend.service;

import com.hrms.backend.controller.ManagerController;
import com.hrms.backend.dto.NamedRefDto;
import com.hrms.backend.dto.TeamCalendarEntryDto;
import com.hrms.backend.entity.Department;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.LeaveRequest;
import com.hrms.backend.entity.Project;
import com.hrms.backend.entity.Team;
import com.hrms.backend.entity.TeamMember;
import com.hrms.backend.repository.DepartmentRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.LeaveRequestRepository;
import com.hrms.backend.repository.ProjectRepository;
import com.hrms.backend.repository.TeamMemberRepository;
import com.hrms.backend.repository.TeamRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class TeamCalendarService {

    private final LeaveRequestRepository leaveRequestRepository;
    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final ProjectRepository projectRepository;

    public TeamCalendarService(LeaveRequestRepository leaveRequestRepository,
                               EmployeeRepository employeeRepository,
                               DepartmentRepository departmentRepository,
                               TeamRepository teamRepository,
                               TeamMemberRepository teamMemberRepository,
                               ProjectRepository projectRepository) {
        this.leaveRequestRepository = leaveRequestRepository;
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.teamRepository = teamRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.projectRepository = projectRepository;
    }

    @Transactional(readOnly = true)
    public List<TeamCalendarEntryDto> getTeamCalendar(Long deptId,
                                                      Long teamId,
                                                      Long projectId,
                                                      String month,
                                                      LocalDate startDate,
                                                      LocalDate endDate,
                                                      String status,
                                                      Authentication auth) {
        LocalDate rangeStart = startDate;
        LocalDate rangeEnd = endDate;
        if (month != null && !month.isBlank()) {
            try {
                YearMonth ym = YearMonth.parse(month.trim());
                if (rangeStart == null) rangeStart = ym.atDay(1);
                if (rangeEnd == null) rangeEnd = ym.atEndOfMonth();
            } catch (DateTimeParseException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "month must be in YYYY-MM format");
            }
        }

        String normalizedStatus = (status == null || status.isBlank()) ? "APPROVED" : status.trim().toUpperCase(Locale.ROOT);
        String queryStatus = "ALL".equals(normalizedStatus) ? null : normalizedStatus;

        // 1. Resolve RBAC visibility scope
        Set<Long> visibleEmpIds = resolveVisibleEmployeeIds(auth);

        // 2. Resolve optional deptId / teamId / projectId filter intersection
        Set<Long> filterMatchedIds = (deptId != null || teamId != null || projectId != null)
                ? resolveFilteredEmployeeIds(deptId, teamId, projectId)
                : null;

        if (visibleEmpIds != null && visibleEmpIds.isEmpty()) {
            return List.of();
        }
        if (filterMatchedIds != null && filterMatchedIds.isEmpty()) {
            return List.of();
        }

        // 3. JOIN LeaveRequest with Employee directly to guarantee real employee names (fixes 'Employee#7' bug)
        List<Object[]> joinedRows = leaveRequestRepository.findLeavesWithEmployee(queryStatus);
        if (joinedRows.isEmpty()) {
            return List.of();
        }

        // Preload team & project lookup maps for clean response enrichment
        List<Team> allTeams = teamRepository.findAllByOrderByNameAsc();
        Map<Long, Team> teamById = allTeams.stream().collect(Collectors.toMap(Team::getId, t -> t, (a, b) -> a));
        List<TeamMember> allMembers = teamMemberRepository.findAll();
        List<Project> allProjects = projectRepository.findAllByOrderByNameAsc();

        Map<Long, Set<Long>> teamIdsByEmployee = new HashMap<>();
        for (Team t : allTeams) {
            if (t.getLeadEmployeeId() != null) {
                teamIdsByEmployee.computeIfAbsent(t.getLeadEmployeeId(), k -> new LinkedHashSet<>()).add(t.getId());
            }
        }
        for (TeamMember tm : allMembers) {
            teamIdsByEmployee.computeIfAbsent(tm.getEmployeeId(), k -> new LinkedHashSet<>()).add(tm.getTeamId());
        }

        Map<Long, List<NamedRefDto>> projectsByTeam = new HashMap<>();
        for (Project p : allProjects) {
            projectsByTeam.computeIfAbsent(p.getTeamId(), k -> new ArrayList<>())
                    .add(new NamedRefDto(p.getId(), p.getName()));
        }

        final LocalDate finalStart = rangeStart;
        final LocalDate finalEnd = rangeEnd;

        List<TeamCalendarEntryDto> entries = new ArrayList<>();
        for (Object[] row : joinedRows) {
            LeaveRequest lr = (LeaveRequest) row[0];
            Employee emp = (Employee) row[1];
            Long empId = emp.getId();

            if (visibleEmpIds != null && !visibleEmpIds.contains(empId)) {
                continue;
            }
            if (filterMatchedIds != null && !filterMatchedIds.contains(empId)) {
                continue;
            }
            if (finalStart != null && lr.getEndDate() != null && lr.getEndDate().isBefore(finalStart)) {
                continue;
            }
            if (finalEnd != null && lr.getStartDate() != null && lr.getStartDate().isAfter(finalEnd)) {
                continue;
            }

            Set<Long> empTeamIds = teamIdsByEmployee.getOrDefault(empId, Set.of());
            List<NamedRefDto> empTeams = empTeamIds.stream()
                    .map(teamById::get)
                    .filter(Objects::nonNull)
                    .map(t -> new NamedRefDto(t.getId(), t.getName()))
                    .toList();

            List<NamedRefDto> empProjects = empTeamIds.stream()
                    .flatMap(tid -> projectsByTeam.getOrDefault(tid, List.of()).stream())
                    .distinct()
                    .toList();

            entries.add(new TeamCalendarEntryDto(
                    lr.getId(),
                    empId,
                    emp.getEmployeeCode(),
                    TeamProjectService.resolveEmployeeDisplayName(emp),
                    emp.getDepartment(),
                    emp.getDesignation(),
                    lr.getLeaveType(),
                    lr.getStartDate(),
                    lr.getEndDate(),
                    lr.getTotalDays(),
                    lr.getStatus(),
                    empTeams,
                    empProjects
            ));
        }

        return entries;
    }

    /**
     * Resolves employee IDs matching the intersection of any provided filters (deptId, teamId, projectId).
     */
    @Transactional(readOnly = true)
    public Set<Long> resolveFilteredEmployeeIds(Long deptId, Long teamId, Long projectId) {
        Set<Long> accumulator = null;

        if (deptId != null) {
            Set<Long> deptEmpIds = resolveEmployeeIdsByDepartment(deptId);
            accumulator = intersect(accumulator, deptEmpIds);
        }

        if (teamId != null) {
            Set<Long> teamEmpIds = resolveEmployeeIdsByTeam(teamId);
            accumulator = intersect(accumulator, teamEmpIds);
        }

        if (projectId != null) {
            Set<Long> projEmpIds = projectRepository.findById(projectId)
                    .map(p -> resolveEmployeeIdsByTeam(p.getTeamId()))
                    .orElseGet(Set::of);
            accumulator = intersect(accumulator, projEmpIds);
        }

        return accumulator != null ? accumulator : Set.of();
    }

    /**
     * Returns all employee IDs belonging to teams led by (or containing) the authenticated manager.
     */
    @Transactional(readOnly = true)
    public Set<Long> getManagerTeamEmployeeIds(Authentication auth) {
        if (auth == null || auth.getName() == null || auth.getName().isBlank()) {
            return Set.of();
        }
        Optional<Employee> mgrOpt = employeeRepository.findFirstByEmailIgnoreCase(auth.getName().trim());
        if (mgrOpt.isEmpty()) {
            return Set.of();
        }
        Long mgrId = mgrOpt.get().getId();
        Set<Long> ownTeamIds = new HashSet<>();
        teamRepository.findByLeadEmployeeId(mgrId).forEach(t -> ownTeamIds.add(t.getId()));
        teamMemberRepository.findByEmployeeId(mgrId).forEach(tm -> ownTeamIds.add(tm.getTeamId()));
        if (ownTeamIds.isEmpty()) {
            return Set.of();
        }

        Set<Long> empIds = new HashSet<>();
        teamRepository.findAllById(ownTeamIds).forEach(t -> {
            if (t.getLeadEmployeeId() != null) empIds.add(t.getLeadEmployeeId());
        });
        teamMemberRepository.findByTeamIdIn(ownTeamIds).forEach(tm -> empIds.add(tm.getEmployeeId()));
        return empIds;
    }

    private Set<Long> resolveEmployeeIdsByDepartment(Long deptId) {
        Optional<Department> deptOpt = departmentRepository.findById(deptId);
        if (deptOpt.isEmpty()) {
            return Set.of();
        }
        String deptName = deptOpt.get().getName() != null ? deptOpt.get().getName().trim() : "";

        Set<Long> empIds = new HashSet<>();
        if (!deptName.isEmpty()) {
            for (Employee e : employeeRepository.findAll()) {
                if (e.getDepartment() != null && deptName.equalsIgnoreCase(e.getDepartment().trim())) {
                    empIds.add(e.getId());
                }
            }
        }

        // Also include employees belonging to any team linked to this departmentId
        List<Team> deptTeams = teamRepository.findByDepartmentIdOrderByNameAsc(deptId);
        if (!deptTeams.isEmpty()) {
            List<Long> deptTeamIds = deptTeams.stream().map(Team::getId).toList();
            deptTeams.stream().map(Team::getLeadEmployeeId).filter(Objects::nonNull).forEach(empIds::add);
            teamMemberRepository.findByTeamIdIn(deptTeamIds).forEach(tm -> empIds.add(tm.getEmployeeId()));
        }
        return empIds;
    }

    private Set<Long> resolveEmployeeIdsByTeam(Long teamId) {
        Optional<Team> teamOpt = teamRepository.findById(teamId);
        if (teamOpt.isEmpty()) {
            return Set.of();
        }
        Set<Long> empIds = new HashSet<>();
        if (teamOpt.get().getLeadEmployeeId() != null) {
            empIds.add(teamOpt.get().getLeadEmployeeId());
        }
        teamMemberRepository.findByTeamId(teamId).forEach(tm -> empIds.add(tm.getEmployeeId()));
        return empIds;
    }

    /**
     * Returns null when the caller has unrestricted admin visibility; otherwise returns the allowed employee ID set.
     */
    private Set<Long> resolveVisibleEmployeeIds(Authentication auth) {
        if (auth == null || hasAnyRole(auth, "ROLE_SUPER_ADMIN", "ROLE_HR_ADMIN", "ROLE_FINANCE_ADMIN")) {
            return null;
        }

        Optional<Employee> selfOpt = auth.getName() != null
                ? employeeRepository.findFirstByEmailIgnoreCase(auth.getName().trim())
                : Optional.empty();
        if (selfOpt.isEmpty()) {
            return Set.of();
        }

        Employee self = selfOpt.get();
        Set<Long> visible = new HashSet<>();
        visible.add(self.getId());
        visible.addAll(getManagerTeamEmployeeIds(auth));

        if (hasAnyRole(auth, "ROLE_MANAGER")) {
            String mgrEmail = normalize(self.getEmail());
            String mgrCode = normalize(self.getEmployeeCode());
            String mgrFullName = normalize(ManagerController.resolveFullName(self));
            employeeRepository.findAll().stream()
                    .filter(emp -> ManagerController.isDirectReport(emp, mgrEmail, mgrCode, mgrFullName))
                    .map(Employee::getId)
                    .forEach(visible::add);
        }

        return visible;
    }

    private Set<Long> intersect(Set<Long> current, Set<Long> next) {
        if (current == null) {
            return new HashSet<>(next);
        }
        current.retainAll(next);
        return current;
    }

    private boolean hasAnyRole(Authentication auth, String... roles) {
        if (auth == null || auth.getAuthorities() == null) return false;
        Set<String> set = Set.of(roles);
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(set::contains);
    }

    private String normalize(String val) {
        return val == null ? "" : val.trim().toLowerCase(Locale.ROOT);
    }
}