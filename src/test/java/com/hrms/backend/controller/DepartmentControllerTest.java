package com.hrms.backend.controller;

import com.hrms.backend.entity.Branch;
import com.hrms.backend.entity.Department;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.entity.Role;
import com.hrms.backend.entity.Shift;
import com.hrms.backend.entity.User;
import com.hrms.backend.repository.BranchRepository;
import com.hrms.backend.repository.DepartmentRepository;
import com.hrms.backend.repository.DesignationRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OrganizationRepository;
import com.hrms.backend.repository.ShiftRepository;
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
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DepartmentControllerTest {

    @Mock private DepartmentRepository departmentRepository;
    @Mock private DesignationRepository designationRepository;
    @Mock private BranchRepository branchRepository;
    @Mock private OrganizationRepository organizationRepository;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private ShiftRepository shiftRepository;
    @Mock private UserRepository userRepository;

    private DepartmentController controller;
    private Authentication hrAuth;
    private Authentication empAuth;

    @BeforeEach
    void setUp() {
        controller = new DepartmentController(
                departmentRepository, designationRepository, branchRepository,
                organizationRepository, employeeRepository, shiftRepository, userRepository);
        hrAuth = new UsernamePasswordAuthenticationToken(
                "hr@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_HR_ADMIN")));
        empAuth = new UsernamePasswordAuthenticationToken(
                "emp@hrms.test", "pw", List.of(new SimpleGrantedAuthority("ROLE_EMPLOYEE")));
    }

    @Test
    void crudAndShiftAssignmentFlows() {
        when(departmentRepository.findAll()).thenReturn(List.of(new Department()));
        assertEquals(1, controller.getAllDepartments().getBody().size());

        Department body = new Department();
        body.setName("Engineering");
        body.setCode("ENG");
        body.setDescription("Initial");
        assertEquals(HttpStatus.FORBIDDEN, controller.createDepartment(body, empAuth).getStatusCode());

        Authentication dbHrAuth = new UsernamePasswordAuthenticationToken("dbhr@hrms.test", "pw", List.of());
        Role role = new Role();
        role.setName("HR_ADMIN");
        User user = new User();
        user.setEmail("dbhr@hrms.test");
        user.setRole(role);
        when(userRepository.findByEmail("dbhr@hrms.test")).thenReturn(Optional.of(user));

        when(departmentRepository.existsByNameIgnoreCase("Engineering")).thenReturn(false);
        when(departmentRepository.existsByCodeIgnoreCase("ENG")).thenReturn(false);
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
            d.setId(5L);
            return d;
        });

        ResponseEntity<?> created = controller.createDepartment(body, dbHrAuth);
        assertEquals(HttpStatus.CREATED, created.getStatusCode());

        Department existing = new Department();
        existing.setId(5L);
        existing.setName("Engineering");
        existing.setCode("ENG");
        when(departmentRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(departmentRepository.existsByNameIgnoreCaseAndIdNot("Core Engineering", 5L)).thenReturn(false);
        when(departmentRepository.existsByCodeIgnoreCaseAndIdNot("CENG", 5L)).thenReturn(false);

        Department update = new Department();
        update.setName("Core Engineering");
        update.setCode("ceng");
        update.setDescription("Core desc");
        assertEquals(HttpStatus.OK, controller.updateDepartment(5L, update, hrAuth).getStatusCode());

        Shift shift = new Shift();
        shift.setId(2L);
        when(shiftRepository.findById(2L)).thenReturn(Optional.of(shift));
        assertEquals(HttpStatus.OK, controller.assignShiftToDepartment(5L, Map.of("shiftId", 2L), hrAuth).getStatusCode());
        assertEquals(shift, existing.getDefaultShift());

        when(employeeRepository.existsByDepartmentIgnoreCase(anyString())).thenReturn(false);
        when(designationRepository.existsByDepartmentId(5L)).thenReturn(true);
        assertEquals(HttpStatus.CONFLICT, controller.deleteDepartment(5L, hrAuth).getStatusCode());

        when(designationRepository.existsByDepartmentId(5L)).thenReturn(false);
        doThrow(new DataIntegrityViolationException("in use")).when(departmentRepository).deleteById(5L);
        assertEquals(HttpStatus.CONFLICT, controller.deleteDepartment(5L, hrAuth).getStatusCode());

        reset(departmentRepository);
        when(departmentRepository.findById(5L)).thenReturn(Optional.of(existing));
        assertEquals(HttpStatus.OK, controller.deleteDepartment(5L, hrAuth).getStatusCode());
        verify(departmentRepository).deleteById(5L);
    }

    @Test
    void errorBranches_validationNotFoundAndConflict() {
        Department blank = new Department();
        assertEquals(HttpStatus.BAD_REQUEST, controller.createDepartment(blank, hrAuth).getStatusCode());

        Department dup = new Department();
        dup.setName("Engineering");
        when(departmentRepository.existsByNameIgnoreCase("Engineering")).thenReturn(true);
        assertEquals(HttpStatus.CONFLICT, controller.createDepartment(dup, hrAuth).getStatusCode());

        assertEquals(HttpStatus.NOT_FOUND, controller.updateDepartment(99L, dup, hrAuth).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, controller.deleteDepartment(99L, hrAuth).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.assignShiftToDepartment(5L, Map.of("shiftId", 2L), empAuth).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, controller.assignShiftToDepartment(5L, Map.of(), hrAuth).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, controller.assignShiftToDepartment(99L, Map.of("shiftId", 2L), hrAuth).getStatusCode());

        when(departmentRepository.findById(5L)).thenReturn(Optional.of(new Department()));
        when(shiftRepository.findById(99L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, controller.assignShiftToDepartment(5L, Map.of("shiftId", 99L), hrAuth).getStatusCode());
    }

    @Test
    void duplicateConstraintViolationOnCreateAndUpdateReturns409() {
        Branch branch = new Branch();
        branch.setId(1L);

        Department createReq = new Department();
        createReq.setName("Finance");
        createReq.setBranch(branch);

        when(departmentRepository.existsByNameIgnoreCase("Finance")).thenReturn(false);
        when(branchRepository.findById(1L)).thenReturn(Optional.of(branch));
        when(branchRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(branch));
        when(departmentRepository.save(any(Department.class)))
                .thenThrow(new DataIntegrityViolationException("uq_departments_name"));

        assertEquals(HttpStatus.CONFLICT, controller.createDepartment(createReq, hrAuth).getStatusCode());

        Department existing = new Department();
        existing.setId(10L);
        existing.setName("Operations");
        when(departmentRepository.findById(10L)).thenReturn(Optional.of(existing));
        when(departmentRepository.existsByNameIgnoreCaseAndIdNot("Finance", 10L)).thenReturn(false);

        Department renameReq = new Department();
        renameReq.setName("Finance");
        assertEquals(HttpStatus.CONFLICT, controller.updateDepartment(10L, renameReq, hrAuth).getStatusCode());
    }
}