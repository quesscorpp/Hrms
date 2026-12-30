package com.hrms.backend.controller;

import com.hrms.backend.entity.Branch;
import com.hrms.backend.entity.Department;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.repository.BranchRepository;
import com.hrms.backend.repository.DepartmentRepository;
import com.hrms.backend.repository.DesignationRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OrganizationRepository;
import com.hrms.backend.repository.ShiftRepository;
import com.hrms.backend.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/departments")
@CrossOrigin(originPatterns = "*")
public class DepartmentController {

    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final BranchRepository branchRepository;
    private final OrganizationRepository organizationRepository;
    private final EmployeeRepository employeeRepository;
    private final ShiftRepository shiftRepository;
    private final UserRepository userRepository;

    public DepartmentController(DepartmentRepository departmentRepository,
                                DesignationRepository designationRepository,
                                BranchRepository branchRepository,
                                OrganizationRepository organizationRepository,
                                EmployeeRepository employeeRepository,
                                ShiftRepository shiftRepository,
                                UserRepository userRepository) {
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.branchRepository = branchRepository;
        this.organizationRepository = organizationRepository;
        this.employeeRepository = employeeRepository;
        this.shiftRepository = shiftRepository;
        this.userRepository = userRepository;
    }

    private boolean canEdit(Authentication auth) {
        if (auth == null) return false;
        boolean hasAuthority = auth.getAuthorities() != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_SUPER_ADMIN".equals(a.getAuthority())
                        || "ROLE_HR_ADMIN".equals(a.getAuthority()));
        if (hasAuthority) return true;

        return userRepository.findByEmail(auth.getName())
                .map(u -> u.getRole() != null
                        && ("SUPER_ADMIN".equals(u.getRole().getName()) || "HR_ADMIN".equals(u.getRole().getName())))
                .orElse(false);
    }

    private Branch resolveBranch(Branch requested) {
        if (requested != null && requested.getId() != null) {
            return branchRepository.findById(requested.getId()).orElse(null);
        }
        return branchRepository.findAll().stream().findFirst().orElseGet(() -> {
            Organization org = organizationRepository.findAll().stream().findFirst().orElseGet(() -> {
                Organization o = new Organization();
                o.setName("Default Organization");
                o.setWeeklyOffDays("SATURDAY,SUNDAY");
                return organizationRepository.save(o);
            });
            Branch b = new Branch();
            b.setName("Headquarters");
            b.setLocation("Default");
            b.setOrganization(org);
            return branchRepository.save(b);
        });
    }

    @GetMapping
    public ResponseEntity<List<Department>> getAllDepartments() {
        return ResponseEntity.ok(departmentRepository.findAll());
    }

    @PostMapping
    @Transactional
    public ResponseEntity<?> createDepartment(@RequestBody Department body, Authentication auth) {
        if (!canEdit(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "Only HR Admin or Super Admin can create departments"));
        }
        if (body.getName() == null || body.getName().trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("message", "Department name is required"));
        }

        String name = body.getName().trim();
        String code = (body.getCode() != null && !body.getCode().trim().isEmpty())
                ? body.getCode().trim().toUpperCase()
                : null;

        if (departmentRepository.existsByNameIgnoreCase(name)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Department name already exists"));
        }
        if (code != null && departmentRepository.existsByCodeIgnoreCase(code)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Department code already exists"));
        }

        Branch branch = resolveBranch(body.getBranch());
        if (branch == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Branch not found"));
        }

        // Acquire row-level lock on parent branch to serialize concurrent creates across threads/instances
        if (branch.getId() != null) {
            branch = branchRepository.findByIdForUpdate(branch.getId()).orElse(branch);
        }

        if (departmentRepository.existsByNameIgnoreCase(name)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Department name already exists"));
        }
        if (code != null && departmentRepository.existsByCodeIgnoreCase(code)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Department code already exists"));
        }

        body.setId(null);
        body.setName(name);
        body.setCode(code);
        body.setBranch(branch);
        try {
            return ResponseEntity.status(HttpStatus.CREATED).body(departmentRepository.save(body));
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Department name or code already exists"));
        }
    }

    @PutMapping("/{id}")
    @Transactional
    public ResponseEntity<?> updateDepartment(@PathVariable Long id,
                                              @RequestBody Department body,
                                              Authentication auth) {
        if (!canEdit(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "Only HR Admin or Super Admin can edit departments"));
        }

        Department existing = departmentRepository.findById(id).orElse(null);
        if (existing == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Department not found"));
        }
        if (body.getName() == null || body.getName().trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("message", "Department name is required"));
        }

        String name = body.getName().trim();
        String code = (body.getCode() != null && !body.getCode().trim().isEmpty())
                ? body.getCode().trim().toUpperCase()
                : existing.getCode();

        if (departmentRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Department name already exists"));
        }
        if (code != null && departmentRepository.existsByCodeIgnoreCaseAndIdNot(code, id)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Department code already exists"));
        }

        existing.setName(name);
        existing.setCode(code);
        if (body.getDescription() != null) {
            existing.setDescription(body.getDescription());
        }
        try {
            return ResponseEntity.ok(departmentRepository.save(existing));
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Department name or code already exists"));
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteDepartment(@PathVariable Long id, Authentication auth) {
        if (!canEdit(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "Only HR Admin or Super Admin can delete departments"));
        }

        Department existing = departmentRepository.findById(id).orElse(null);
        if (existing == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Department not found"));
        }

        boolean usedByEmployees = employeeRepository.existsByDepartmentIgnoreCase(existing.getName())
                || (existing.getCode() != null && employeeRepository.existsByDepartmentIgnoreCase(existing.getCode()));
        if (usedByEmployees) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Department is still assigned to employees and cannot be deleted"));
        }

        if (designationRepository.existsByDepartmentId(id)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Department is linked to existing designations and cannot be deleted"));
        }

        try {
            departmentRepository.deleteById(id);
            return ResponseEntity.ok(Map.of("message", "Department deleted"));
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Department is in use and cannot be deleted"));
        }
    }

    @PostMapping("/{id}/assign-shift")
    public ResponseEntity<?> assignShiftToDepartment(
            @PathVariable Long id,
            @RequestBody Map<String, Long> payload,
            Authentication auth) {

        if (!canEdit(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "Only HR Admin or Super Admin can assign shifts"));
        }

        Long shiftId = payload.get("shiftId");
        if (shiftId == null) {
            return ResponseEntity.badRequest().body(Map.of("message", "shiftId is required"));
        }

        Department department = departmentRepository.findById(id).orElse(null);
        if (department == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Department not found"));
        }

        return shiftRepository.findById(shiftId).map(shift -> {
            department.setDefaultShift(shift);
            departmentRepository.save(department);
            return ResponseEntity.ok(Map.of("message", "Shift successfully assigned to Department: " + department.getName()));
        }).orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("message", "Shift not found")));
    }
}