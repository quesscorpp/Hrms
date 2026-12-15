package com.hrms.backend.controller;

import com.hrms.backend.entity.Branch;
import com.hrms.backend.entity.Department;
import com.hrms.backend.entity.Designation;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.entity.Role;
import com.hrms.backend.entity.User;
import com.hrms.backend.repository.BranchRepository;
import com.hrms.backend.repository.DepartmentRepository;
import com.hrms.backend.repository.DesignationRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OrganizationRepository;
import com.hrms.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DesignationControllerTest {

    @Mock private DesignationRepository designationRepository;
    @Mock private DepartmentRepository departmentRepository;
    @Mock private BranchRepository branchRepository;
    @Mock private OrganizationRepository organizationRepository;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private UserRepository userRepository;

    private DesignationController controller;
    private Authentication hrAuth;
    private Authentication empAuth;

    @BeforeEach
    void setUp() {
        controller = new DesignationController(
                designationRepository,
                departmentRepository,
                branchRepository,
                organizationRepository,
                employeeRepository,
                userRepository
        );
        hrAuth = new UsernamePasswordAuthenticationToken(
                "hr@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_HR_ADMIN")));
        empAuth = new UsernamePasswordAuthenticationToken(
                "emp@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_EMPLOYEE")));
    }

    @Test
    void crudFlowsAndPermissionChecks() {
        when(designationRepository.findAll()).thenReturn(List.of(new Designation()));
        assertEquals(1, controller.getAllDesignations().getBody().size());

        Designation body = new Designation();
        body.setName("Backend Engineer");
        body.setCode("BE");
        body.setDescription("Initial");

        assertEquals(HttpStatus.FORBIDDEN, controller.createDesignation(body, empAuth).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.createDesignation(body, null).getStatusCode());

        Authentication dbHrAuth = new UsernamePasswordAuthenticationToken("dbhr@hrms.test", "pw", List.of());
        Role hrRole = new Role();
        hrRole.setName("SUPER_ADMIN");
        User hrUser = new User();
        hrUser.setEmail("dbhr@hrms.test");
        hrUser.setRole(hrRole);
        when(userRepository.findByEmail("dbhr@hrms.test")).thenReturn(Optional.of(hrUser));

        when(designationRepository.existsByNameIgnoreCase("Backend Engineer")).thenReturn(false);
        when(designationRepository.existsByCodeIgnoreCase("BE")).thenReturn(false);
        when(departmentRepository.findAll()).thenReturn(List.of());
        when(branchRepository.findAll()).thenReturn(List.of());
        when(organizationRepository.findAll()).thenReturn(List.of());
        when(organizationRepository.save(any(Organization.class))).thenAnswer(inv -> {
            Organization o = inv.getArgument(0);
            o.setId(1L);
            return o;
        });
        when(branchRepository.save(any(Branch.class))).thenAnswer(inv -> {
            Branch b = inv.getArgument(0);
            b.setId(1L);
            return b;
        });
        when(departmentRepository.save(any(Department.class))).thenAnswer(inv -> {
            Department d = inv.getArgument(0);
            d.setId(1L);
            return d;
        });
        when(designationRepository.save(any(Designation.class))).thenAnswer(inv -> {
            Designation d = inv.getArgument(0);
            d.setId(10L);
            return d;
        });

        ResponseEntity<?> created = controller.createDesignation(body, dbHrAuth);
        assertEquals(HttpStatus.CREATED, created.getStatusCode());

        Designation existing = new Designation();
        existing.setId(10L);
        existing.setName("Backend Engineer");
        existing.setCode("BE");
        when(designationRepository.findById(10L)).thenReturn(Optional.of(existing));
        when(designationRepository.existsByNameIgnoreCaseAndIdNot("Senior Backend Engineer", 10L)).thenReturn(false);
        when(designationRepository.existsByCodeIgnoreCaseAndIdNot("SE", 10L)).thenReturn(false);

        Designation updatePayload = new Designation();
        updatePayload.setName("Senior Backend Engineer");
        updatePayload.setCode("se");
        updatePayload.setDescription("Updated desc");
        assertEquals(HttpStatus.OK, controller.updateDesignation(10L, updatePayload, hrAuth).getStatusCode());
        assertEquals("SE", existing.getCode());
        assertEquals("Updated desc", existing.getDescription());

        when(employeeRepository.existsByDesignationIgnoreCase("Senior Backend Engineer")).thenReturn(true);
        assertEquals(HttpStatus.CONFLICT, controller.deleteDesignation(10L, hrAuth).getStatusCode());

        when(employeeRepository.existsByDesignationIgnoreCase("Senior Backend Engineer")).thenReturn(false);
        when(employeeRepository.existsByDesignationIgnoreCase("SE")).thenReturn(false);
        doThrow(new DataIntegrityViolationException("fk")).when(designationRepository).deleteById(10L);
        assertEquals(HttpStatus.CONFLICT, controller.deleteDesignation(10L, hrAuth).getStatusCode());

        reset(designationRepository);
        when(designationRepository.findById(10L)).thenReturn(Optional.of(existing));
        assertEquals(HttpStatus.OK, controller.deleteDesignation(10L, hrAuth).getStatusCode());
        verify(designationRepository).deleteById(10L);
    }

    @Test
    void errorBranches_notFoundAndConflicts() {
        Designation blank = new Designation();
        assertEquals(HttpStatus.BAD_REQUEST, controller.createDesignation(blank, hrAuth).getStatusCode());

        Designation dupName = new Designation();
        dupName.setName("Backend Engineer");
        when(designationRepository.existsByNameIgnoreCase("Backend Engineer")).thenReturn(true);
        assertEquals(HttpStatus.CONFLICT, controller.createDesignation(dupName, hrAuth).getStatusCode());

        Designation dupCode = new Designation();
        dupCode.setName("Unique Name");
        dupCode.setCode("DUP");
        when(designationRepository.existsByNameIgnoreCase("Unique Name")).thenReturn(false);
        when(designationRepository.existsByCodeIgnoreCase("DUP")).thenReturn(true);
        assertEquals(HttpStatus.CONFLICT, controller.createDesignation(dupCode, hrAuth).getStatusCode());

        Department missingDeptRef = new Department();
        missingDeptRef.setId(777L);
        Designation missingDeptDesig = new Designation();
        missingDeptDesig.setName("No Dept");
        missingDeptDesig.setDepartment(missingDeptRef);
        when(designationRepository.existsByNameIgnoreCase("No Dept")).thenReturn(false);
        when(departmentRepository.findById(777L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, controller.createDesignation(missingDeptDesig, hrAuth).getStatusCode());

        assertEquals(HttpStatus.NOT_FOUND, controller.updateDesignation(999L, dupName, hrAuth).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.updateDesignation(10L, dupName, empAuth).getStatusCode());
        when(designationRepository.findById(10L)).thenReturn(Optional.of(new Designation()));
        assertEquals(HttpStatus.BAD_REQUEST, controller.updateDesignation(10L, blank, hrAuth).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, controller.deleteDesignation(999L, hrAuth).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.deleteDesignation(10L, empAuth).getStatusCode());
    }
}