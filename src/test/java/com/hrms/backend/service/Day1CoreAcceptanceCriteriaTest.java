package com.hrms.backend.service;

import com.hrms.backend.entity.Attendance;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.LeaveBalance;
import com.hrms.backend.entity.Shift;
import com.hrms.backend.repository.LeaveBalanceRepository;
import com.hrms.backend.security.SensitiveDataEncryptor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:day1-criteria-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
class Day1CoreAcceptanceCriteriaTest {

    @Autowired
    private EmployeeService employeeService;

    @Autowired
    private LeaveBalanceRepository leaveBalanceRepository;

    @Autowired
    private AttendanceCalculationService attendanceCalculationService;

    @Test
    void n01_encryptorEncryptsDecryptsAndHandlesLegacyPlaintext() {
        SensitiveDataEncryptor encryptor = new SensitiveDataEncryptor();
        String cipher = encryptor.convertToDatabaseColumn("ABCDE1234F");

        assertNotNull(cipher);
        assertTrue(cipher.startsWith("ENC:"));
        assertNotEquals("ABCDE1234F", cipher);
        assertEquals("ABCDE1234F", encryptor.convertToEntityAttribute(cipher));
        assertEquals("LEGACY1234", encryptor.convertToEntityAttribute("LEGACY1234"));
        assertEquals("******234F", SensitiveDataEncryptor.mask("ABCDE1234F"));
    }

    @Test
    @Transactional
    void n01_and_n06_employeeAuditingAndAutoLeaveBalanceSeeding() {
        Employee emp = new Employee();
        emp.setEmployeeCode("EMP991");
        emp.setFirstName("DayOne");
        emp.setLastName("Tester");
        emp.setEmail("day1.tester@hrms.test");
        emp.setPanNumber("ABCDE1234F");
        emp.setBankAccountNumber("123456789012");

        Employee saved = employeeService.saveEmployee(emp);

        assertNotNull(saved.getCreatedAt(), "@CreatedDate should populate createdAt");
        assertNotNull(saved.getUpdatedAt(), "@LastModifiedDate should populate updatedAt");

        List<LeaveBalance> balances = leaveBalanceRepository.findByEmployeeIdAndYear(
                saved.getId(), LocalDate.now().getYear());
        assertFalse(balances.isEmpty(), "Default leave balances should auto-seed for new employees");
        assertTrue(balances.stream().allMatch(b -> b.getRemainingBalance() >= 0.0));
    }

    @Test
    void n06_leaveBalanceRejectsNegativeValues() {
        LeaveBalance lb = new LeaveBalance();
        assertThrows(IllegalArgumentException.class, () -> lb.setRemainingBalance(-1.0));
        assertThrows(IllegalArgumentException.class, () -> lb.setTotalAllocated(-2.0));
        assertThrows(IllegalArgumentException.class, () -> lb.setUsedLeaves(-0.5));
    }

    @Test
    void n04_calculatesExactLateMinutesPastGracePeriod() {
        Shift shift = new Shift();
        shift.setStartTime(LocalTime.of(9, 0));
        shift.setEndTime(LocalTime.of(18, 0));
        shift.setGracePeriodMinutes(15);
        shift.setBreakDurationMinutes(60);

        Attendance lateAtt = new Attendance();
        lateAtt.setCheckInTime(LocalTime.of(9, 40));
        attendanceCalculationService.calculateAttendanceMetrics(lateAtt, shift);
        assertTrue(lateAtt.getIsLate());
        assertEquals(25L, lateAtt.getLateMinutes());
        assertEquals("LATE", lateAtt.getStatus());

        Attendance onTimeAtt = new Attendance();
        onTimeAtt.setCheckInTime(LocalTime.of(9, 10));
        attendanceCalculationService.calculateAttendanceMetrics(onTimeAtt, shift);
        assertFalse(onTimeAtt.getIsLate());
        assertEquals(0L, onTimeAtt.getLateMinutes());
    }

    @Test
    void n05_aggregationScheduledAt2AmIst() throws NoSuchMethodException {
        Method job = AttendanceAggregationService.class.getMethod("runDailyAggregationJob");
        Scheduled scheduled = job.getAnnotation(Scheduled.class);
        assertNotNull(scheduled);
        assertEquals("0 0 2 * * *", scheduled.cron());
        assertEquals("Asia/Kolkata", scheduled.zone());
    }
}