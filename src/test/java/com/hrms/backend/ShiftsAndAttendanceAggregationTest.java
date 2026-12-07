package com.hrms.backend;

import com.hrms.backend.controller.AttendanceController;
import com.hrms.backend.entity.Attendance;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.entity.Shift;
import com.hrms.backend.repository.AttendanceRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OrganizationRepository;
import com.hrms.backend.repository.ShiftRepository;
import com.hrms.backend.service.AttendanceAggregationService;
import com.hrms.backend.service.AttendanceCalculationService;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:hrms-shifts-attendance-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.properties.hibernate.jdbc.time_zone=Asia/Kolkata",
    "spring.flyway.enabled=false",
    "app.storage.type=local"
})
class ShiftsAndAttendanceAggregationTest {

    static {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
    }

    @Autowired
    private ShiftRepository shiftRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private EmployeeRepository employeeRepository;

    @Autowired
    private AttendanceRepository attendanceRepository;

    @Autowired
    private AttendanceCalculationService calculationService;

    @Autowired
    private AttendanceAggregationService aggregationService;

    @Autowired
    private AttendanceController attendanceController;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void shiftGracePeriodControlsLateCalculation() {
        Shift shift = new Shift();
        shift.setName("Morning-Grace-Test");
        shift.setStartTime(LocalTime.of(9, 0));
        shift.setEndTime(LocalTime.of(18, 0));
        shift.setBreakDurationMinutes(60);
        shift.setGracePeriodMinutes(10);
        shift.setWeeklyOffDays(Set.of(DayOfWeek.SUNDAY));
        Shift savedShift = shiftRepository.save(shift);

        assertEquals(10, savedShift.getGracePeriodMinutes());

        // Within 10-minute grace period -> PRESENT
        Attendance onTime = new Attendance();
        onTime.setCheckInTime(LocalTime.of(9, 8));
        onTime.setCheckOutTime(LocalTime.of(18, 8));
        calculationService.calculateAttendanceMetrics(onTime, savedShift);
        assertFalse(onTime.getIsLate());
        assertEquals("PRESENT", onTime.getStatus());
        assertEquals(480L, onTime.getWorkingMinutes());

        // Past 10-minute grace period -> LATE
        Attendance late = new Attendance();
        late.setCheckInTime(LocalTime.of(9, 12));
        late.setCheckOutTime(LocalTime.of(18, 12));
        calculationService.calculateAttendanceMetrics(late, savedShift);
        assertTrue(late.getIsLate());
        assertEquals("LATE", late.getStatus());
    }

    @Test
    void dailyAggregationMarksPresentLateAbsentAndSkipsWeeklyOff() {
        Organization org = organizationRepository.findAll().stream()
                .findFirst()
                .orElseGet(() -> {
                    Organization o = new Organization();
                    o.setName("Aggregation Test Org");
                    o.setWeeklyOffDays("SATURDAY,SUNDAY");
                    return organizationRepository.save(o);
                });

        Shift shift = new Shift();
        shift.setName("General-Agg-Test");
        shift.setStartTime(LocalTime.of(9, 0));
        shift.setEndTime(LocalTime.of(18, 0));
        shift.setBreakDurationMinutes(60);
        shift.setGracePeriodMinutes(15);
        shift.setWeeklyOffDays(Set.of(DayOfWeek.SUNDAY));
        shift = shiftRepository.save(shift);

        Employee empPresent = createActiveEmployee("EMP-AGG-1", "Ravi", "Kumar", "ravi.agg@test.com", shift, org);
        Employee empLate = createActiveEmployee("EMP-AGG-2", "Meena", "Devi", "meena.agg@test.com", shift, org);
        Employee empAbsent = createActiveEmployee("EMP-AGG-3", "Kiran", "Rao", "kiran.agg@test.com", shift, org);

        LocalDate monday = LocalDate.of(2026, 12, 7);

        Attendance a1 = new Attendance();
        a1.setEmployee(empPresent);
        a1.setShift(shift);
        a1.setAttendanceDate(monday);
        a1.setCheckInTime(LocalTime.of(9, 5));
        a1.setCheckOutTime(LocalTime.of(18, 5));
        a1.setStatus("INCOMPLETE");
        attendanceRepository.save(a1);

        Attendance a2 = new Attendance();
        a2.setEmployee(empLate);
        a2.setShift(shift);
        a2.setAttendanceDate(monday);
        a2.setCheckInTime(LocalTime.of(9, 25));
        a2.setCheckOutTime(LocalTime.of(18, 25));
        a2.setStatus("INCOMPLETE");
        attendanceRepository.save(a2);

        ResponseEntity<?> response;
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "hr.admin@gmail.com",
                        "N/A",
                        List.of(new SimpleGrantedAuthority("ROLE_HR_ADMIN"))
                )
        );
        try {
            response = attendanceController.triggerDailyAggregation(monday);
        } finally {
            SecurityContextHolder.clearContext();
        }

        assertEquals(200, response.getStatusCode().value());
        Map<?, ?> body = (Map<?, ?>) response.getBody();
        assertNotNull(body);
        assertTrue(((Number) body.get("present")).intValue() >= 1);
        assertTrue(((Number) body.get("late")).intValue() >= 1);
        assertTrue(((Number) body.get("absent")).intValue() >= 1);

        assertEquals("PRESENT", attendanceRepository.findByEmployeeIdAndAttendanceDate(empPresent.getId(), monday).orElseThrow().getStatus());
        assertEquals("LATE", attendanceRepository.findByEmployeeIdAndAttendanceDate(empLate.getId(), monday).orElseThrow().getStatus());
        assertEquals("ABSENT", attendanceRepository.findByEmployeeIdAndAttendanceDate(empAbsent.getId(), monday).orElseThrow().getStatus());

        // Sunday is weekly off -> employee should be marked WEEKLY_OFF, not ABSENT
        LocalDate sunday = LocalDate.of(2026, 12, 6);
        Map<String, Object> sundaySummary = aggregationService.aggregateForDate(sunday);
        assertTrue(((Number) sundaySummary.get("weeklyOff")).intValue() >= 3);
        assertTrue(((Number) sundaySummary.get("skippedNonWorking")).intValue() >= 3);
        assertEquals("WEEKLY_OFF", attendanceRepository.findByEmployeeIdAndAttendanceDate(empAbsent.getId(), sunday).orElseThrow().getStatus());
    }

    @Test
    void attendanceEntityDeclaresRequiredIndexes() {
        Table table = Attendance.class.getAnnotation(Table.class);
        assertNotNull(table);
        Set<String> indexNames = Arrays.stream(table.indexes())
                .map(Index::name)
                .collect(Collectors.toSet());

        assertTrue(indexNames.contains("idx_attendance_employee_id"));
        assertTrue(indexNames.contains("idx_attendance_date"));
        assertTrue(indexNames.contains("idx_attendance_employee_date"));
    }

    private Employee createActiveEmployee(String code, String first, String last, String email, Shift shift, Organization org) {
        Employee e = new Employee();
        e.setEmployeeCode(code);
        e.setFirstName(first);
        e.setLastName(last);
        e.setEmail(email);
        e.setDepartment("Engineering");
        e.setDesignation("Developer");
        e.setStatus("ACTIVE");
        e.setShift(shift);
        e.setOrganization(org);
        return employeeRepository.save(e);
    }
}