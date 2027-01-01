package com.hrms.backend.controller;

import com.hrms.backend.dto.ProjectResponseDto;
import com.hrms.backend.service.TeamProjectService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/projects")
@CrossOrigin(originPatterns = "*")
public class ProjectController {

    private final TeamProjectService teamProjectService;

    public ProjectController(TeamProjectService teamProjectService) {
        this.teamProjectService = teamProjectService;
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<ProjectResponseDto>> listProjects(
            @RequestParam(required = false) Long teamId,
            @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) Long deptId,
            Authentication auth) {
        Long effectiveDept = deptId != null ? deptId : departmentId;
        return ResponseEntity.ok(teamProjectService.listProjects(teamId, effectiveDept, auth));
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ProjectResponseDto> getProject(@PathVariable Long id, Authentication auth) {
        return ResponseEntity.ok(teamProjectService.getProject(id, auth));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<ProjectResponseDto> createProject(@RequestBody Map<String, Object> body) {
        String name = asString(body.get("name"));
        Long teamId = asLong(body.get("teamId"));
        String code = asString(body.get("code"));
        String description = asString(body.get("description"));
        String status = asString(body.get("status"));
        ProjectResponseDto created = teamProjectService.createProject(name, teamId, code, description, status);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<ProjectResponseDto> updateProject(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        String name = body.containsKey("name") ? asString(body.get("name")) : null;
        Long teamId = asLong(body.get("teamId"));
        String code = body.containsKey("code") ? asString(body.get("code")) : null;
        String description = body.containsKey("description") ? asString(body.get("description")) : null;
        String status = body.containsKey("status") ? asString(body.get("status")) : null;
        return ResponseEntity.ok(teamProjectService.updateProject(id, name, teamId, code, description, status));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> deleteProject(@PathVariable Long id) {
        teamProjectService.deleteProject(id);
        return ResponseEntity.ok(Map.of("message", "Project deleted successfully", "id", id));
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