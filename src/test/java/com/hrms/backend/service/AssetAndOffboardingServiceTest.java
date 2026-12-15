package com.hrms.backend.service;

import com.hrms.backend.entity.Asset;
import com.hrms.backend.entity.AssetHistory;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.OffboardingRequest;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.repository.AssetHistoryRepository;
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
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AssetAndOffboardingServiceTest {

    @Mock private AssetRepository assetRepository;
    @Mock private AssetHistoryRepository assetHistoryRepository;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private OffboardingRequestRepository offboardingRepository;

    private AssetService assetService;
    private OffboardingService offboardingService;

    private Employee activeEmp;

    @BeforeEach
    void setUp() {
        assetService = new AssetService(assetRepository, assetHistoryRepository, employeeRepository, auditLogRepository);
        offboardingService = new OffboardingService(offboardingRepository, employeeRepository, assetRepository, auditLogRepository);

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

    // ==================== ASSET SERVICE TESTS ====================

    @Test
    void assetLifecycle_createUpdateHandoverAssignReturnDelete() {
        Asset bad = new Asset();
        assertThrows(ResponseStatusException.class, () -> assetService.createAsset(bad, "hr"));
        bad.setAssetTag("lap-001");
        assertThrows(ResponseStatusException.class, () -> assetService.createAsset(bad, "hr"));
        bad.setName("MacBook Pro");
        assertThrows(ResponseStatusException.class, () -> assetService.createAsset(bad, "hr"));

        bad.setCategory("laptop");
        when(assetRepository.existsByAssetTagIgnoreCase("LAP-001")).thenReturn(true);
        assertThrows(ResponseStatusException.class, () -> assetService.createAsset(bad, "hr"));

        when(assetRepository.existsByAssetTagIgnoreCase("LAP-001")).thenReturn(false);
        when(assetRepository.save(any())).thenAnswer(inv -> {
            Asset a = inv.getArgument(0);
            if (a.getId() == null) a.setId(10L);
            return a;
        });

        Asset created = assetService.createAsset(bad, "hr@hrms.test");
        assertEquals("LAP-001", created.getAssetTag());
        assertEquals("AVAILABLE", created.getStatus());

        when(assetRepository.findById(10L)).thenReturn(Optional.of(created));
        when(employeeRepository.findById(50L)).thenReturn(Optional.of(activeEmp));
        when(employeeRepository.findAllById(any())).thenReturn(List.of(activeEmp));

        // Update condition
        Asset patch = new Asset();
        patch.setConditionStatus("FAIR");
        patch.setSerialNumber("SN999");
        patch.setModel("M3 Pro");
        Asset updated = assetService.updateAsset(10L, patch, "hr");
        assertEquals("FAIR", updated.getConditionStatus());

        // Handover request & approval
        Asset handover = assetService.requestHandover(10L, 50L, "GOOD", "New joiner", "hr");
        assertEquals("PENDING_HANDOVER", handover.getStatus());

        when(assetRepository.findByStatusIgnoreCaseOrderByUpdatedAtDesc("PENDING_HANDOVER")).thenReturn(List.of(handover));
        when(assetRepository.findByStatusIgnoreCaseOrderByUpdatedAtDesc("ASSIGNED")).thenReturn(List.of());
        assertEquals(1, assetService.listPendingHandovers().size());

        Asset approved = assetService.approveHandover(10L, "Approved", "mgr");
        assertEquals("ASSIGNED", approved.getStatus());
        assertThrows(ResponseStatusException.class, () -> assetService.approveHandover(10L, "Again", "mgr"));

        // Cannot delete while assigned
        assertThrows(ResponseStatusException.class, () -> assetService.deleteAsset(10L, "hr"));

        // List assets & history
        when(assetRepository.findByAssignedEmployeeIdOrderByUpdatedAtDesc(50L)).thenReturn(List.of(approved));
        when(assetRepository.findByStatusIgnoreCaseOrderByUpdatedAtDesc("ASSIGNED")).thenReturn(List.of(approved));
        when(assetRepository.findAllByOrderByUpdatedAtDesc()).thenReturn(List.of(approved));
        assertEquals(1, assetService.listAssets(null, 50L).size());
        assertEquals(1, assetService.listAssets("ASSIGNED", null).size());
        assertEquals(1, assetService.listAssets(null, null).size());

        when(assetHistoryRepository.findByAssetIdOrderByPerformedAtDesc(10L)).thenReturn(List.of(new AssetHistory()));
        assertEquals(1, assetService.getAssetHistory(10L).size());

        // Return asset damaged -> MAINTENANCE
        Asset returned = assetService.returnAsset(10L, "DAMAGED", "Screen cracked", "it");
        assertEquals("MAINTENANCE", returned.getStatus());
        assertNull(returned.getAssignedEmployeeId());

        // Delete now succeeds
        assetService.deleteAsset(10L, "hr");
        verify(assetRepository).delete(returned);

        // Direct assign flow
        returned.setStatus("AVAILABLE");
        Asset assigned = assetService.assignAsset(10L, 50L, "GOOD", "Direct issue", "it");
        assertEquals("ASSIGNED", assigned.getStatus());
    }

    // ==================== OFFBOARDING SERVICE TESTS ====================

    @Test
    void offboardingLifecycle_initiateClearKanbanAndSettleFnf() {
        OffboardingRequest payload = new OffboardingRequest();
        assertThrows(ResponseStatusException.class, () -> offboardingService.initiate(payload, "hr"));

        payload.setEmployeeId(50L);
        payload.setResignationDate(LocalDate.now());
        payload.setLastWorkingDay(LocalDate.now().plusDays(15));
        payload.setReason("Personal growth");

        when(employeeRepository.findById(50L)).thenReturn(Optional.of(activeEmp));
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

        // Handover notes submitted & locked read-only
        offboardingService.submitHandoverNotes(77L, "KT docs shared on Confluence", "emp");
        assertThrows(ResponseStatusException.class,
                () -> offboardingService.submitHandoverNotes(77L, "Edit attempt", "emp"));

        // F&F blocked before clearances & unreturned asset
        Asset unreturned = new Asset();
        unreturned.setAssetTag("LAP-001");
        unreturned.setName("Laptop");
        unreturned.setStatus("ASSIGNED");
        when(assetRepository.findByAssignedEmployeeIdOrderByUpdatedAtDesc(50L)).thenReturn(List.of(unreturned));
        assertThrows(ResponseStatusException.class,
                () -> offboardingService.settleFnf(77L, new BigDecimal("50000"), "fin"));

        // Kanban transitions
        Map<String, Object> itCard = offboardingService.updateKanbanStatus(77L, "IT_PENDING", "mgr");
        assertEquals("IT_PENDING", itCard.get("status"));

        offboardingService.clearIt(77L, "Laptop wiped", "it");
        offboardingService.clearManager(77L, "KT complete", "mgr");
        offboardingService.clearFinance(77L, "No dues", "fin");

        // Asset returned -> blockers cleared
        when(assetRepository.findByAssignedEmployeeIdOrderByUpdatedAtDesc(50L)).thenReturn(List.of());
        when(assetRepository.countByAssignedEmployeeIdAndStatusIgnoreCase(50L, "ASSIGNED")).thenReturn(0L);

        Map<String, Object> summary = offboardingService.getChecklistSummary(77L);
        assertEquals(true, summary.get("fnfReady"));
        assertEquals(1, offboardingService.listKanbanCards(null).size());
        assertEquals(req, offboardingService.getByEmployee(50L));

        // Settle F&F -> employee marked EXITED
        OffboardingRequest completed = offboardingService.settleFnf(77L, new BigDecimal("75000"), "fin");
        assertEquals("COMPLETED", completed.getStatus());
        assertEquals("EXITED", activeEmp.getStatus());

        // Immutable once completed
        assertThrows(ResponseStatusException.class, () -> offboardingService.clearIt(77L, "late", "it"));
    }
}