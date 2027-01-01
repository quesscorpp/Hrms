package com.hrms.backend.controller;

import com.hrms.backend.dto.TeamResponseDto;
import com.hrms.backend.service.TeamProjectService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/teams")
@CrossOrigin(originPatterns = "*")
public class TeamController {

    private final TeamProjectService teamProjectService;

    public TeamController(TeamProjectService teamProjectService) {
        this.teamProjectService = teamProjectService;
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<TeamResponseDto>> listTeams(
            @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) Long deptId,
            Authentication auth) {
        Long effectiveDept = deptId != null ? deptId : departmentId;
        return ResponseEntity.ok(teamProjectService.listTeams(effectiveDept, auth));
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<TeamResponseDto> getTeam(@PathVariable Long id, Authentication auth) {
        return ResponseEntity.ok(teamProjectService.getTeam(id, auth));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<TeamResponseDto> createTeam(@RequestBody Map<String, Object> body) {
        String name = asString(body.get("name"));
        Long departmentId = asLong(body.containsKey("departmentId") ? body.get("departmentId") : body.get("deptId"));
        Long leadEmployeeId = asLong(body.containsKey("leadEmployeeId") ? body.get("leadEmployeeId") : body.get("leadId"));
        String description = asString(body.get("description"));
        TeamResponseDto created = teamProjectService.createTeam(name, departmentId, leadEmployeeId, description);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<TeamResponseDto> updateTeam(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        String name = body.containsKey("name") ? asString(body.get("name")) : null;
        Long departmentId = asLong(body.containsKey("departmentId") ? body.get("departmentId") : body.get("deptId"));
        Long leadEmployeeId = asLong(body.containsKey("leadEmployeeId") ? body.get("leadEmployeeId") : body.get("leadId"));
        String description = body.containsKey("description") ? asString(body.get("description")) : null;
        return ResponseEntity.ok(teamProjectService.updateTeam(id, name, departmentId, leadEmployeeId, description));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> deleteTeam(@PathVariable Long id) {
        teamProjectService.deleteTeam(id);
        return ResponseEntity.ok(Map.of("message", "Team deleted successfully", "id", id));
    }

    @PostMapping("/{id}/members")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<TeamResponseDto> addMember(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long employeeId = asLong(body.get("employeeId"));
        return ResponseEntity.status(HttpStatus.CREATED).body(teamProjectService.addMember(id, employeeId));
    }

    @DeleteMapping("/{id}/members/{employeeId}")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<TeamResponseDto> removeMember(@PathVariable Long id, @PathVariable Long employeeId) {
        return ResponseEntity.ok(teamProjectService.removeMember(id, employeeId));
    }

    private String asString(Object val) {
        return val == null ? null : val.toString();
    }

    private Long asLong(Object val) {
        if (val == null) return null;
        if (val instanceof Number n) return n.longValue();
        String s = val.toString().trim();
        return s.isEmpty() ? null : Long.parseLong(s);
    }
}