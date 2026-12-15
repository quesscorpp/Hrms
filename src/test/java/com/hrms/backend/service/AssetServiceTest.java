package com.hrms.backend.service;

import com.hrms.backend.entity.Asset;
import com.hrms.backend.entity.AssetHistory;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.repository.AssetHistoryRepository;
import com.hrms.backend.repository.AssetRepository;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.EmployeeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AssetServiceTest {

    @Mock private AssetRepository assetRepository;
    @Mock private AssetHistoryRepository assetHistoryRepository;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private AuditLogRepository auditLogRepository;

    private AssetService assetService;
    private Employee activeEmp;

    @BeforeEach
    void setUp() {
        assetService = new AssetService(assetRepository, assetHistoryRepository, employeeRepository, auditLogRepository);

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

        Asset patch = new Asset();
        patch.setConditionStatus("FAIR");
        patch.setSerialNumber("SN999");
        patch.setModel("M3 Pro");
        Asset updated = assetService.updateAsset(10L, patch, "hr");
        assertEquals("FAIR", updated.getConditionStatus());

        Asset handover = assetService.requestHandover(10L, 50L, "GOOD", "New joiner", "hr");
        assertEquals("PENDING_HANDOVER", handover.getStatus());

        when(assetRepository.findByStatusIgnoreCaseOrderByUpdatedAtDesc("PENDING_HANDOVER")).thenReturn(List.of(handover));
        when(assetRepository.findByStatusIgnoreCaseOrderByUpdatedAtDesc("ASSIGNED")).thenReturn(List.of());
        assertEquals(1, assetService.listPendingHandovers().size());

        Asset approved = assetService.approveHandover(10L, "Approved", "mgr");
        assertEquals("ASSIGNED", approved.getStatus());
        assertThrows(ResponseStatusException.class, () -> assetService.approveHandover(10L, "Again", "mgr"));

        Asset statusPatch = new Asset();
        statusPatch.setStatus("AVAILABLE");
        ResponseStatusException statusConflict = assertThrows(ResponseStatusException.class,
                () -> assetService.updateAsset(10L, statusPatch, "hr"));
        assertEquals(HttpStatus.CONFLICT, statusConflict.getStatusCode());

        assertThrows(ResponseStatusException.class, () -> assetService.deleteAsset(10L, "hr"));

        when(assetRepository.findByAssignedEmployeeIdOrderByUpdatedAtDesc(50L)).thenReturn(List.of(approved));
        when(assetRepository.findByStatusIgnoreCaseOrderByUpdatedAtDesc("ASSIGNED")).thenReturn(List.of(approved));
        when(assetRepository.findAllByOrderByUpdatedAtDesc()).thenReturn(List.of(approved));
        assertEquals(1, assetService.listAssets(null, 50L).size());
        assertEquals(1, assetService.listAssets("ASSIGNED", null).size());
        assertEquals(1, assetService.listAssets(null, null).size());

        when(assetHistoryRepository.findByAssetIdOrderByPerformedAtDesc(10L)).thenReturn(List.of(new AssetHistory()));
        assertEquals(1, assetService.getAssetHistory(10L).size());

        Asset returned = assetService.returnAsset(10L, "DAMAGED", "Screen cracked", "it");
        assertEquals("MAINTENANCE", returned.getStatus());
        assertNull(returned.getAssignedEmployeeId());

        assetService.deleteAsset(10L, "hr");
        verify(assetRepository).delete(returned);

        returned.setStatus("AVAILABLE");
        Asset assigned = assetService.assignAsset(10L, 50L, "GOOD", "Direct issue", "it");
        assertEquals("ASSIGNED", assigned.getStatus());
    }

    @Test
    void inactiveEmployeeBlockedAndNotFound() {
        when(assetRepository.findById(404L)).thenReturn(Optional.empty());
        assertThrows(ResponseStatusException.class, () -> assetService.getAsset(404L));

        Asset avail = new Asset();
        avail.setId(20L);
        avail.setAssetTag("MON-002");
        avail.setStatus("AVAILABLE");
        when(assetRepository.findById(20L)).thenReturn(Optional.of(avail));

        Employee inactive = new Employee();
        inactive.setId(60L);
        inactive.setStatus("INACTIVE");
        when(employeeRepository.findById(60L)).thenReturn(Optional.of(inactive));

        assertThrows(ResponseStatusException.class,
                () -> assetService.assignAsset(20L, 60L, "GOOD", null, "hr"));
        assertThrows(ResponseStatusException.class,
                () -> assetService.requestHandover(20L, 60L, "GOOD", null, "hr"));
    }
}