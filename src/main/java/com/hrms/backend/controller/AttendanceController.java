package com.hrms.backend.controller;

import com.hrms.backend.dto.CheckInRequest;
import com.hrms.backend.dto.DailyAttendanceResponse;
import com.hrms.backend.entity.Attendance;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.repository.AttendanceRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.service.AttendanceAggregationService;
import com.hrms.backend.service.AttendanceCalculationService;

import jakarta.validation.Valid;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Tag(name = "Attendance", description = "Employee check-in, check-out, history, and daily attendance aggregation APIs")
@RestController
@RequestMapping("/api/v1/attendance")
@CrossOrigin(originPatterns = "*")
public class AttendanceController {

    private final AttendanceRepository attendanceRepository;
    private final EmployeeRepository employeeRepository;
    private final AttendanceCalculationService calculationService;
    private final AttendanceAggregationService attendanceAggregationService;
    private final StringRedisTemplate redisTemplate;

    public AttendanceController(
            AttendanceRepository attendanceRepository,
            EmployeeRepository employeeRepository,
            AttendanceCalculationService calculationService,
            AttendanceAggregationService attendanceAggregationService,
            StringRedisTemplate redisTemplate) {

        this.attendanceRepository = attendanceRepository;
        this.employeeRepository = employeeRepository;
        this.calculationService = calculationService;
        this.attendanceAggregationService = attendanceAggregationService;
        this.redisTemplate = redisTemplate;
    }

    private DailyAttendanceResponse mapToResponse(Attendance att) {

        Employee emp = att.getEmployee();
        String empName = ManagerController.resolveFullName(emp);
        String deptName = emp.getDepartment() != null
                ? emp.getDepartment()
                : "General";

        return new DailyAttendanceResponse(
                att.getId(),
                emp.getId(),
                emp.getEmployeeCode(),
                empName,
                deptName,
                att.getAttendanceDate(),
                att.getCheckInTime(),
                att.getCheckOutTime(),
                att.getWorkingMinutes(),
                att.getStatus(),
                att.getIsLate(),
                att.getLateMinutes(),
                att.getIsEarlyExit()
        );
    }

    private boolean isPrivilegedViewer(Authentication auth) {
        if (auth == null) return false;
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(r -> r.equals("ROLE_HR_ADMIN")
                        || r.equals("ROLE_SUPER_ADMIN")
                        || r.equals("ROLE_MANAGER")
                        || r.equals("ROLE_FINANCE_ADMIN"));
    }

    private boolean isAdminOrFinanceViewer(Authentication auth) {
        if (auth == null) return false;
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(r -> r.equals("ROLE_HR_ADMIN")
                        || r.equals("ROLE_SUPER_ADMIN")
                        || r.equals("ROLE_FINANCE_ADMIN"));
    }

    private boolean isManagerRole(Authentication auth) {
        if (auth == null) return false;
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch("ROLE_MANAGER"::equals);
    }

    @Operation(
            summary = "Get today's attendance status",
            description = "Retrieves today's check-in, check-out, working minutes, and late status for an employee"
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Today's attendance status retrieved",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = "{\"checkedIn\":true,\"checkedOut\":false,\"checkInTime\":\"09:05:00\",\"checkOutTime\":null,\"status\":\"INCOMPLETE\",\"workingMinutes\":0,\"lateMinutes\":0}")
                    )
            )
    })
    @GetMapping("/today/{employeeId}")
    public ResponseEntity<?> getTodayStatus(
            @Parameter(description = "Employee ID", example = "1") @PathVariable Long employeeId) {

        LocalDate today = LocalDate.now();

        Optional<Attendance> attOpt =
                attendanceRepository.findByEmployeeIdAndAttendanceDate(
                        employeeId, today);

        Map<String, Object> body = new LinkedHashMap<>();

        if (attOpt.isPresent()) {

            Attendance att = attOpt.get();

            body.put("checkedIn", att.getCheckInTime() != null);
            body.put("checkedOut", att.getCheckOutTime() != null);
            body.put("checkInTime",
                    att.getCheckInTime() != null
                            ? att.getCheckInTime().toString()
                            : null);
            body.put("checkOutTime",
                    att.getCheckOutTime() != null
                            ? att.getCheckOutTime().toString()
                            : null);
            body.put("status", att.getStatus());
            body.put("workingMinutes",
                    att.getWorkingMinutes() != null
                            ? att.getWorkingMinutes()
                            : 0L);
            body.put("lateMinutes",
                    att.getLateMinutes() != null
                            ? att.getLateMinutes()
                            : 0L);

        } else {

            body.put("checkedIn", false);
            body.put("checkedOut", false);
            body.put("checkInTime", null);
            body.put("checkOutTime", null);
            body.put("status", "NOT_CHECKED_IN");
            body.put("workingMinutes", 0L);
        }

        return ResponseEntity.ok(body);
    }

    @Operation(
            summary = "Employee check-in",
            description = "Records an employee's attendance check-in with validated GPS coordinates, Wi-Fi SSID, and device ID"
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "201",
                    description = "Clocked in successfully",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = "{\"message\":\"Clocked in successfully at 09:05:00\",\"checkInTime\":\"09:05:00\",\"status\":\"INCOMPLETE\",\"lateMinutes\":0}")
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Invalid GPS/Wi-Fi payload, missing employeeId, or employee already checked in today",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = "{\"message\":\"Validation failed\",\"errors\":{\"latitude\":[\"Invalid GPS latitude: must be a valid number between -90.0 and 90.0\"]}}")
                    )
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "Employee not found",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = "{\"message\":\"Employee not found\",\"errors\":{}}")
                    )
            )
    })
    @PostMapping("/check-in")
    public ResponseEntity<?> checkIn(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "Employee check-in payload",
                    required = true,
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = CheckInRequest.class),
                            examples = @ExampleObject(value = "{\"employeeId\":1,\"latitude\":17.4486,\"longitude\":78.3908,\"wifiSsid\":\"QuessCorp-Office-5G\",\"deviceId\":\"DEV-001\"}")
                    )
            )
            @Valid @RequestBody CheckInRequest payload) {

        Long employeeId = payload.getEmployeeId();

        Employee emp = employeeRepository.findById(employeeId).orElse(null);

        if (emp == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of(
                            "message", "Employee not found for id: " + employeeId,
                            "errors", Map.of()
                    ));
        }

        LocalDate today = LocalDate.now();

        Optional<Attendance> existing =
                attendanceRepository.findByEmployeeIdAndAttendanceDate(
                        employeeId, today);

        if (existing.isPresent()
                && existing.get().getCheckInTime() != null) {

            return ResponseEntity.badRequest()
                    .body(Map.of(
                            "message", "Already checked in today",
                            "errors", Map.of()
                    ));
        }

        LocalTime now = LocalTime.now().withNano(0);

        Attendance attendance = existing.orElseGet(Attendance::new);

        attendance.setEmployee(emp);
        attendance.setShift(emp.getShift());
        attendance.setAttendanceDate(today);
        attendance.setCheckInTime(now);
        attendance.setLatitude(payload.getLatitude());
        attendance.setLongitude(payload.getLongitude());
        attendance.setWifiSsid(payload.getWifiSsid());
        attendance.setDeviceId(payload.getDeviceId());

        calculationService.calculateAttendanceMetrics(
                attendance, emp.getShift());

        Attendance saved = attendanceRepository.save(attendance);

        try {
            String redisKey =
                    "attendance:checkin:EMP" + String.format("%03d", employeeId);

            redisTemplate.opsForValue().set(
                    redisKey,
                    now.toString(),
                    Duration.ofHours(24)
            );
        } catch (Exception ignored) {
            // Prevents API failure if Redis is unreachable locally
        }

        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "message", "Clocked in successfully at " + now,
                "checkInTime", now.toString(),
                "status", saved.getStatus(),
                "lateMinutes", saved.getLateMinutes() != null
                        ? saved.getLateMinutes()
                        : 0L
        ));
    }

    @Operation(
            summary = "Employee check-out",
            description = "Records an employee's attendance check-out and calculates net working minutes and final status"
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Clocked out successfully",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = "{\"message\":\"Clocked out successfully at 18:05:00\",\"checkOutTime\":\"18:05:00\",\"workingMinutes\":480,\"status\":\"PRESENT\",\"lateMinutes\":0}")
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Missing employeeId, not checked in yet, or already clocked out today",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = "{\"message\":\"Cannot clock out without clocking in first\",\"errors\":{}}")
                    )
            )
    })
    @PostMapping("/check-out")
    public ResponseEntity<?> checkOut(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "Employee check-out payload",
                    required = true,
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = "{\"employeeId\":1}")
                    )
            )
            @RequestBody Map<String, Long> payload) {

        Long employeeId = payload.get("employeeId");

        if (employeeId == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of(
                            "message", "employeeId is required",
                            "errors", Map.of()
                    ));
        }

        LocalDate today = LocalDate.now();

        Attendance attendance =
                attendanceRepository.findByEmployeeIdAndAttendanceDate(
                        employeeId, today)
                        .orElse(null);

        if (attendance == null
                || attendance.getCheckInTime() == null) {

            return ResponseEntity.badRequest()
                    .body(Map.of(
                            "message",
                            "Cannot clock out without clocking in first",
                            "errors",
                            Map.of()
                    ));
        }

        if (attendance.getCheckOutTime() != null) {

            return ResponseEntity.badRequest()
                    .body(Map.of(
                            "message", "Already clocked out today",
                            "errors", Map.of()
                    ));
        }

        LocalTime now = LocalTime.now().withNano(0);

        attendance.setCheckOutTime(now);

        calculationService.calculateAttendanceMetrics(
                attendance, attendance.getShift());

        Attendance saved = attendanceRepository.save(attendance);

        return ResponseEntity.ok(Map.of(
                "message", "Clocked out successfully at " + now,
                "checkOutTime", now.toString(),
                "workingMinutes",
                saved.getWorkingMinutes() != null
                        ? saved.getWorkingMinutes()
                        : 0L,
                "status", saved.getStatus(),
                "lateMinutes",
                saved.getLateMinutes() != null
                        ? saved.getLateMinutes()
                        : 0L
        ));
    }

    @Operation(
            summary = "Get daily attendance",
            description = "Retrieves daily attendance records for a specific date scoped by viewer role"
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Daily attendance records retrieved",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = DailyAttendanceResponse.class))
            )
    })
    @GetMapping("/daily/{date}")
    public ResponseEntity<List<DailyAttendanceResponse>> getDailyAttendance(
            @Parameter(description = "Attendance date (YYYY-MM-DD)", example = "2026-12-10")
            @PathVariable
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate date,
            Authentication auth) {

        List<Attendance> records =
                attendanceRepository.findByAttendanceDate(date);

        records = restrictRecordsForViewer(records, auth);

        List<DailyAttendanceResponse> response = records.stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());

        return ResponseEntity.ok(response);
    }

    @Operation(
            summary = "Get attendance history",
            description = "Retrieves attendance history filtered by date range, department, and status"
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Filtered attendance history retrieved",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = DailyAttendanceResponse.class))
            )
    })
    @GetMapping("/history")
    public ResponseEntity<List<DailyAttendanceResponse>> getAttendanceHistory(
            @Parameter(description = "Start date (YYYY-MM-DD)", example = "2026-12-01")
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate startDate,

            @Parameter(description = "End date (YYYY-MM-DD)", example = "2026-12-10")
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate endDate,

            @Parameter(description = "Department filter", example = "Engineering")
            @RequestParam(required = false)
            String department,

            @Parameter(description = "Status filter (PRESENT, LATE, HALF_DAY, ABSENT, LEAVE, HOLIDAY)", example = "PRESENT")
            @RequestParam(required = false)
            String status,

            Authentication auth) {

        LocalDate start = (startDate != null)
                ? startDate
                : LocalDate.now().withDayOfMonth(1);

        LocalDate end = (endDate != null)
                ? endDate
                : LocalDate.now();

        List<Attendance> records =
                attendanceRepository.findByAttendanceDateBetween(start, end);

        records = restrictRecordsForViewer(records, auth);

        List<DailyAttendanceResponse> filtered = records.stream()
                .map(this::mapToResponse)
                .filter(dto -> department == null
                        || department.isEmpty()
                        || dto.getDepartmentName().equalsIgnoreCase(department))
                .filter(dto -> status == null
                        || status.isEmpty()
                        || dto.getStatus().equalsIgnoreCase(status))
                .collect(Collectors.toList());

        return ResponseEntity.ok(filtered);
    }

    @Operation(
            summary = "Trigger daily attendance aggregation",
            description = "Finalizes daily attendance statuses (PRESENT, LATE, ABSENT, LEAVE, HOLIDAY, WEEKLY_OFF) for the specified date"
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Daily attendance aggregation completed",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = "{\"date\":\"2026-12-10\",\"totalActiveEmployees\":10,\"present\":8,\"late\":1,\"halfDay\":0,\"incomplete\":0,\"absent\":1,\"leave\":0,\"holiday\":0,\"weeklyOff\":0,\"skippedNonWorking\":0}")
                    )
            ),
            @ApiResponse(responseCode = "403", description = "Access denied (requires HR_ADMIN or SUPER_ADMIN)")
    })
    @PostMapping("/aggregate")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> triggerDailyAggregation(
            @Parameter(description = "Target date (defaults to today if omitted)", example = "2026-12-10")
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate date) {

        return ResponseEntity.ok(
                attendanceAggregationService.aggregateForDate(date));
    }

    @Operation(
            summary = "Trigger attendance aggregation by date",
            description = "Finalizes daily attendance statuses for the date supplied in the URL path"
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Daily attendance aggregation completed",
                    content = @Content(
                            mediaType = "application/json",
                            examples = @ExampleObject(value = "{\"date\":\"2026-12-10\",\"totalActiveEmployees\":10,\"present\":8,\"late\":1,\"halfDay\":0,\"incomplete\":0,\"absent\":1,\"leave\":0,\"holiday\":0,\"weeklyOff\":0,\"skippedNonWorking\":0}")
                    )
            ),
            @ApiResponse(responseCode = "403", description = "Access denied (requires HR_ADMIN or SUPER_ADMIN)")
    })
    @PostMapping("/aggregate/{date}")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> triggerDailyAggregationByPath(
            @Parameter(description = "Target date (YYYY-MM-DD)", example = "2026-12-10")
            @PathVariable
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate date) {

        return ResponseEntity.ok(
                attendanceAggregationService.aggregateForDate(date));
    }

    private List<Attendance> restrictRecordsForViewer(
            List<Attendance> records,
            Authentication auth) {

        if (auth == null || isAdminOrFinanceViewer(auth)) {
            return records;
        }

        if (isManagerRole(auth)) {
            Optional<Employee> managerOpt =
                    employeeRepository.findFirstByEmailIgnoreCase(
                            auth.getName());

            if (managerOpt.isEmpty()) {
                return List.of();
            }

            Employee mgr = managerOpt.get();

            String mgrEmail = mgr.getEmail() != null
                    ? mgr.getEmail().trim().toLowerCase(Locale.ROOT)
                    : "";

            String mgrCode = mgr.getEmployeeCode() != null
                    ? mgr.getEmployeeCode().trim().toLowerCase(Locale.ROOT)
                    : "";

            String mgrName =
                    ManagerController.resolveFullName(mgr)
                            .toLowerCase(Locale.ROOT);

            return records.stream()
                    .filter(a -> a.getEmployee() != null
                            && ManagerController.isDirectReport(
                                    a.getEmployee(),
                                    mgrEmail,
                                    mgrCode,
                                    mgrName))
                    .toList();
        }

        return restrictToSelfIfEmployee(records, auth);
    }

    private List<Attendance> restrictToSelfIfEmployee(
            List<Attendance> records,
            Authentication auth) {

        if (auth == null || isPrivilegedViewer(auth)) {
            return records;
        }

        Optional<Employee> self =
                employeeRepository.findFirstByEmailIgnoreCase(
                        auth.getName());

        if (self.isEmpty()) {
            return List.of();
        }

        Long selfId = self.get().getId();

        return records.stream()
                .filter(a -> a.getEmployee() != null
                        && selfId.equals(a.getEmployee().getId()))
                .toList();
    }
}