package com.hrms.backend.controller;

import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Holiday;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.entity.User;
import com.hrms.backend.repository.OrganizationRepository;
import com.hrms.backend.repository.UserRepository;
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
    @Mock private UserRepository userRepository;
    @Mock private OrganizationRepository organizationRepository;

    private HolidayController controller;
    private Authentication hrAuth;
    private Authentication superAdminAuth;
    private Organization org;
    private Holiday holiday;

    @BeforeEach
    void setUp() {
        controller = new HolidayController(holidayService, employeeService, userRepository, organizationRepository);
        hrAuth = new UsernamePasswordAuthenticationToken(
                "hr@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_HR_ADMIN")));
        superAdminAuth = new UsernamePasswordAuthenticationToken(
                "superadmin@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN")));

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

    @Test
    void superAdminWithoutEmployeeOrOrg_fallsBackToFirstOrganization() {
        Organization stagingOrg = new Organization();
        stagingOrg.setId(7L);

        User bootstrappedAdmin = new User();
        bootstrappedAdmin.setEmail("superadmin@hrms.test");
        bootstrappedAdmin.setOrganization(null);

        when(userRepository.findByEmailIgnoreCase("superadmin@hrms.test")).thenReturn(Optional.of(bootstrappedAdmin));
        when(employeeService.getEmployeeByEmail("superadmin@hrms.test")).thenReturn(Optional.empty());
        when(organizationRepository.findFirstByOrderByIdAsc()).thenReturn(Optional.of(stagingOrg));
        when(holidayService.createHoliday(7L, holiday)).thenReturn(holiday);

        ResponseEntity<?> res = controller.createHoliday(null, holiday, superAdminAuth);
        assertEquals(HttpStatus.CREATED, res.getStatusCode());
        verify(holidayService).createHoliday(7L, holiday);
    }

    @Test
    void superAdminWithoutOrg_returnsBadRequestWhenNoOrganizationExists() {
        when(userRepository.findByEmailIgnoreCase("superadmin@hrms.test")).thenReturn(Optional.empty());
        when(employeeService.getEmployeeByEmail("superadmin@hrms.test")).thenReturn(Optional.empty());
        when(organizationRepository.findFirstByOrderByIdAsc()).thenReturn(Optional.empty());

        ResponseEntity<?> res = controller.createHoliday(null, holiday, superAdminAuth);
        assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode());
    }

    @Test
    void hrAdmin_resolvesOrgFromUserWithoutEmployee_andEnforcesOwnOrgScoping() {
        Organization org7 = new Organization();
        org7.setId(7L);
        User hrUser = new User();
        hrUser.setEmail("hr@hrms.test");
        hrUser.setOrganization(org7);

        when(userRepository.findByEmailIgnoreCase("hr@hrms.test")).thenReturn(Optional.of(hrUser));
        when(holidayService.createHoliday(7L, holiday)).thenReturn(holiday);
        when(holidayService.getHolidayById(20L)).thenReturn(holiday);

        assertEquals(HttpStatus.CREATED, controller.createHoliday(null, holiday, hrAuth).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.createHoliday(8L, holiday, hrAuth).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.getHolidayById(20L, hrAuth).getStatusCode());
        verifyNoInteractions(employeeService);
    }

    @Test
    void employeeWithoutLinkedOrgOrEmployee_returnsNotFound() {
        Authentication unlinkedEmp = new UsernamePasswordAuthenticationToken(
                "unlinked@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_EMPLOYEE")));
        when(userRepository.findByEmailIgnoreCase("unlinked@hrms.test")).thenReturn(Optional.empty());
        when(employeeService.getEmployeeByEmail("unlinked@hrms.test")).thenReturn(Optional.empty());

        assertEquals(HttpStatus.NOT_FOUND, controller.getHolidays(null, null, unlinkedEmp).getStatusCode());
    }
}