package com.hrms.backend.controller;

import com.hrms.backend.dto.EmployeeDTO;
import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.mapper.EmployeeDtoAssembler;
import com.hrms.backend.repository.DepartmentRepository;
import com.hrms.backend.service.EmployeeService;
import com.hrms.backend.service.ShiftService;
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

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmployeeControllerTest {

    @Mock private EmployeeService employeeService;
    @Mock private ShiftService shiftService;
    @Mock private EmployeeDtoAssembler dtoAssembler;
    @Mock private DepartmentRepository departmentRepository;
    @Mock private EmployeeDTO dto;

    private EmployeeController controller;
    private Employee emp;
    private Authentication adminAuth;
    private Authentication userAuth;

    @BeforeEach
    void setUp() {
        controller = new EmployeeController(employeeService, shiftService, dtoAssembler, departmentRepository);
        emp = new Employee();
        emp.setId(1L);
        emp.setEmail("varma@hrms.test");
        emp.setEmployeeCode("EMP001");

        adminAuth = new UsernamePasswordAuthenticationToken(
                "admin@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_HR_ADMIN")));
        userAuth = new UsernamePasswordAuthenticationToken(
                "varma@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_EMPLOYEE")));
    }

    @Test
    void createListProfileUpdateShiftAndDelete() {
        when(employeeService.saveEmployee(any())).thenReturn(emp);
        when(dtoAssembler.toDto(any(), any())).thenReturn(dto);
        assertEquals(HttpStatus.CREATED, controller.createEmployee(emp, adminAuth).getStatusCode());

        when(employeeService.searchEmployees(null, "ACTIVE", null)).thenReturn(List.of(emp));
        when(dtoAssembler.toDtoList(any(), any())).thenReturn(List.of(dto));
        assertEquals(HttpStatus.OK, controller.getAllEmployees(null, null, "ACTIVE", null, null, null, adminAuth).getStatusCode());

        ResponseEntity<?> paged = controller.getAllEmployees(null, null, "ACTIVE", null, 0, 10, adminAuth);
        assertEquals(1, ((Map<?, ?>) paged.getBody()).get("totalElements"));

        when(employeeService.getEmployeeByEmail("varma@hrms.test")).thenReturn(Optional.of(emp));
        assertEquals(HttpStatus.OK, controller.getOwnProfile(userAuth).getStatusCode());
        when(employeeService.updateSelfProfile(eq("varma@hrms.test"), any())).thenReturn(emp);
        assertEquals(HttpStatus.OK, controller.updateOwnProfile(emp, userAuth).getStatusCode());

        when(employeeService.getEmployeeById(1L)).thenReturn(Optional.of(emp));
        assertEquals(HttpStatus.OK, controller.getEmployee(1L, userAuth).getStatusCode());

        when(employeeService.updateEmployee(eq(1L), any())).thenReturn(emp);
        assertEquals(HttpStatus.OK, controller.updateEmployee(1L, emp, adminAuth).getStatusCode());

        when(employeeService.getEmployeeAuditLogs(1L)).thenReturn(List.of(new AuditLog()));
        assertEquals(1, controller.getEmployeeAuditLogs(1L).getBody().size());

        assertEquals(HttpStatus.BAD_REQUEST, controller.assignShift(1L, Map.of()).getStatusCode());
        assertEquals(HttpStatus.OK, controller.assignShift(1L, Map.of("shiftId", 3L)).getStatusCode());
        verify(shiftService).assignShiftToEmployee(1L, 3L);

        when(employeeService.deactivateEmployee(1L, "admin@hrms.test")).thenReturn(emp);
        assertEquals(HttpStatus.OK, controller.deactivateEmployee(1L, adminAuth).getStatusCode());

        Authentication superAdmin = new UsernamePasswordAuthenticationToken(
                "super@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN")));
        assertEquals(HttpStatus.OK, controller.deleteEmployee(1L, superAdmin).getStatusCode());
        verify(employeeService).deleteEmployee(1L, "super@hrms.test");
    }
}