package com.hrms.backend.controller;

import com.hrms.backend.dto.TeamCalendarEntryDto;
import com.hrms.backend.service.TeamCalendarService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/team-calendar")
@CrossOrigin(originPatterns = "*")
public class TeamCalendarController {

    private final TeamCalendarService teamCalendarService;

    public TeamCalendarController(TeamCalendarService teamCalendarService) {
        this.teamCalendarService = teamCalendarService;
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<TeamCalendarEntryDto>> getTeamCalendar(
            @RequestParam(required = false) Long deptId,
            @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) Long teamId,
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false, defaultValue = "APPROVED") String status,
            Authentication auth) {
        Long effectiveDept = deptId != null ? deptId : departmentId;
        LocalDate effectiveStart = startDate != null ? startDate : from;
        LocalDate effectiveEnd = endDate != null ? endDate : to;
        return ResponseEntity.ok(teamCalendarService.getTeamCalendar(
                effectiveDept, teamId, projectId, month, effectiveStart, effectiveEnd, status, auth));
    }
}