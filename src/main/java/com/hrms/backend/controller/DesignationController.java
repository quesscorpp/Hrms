package com.hrms.backend.controller;

import com.hrms.backend.entity.Branch;
import com.hrms.backend.entity.Department;
import com.hrms.backend.entity.Designation;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.repository.BranchRepository;
import com.hrms.backend.repository.DepartmentRepository;
import com.hrms.backend.repository.DesignationRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OrganizationRepository;
import com.hrms.backend.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping({"/api/v1/designations", "/api/designations"})
@CrossOrigin(originPatterns = "*")
public class DesignationController {

    private final DesignationRepository designationRepository;
    private final DepartmentRepository departmentRepository;
    private final BranchRepository branchRepository;
    private final OrganizationRepository organizationRepository;
    private final EmployeeRepository employeeRepository;
    private final UserRepository userRepository;

    public DesignationController(DesignationRepository designationRepository,
                                 DepartmentRepository departmentRepository,
                                 BranchRepository branchRepository,
                                 OrganizationRepository organizationRepository,
                                 EmployeeRepository employeeRepository,
                                 UserRepository userRepository) {
        this.designationRepository = designationRepository;
        this.departmentRepository = departmentRepository;
        this.branchRepository = branchRepository;
        this.organizationRepository = organizationRepository;
        this.employeeRepository = employeeRepository;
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

    private Department resolveDepartment(Department requested) {
        if (requested != null && requested.getId() != null) {
            return departmentRepository.findById(requested.getId()).orElse(null);
        }
        return departmentRepository.findAll().stream().findFirst().orElseGet(() -> {
            Branch branch = branchRepository.findAll().stream().findFirst().orElseGet(() -> {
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
            Department d = new Department();
            d.setName("General");
            d.setCode("GEN");
            d.setBranch(branch);
            return departmentRepository.save(d);
        });
    }

    @GetMapping
    public ResponseEntity<List<Designation>> getAllDesignations() {
        return ResponseEntity.ok(designationRepository.findAll());
    }

    @PostMapping
    public ResponseEntity<?> createDesignation(@RequestBody Designation body, Authentication auth) {
        if (!canEdit(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "Only HR Admin or Super Admin can create designations"));
        }
        if (body.getName() == null || body.getName().trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("message", "Designation name is required"));
        }

        String name = body.getName().trim();
        String code = (body.getCode() != null && !body.getCode().trim().isEmpty())
                ? body.getCode().trim().toUpperCase()
                : null;

        if (designationRepository.existsByNameIgnoreCase(name)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Designation name already exists"));
        }
        if (code != null && designationRepository.existsByCodeIgnoreCase(code)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Designation code already exists"));
        }

        Department department = resolveDepartment(body.getDepartment());
        if (department == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Department not found"));
        }

        body.setId(null);
        body.setName(name);
        body.setCode(code);
        body.setDepartment(department);
        return ResponseEntity.status(HttpStatus.CREATED).body(designationRepository.save(body));
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> updateDesignation(@PathVariable Long id,
                                               @RequestBody Designation body,
                                               Authentication auth) {
        if (!canEdit(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "Only HR Admin or Super Admin can edit designations"));
        }

        Designation existing = designationRepository.findById(id).orElse(null);
        if (existing == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Designation not found"));
        }
        if (body.getName() == null || body.getName().trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("message", "Designation name is required"));
        }

        String name = body.getName().trim();
        String code = (body.getCode() != null && !body.getCode().trim().isEmpty())
                ? body.getCode().trim().toUpperCase()
                : existing.getCode();

        if (designationRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Designation name already exists"));
        }
        if (code != null && designationRepository.existsByCodeIgnoreCaseAndIdNot(code, id)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Designation code already exists"));
        }

        existing.setName(name);
        existing.setCode(code);
        if (body.getDescription() != null) {
            existing.setDescription(body.getDescription());
        }
        return ResponseEntity.ok(designationRepository.save(existing));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteDesignation(@PathVariable Long id, Authentication auth) {
        if (!canEdit(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "Only HR Admin or Super Admin can delete designations"));
        }

        Designation existing = designationRepository.findById(id).orElse(null);
        if (existing == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Designation not found"));
        }

        boolean usedByEmployees = employeeRepository.existsByDesignationIgnoreCase(existing.getName())
                || (existing.getCode() != null && employeeRepository.existsByDesignationIgnoreCase(existing.getCode()));
        if (usedByEmployees) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Designation is still assigned to employees and cannot be deleted"));
        }

        try {
            designationRepository.deleteById(id);
            return ResponseEntity.ok(Map.of("message", "Designation deleted"));
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Designation is in use and cannot be deleted"));
        }
    }
}