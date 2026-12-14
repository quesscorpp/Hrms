package com.hrms.backend.service;

import com.hrms.backend.entity.Attendance;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Holiday;
import com.hrms.backend.entity.LeaveRequest;
import com.hrms.backend.entity.Shift;
import com.hrms.backend.repository.AttendanceRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.HolidayRepository;
import com.hrms.backend.repository.LeaveRequestRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;

@Service
public class AttendanceAggregationService {

    private final EmployeeRepository employeeRepository;
    private final AttendanceRepository attendanceRepository;
    private final HolidayRepository holidayRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final AttendanceCalculationService calculationService;

    @Value("${app.queue.worker.enabled:true}")
    private boolean workerEnabled = true;

    public AttendanceAggregationService(EmployeeRepository employeeRepository,
                                        AttendanceRepository attendanceRepository,
                                        HolidayRepository holidayRepository,
                                        LeaveRequestRepository leaveRequestRepository,
                                        AttendanceCalculationService calculationService) {
        this.employeeRepository = employeeRepository;
        this.attendanceRepository = attendanceRepository;
        this.holidayRepository = holidayRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.calculationService = calculationService;
    }

    // Runs daily at 02:00 AM IST to finalize previous day's daily attendance statuses
    @Scheduled(cron = "0 0 2 * * *", zone = "Asia/Kolkata")
    public void runDailyAggregationJob() {
        if (!workerEnabled) {
            return;
        }
        aggregateForDate(LocalDate.now().minusDays(1));
    }

    @Transactional
    public Map<String, Object> aggregateForDate(LocalDate targetDate) {
        LocalDate date = (targetDate != null) ? targetDate : LocalDate.now();
        List<Employee> activeEmployees = employeeRepository.findByStatusIgnoreCase("ACTIVE");
        List<Attendance> existingRecords = attendanceRepository.findByAttendanceDate(date);

        Map<Long, Attendance> attendanceByEmpId = new HashMap<>();
        for (Attendance att : existingRecords) {
            if (att.getEmployee() != null && att.getEmployee().getId() != null) {
                attendanceByEmpId.put(att.getEmployee().getId(), att);
            }
        }

        Set<Long> employeesOnApprovedLeave = new HashSet<>();
        for (LeaveRequest lr : leaveRequestRepository
                .findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual("APPROVED", date, date)) {
            if (lr.getEmployeeId() != null) {
                employeesOnApprovedLeave.add(lr.getEmployeeId());
            }
        }

        Map<Long, Boolean> orgHolidayCache = new HashMap<>();

        int present = 0;
        int late = 0;
        int halfDay = 0;
        int incomplete = 0;
        int absentMarked = 0;
        int leaveMarked = 0;
        int holidayMarked = 0;
        int weeklyOffMarked = 0;

        for (Employee emp : activeEmployees) {
            Attendance existing = attendanceByEmpId.get(emp.getId());
            Shift shift = (existing != null && existing.getShift() != null) ? existing.getShift() : emp.getShift();

            if (existing != null) {
                if (existing.getCheckInTime() != null) {
                    calculationService.calculateAttendanceMetrics(existing, shift);
                    attendanceRepository.save(existing);
                }
                String status = existing.getStatus() != null ? existing.getStatus().toUpperCase(Locale.ROOT) : "";
                switch (status) {
                    case "PRESENT" -> present++;
                    case "LATE" -> late++;
                    case "HALF_DAY" -> halfDay++;
                    case "ABSENT" -> absentMarked++;
                    case "LEAVE" -> leaveMarked++;
                    case "HOLIDAY" -> holidayMarked++;
                    case "WEEKLY_OFF" -> weeklyOffMarked++;
                    default -> incomplete++;
                }
                continue;
            }

            String resolvedStatus;
            if (employeesOnApprovedLeave.contains(emp.getId())) {
                resolvedStatus = "LEAVE";
                leaveMarked++;
            } else if (isHoliday(emp, date, orgHolidayCache)) {
                resolvedStatus = "HOLIDAY";
                holidayMarked++;
            } else if (isWeeklyOff(emp, shift, date)) {
                resolvedStatus = "WEEKLY_OFF";
                weeklyOffMarked++;
            } else {
                resolvedStatus = "ABSENT";
                absentMarked++;
            }

            Attendance row = new Attendance();
            row.setEmployee(emp);
            row.setShift(shift);
            row.setAttendanceDate(date);
            row.setWorkingMinutes(0L);
            row.setIsLate(false);
            row.setLateMinutes(0L);
            row.setIsEarlyExit(false);
            row.setStatus(resolvedStatus);
            attendanceRepository.save(row);
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("date", date.toString());
        summary.put("totalActiveEmployees", activeEmployees.size());
        summary.put("present", present);
        summary.put("late", late);
        summary.put("halfDay", halfDay);
        summary.put("incomplete", incomplete);
        summary.put("absent", absentMarked);
        summary.put("leave", leaveMarked);
        summary.put("holiday", holidayMarked);
        summary.put("weeklyOff", weeklyOffMarked);
        summary.put("skippedNonWorking", leaveMarked + holidayMarked + weeklyOffMarked);
        return summary;
    }

    private boolean isWeeklyOff(Employee emp, Shift shift, LocalDate date) {
        DayOfWeek dow = date.getDayOfWeek();
        if (shift != null && shift.getWeeklyOffDays() != null && !shift.getWeeklyOffDays().isEmpty()) {
            return shift.getWeeklyOffDays().contains(dow);
        }
        String config = (emp.getOrganization() != null && emp.getOrganization().getWeeklyOffDays() != null
                && !emp.getOrganization().getWeeklyOffDays().isBlank())
                ? emp.getOrganization().getWeeklyOffDays()
                : "SATURDAY,SUNDAY";

        for (String token : config.split(",")) {
            if (token.trim().equalsIgnoreCase(dow.name())) {
                return true;
            }
        }
        return false;
    }

    private boolean isHoliday(Employee emp, LocalDate date, Map<Long, Boolean> cache) {
        if (emp.getOrganization() == null || emp.getOrganization().getId() == null) {
            return false;
        }
        Long orgId = emp.getOrganization().getId();
        return cache.computeIfAbsent(orgId, id -> {
            List<Holiday> holidays = holidayRepository
                    .findByOrganization_IdAndHolidayDateBetweenAndActiveTrue(id, date, date);
            return holidays != null && !holidays.isEmpty();
        });
    }
}