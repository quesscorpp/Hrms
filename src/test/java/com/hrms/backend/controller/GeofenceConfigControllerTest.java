package com.hrms.backend.controller;

import com.hrms.backend.dto.GeofenceConfigDto;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.entity.User;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OrganizationRepository;
import com.hrms.backend.repository.UserRepository;
import com.hrms.backend.service.GeofenceValidationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GeofenceConfigControllerTest {

    @Mock private GeofenceValidationService geofenceService;
    @Mock private UserRepository userRepository;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private OrganizationRepository organizationRepository;

    private GeofenceConfigController controller;
    private Authentication superAdminAuth;
    private Authentication hrAuth;
    private Authentication empAuth;

    @BeforeEach
    void setUp() {
        controller = new GeofenceConfigController(
                geofenceService, userRepository, employeeRepository, organizationRepository);
        superAdminAuth = new UsernamePasswordAuthenticationToken(
                "Admin@Quesscorp.com", "pw", List.of(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN")));
        hrAuth = new UsernamePasswordAuthenticationToken(
                "hr@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_HR_ADMIN")));
        empAuth = new UsernamePasswordAuthenticationToken(
                "emp@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_EMPLOYEE")));
    }

    @Test
    void superAdminWithoutOrg_fallsBackToFirstOrganizationInDatabase() {
        Organization org7 = new Organization();
        org7.setId(7L);

        User admin = new User();
        admin.setEmail("admin@quesscorp.com");
        admin.setOrganization(null);

        GeofenceConfigDto dto = new GeofenceConfigDto();
        dto.setOrganizationId(7L);

        when(userRepository.findByEmailIgnoreCase("Admin@Quesscorp.com")).thenReturn(Optional.of(admin));
        when(employeeRepository.findFirstByEmailIgnoreCase("Admin@Quesscorp.com")).thenReturn(Optional.empty());
        when(organizationRepository.findFirstByOrderByIdAsc()).thenReturn(Optional.of(org7));
        when(geofenceService.getConfigDto(7L)).thenReturn(dto);
        when(geofenceService.saveConfig(eq(7L), any(GeofenceConfigDto.class), eq("Admin@Quesscorp.com")))
                .thenReturn(dto);

        assertEquals(HttpStatus.OK, controller.getConfig(null, superAdminAuth).getStatusCode());
        assertEquals(HttpStatus.OK, controller.saveConfig(null, new GeofenceConfigDto(), superAdminAuth).getStatusCode());
        verify(geofenceService).getConfigDto(7L);
        verify(geofenceService).saveConfig(eq(7L), any(GeofenceConfigDto.class), eq("Admin@Quesscorp.com"));
    }

    @Test
    void superAdmin_canTargetExplicitOrg_andReturnsBadRequestWhenNoOrgExists() {
        GeofenceConfigDto dto = new GeofenceConfigDto();
        dto.setOrganizationId(9L);
        when(geofenceService.getConfigDto(9L)).thenReturn(dto);
        assertEquals(HttpStatus.OK, controller.getConfig(9L, superAdminAuth).getStatusCode());

        when(userRepository.findByEmailIgnoreCase("Admin@Quesscorp.com")).thenReturn(Optional.empty());
        when(employeeRepository.findFirstByEmailIgnoreCase("Admin@Quesscorp.com")).thenReturn(Optional.empty());
        when(organizationRepository.findFirstByOrderByIdAsc()).thenReturn(Optional.empty());
        assertEquals(HttpStatus.BAD_REQUEST, controller.getConfig(null, superAdminAuth).getStatusCode());
    }

    @Test
    void hrAdmin_scopedToOwnOrgFromUser_andBlockedFromCrossOrgReadOrWrite() {
        Organization org7 = new Organization();
        org7.setId(7L);
        User hrUser = new User();
        hrUser.setEmail("hr@hrms.test");
        hrUser.setOrganization(org7);

        GeofenceConfigDto ownPayload = new GeofenceConfigDto();
        ownPayload.setOrganizationId(7L);
        GeofenceConfigDto otherPayload = new GeofenceConfigDto();
        otherPayload.setOrganizationId(8L);

        when(userRepository.findByEmailIgnoreCase("hr@hrms.test")).thenReturn(Optional.of(hrUser));
        when(geofenceService.getConfigDto(7L)).thenReturn(ownPayload);
        when(geofenceService.saveConfig(7L, ownPayload, "hr@hrms.test")).thenReturn(ownPayload);

        assertEquals(HttpStatus.OK, controller.getConfig(null, hrAuth).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.getConfig(8L, hrAuth).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.saveConfig(null, otherPayload, hrAuth).getStatusCode());
        assertEquals(HttpStatus.OK, controller.saveConfig(7L, ownPayload, hrAuth).getStatusCode());
        verifyNoInteractions(employeeRepository);
    }

    @Test
    void hrAdmin_fallsBackToEmployeeOrgWhenUserOrgIsNull() {
        Organization org5 = new Organization();
        org5.setId(5L);
        Employee hrEmp = new Employee();
        hrEmp.setOrganization(org5);

        when(userRepository.findByEmailIgnoreCase("hr@hrms.test")).thenReturn(Optional.empty());
        when(employeeRepository.findFirstByEmailIgnoreCase("hr@hrms.test")).thenReturn(Optional.of(hrEmp));
        when(geofenceService.getConfigDto(5L)).thenReturn(new GeofenceConfigDto());

        assertEquals(HttpStatus.OK, controller.getConfig(null, hrAuth).getStatusCode());
        verify(geofenceService).getConfigDto(5L);
    }

    @Test
    void employee_scopedToOwnOrg_andBlockedFromOtherOrgs() {
        Organization org5 = new Organization();
        org5.setId(5L);
        Employee emp = new Employee();
        emp.setOrganization(org5);

        when(userRepository.findByEmailIgnoreCase("emp@hrms.test")).thenReturn(Optional.empty());
        when(employeeRepository.findFirstByEmailIgnoreCase("emp@hrms.test")).thenReturn(Optional.of(emp));
        when(geofenceService.getConfigDto(5L)).thenReturn(new GeofenceConfigDto());

        assertEquals(HttpStatus.OK, controller.getConfig(null, empAuth).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.getConfig(9L, empAuth).getStatusCode());
    }
}