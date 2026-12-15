package com.hrms.backend.service;

import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.EmployeeSalaryOverride;
import com.hrms.backend.entity.SalaryComponent;
import com.hrms.backend.entity.SalaryOverrideAuditLog;
import com.hrms.backend.entity.SalaryStructure;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.EmployeeSalaryOverrideRepository;
import com.hrms.backend.repository.SalaryComponentRepository;
import com.hrms.backend.repository.SalaryOverrideAuditLogRepository;
import com.hrms.backend.repository.SalaryStructureRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmployeeSalaryBreakdownServiceTest {

    @Mock private EmployeeRepository employeeRepository;
    @Mock private SalaryStructureRepository structureRepository;
    @Mock private SalaryComponentRepository componentRepository;
    @Mock private EmployeeSalaryOverrideRepository overrideRepository;
    @Mock private SalaryOverrideAuditLogRepository auditLogRepository;
    @Mock private AuditTrailService auditTrailService;

    private EmployeeSalaryBreakdownService service;
    private Employee emp;
    private SalaryComponent basicComp;
    private SalaryComponent pfComp;

    @BeforeEach
    void setUp() {
        service = new EmployeeSalaryBreakdownService(
                employeeRepository, structureRepository, componentRepository,
                overrideRepository, auditLogRepository, auditTrailService);

        emp = new Employee();
        emp.setId(7L);
        emp.setFirstName("Varma");
        emp.setEmployeeCode("EMP007");
        emp.setDesignation("Backend Engineer");

        basicComp = new SalaryComponent();
        basicComp.setId(1L);
        basicComp.setName("Basic");
        basicComp.setType("EARNING");
        basicComp.setDefaultValue(40000.0);

        pfComp = new SalaryComponent();
        pfComp.setId(2L);
        pfComp.setName("PF");
        pfComp.setType("DEDUCTION");
        pfComp.setDefaultValue(1800.0);
    }

    @Test
    void getBreakdownUpdateOverridesAndAuditLog() {
        Map<String, Double> structMap = new LinkedHashMap<>();
        structMap.put("Basic", 45000.0);
        structMap.put("PF", 1800.0);

        SalaryStructure structure = new SalaryStructure();
        structure.setDesignation("Backend Engineer");
        structure.setComponents(structMap);

        when(employeeRepository.findById(7L)).thenReturn(Optional.of(emp));
        when(employeeRepository.existsById(7L)).thenReturn(true);
        when(componentRepository.findAll()).thenReturn(List.of(basicComp, pfComp));
        when(componentRepository.findById(1L)).thenReturn(Optional.of(basicComp));
        when(structureRepository.findByDesignationIgnoreCase("Backend Engineer")).thenReturn(Optional.of(structure));
        when(overrideRepository.findByEmployeeId(7L)).thenReturn(List.of());

        EmployeeSalaryBreakdownService.SalaryBreakdownResponse initial = service.getSalaryBreakdown(7L);
        assertEquals(45000.0, initial.grossEarnings());
        assertEquals(1800.0, initial.totalDeductions());
        assertEquals(43200.0, initial.netPay());

        assertThrows(ResponseStatusException.class,
                () -> service.updateSalaryOverrides(7L,
                        new EmployeeSalaryBreakdownService.UpdateOverridesRequest("no", List.of()), "hr"));
        assertThrows(ResponseStatusException.class,
                () -> service.updateSalaryOverrides(7L,
                        new EmployeeSalaryBreakdownService.UpdateOverridesRequest("Valid reason", null), "hr"));
        assertThrows(ResponseStatusException.class,
                () -> service.updateSalaryOverrides(7L,
                        new EmployeeSalaryBreakdownService.UpdateOverridesRequest("Valid reason",
                                List.of(new EmployeeSalaryBreakdownService.OverrideItemRequest(1L, -5.0))), "hr"));

        EmployeeSalaryOverride savedOv = new EmployeeSalaryOverride();
        savedOv.setEmployeeId(7L);
        savedOv.setComponentId(1L);
        savedOv.setOverrideAmount(50000.0);

        when(overrideRepository.findByEmployeeIdAndComponentId(7L, 1L)).thenReturn(Optional.empty());
        when(overrideRepository.findByEmployeeId(7L)).thenReturn(List.of(), List.of(savedOv));

        EmployeeSalaryBreakdownService.UpdateOverridesRequest req =
                new EmployeeSalaryBreakdownService.UpdateOverridesRequest(
                        "Annual performance revision",
                        List.of(new EmployeeSalaryBreakdownService.OverrideItemRequest(1L, 50000.0)));

        EmployeeSalaryBreakdownService.SalaryBreakdownResponse updated =
                service.updateSalaryOverrides(7L, req, "hr@hrms.test");
        assertEquals(50000.0, updated.grossEarnings());
        verify(auditLogRepository).save(any());
        verify(auditTrailService).recordMutation(eq("SALARY_OVERRIDES_UPDATED"), any(), eq(7L), any(), any(), any());

        SalaryOverrideAuditLog logEntry = new SalaryOverrideAuditLog();
        logEntry.setId(11L);
        logEntry.setComponentName("Basic");
        logEntry.setOldAmount(45000.0);
        logEntry.setNewAmount(50000.0);
        logEntry.setReason("Annual performance revision");
        logEntry.setChangedBy("hr@hrms.test");
        logEntry.setChangedAt(LocalDateTime.now());
        when(auditLogRepository.findByEmployeeIdOrderByChangedAtDescIdDesc(7L)).thenReturn(List.of(logEntry));

        assertEquals(1, service.getSalaryAuditLog(7L).size());
    }

    @Test
    void autoCreateComponent_notFoundAndClearOverride() {
        when(employeeRepository.findById(404L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(ResponseStatusException.class, () -> service.getSalaryBreakdown(404L)).getStatusCode());

        when(employeeRepository.existsById(404L)).thenReturn(false);
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(ResponseStatusException.class, () -> service.getSalaryAuditLog(404L)).getStatusCode());

        Map<String, Double> structWithNewComp = new LinkedHashMap<>();
        structWithNewComp.put("Special Allowance", 5000.0);
        SalaryStructure structure = new SalaryStructure();
        structure.setDesignation("Backend Engineer");
        structure.setComponents(structWithNewComp);

        when(employeeRepository.findById(7L)).thenReturn(Optional.of(emp));
        when(componentRepository.findAll()).thenReturn(List.of());
        when(structureRepository.findByDesignationIgnoreCase("Backend Engineer")).thenReturn(Optional.of(structure));
        when(overrideRepository.findByEmployeeId(7L)).thenReturn(List.of());
        when(componentRepository.save(any(SalaryComponent.class))).thenAnswer(inv -> {
            SalaryComponent sc = inv.getArgument(0);
            sc.setId(99L);
            return sc;
        });

        EmployeeSalaryBreakdownService.SalaryBreakdownResponse createdCompResp = service.getSalaryBreakdown(7L);
        assertEquals(5000.0, createdCompResp.grossEarnings());
        verify(auditTrailService).recordMutation(eq("SALARY_COMPONENT_CREATED"), eq("SalaryComponent"), eq(99L), isNull(), any(), any());

        Employee noStructEmp = new Employee();
        noStructEmp.setId(8L);
        noStructEmp.setFirstName("Kiran");
        noStructEmp.setDesignation("Unknown Role");

        EmployeeSalaryOverride existingOv = new EmployeeSalaryOverride();
        existingOv.setEmployeeId(8L);
        existingOv.setComponentId(1L);
        existingOv.setOverrideAmount(42000.0);

        when(employeeRepository.findById(8L)).thenReturn(Optional.of(noStructEmp));
        when(structureRepository.findByDesignationIgnoreCase("Unknown Role")).thenReturn(Optional.empty());
        when(structureRepository.findAll()).thenReturn(List.of());
        when(componentRepository.findAll()).thenReturn(List.of(basicComp, pfComp));
        when(componentRepository.findById(1L)).thenReturn(Optional.of(basicComp));
        when(overrideRepository.findByEmployeeIdAndComponentId(8L, 1L)).thenReturn(Optional.of(existingOv));
        when(overrideRepository.findByEmployeeId(8L)).thenReturn(List.of(existingOv), List.of());

        EmployeeSalaryBreakdownService.UpdateOverridesRequest clearReq =
                new EmployeeSalaryBreakdownService.UpdateOverridesRequest(
                        "Remove special allowance",
                        List.of(new EmployeeSalaryBreakdownService.OverrideItemRequest(1L, null)));
        service.updateSalaryOverrides(8L, clearReq, null);
        verify(overrideRepository).delete(existingOv);
    }
}