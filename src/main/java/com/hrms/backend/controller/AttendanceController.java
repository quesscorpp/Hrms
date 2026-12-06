package com.hrms.backend.controller;

import com.hrms.backend.dto.DailyAttendanceResponse;
import com.hrms.backend.entity.Attendance;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.repository.AttendanceRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.service.AttendanceAggregationService;
import com.hrms.backend.service.AttendanceCalculationService;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/attendance")
@CrossOrigin(originPatterns = "*")
public class AttendanceController {

    private final AttendanceRepository attendanceRepository;
    private final EmployeeRepository employeeRepository;
    private final AttendanceCalculationService calculationService;
    private final AttendanceAggregationService attendanceAggregationService;
    private final StringRedisTemplate redisTemplate;

    public AttendanceController(AttendanceRepository attendanceRepository,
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
        String empName = att.getEmployee().getFirstName() + " " + att.getEmployee().getLastName();
        String deptName = att.getEmployee().getDepartment() != null ? att.getEmployee().getDepartment() : "General";

        return new DailyAttendanceResponse(
                att.getId(),
                att.getEmployee().getId(),
                empName,
                deptName,
                att.getAttendanceDate(),
                att.getCheckInTime(),
                att.getCheckOutTime(),
                att.getWorkingMinutes(),
                att.getStatus(),
                att.getIsLate(),
                att.getIsEarlyExit()
        );
    }

    @GetMapping("/today/{employeeId}")
    public ResponseEntity<?> getTodayStatus(@PathVariable Long employeeId) {
        LocalDate today = LocalDate.now();
        return attendanceRepository.findByEmployeeIdAndAttendanceDate(employeeId, today)
                .map(att -> ResponseEntity.ok(Map.of(
                        "checkedIn", att.getCheckInTime() != null,
                        "checkedOut", att.getCheckOutTime() != null,
                        "checkInTime", att.getCheckInTime() != null ? att.getCheckInTime().toString() : "",
                        "checkOutTime", att.getCheckOutTime() != null ? att.getCheckOutTime().toString() : "",
                        "status", att.getStatus()
                )))
                .orElseGet(() -> ResponseEntity.ok(Map.of(
                        "checkedIn", false,
                        "checkedOut", false,
                        "status", "NOT_CHECKED_IN"
                )));
    }

    @PostMapping("/check-in")
    public ResponseEntity<?> checkIn(@RequestBody Map<String, Long> payload) {
        Long employeeId = payload.get("employeeId");
        if (employeeId == null) {
            return ResponseEntity.badRequest().body(Map.of("message", "employeeId is required"));
        }

        Employee emp = employeeRepository.findById(employeeId).orElse(null);
        if (emp == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", "Employee not found"));
        }

        LocalDate today = LocalDate.now();
        if (attendanceRepository.findByEmployeeIdAndAttendanceDate(employeeId, today).isPresent()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Already checked in today"));
        }

        LocalTime now = LocalTime.now().withNano(0);
        Attendance attendance = new Attendance();
        attendance.setEmployee(emp);
        attendance.setShift(emp.getShift());
        attendance.setAttendanceDate(today);
        attendance.setCheckInTime(now);

        calculationService.calculateAttendanceMetrics(attendance, emp.getShift());
        Attendance saved = attendanceRepository.save(attendance);

        try {
            String redisKey = "attendance:checkin:EMP" + String.format("%03d", employeeId);
            redisTemplate.opsForValue().set(redisKey, now.toString(), Duration.ofHours(24));
        } catch (Exception ignored) {
            // Prevents API failure if Redis is unreachable locally
        }

        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "message", "Clocked in successfully at " + now,
                "checkInTime", now.toString(),
                "status", saved.getStatus()
        ));
    }

    @PostMapping("/check-out")
    public ResponseEntity<?> checkOut(@RequestBody Map<String, Long> payload) {
        Long employeeId = payload.get("employeeId");
        if (employeeId == null) {
            return ResponseEntity.badRequest().body(Map.of("message", "employeeId is required"));
        }

        LocalDate today = LocalDate.now();
        Attendance attendance = attendanceRepository.findByEmployeeIdAndAttendanceDate(employeeId, today)
                .orElse(null);

        if (attendance == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Cannot clock out without clocking in first"));
        }
        if (attendance.getCheckOutTime() != null) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Already clocked out today"));
        }

        LocalTime now = LocalTime.now().withNano(0);
        attendance.setCheckOutTime(now);
        calculationService.calculateAttendanceMetrics(attendance, attendance.getShift());
        Attendance saved = attendanceRepository.save(attendance);

        return ResponseEntity.ok(Map.of(
                "message", "Clocked out successfully at " + now,
                "checkOutTime", now.toString(),
                "workingMinutes", saved.getWorkingMinutes(),
                "status", saved.getStatus()
        ));
    }

    @GetMapping("/daily/{date}")
    public ResponseEntity<List<DailyAttendanceResponse>> getDailyAttendance(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {

        List<Attendance> records = attendanceRepository.findByAttendanceDate(date);
        List<DailyAttendanceResponse> response = records.stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());

        return ResponseEntity.ok(response);
    }

    @GetMapping("/history")
    public ResponseEntity<List<DailyAttendanceResponse>> getAttendanceHistory(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) String status) {

        LocalDate start = (startDate != null) ? startDate : LocalDate.now().withDayOfMonth(1);
        LocalDate end = (endDate != null) ? endDate : LocalDate.now();

        List<Attendance> records = attendanceRepository.findByAttendanceDateBetween(start, end);

        List<DailyAttendanceResponse> filtered = records.stream()
                .map(this::mapToResponse)
                .filter(dto -> department == null || department.isEmpty() || dto.getDepartmentName().equalsIgnoreCase(department))
                .filter(dto -> status == null || status.isEmpty() || dto.getStatus().equalsIgnoreCase(status))
                .collect(Collectors.toList());

        return ResponseEntity.ok(filtered);
    }

    // N-41: Manual trigger for daily attendance aggregation job
    @PostMapping("/aggregate")
    public ResponseEntity<?> triggerDailyAggregation(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(attendanceAggregationService.aggregateForDate(date));
    }
}