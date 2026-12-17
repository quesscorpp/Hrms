package com.hrms.backend.controller;

import com.hrms.backend.dto.CheckInRequest;
import com.hrms.backend.dto.DailyAttendanceResponse;
import com.hrms.backend.entity.Attendance;
import com.hrms.backend.entity.AttendanceBreak;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.exception.StrictWorkTimeException;
import com.hrms.backend.repository.AttendanceBreakRepository;
import com.hrms.backend.repository.AttendanceRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.service.AttendanceAggregationService;
import com.hrms.backend.service.AttendanceCalculationService;
import com.hrms.backend.service.GeofenceValidationService;
import com.hrms.backend.service.OvertimeService;
import com.hrms.backend.service.S3Service;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;

import jakarta.validation.Valid;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Tag(name = "Attendance", description = "Multi-factor check-in, break tracking, check-out, history, and daily aggregation APIs")
@RestController
@RequestMapping("/api/v1/attendance")
@CrossOrigin(originPatterns = "*")
public class AttendanceController {

    private final AttendanceRepository attendanceRepository;
    private final EmployeeRepository employeeRepository;
    private final AttendanceCalculationService calculationService;
    private final AttendanceAggregationService attendanceAggregationService;
    private final StringRedisTemplate redisTemplate;
    private final GeofenceValidationService geofenceValidationService;
    private final AttendanceBreakRepository attendanceBreakRepository;
    private final OvertimeService overtimeService;
    private final S3Service s3Service;

    @Autowired
    public AttendanceController(
            AttendanceRepository attendanceRepository,
            EmployeeRepository employeeRepository,
            AttendanceCalculationService calculationService,
            AttendanceAggregationService attendanceAggregationService,
            StringRedisTemplate redisTemplate,
            GeofenceValidationService geofenceValidationService,
            AttendanceBreakRepository attendanceBreakRepository,
            OvertimeService overtimeService,
            S3Service s3Service) {
        this.attendanceRepository = attendanceRepository;
        this.employeeRepository = employeeRepository;
        this.calculationService = calculationService;
        this.attendanceAggregationService = attendanceAggregationService;
        this.redisTemplate = redisTemplate;
        this.geofenceValidationService = geofenceValidationService;
        this.attendanceBreakRepository = attendanceBreakRepository;
        this.overtimeService = overtimeService;
        this.s3Service = s3Service;
    }

    public AttendanceController(
            AttendanceRepository attendanceRepository,
            EmployeeRepository employeeRepository,
            AttendanceCalculationService calculationService,
            AttendanceAggregationService attendanceAggregationService,
            StringRedisTemplate redisTemplate,
            GeofenceValidationService geofenceValidationService,
            AttendanceBreakRepository attendanceBreakRepository,
            OvertimeService overtimeService) {
        this(attendanceRepository, employeeRepository, calculationService, attendanceAggregationService,
                redisTemplate, geofenceValidationService, attendanceBreakRepository, overtimeService, null);
    }

    public AttendanceController(
            AttendanceRepository attendanceRepository,
            EmployeeRepository employeeRepository,
            AttendanceCalculationService calculationService,
            AttendanceAggregationService attendanceAggregationService,
            StringRedisTemplate redisTemplate) {
        this(attendanceRepository, employeeRepository, calculationService, attendanceAggregationService,
                redisTemplate, null, null, null, null);
    }

    private DailyAttendanceResponse mapToResponse(Attendance att) {
        Employee emp = att.getEmployee();
        String empName = ManagerController.resolveFullName(emp);
        String deptName = emp.getDepartment() != null ? emp.getDepartment() : "General";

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

    @Operation(summary = "Get today's attendance & active break timer status")
    @GetMapping("/today/{employeeId}")
    public ResponseEntity<?> getTodayStatus(@PathVariable Long employeeId) {
        LocalDate today = LocalDate.now();
        Optional<Attendance> attOpt = attendanceRepository.findByEmployeeIdAndAttendanceDate(employeeId, today);
        String boundDeviceId = employeeRepository.findById(employeeId)
                .map(Employee::getRegisteredDeviceId)
                .orElse(null);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("boundDeviceId", boundDeviceId);

        if (attOpt.isPresent()) {
            Attendance att = attOpt.get();
            Optional<AttendanceBreak> activeBreak = (attendanceBreakRepository != null && att.getId() != null)
                    ? attendanceBreakRepository.findFirstByAttendanceIdAndBreakEndIsNullOrderByBreakStartDesc(att.getId())
                    : Optional.empty();

            List breaksList = new ArrayList();
            if (att.getBreakStart() != null || att.getBreakEnd() != null) {
                Map bItem = new LinkedHashMap();
                bItem.put("start", att.getBreakStart() != null ? att.getBreakStart().toString() : null);
                bItem.put("end", att.getBreakEnd() != null ? att.getBreakEnd().toString() : null);
                breaksList.add(bItem);
            }
            if (activeBreak.isPresent()) {
                AttendanceBreak ab = activeBreak.get();
                String activeStartStr = ab.getBreakStart() != null ? ab.getBreakStart().toString() : null;
                boolean alreadyAdded = false;
                if (activeStartStr != null) {
                    for (Object rawItem : breaksList) {
                        if (rawItem instanceof Map m && activeStartStr.equals(m.get("start"))) {
                            alreadyAdded = true;
                            break;
                        }
                    }
                }
                if (!alreadyAdded) {
                    Map bItem = new LinkedHashMap();
                    bItem.put("start", activeStartStr);
                    bItem.put("end", ab.getBreakEnd() != null ? ab.getBreakEnd().toString() : null);
                    breaksList.add(bItem);
                }
            }

            int loggedBreakMinutes = att.getTotalBreakMinutes() != null ? att.getTotalBreakMinutes() : 0;
            long activeBreakSec = activeBreak
                    .map(b -> Math.max(0L, Duration.between(b.getBreakStart(), LocalDateTime.now()).getSeconds()))
                    .orElse(0L);

            long activeWorkingSeconds = 0L;
            if (att.getCheckInTime() != null) {
                LocalTime endRef = att.getCheckOutTime() != null ? att.getCheckOutTime() : LocalTime.now().withNano(0);
                long grossSec = Duration.between(att.getCheckInTime(), endRef).getSeconds();
                if (grossSec < 0) grossSec += 24 * 3600L;
                activeWorkingSeconds = Math.max(0L, grossSec - (loggedBreakMinutes * 60L) - activeBreakSec);
            }

            body.put("checkedIn", att.getCheckInTime() != null);
            body.put("checkedOut", att.getCheckOutTime() != null);
            body.put("checkInTime", att.getCheckInTime() != null ? att.getCheckInTime().toString() : null);
            body.put("checkOutTime", att.getCheckOutTime() != null ? att.getCheckOutTime().toString() : null);
            body.put("status", att.getStatus());
            body.put("workingMinutes", att.getWorkingMinutes() != null ? att.getWorkingMinutes() : 0L);
            body.put("lateMinutes", att.getLateMinutes() != null ? att.getLateMinutes() : 0L);
            body.put("onBreak", activeBreak.isPresent());
            body.put("currentBreakStart", activeBreak.map(b -> b.getBreakStart().toString()).orElse(null));
            body.put("breaks", breaksList);
            body.put("totalBreakMinutes", loggedBreakMinutes);
            body.put("autoBreakDeducted", Boolean.TRUE.equals(att.getAutoBreakDeducted()));
            body.put("isRegularized", Boolean.TRUE.equals(att.getIsRegularized()));
            body.put("activeWorkingSeconds", activeWorkingSeconds);
        } else {
            body.put("checkedIn", false);
            body.put("checkedOut", false);
            body.put("checkInTime", null);
            body.put("checkOutTime", null);
            body.put("status", "NOT_CHECKED_IN");
            body.put("workingMinutes", 0L);
            body.put("onBreak", false);
            body.put("currentBreakStart", null);
            body.put("breaks", List.of());
            body.put("totalBreakMinutes", 0);
            body.put("autoBreakDeducted", false);
            body.put("isRegularized", false);
            body.put("activeWorkingSeconds", 0L);
        }

        return ResponseEntity.ok(body);
    }

    @Operation(summary = "Employee Multi-Factor Check-In (multipart/form-data with optional selfie file)")
    @PostMapping(value = "/check-in", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> checkInMultipart(
            @RequestParam(value = "employeeId", required = false) Long employeeId,
            @RequestParam(value = "latitude", required = false) Double latitude,
            @RequestParam(value = "longitude", required = false) Double longitude,
            @RequestParam(value = "deviceId", required = false) String deviceId,
            @RequestParam(value = "wifiSsid", required = false) String wifiSsid,
            @RequestParam(value = "ssid", required = false) String ssid,
            @RequestParam(value = "wifiBssid", required = false) String wifiBssid,
            @RequestParam(value = "bssid", required = false) String bssid,
            @RequestParam(value = "livenessVerified", required = false) Boolean livenessVerified,
            @RequestParam(value = "otp", required = false) String otp,
            @RequestParam(value = "selfie", required = false) MultipartFile selfie) {

        if (employeeId == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "employeeId is required",
                            "errors", Map.of("employeeId", "employeeId is required")));
        }
        if (latitude != null && (latitude < -90.0 || latitude > 90.0)) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "latitude must be between -90 and 90",
                            "errors", Map.of("latitude", "latitude must be between -90 and 90")));
        }
        if (longitude != null && (longitude < -180.0 || longitude > 180.0)) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "longitude must be between -180 and 180",
                            "errors", Map.of("longitude", "longitude must be between -180 and 180")));
        }

        CheckInRequest payload = new CheckInRequest();
        payload.setEmployeeId(employeeId);
        payload.setLatitude(latitude);
        payload.setLongitude(longitude);
        payload.setDeviceId(deviceId);
        payload.setWifiSsid(wifiSsid != null && !wifiSsid.isBlank() ? wifiSsid : ssid);
        payload.setWifiBssid(wifiBssid != null && !wifiBssid.isBlank() ? wifiBssid : bssid);
        payload.setLivenessVerified(livenessVerified);
        payload.setOtp(otp);

        if (selfie != null && !selfie.isEmpty()) {
            if (selfie.getSize() > 5L * 1024 * 1024) {
                return ResponseEntity.badRequest()
                        .body(Map.of("message", "Selfie file must be smaller than 5 MB", "errors", Map.of()));
            }
            String contentType = selfie.getContentType() != null
                    ? selfie.getContentType().toLowerCase(Locale.ROOT) : "";
            String originalName = selfie.getOriginalFilename() != null
                    ? selfie.getOriginalFilename().toLowerCase(Locale.ROOT) : "";
            boolean validImage = contentType.equals("image/jpeg")
                    || contentType.equals("image/jpg")
                    || contentType.equals("image/png")
                    || contentType.equals("image/webp")
                    || ((contentType.isBlank() || contentType.equals("application/octet-stream"))
                        && (originalName.endsWith(".jpg") || originalName.endsWith(".jpeg")
                            || originalName.endsWith(".png") || originalName.endsWith(".webp")));
            if (!validImage) {
                return ResponseEntity.badRequest()
                        .body(Map.of("message", "Selfie must be a JPEG, PNG, or WebP image", "errors", Map.of()));
            }

            try {
                if (s3Service != null) {
                    String selfieUrl = s3Service.uploadFile(selfie, "attendance-selfies/");
                    payload.setLivenessSelfieUrl(selfieUrl);
                }
                payload.setLivenessVerified(true);
            } catch (IOException ex) {
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                        .body(Map.of("message", "Failed to store check-in selfie: " + ex.getMessage(),
                                "errors", Map.of()));
            }
        }

        return checkIn(payload);
    }

    @Operation(summary = "Employee Multi-Factor Check-In (V-02 + N-02: GPS Geofence, Wi-Fi SSID/BSSID, Device Binding, Liveness)")
    @PostMapping(value = "/check-in", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> checkIn(@Valid @RequestBody CheckInRequest payload) {
        Long employeeId = payload.getEmployeeId();

        Employee emp = employeeRepository.findById(employeeId).orElse(null);
        if (emp == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Employee not found for id: " + employeeId, "errors", Map.of()));
        }

        LocalDate today = LocalDate.now();
        Optional<Attendance> existing = attendanceRepository.findByEmployeeIdAndAttendanceDate(employeeId, today);
        if (existing.isPresent() && existing.get().getCheckInTime() != null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Already checked in today", "errors", Map.of()));
        }

        String rawSelfie = payload.getSelfieImage() != null && !payload.getSelfieImage().isBlank()
                ? payload.getSelfieImage().trim()
                : payload.getLivenessSelfieUrl();

        if (rawSelfie != null && !rawSelfie.isBlank() && isBase64Payload(rawSelfie) && !isValidBase64Jpeg(rawSelfie)) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Invalid selfie image: must be a valid base64 JPEG image", "errors", Map.of()));
        }

        boolean livenessVerified = Boolean.TRUE.equals(payload.getLivenessVerified())
                || (rawSelfie != null && !rawSelfie.isBlank())
                || (payload.getOtp() != null && !payload.getOtp().isBlank());

        Long orgId = emp.getOrganization() != null ? emp.getOrganization().getId() : null;
        if (geofenceValidationService != null) {
            geofenceValidationService.validateCheckInFactors(
                    orgId,
                    payload.getLatitude(),
                    payload.getLongitude(),
                    payload.getWifiSsid(),
                    payload.getWifiBssid(),
                    payload.getDeviceId(),
                    emp.getRegisteredDeviceId(),
                    livenessVerified);
        }

        if (payload.getDeviceId() != null && !payload.getDeviceId().isBlank()
                && (emp.getRegisteredDeviceId() == null || emp.getRegisteredDeviceId().isBlank())) {
            emp.setRegisteredDeviceId(payload.getDeviceId().trim());
            employeeRepository.save(emp);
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
        attendance.setWifiBssid(payload.getWifiBssid());
        attendance.setDeviceId(payload.getDeviceId());
        attendance.setLivenessSelfieUrl(rawSelfie);
        attendance.setLivenessVerified(livenessVerified);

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
                "status", saved.getStatus(),
                "lateMinutes", saved.getLateMinutes() != null ? saved.getLateMinutes() : 0L,
                "boundDeviceId", emp.getRegisteredDeviceId() != null ? emp.getRegisteredDeviceId() : ""
        ));
    }

    @Operation(summary = "HR / Admin reset of employee bound device")
    @PostMapping("/device-reset/{employeeId}")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> resetBoundDevice(@PathVariable Long employeeId) {
        Employee emp = employeeRepository.findById(employeeId).orElse(null);
        if (emp == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Employee not found for id: " + employeeId, "errors", Map.of()));
        }

        emp.setRegisteredDeviceId(null);
        employeeRepository.save(emp);

        return ResponseEntity.ok(Map.of(
                "message", "Bound device reset successfully for employeeId=" + employeeId,
                "employeeId", employeeId,
                "boundDeviceId", ""
        ));
    }

    @Operation(summary = "Start Break (N-03 / T-03)")
    @PostMapping({"/break/start", "/break-in"})
    public ResponseEntity<?> breakIn(@RequestBody(required = false) Map<String, Object> payload, Authentication auth) {
        Long employeeId = resolveEmployeeId(payload, auth);
        if (employeeId == null) {
            throw new StrictWorkTimeException(HttpStatus.BAD_REQUEST, "EMPLOYEE_ID_REQUIRED", "employeeId is required");
        }

        LocalDate today = LocalDate.now();
        Attendance attendance = attendanceRepository.findByEmployeeIdAndAttendanceDate(employeeId, today)
                .orElseThrow(() -> new StrictWorkTimeException(HttpStatus.BAD_REQUEST, "NOT_CHECKED_IN",
                        "Cannot start break before checking in"));

        if (attendance.getCheckInTime() == null) {
            throw new StrictWorkTimeException(HttpStatus.BAD_REQUEST, "NOT_CHECKED_IN",
                    "Cannot start break before checking in");
        }
        if (attendance.getCheckOutTime() != null) {
            throw new StrictWorkTimeException(HttpStatus.CONFLICT, "ALREADY_CHECKED_OUT",
                    "Cannot start break after checking out");
        }

        if (attendanceBreakRepository != null
                && attendanceBreakRepository.findFirstByAttendanceIdAndBreakEndIsNullOrderByBreakStartDesc(attendance.getId()).isPresent()) {
            throw new StrictWorkTimeException(HttpStatus.CONFLICT, "BREAK_ALREADY_ACTIVE",
                    "An active break is already in progress. End the current break before starting another.");
        }

        LocalDateTime now = LocalDateTime.now().withNano(0);
        AttendanceBreak breakRow = new AttendanceBreak();
        breakRow.setAttendanceId(attendance.getId());
        breakRow.setEmployeeId(employeeId);
        breakRow.setOrganizationId(attendance.getEmployee() != null && attendance.getEmployee().getOrganization() != null
                ? attendance.getEmployee().getOrganization().getId() : null);
        breakRow.setBreakStart(now);
        breakRow.setCreatedAt(now);

        AttendanceBreak savedBreak = attendanceBreakRepository != null ? attendanceBreakRepository.save(breakRow) : breakRow;

        attendance.setBreakStart(now.toLocalTime());
        attendance.setBreakEnd(null);
        attendanceRepository.save(attendance);

        var resp = new LinkedHashMap<String, Object>();
        resp.put("message", "Break started");
        resp.put("attendanceId", attendance.getId());
        resp.put("breakId", savedBreak.getId());
        resp.put("onBreak", true);
        resp.put("breakStart", now.toString());
        resp.put("totalBreakMinutes", attendance.getTotalBreakMinutes() != null ? attendance.getTotalBreakMinutes() : 0);
        return ResponseEntity.ok(resp);
    }

    @Operation(summary = "End Break (N-03 / T-03)")
    @PostMapping({"/break/end", "/break-out"})
    public ResponseEntity<?> breakOut(@RequestBody(required = false) Map<String, Object> payload, Authentication auth) {
        Long employeeId = resolveEmployeeId(payload, auth);
        if (employeeId == null) {
            throw new StrictWorkTimeException(HttpStatus.BAD_REQUEST, "EMPLOYEE_ID_REQUIRED", "employeeId is required");
        }

        LocalDate today = LocalDate.now();
        Attendance attendance = attendanceRepository.findByEmployeeIdAndAttendanceDate(employeeId, today)
                .orElseThrow(() -> new StrictWorkTimeException(HttpStatus.CONFLICT, "NO_ACTIVE_BREAK",
                        "No active break found for today"));

        AttendanceBreak openBreak = attendanceBreakRepository != null
                ? attendanceBreakRepository.findFirstByAttendanceIdAndBreakEndIsNullOrderByBreakStartDesc(attendance.getId())
                        .orElseThrow(() -> new StrictWorkTimeException(HttpStatus.CONFLICT, "NO_ACTIVE_BREAK",
                                "No active break in progress"))
                : null;

        LocalDateTime now = LocalDateTime.now().withNano(0);
        int durationMinutes = 0;
        if (openBreak != null) {
            durationMinutes = (int) Math.max(1L, Duration.between(openBreak.getBreakStart(), now).toMinutes());
            openBreak.setBreakEnd(now);
            openBreak.setDurationMinutes(durationMinutes);
            attendanceBreakRepository.save(openBreak);
        }

        int newTotalBreak = (attendance.getTotalBreakMinutes() != null ? attendance.getTotalBreakMinutes() : 0) + durationMinutes;
        attendance.setBreakEnd(now.toLocalTime());
        attendance.setTotalBreakMinutes(newTotalBreak);
        attendance.setAutoBreakDeducted(false);
        attendanceRepository.save(attendance);

        var resp = new LinkedHashMap<String, Object>();
        resp.put("message", "Break ended");
        resp.put("attendanceId", attendance.getId());
        resp.put("breakId", openBreak != null ? openBreak.getId() : null);
        resp.put("onBreak", false);
        resp.put("breakEnd", now.toString());
        resp.put("breakDurationMinutes", durationMinutes);
        resp.put("totalBreakMinutes", newTotalBreak);
        return ResponseEntity.ok(resp);
    }

    @Operation(summary = "Employee check-out (enforces N-03 12h hard cap & 60-min unlogged break auto-deduction)")
    @PostMapping("/check-out")
    public ResponseEntity<?> checkOut(@RequestBody Map<String, Object> payload, Authentication auth) {
        Long employeeId = resolveEmployeeId(payload, auth);
        if (employeeId == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "employeeId is required", "errors", Map.of()));
        }

        LocalDate today = LocalDate.now();
        Attendance attendance = attendanceRepository.findByEmployeeIdAndAttendanceDate(employeeId, today).orElse(null);

        if (attendance == null || attendance.getCheckInTime() == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Cannot clock out without clocking in first", "errors", Map.of()));
        }
        if (attendance.getCheckOutTime() != null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Already clocked out today", "errors", Map.of()));
        }

        if (attendanceBreakRepository != null && attendance.getId() != null) {
            attendanceBreakRepository.findFirstByAttendanceIdAndBreakEndIsNullOrderByBreakStartDesc(attendance.getId())
                    .ifPresent(openBreak -> {
                        LocalDateTime nowDt = LocalDateTime.now().withNano(0);
                        int mins = (int) Math.max(0L, Duration.between(openBreak.getBreakStart(), nowDt).toMinutes());
                        openBreak.setBreakEnd(nowDt);
                        openBreak.setDurationMinutes(mins);
                        attendanceBreakRepository.save(openBreak);
                        int total = (attendance.getTotalBreakMinutes() != null ? attendance.getTotalBreakMinutes() : 0) + mins;
                        attendance.setTotalBreakMinutes(total);
                        attendance.setBreakEnd(nowDt.toLocalTime());
                    });
        }

        LocalTime now = LocalTime.now().withNano(0);
        attendance.setCheckOutTime(now);

        calculationService.calculateStrictCheckoutMetrics(attendance, attendance.getShift());

        long netMins = attendance.getWorkingMinutes() != null ? attendance.getWorkingMinutes() : 0L;
        if (netMins > 480L && overtimeService != null) {
            BigDecimal extraHours = BigDecimal.valueOf(netMins - 480L)
                    .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
            OvertimeService.OvertimeSplit split = overtimeService.resolvePaidVsCompOff(
                    employeeId, today, today, extraHours);
            attendance.setCompOffHours(split.compOffHours());
        }

        Attendance saved = attendanceRepository.save(attendance);

        var resp = new LinkedHashMap<String, Object>();
        resp.put("message", "Clocked out successfully at " + now);
        resp.put("checkOutTime", now.toString());
        resp.put("workingMinutes", saved.getWorkingMinutes() != null ? saved.getWorkingMinutes() : 0L);
        resp.put("totalBreakMinutes", saved.getTotalBreakMinutes() != null ? saved.getTotalBreakMinutes() : 0);
        resp.put("autoBreakDeducted", Boolean.TRUE.equals(saved.getAutoBreakDeducted()));
        resp.put("compOffHours", saved.getCompOffHours() != null ? saved.getCompOffHours() : BigDecimal.ZERO);
        resp.put("status", saved.getStatus());
        resp.put("lateMinutes", saved.getLateMinutes() != null ? saved.getLateMinutes() : 0L);
        return ResponseEntity.ok(resp);
    }

    @Operation(summary = "Direct attendance edits are forbidden (N-05)")
    @RequestMapping(value = "/{id}", method = {RequestMethod.PUT, RequestMethod.PATCH})
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> blockDirectAttendanceEdit(@PathVariable Long id) {
        throw new StrictWorkTimeException(
                HttpStatus.FORBIDDEN,
                "DIRECT_ATTENDANCE_EDIT_FORBIDDEN",
                "Direct attendance edits are disabled. HR can only process manager-approved time regularization requests.");
    }

    @Operation(summary = "Get daily attendance")
    @GetMapping("/daily/{date}")
    public ResponseEntity<List<DailyAttendanceResponse>> getDailyAttendance(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            Authentication auth) {
        List<Attendance> records = restrictRecordsForViewer(attendanceRepository.findByAttendanceDate(date), auth);
        return ResponseEntity.ok(records.stream().map(this::mapToResponse).collect(Collectors.toList()));
    }

    @Operation(summary = "Get attendance history")
    @GetMapping("/history")
    public ResponseEntity<List<DailyAttendanceResponse>> getAttendanceHistory(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) String status,
            Authentication auth) {
        LocalDate start = (startDate != null) ? startDate : LocalDate.now().withDayOfMonth(1);
        LocalDate end = (endDate != null) ? endDate : LocalDate.now();

        List<Attendance> records = restrictRecordsForViewer(
                attendanceRepository.findByAttendanceDateBetween(start, end), auth);

        List<DailyAttendanceResponse> filtered = records.stream()
                .map(this::mapToResponse)
                .filter(dto -> department == null || department.isEmpty() || dto.getDepartmentName().equalsIgnoreCase(department))
                .filter(dto -> status == null || status.isEmpty() || dto.getStatus().equalsIgnoreCase(status))
                .collect(Collectors.toList());

        return ResponseEntity.ok(filtered);
    }

    @Operation(summary = "Trigger daily attendance aggregation")
    @PostMapping("/aggregate")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> triggerDailyAggregation(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(attendanceAggregationService.aggregateForDate(date));
    }

    @Operation(summary = "Trigger attendance aggregation by date")
    @PostMapping("/aggregate/{date}")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> triggerDailyAggregationByPath(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(attendanceAggregationService.aggregateForDate(date));
    }

    private boolean isBase64Payload(String val) {
        if (val == null) return false;
        String trimmed = val.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("/uploads/")) {
            return false;
        }
        String clean = trimmed.startsWith("data:") && trimmed.contains(",")
                ? trimmed.substring(trimmed.indexOf(',') + 1)
                : trimmed;
        return clean.startsWith("/9j/") || clean.length() > 64;
    }

    private boolean isValidBase64Jpeg(String val) {
        try {
            String clean = val.startsWith("data:") && val.contains(",")
                    ? val.substring(val.indexOf(',') + 1)
                    : val;
            byte[] decoded = Base64.getDecoder().decode(clean.getBytes(StandardCharsets.UTF_8));
            return decoded.length >= 3
                    && (decoded[0] & 0xFF) == 0xFF
                    && (decoded[1] & 0xFF) == 0xD8
                    && (decoded[2] & 0xFF) == 0xFF;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private Long resolveEmployeeId(Map<String, Object> payload, Authentication auth) {
        if (payload != null && payload.get("employeeId") != null) {
            Object raw = payload.get("employeeId");
            if (raw instanceof Number n) return n.longValue();
            try { return Long.parseLong(raw.toString().trim()); } catch (NumberFormatException ignored) {}
        }
        if (auth != null && auth.getName() != null) {
            return employeeRepository.findFirstByEmailIgnoreCase(auth.getName())
                    .map(Employee::getId)
                    .orElse(null);
        }
        return null;
    }

    private List<Attendance> restrictRecordsForViewer(List<Attendance> records, Authentication auth) {
        if (auth == null || isAdminOrFinanceViewer(auth)) {
            return records;
        }
        if (isManagerRole(auth)) {
            Optional<Employee> managerOpt = employeeRepository.findFirstByEmailIgnoreCase(auth.getName());
            if (managerOpt.isEmpty()) return List.of();
            Employee mgr = managerOpt.get();
            String mgrEmail = mgr.getEmail() != null ? mgr.getEmail().trim().toLowerCase(Locale.ROOT) : "";
            String mgrCode = mgr.getEmployeeCode() != null ? mgr.getEmployeeCode().trim().toLowerCase(Locale.ROOT) : "";
            String mgrName = ManagerController.resolveFullName(mgr).toLowerCase(Locale.ROOT);
            return records.stream()
                    .filter(a -> a.getEmployee() != null
                            && ManagerController.isDirectReport(a.getEmployee(), mgrEmail, mgrCode, mgrName))
                    .toList();
        }
        return restrictToSelfIfEmployee(records, auth);
    }

    private List<Attendance> restrictToSelfIfEmployee(List<Attendance> records, Authentication auth) {
        if (auth == null || isPrivilegedViewer(auth)) return records;
        Optional<Employee> self = employeeRepository.findFirstByEmailIgnoreCase(auth.getName());
        if (self.isEmpty()) return List.of();
        Long selfId = self.get().getId();
        return records.stream()
                .filter(a -> a.getEmployee() != null && selfId.equals(a.getEmployee().getId()))
                .toList();
    }
}