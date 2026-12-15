package com.hrms.backend.controller;

import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Holiday;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.service.EmployeeService;
import com.hrms.backend.service.HolidayService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HolidayControllerTest {

    @Mock private HolidayService holidayService;
    @Mock private EmployeeService employeeService;

    private HolidayController controller;
    private Authentication hrAuth;
    private Organization org;
    private Holiday holiday;

    @BeforeEach
    void setUp() {
        controller = new HolidayController(holidayService, employeeService);
        hrAuth = new UsernamePasswordAuthenticationToken(
                "hr@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_HR_ADMIN")));

        org = new Organization();
        org.setId(1L);

        holiday = new Holiday();
        holiday.setId(20L);
        holiday.setName("Republic Day");
        holiday.setHolidayDate(LocalDate.of(2026, 1, 26));
        holiday.setOrganization(org);
    }

    @Test
    void holidayEndpoints_successAndNotFound() {
        when(holidayService.createHoliday(1L, holiday)).thenReturn(holiday);
        assertEquals(HttpStatus.CREATED, controller.createHoliday(1L, holiday, hrAuth).getStatusCode());

        when(holidayService.getActiveHolidaysByOrganization(1L)).thenReturn(List.of(holiday));
        ResponseEntity<?> listRes = controller.getHolidays(1L, 2026, hrAuth);
        assertEquals(HttpStatus.OK, listRes.getStatusCode());
        assertEquals(1, ((List<?>) listRes.getBody()).size());
        assertTrue(((List<?>) controller.getHolidays(1L, 2025, hrAuth).getBody()).isEmpty());
        assertEquals(HttpStatus.OK, controller.getActiveHolidays(1L, null, hrAuth).getStatusCode());

        when(holidayService.getHolidayById(20L)).thenReturn(holiday);
        assertEquals(HttpStatus.OK, controller.getHolidayById(20L, hrAuth).getStatusCode());

        LocalDate start = LocalDate.of(2026, 1, 1);
        LocalDate end = LocalDate.of(2026, 12, 31);
        when(holidayService.getHolidaysBetweenDates(1L, start, end)).thenReturn(List.of(holiday));
        assertEquals(HttpStatus.OK, controller.getHolidaysBetweenDates(1L, start, end, hrAuth).getStatusCode());

        when(holidayService.updateHoliday(20L, holiday)).thenReturn(holiday);
        assertEquals(HttpStatus.OK, controller.updateHoliday(20L, holiday).getStatusCode());

        assertEquals(HttpStatus.OK, controller.deactivateHoliday(20L).getStatusCode());
        verify(holidayService).deactivateHoliday(20L);

        assertEquals(HttpStatus.OK, controller.deleteHoliday(20L).getStatusCode());
        verify(holidayService).deleteHoliday(20L);

        when(holidayService.getHolidayById(99L)).thenThrow(new IllegalArgumentException("Not found"));
        assertEquals(HttpStatus.NOT_FOUND, controller.getHolidayById(99L, hrAuth).getStatusCode());

        Employee emp = new Employee();
        emp.setOrganization(org);
        when(employeeService.getEmployeeByEmail("emp@hrms.test")).thenReturn(Optional.of(emp));
        Authentication empAuth = new UsernamePasswordAuthenticationToken(
                "emp@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_EMPLOYEE")));
        assertEquals(HttpStatus.OK, controller.getHolidays(null, null, empAuth).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.getHolidays(2L, null, empAuth).getStatusCode());
    }
}