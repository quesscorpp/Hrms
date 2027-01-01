package com.hrms.backend.service;

import com.hrms.backend.controller.ManagerController;
import com.hrms.backend.dto.NamedRefDto;
import com.hrms.backend.dto.ProjectResponseDto;
import com.hrms.backend.dto.TeamResponseDto;
import com.hrms.backend.entity.Department;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Project;
import com.hrms.backend.entity.Team;
import com.hrms.backend.entity.TeamMember;
import com.hrms.backend.repository.DepartmentRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.ProjectRepository;
import com.hrms.backend.repository.TeamMemberRepository;
import com.hrms.backend.repository.TeamRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class TeamProjectService {

    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final ProjectRepository projectRepository;
    private final DepartmentRepository departmentRepository;
    private final EmployeeRepository employeeRepository;

    public TeamProjectService(TeamRepository teamRepository,
                              TeamMemberRepository teamMemberRepository,
                              ProjectRepository projectRepository,
                              DepartmentRepository departmentRepository,
                              EmployeeRepository employeeRepository) {
        this.teamRepository = teamRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.projectRepository = projectRepository;
        this.departmentRepository = departmentRepository;
        this.employeeRepository = employeeRepository;
    }

    @Transactional(readOnly = true)
    public List<TeamResponseDto> listTeams(Long departmentId, Authentication auth) {
        List<Team> teams = (departmentId != null)
                ? teamRepository.findByDepartmentIdOrderByNameAsc(departmentId)
                : teamRepository.findAllByOrderByNameAsc();

        if (!isAdminViewer(auth)) {
            Set<Long> ownTeamIds = resolveOwnTeamIds(auth);
            teams = teams.stream()
                    .filter(t -> ownTeamIds.contains(t.getId()))
                    .toList();
        }
        return toTeamDtos(teams);
    }

    @Transactional(readOnly = true)
    public TeamResponseDto getTeam(Long id, Authentication auth) {
        Team team = teamRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Team not found: " + id));
        if (!isAdminViewer(auth) && !resolveOwnTeamIds(auth).contains(team.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied to team " + id);
        }
        return toTeamDtos(List.of(team)).get(0);
    }

    @Transactional
    public TeamResponseDto createTeam(String rawName, Long departmentId, Long leadEmployeeId, String description) {
        String name = normalizeRequiredName(rawName, "Team name is required");
        if (teamRepository.existsByNameIgnoreCase(name)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Team name already exists: " + name);
        }
        if (departmentId != null && !departmentRepository.existsById(departmentId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Department not found: " + departmentId);
        }
        if (leadEmployeeId != null && !employeeRepository.existsById(leadEmployeeId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lead employee not found: " + leadEmployeeId);
        }

        Team team = new Team();
        team.setName(name);
        team.setDepartmentId(departmentId);
        team.setLeadEmployeeId(leadEmployeeId);
        team.setDescription(description != null ? description.trim() : null);

        try {
            Team saved = teamRepository.saveAndFlush(team);
            return toTeamDtos(List.of(saved)).get(0);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Team name already exists: " + name);
        }
    }

    @Transactional
    public TeamResponseDto updateTeam(Long id, String rawName, Long departmentId, Long leadEmployeeId, String description) {
        Team team = teamRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Team not found: " + id));

        if (rawName != null) {
            String name = normalizeRequiredName(rawName, "Team name cannot be blank");
            if (teamRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Team name already exists: " + name);
            }
            team.setName(name);
        }
        if (departmentId != null) {
            if (!departmentRepository.existsById(departmentId)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Department not found: " + departmentId);
            }
            team.setDepartmentId(departmentId);
        }
        if (leadEmployeeId != null) {
            if (!employeeRepository.existsById(leadEmployeeId)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lead employee not found: " + leadEmployeeId);
            }
            team.setLeadEmployeeId(leadEmployeeId);
        }
        if (description != null) {
            team.setDescription(description.trim());
        }

        try {
            Team saved = teamRepository.saveAndFlush(team);
            return toTeamDtos(List.of(saved)).get(0);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Team name already exists");
        }
    }

    @Transactional
    public void deleteTeam(Long id) {
        Team team = teamRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Team not found: " + id));
        projectRepository.deleteByTeamId(team.getId());
        teamMemberRepository.deleteByTeamId(team.getId());
        teamRepository.delete(team);
    }

    @Transactional
    public TeamResponseDto addMember(Long teamId, Long employeeId) {
        if (employeeId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "employeeId is required");
        }
        Team team = teamRepository.findById(teamId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Team not found: " + teamId));
        if (!employeeRepository.existsById(employeeId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Employee not found: " + employeeId);
        }
        if (teamMemberRepository.existsByTeamIdAndEmployeeId(teamId, employeeId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Employee is already a member of this team");
        }
        try {
            teamMemberRepository.saveAndFlush(new TeamMember(teamId, employeeId));
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Employee is already a member of this team");
        }
        return toTeamDtos(List.of(team)).get(0);
    }

    @Transactional
    public TeamResponseDto removeMember(Long teamId, Long employeeId) {
        Team team = teamRepository.findById(teamId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Team not found: " + teamId));
        TeamMember member = teamMemberRepository.findByTeamIdAndEmployeeId(teamId, employeeId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Employee " + employeeId + " is not a member of team " + teamId));
        teamMemberRepository.delete(member);
        teamMemberRepository.flush();
        return toTeamDtos(List.of(team)).get(0);
    }

    @Transactional(readOnly = true)
    public List<ProjectResponseDto> listProjects(Long teamId, Long departmentId, Authentication auth) {
        List<Project> projects;
        if (teamId != null) {
            if (!isAdminViewer(auth) && !resolveOwnTeamIds(auth).contains(teamId)) {
                return List.of();
            }
            projects = projectRepository.findByTeamIdOrderByNameAsc(teamId);
        } else if (!isAdminViewer(auth)) {
            Set<Long> ownTeamIds = resolveOwnTeamIds(auth);
            if (ownTeamIds.isEmpty()) return List.of();
            projects = projectRepository.findByTeamIdInOrderByNameAsc(ownTeamIds);
        } else {
            projects = projectRepository.findAllByOrderByNameAsc();
        }

        List<ProjectResponseDto> dtos = toProjectDtos(projects);
        if (departmentId != null) {
            return dtos.stream()
                    .filter(p -> departmentId.equals(p.departmentId()))
                    .toList();
        }
        return dtos;
    }

    @Transactional(readOnly = true)
    public ProjectResponseDto getProject(Long id, Authentication auth) {
        Project project = projectRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found: " + id));
        if (!isAdminViewer(auth) && !resolveOwnTeamIds(auth).contains(project.getTeamId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied to project " + id);
        }
        return toProjectDtos(List.of(project)).get(0);
    }

    @Transactional
    public ProjectResponseDto createProject(String rawName, Long teamId, String code, String description, String status) {
        String name = normalizeRequiredName(rawName, "Project name is required");
        if (teamId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "teamId is required");
        }
        if (!teamRepository.existsById(teamId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Team not found: " + teamId);
        }
        if (projectRepository.existsByTeamIdAndNameIgnoreCase(teamId, name)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Project name already exists in this team: " + name);
        }

        Project project = new Project();
        project.setName(name);
        project.setTeamId(teamId);
        project.setCode(code != null && !code.isBlank() ? code.trim().toUpperCase(Locale.ROOT) : null);
        project.setDescription(description != null ? description.trim() : null);
        project.setStatus(status != null && !status.isBlank() ? status.trim().toUpperCase(Locale.ROOT) : "ACTIVE");

        Project saved = projectRepository.saveAndFlush(project);
        return toProjectDtos(List.of(saved)).get(0);
    }

    @Transactional
    public ProjectResponseDto updateProject(Long id, String rawName, Long teamId, String code, String description, String status) {
        Project project = projectRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found: " + id));

        Long targetTeamId = teamId != null ? teamId : project.getTeamId();
        if (teamId != null && !teamRepository.existsById(teamId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Team not found: " + teamId);
        }

        String targetName = rawName != null ? normalizeRequiredName(rawName, "Project name cannot be blank") : project.getName();
        if (projectRepository.existsByTeamIdAndNameIgnoreCaseAndIdNot(targetTeamId, targetName, id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Project name already exists in this team: " + targetName);
        }

        project.setName(targetName);
        project.setTeamId(targetTeamId);
        if (code != null) {
            project.setCode(code.isBlank() ? null : code.trim().toUpperCase(Locale.ROOT));
        }
        if (description != null) {
            project.setDescription(description.trim());
        }
        if (status != null && !status.isBlank()) {
            project.setStatus(status.trim().toUpperCase(Locale.ROOT));
        }

        Project saved = projectRepository.saveAndFlush(project);
        return toProjectDtos(List.of(saved)).get(0);
    }

    @Transactional
    public void deleteProject(Long id) {
        Project project = projectRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found: " + id));
        projectRepository.delete(project);
    }

    public Set<Long> resolveOwnTeamIds(Authentication auth) {
        if (auth == null || auth.getName() == null || auth.getName().isBlank()) {
            return Set.of();
        }
        Optional<Employee> empOpt = employeeRepository.findFirstByEmailIgnoreCase(auth.getName().trim());
        if (empOpt.isEmpty()) {
            return Set.of();
        }
        Long empId = empOpt.get().getId();
        Set<Long> ids = new HashSet<>();
        teamRepository.findByLeadEmployeeId(empId).forEach(t -> ids.add(t.getId()));
        teamMemberRepository.findByEmployeeId(empId).forEach(tm -> ids.add(tm.getTeamId()));
        return ids;
    }

    public static String resolveEmployeeDisplayName(Employee emp) {
        if (emp == null) return "";
        String full = ManagerController.resolveFullName(emp);
        if (!full.isBlank()) return full;
        if (emp.getEmail() != null && !emp.getEmail().isBlank()) return emp.getEmail().trim();
        if (emp.getEmployeeCode() != null && !emp.getEmployeeCode().isBlank()) return emp.getEmployeeCode().trim();
        return "";
    }

    private List<TeamResponseDto> toTeamDtos(List<Team> teams) {
        if (teams.isEmpty()) return List.of();

        List<Long> teamIds = teams.stream().map(Team::getId).toList();
        List<TeamMember> allMembers = teamMemberRepository.findByTeamIdIn(teamIds);
        List<Project> allProjects = projectRepository.findByTeamIdInOrderByNameAsc(teamIds);

        Set<Long> deptIds = teams.stream().map(Team::getDepartmentId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Department> deptMap = deptIds.isEmpty() ? Map.of()
                : departmentRepository.findAllById(deptIds).stream()
                    .collect(Collectors.toMap(Department::getId, Function.identity(), (a, b) -> a));

        Set<Long> empIds = new HashSet<>();
        teams.stream().map(Team::getLeadEmployeeId).filter(Objects::nonNull).forEach(empIds::add);
        allMembers.stream().map(TeamMember::getEmployeeId).filter(Objects::nonNull).forEach(empIds::add);

        Map<Long, Employee> empMap = empIds.isEmpty() ? Map.of()
                : employeeRepository.findAllById(empIds).stream()
                    .collect(Collectors.toMap(Employee::getId, Function.identity(), (a, b) -> a));

        Map<Long, List<TeamMember>> membersByTeam = allMembers.stream()
                .collect(Collectors.groupingBy(TeamMember::getTeamId));
        Map<Long, List<Project>> projectsByTeam = allProjects.stream()
                .collect(Collectors.groupingBy(Project::getTeamId));

        List<TeamResponseDto> result = new ArrayList<>(teams.size());
        for (Team t : teams) {
            Department dept = t.getDepartmentId() != null ? deptMap.get(t.getDepartmentId()) : null;
            Employee leadEmp = t.getLeadEmployeeId() != null ? empMap.get(t.getLeadEmployeeId()) : null;
            NamedRefDto leadRef = leadEmp != null
                    ? new NamedRefDto(leadEmp.getId(), resolveEmployeeDisplayName(leadEmp))
                    : null;

            List<NamedRefDto> memberRefs = membersByTeam.getOrDefault(t.getId(), List.of()).stream()
                    .map(tm -> empMap.get(tm.getEmployeeId()))
                    .filter(Objects::nonNull)
                    .map(e -> new NamedRefDto(e.getId(), resolveEmployeeDisplayName(e)))
                    .sorted(Comparator.comparing(NamedRefDto::name, String.CASE_INSENSITIVE_ORDER))
                    .toList();

            List<NamedRefDto> projectRefs = projectsByTeam.getOrDefault(t.getId(), List.of()).stream()
                    .map(p -> new NamedRefDto(p.getId(), p.getName()))
                    .toList();

            result.add(new TeamResponseDto(
                    t.getId(),
                    t.getName(),
                    t.getDescription(),
                    t.getDepartmentId(),
                    dept != null ? dept.getName() : null,
                    t.getLeadEmployeeId(),
                    leadRef,
                    memberRefs,
                    projectRefs
            ));
        }
        return result;
    }

    private List<ProjectResponseDto> toProjectDtos(List<Project> projects) {
        if (projects.isEmpty()) return List.of();

        Set<Long> teamIds = projects.stream().map(Project::getTeamId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Team> teamMap = teamIds.isEmpty() ? Map.of()
                : teamRepository.findAllById(teamIds).stream()
                    .collect(Collectors.toMap(Team::getId, Function.identity(), (a, b) -> a));

        Set<Long> deptIds = teamMap.values().stream()
                .map(Team::getDepartmentId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Department> deptMap = deptIds.isEmpty() ? Map.of()
                : departmentRepository.findAllById(deptIds).stream()
                    .collect(Collectors.toMap(Department::getId, Function.identity(), (a, b) -> a));

        List<ProjectResponseDto> result = new ArrayList<>(projects.size());
        for (Project p : projects) {
            Team team = teamMap.get(p.getTeamId());
            Long deptId = team != null ? team.getDepartmentId() : null;
            Department dept = deptId != null ? deptMap.get(deptId) : null;
            result.add(new ProjectResponseDto(
                    p.getId(),
                    p.getName(),
                    p.getCode(),
                    p.getDescription(),
                    p.getStatus(),
                    p.getTeamId(),
                    team != null ? team.getName() : null,
                    deptId,
                    dept != null ? dept.getName() : null
            ));
        }
        return result;
    }

    private boolean isAdminViewer(Authentication auth) {
        if (auth == null || auth.getAuthorities() == null) return false;
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(r -> "ROLE_SUPER_ADMIN".equals(r) || "ROLE_HR_ADMIN".equals(r) || "ROLE_FINANCE_ADMIN".equals(r));
    }

    private String normalizeRequiredName(String raw, String message) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
        return raw.trim();
    }
}