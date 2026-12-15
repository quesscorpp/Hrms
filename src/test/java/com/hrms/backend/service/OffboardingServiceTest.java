package com.hrms.backend.service;

import com.hrms.backend.entity.Asset;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.OffboardingRequest;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.repository.AssetRepository;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OffboardingRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OffboardingServiceTest {

    @Mock private OffboardingRequestRepository offboardingRepository;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private AssetRepository assetRepository;
    @Mock private AuditLogRepository auditLogRepository;

    private OffboardingService offboardingService;
    private Employee activeEmp;

    @BeforeEach
    void setUp() {
        offboardingService = new OffboardingService(
                offboardingRepository, employeeRepository, assetRepository, auditLogRepository);

        Organization org = new Organization();
        org.setId(1L);

        activeEmp = new Employee();
        activeEmp.setId(50L);
        activeEmp.setFirstName("Varma");
        activeEmp.setLastName("Dev");
        activeEmp.setEmployeeCode("EMP050");
        activeEmp.setStatus("ACTIVE");
        activeEmp.setOrganization(org);
    }

    @Test
    void offboardingLifecycle_initiateClearKanbanAndSettleFnf() {
        OffboardingRequest payload = new OffboardingRequest();
        assertThrows(ResponseStatusException.class, () -> offboardingService.initiate(payload, "hr"));

        payload.setEmployeeId(50L);
        payload.setResignationDate(LocalDate.now());
        payload.setLastWorkingDay(LocalDate.now().minusDays(1));
        when(employeeRepository.findById(50L)).thenReturn(Optional.of(activeEmp));
        assertThrows(ResponseStatusException.class, () -> offboardingService.initiate(payload, "hr"));

        payload.setLastWorkingDay(LocalDate.now().plusDays(15));
        payload.setReason("Personal growth");

        when(offboardingRepository.existsByEmployeeIdAndStatusNotIn(eq(50L), any())).thenReturn(true);
        assertThrows(ResponseStatusException.class, () -> offboardingService.initiate(payload, "hr"));

        when(offboardingRepository.existsByEmployeeIdAndStatusNotIn(eq(50L), any())).thenReturn(false);
        when(offboardingRepository.save(any())).thenAnswer(inv -> {
            OffboardingRequest r = inv.getArgument(0);
            if (r.getId() == null) r.setId(77L);
            return r;
        });

        OffboardingRequest req = offboardingService.initiate(payload, "hr");
        assertEquals("INITIATED", req.getStatus());
        assertEquals("HR_PENDING", offboardingService.computeKanbanStatus(req));

        when(offboardingRepository.findById(77L)).thenReturn(Optional.of(req));
        when(offboardingRepository.findTopByEmployeeIdOrderByCreatedAtDesc(50L)).thenReturn(Optional.of(req));
        when(offboardingRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(req));
        when(employeeRepository.findAllById(any())).thenReturn(List.of(activeEmp));

        offboardingService.submitHandoverNotes(77L, "KT docs shared on Confluence", "emp");
        assertThrows(ResponseStatusException.class,
                () -> offboardingService.submitHandoverNotes(77L, "Edit attempt", "emp"));

        Asset unreturned = new Asset();
        unreturned.setAssetTag("LAP-001");
        unreturned.setName("Laptop");
        unreturned.setStatus("ASSIGNED");
        when(assetRepository.findByAssignedEmployeeIdOrderByUpdatedAtDesc(50L)).thenReturn(List.of(unreturned));
        assertThrows(ResponseStatusException.class,
                () -> offboardingService.settleFnf(77L, new BigDecimal("50000"), "fin"));

        Map<String, Object> itCard = offboardingService.updateKanbanStatus(77L, "IT_PENDING", "mgr");
        assertEquals("IT_PENDING", itCard.get("status"));

        offboardingService.clearIt(77L, "Laptop wiped", "it");
        offboardingService.clearManager(77L, "KT complete", "mgr");
        offboardingService.clearFinance(77L, "No dues", "fin");

        when(assetRepository.findByAssignedEmployeeIdOrderByUpdatedAtDesc(50L)).thenReturn(List.of());
        when(assetRepository.countByAssignedEmployeeIdAndStatusIgnoreCase(50L, "ASSIGNED")).thenReturn(0L);

        assertThrows(ResponseStatusException.class,
                () -> offboardingService.settleFnf(77L, new BigDecimal("-10"), "fin"));

        Map<String, Object> summary = offboardingService.getChecklistSummary(77L);
        assertEquals(true, summary.get("fnfReady"));
        assertEquals(1, offboardingService.listKanbanCards(null).size());
        assertEquals(1, offboardingService.listRequests(null).size());
        assertEquals(req, offboardingService.getByEmployee(50L));

        OffboardingRequest completed = offboardingService.settleFnf(77L, new BigDecimal("75000"), "fin");
        assertEquals("COMPLETED", completed.getStatus());
        assertEquals("EXITED", activeEmp.getStatus());

        assertThrows(ResponseStatusException.class, () -> offboardingService.clearIt(77L, "late", "it"));
    }

    @Test
    void kanbanTransitionsAndNotFound() {
        when(offboardingRepository.findTopByEmployeeIdOrderByCreatedAtDesc(999L)).thenReturn(Optional.empty());
        assertThrows(ResponseStatusException.class, () -> offboardingService.getByEmployee(999L));

        OffboardingRequest req = new OffboardingRequest();
        req.setId(88L);
        req.setEmployeeId(50L);
        req.setStatus("INITIATED");
        req.setItClearanceStatus("PENDING");
        req.setFinanceClearanceStatus("PENDING");
        req.setManagerClearanceStatus("PENDING");

        when(offboardingRepository.findById(88L)).thenReturn(Optional.of(req));
        when(offboardingRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(employeeRepository.findById(50L)).thenReturn(Optional.of(activeEmp));

        assertEquals("HR_PENDING", offboardingService.updateKanbanStatus(88L, "HR_PENDING", "hr").get("status"));
        assertEquals("FINANCE_PENDING", offboardingService.updateKanbanStatus(88L, "FINANCE_PENDING", "it").get("status"));

        // Invalid Kanban column throws BAD_REQUEST
        assertThrows(ResponseStatusException.class,
                () -> offboardingService.updateKanbanStatus(88L, "INVALID_STAGE", "fin"));

        // Unreturned assigned asset blocks COMPLETED transition
        Asset unreturned = new Asset();
        unreturned.setAssetTag("LAP-088");
        unreturned.setStatus("ASSIGNED");
        when(assetRepository.findByAssignedEmployeeIdOrderByUpdatedAtDesc(50L)).thenReturn(List.of(unreturned));
        assertThrows(ResponseStatusException.class,
                () -> offboardingService.updateKanbanStatus(88L, "COMPLETED", "fin"));

        req.setItClearanceStatus("CLEARED");
        when(assetRepository.findByAssignedEmployeeIdOrderByUpdatedAtDesc(50L)).thenReturn(List.of());
        Map<String, Object> done = offboardingService.updateKanbanStatus(88L, "COMPLETED", "fin");
        assertEquals("COMPLETED", done.get("status"));
    }
}