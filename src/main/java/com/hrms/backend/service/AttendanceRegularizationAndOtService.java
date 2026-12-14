package com.hrms.backend.service;

import com.hrms.backend.audit.Audit;
import com.hrms.backend.entity.Attendance;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.OtRequest;
import com.hrms.backend.repository.AttendanceRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OtRequestRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Service
public class AttendanceRegularizationAndOtService {

    private final AttendanceRepository attendanceRepository;
    private final EmployeeRepository employeeRepository;
    private final OtRequestRepository otRequestRepository;
    private final AttendanceCalculationService attendanceCalculationService;

    public AttendanceRegularizationAndOtService(
            AttendanceRepository attendanceRepository,
            EmployeeRepository employeeRepository,
            OtRequestRepository otRequestRepository,
            AttendanceCalculationService attendanceCalculationService) {
        this.attendanceRepository = attendanceRepository;
        this.employeeRepository = employeeRepository;
        this.otRequestRepository = otRequestRepository;
        this.attendanceCalculationService = attendanceCalculationService;
    }

    @Transactional
    @Audit(entityType = "Attendance")
    public Attendance reportMissedPunch(Long employeeId, LocalDate date, LocalTime checkInTime) {
        Employee emp = employeeRepository.findById(employeeId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Employee not found"));

        Attendance att = attendanceRepository.findByEmployeeIdAndAttendanceDate(employeeId, date)
                .orElseGet(Attendance::new);
        att.setEmployee(emp);
        att.setShift(emp.getShift());
        att.setAttendanceDate(date);
        att.setCheckInTime(checkInTime);
        att.setCheckOutTime(null);
        att.setIsRegularized(false);
        attendanceCalculationService.calculateAttendanceMetrics(att, emp.getShift());
        return attendanceRepository.save(att);
    }

    @Transactional
    @Audit(entityType = "Attendance")
    public Attendance managerApproveRegularization(Long attendanceId, String managerActor) {
        Attendance att = attendanceRepository.findById(attendanceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Attendance not found"));

        if (att.getCheckInTime() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot approve regularization without check-in");
        }
        att.setStatus("MANAGER_APPROVED");
        return attendanceRepository.save(att);
    }

    @Transactional
    @Audit(entityType = "Attendance")
    public Attendance hrFinalizeRegularization(Long attendanceId,
                                                 LocalTime correctedCheckIn,
                                                 LocalTime correctedCheckOut,
                                                 String hrActor) {
        Attendance att = attendanceRepository.findById(attendanceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Attendance not found"));

        if (!"MANAGER_APPROVED".equalsIgnoreCase(att.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Manager approval is required before HR regularization");
        }

        if (correctedCheckIn != null) {
            att.setCheckInTime(correctedCheckIn);
        }
        att.setCheckOutTime(correctedCheckOut);
        att.setIsRegularized(true);

        attendanceCalculationService.calculateAttendanceMetrics(att, att.getShift());
        return attendanceRepository.save(att);
    }

    @Transactional
    @Audit(entityType = "OtRequest")
    public OtRequest submitOtRequest(Long employeeId, LocalDate otDate, BigDecimal otHours, String reason) {
        Employee emp = employeeRepository.findById(employeeId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Employee not found"));

        if (otHours == null || otHours.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "OT hours must be positive");
        }

        OtRequest ot = new OtRequest();
        ot.setEmployee(emp);
        ot.setOtDate(otDate);
        ot.setOtHours(otHours);
        ot.setReason(reason);
        ot.setStatus("PENDING");
        return otRequestRepository.save(ot);
    }

    @Transactional
    @Audit(entityType = "OtRequest")
    public OtRequest approveOtRequest(Long otRequestId, String approverActor) {
        OtRequest ot = otRequestRepository.findById(otRequestId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "OT request not found"));

        ot.setStatus("APPROVED");
        ot.setApprovedBy((approverActor != null && !approverActor.isBlank()) ? approverActor : "MANAGER");
        ot.setApprovedAt(LocalDateTime.now());
        return otRequestRepository.save(ot);
    }
}