package com.hrms.backend.controller;

import com.hrms.backend.entity.Asset;
import com.hrms.backend.service.AssetService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AssetControllerTest {

    @Mock
    private AssetService assetService;

    private AssetController controller;
    private Authentication adminAuth;

    @BeforeEach
    void setUp() {
        controller = new AssetController(assetService);
        adminAuth = new UsernamePasswordAuthenticationToken("admin@hrms.test", "pw", List.of());
    }

    @Test
    void crudHandoverAndQueryFlows() {
        Asset input = new Asset();
        input.setAssetTag("AST-101");
        input.setName("ThinkPad Laptop");

        Asset saved = new Asset();
        saved.setId(1L);
        saved.setAssetTag("AST-101");
        saved.setStatus("AVAILABLE");

        when(assetService.createAsset(any(Asset.class), eq("admin@hrms.test"))).thenReturn(saved);
        ResponseEntity<?> created = controller.createAsset(input, adminAuth);
        assertEquals(HttpStatus.CREATED, created.getStatusCode());

        when(assetService.listAssets("AVAILABLE", null)).thenReturn(List.of(saved));
        assertEquals(HttpStatus.OK, controller.listAssets("AVAILABLE", null).getStatusCode());

        when(assetService.listPendingHandovers()).thenReturn(List.of());
        assertEquals(HttpStatus.OK, controller.listPendingHandovers().getStatusCode());

        when(assetService.approveHandover(10L, "Approved", "admin@hrms.test")).thenReturn(saved);
        assertEquals(HttpStatus.OK,
                controller.approveHandover(10L, Map.of("comment", "Approved"), adminAuth).getStatusCode());

        when(assetService.getAsset(1L)).thenReturn(saved);
        assertEquals(HttpStatus.OK, controller.getAsset(1L).getStatusCode());

        when(assetService.updateAsset(eq(1L), any(Asset.class), eq("admin@hrms.test"))).thenReturn(saved);
        assertEquals(HttpStatus.OK, controller.updateAsset(1L, input, adminAuth).getStatusCode());

        when(assetService.assignAsset(1L, 5L, "GOOD", "Handed over", "admin@hrms.test")).thenReturn(saved);
        assertEquals(HttpStatus.OK,
                controller.assignAsset(1L, Map.of("employeeId", 5, "conditionStatus", "GOOD", "handoverNotes", "Handed over"), adminAuth)
                        .getStatusCode());

        when(assetService.requestHandover(1L, 5L, "GOOD", "Req", "admin@hrms.test")).thenReturn(saved);
        assertEquals(HttpStatus.OK,
                controller.requestHandover(1L, Map.of("employeeId", 5, "conditionStatus", "GOOD", "handoverNotes", "Req"), adminAuth)
                        .getStatusCode());

        when(assetService.returnAsset(1L, "GOOD", "Clean", "admin@hrms.test")).thenReturn(saved);
        assertEquals(HttpStatus.OK,
                controller.returnAsset(1L, Map.of("returnCondition", "GOOD", "notes", "Clean"), adminAuth)
                        .getStatusCode());

        when(assetService.getAssetHistory(1L)).thenReturn(List.of());
        assertEquals(HttpStatus.OK, controller.getAssetHistory(1L).getStatusCode());

        when(assetService.listAssets(null, 5L)).thenReturn(List.of(saved));
        assertEquals(HttpStatus.OK, controller.getEmployeeAssets(5L).getStatusCode());

        doNothing().when(assetService).deleteAsset(1L, "admin@hrms.test");
        assertEquals(HttpStatus.OK, controller.deleteAsset(1L, adminAuth).getStatusCode());
        verify(assetService).deleteAsset(1L, "admin@hrms.test");
    }
}