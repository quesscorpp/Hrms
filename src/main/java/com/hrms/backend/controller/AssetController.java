package com.hrms.backend.controller;

import com.hrms.backend.entity.Asset;
import com.hrms.backend.service.AssetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/assets")
@CrossOrigin(originPatterns = "*")
@Tag(name = "Asset Management (N-5.1)", description = "Asset inventory CRUD, assignment/return handover tracking, and active-employee delete guard")
public class AssetController {

    private final AssetService assetService;

    public AssetController(AssetService assetService) {
        this.assetService = assetService;
    }

    @Operation(summary = "Create a new company asset")
    @PostMapping
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'IT_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> createAsset(@RequestBody Asset asset, Authentication auth) {
        Asset created = assetService.createAsset(asset, resolveActor(auth));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @Operation(summary = "List assets with optional status or employeeId filter")
    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> listAssets(@RequestParam(required = false) String status,
                                        @RequestParam(required = false) Long employeeId) {
        return ResponseEntity.ok(assetService.listAssets(status, employeeId));
    }

    @Operation(summary = "List asset handovers waiting for manager approval")
    @GetMapping("/handovers/pending")
    @PreAuthorize("hasAnyRole('MANAGER', 'HR_ADMIN', 'IT_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> listPendingHandovers() {
        return ResponseEntity.ok(assetService.listPendingHandovers());
    }

    @Operation(summary = "Approve a pending asset handover")
    @PostMapping("/handovers/{id}/approve")
    @PreAuthorize("hasAnyRole('MANAGER', 'HR_ADMIN', 'IT_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> approveHandover(@PathVariable Long id,
                                             @RequestBody(required = false) Map<String, Object> payload,
                                             Authentication auth) {
        String comment = payload != null && payload.get("comment") != null
                ? payload.get("comment").toString() : null;
        return ResponseEntity.ok(assetService.approveHandover(id, comment, resolveActor(auth)));
    }

    @Operation(summary = "Get asset by ID")
    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getAsset(@PathVariable Long id) {
        return ResponseEntity.ok(assetService.getAsset(id));
    }

    @Operation(summary = "Update asset metadata or condition")
    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'IT_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> updateAsset(@PathVariable Long id,
                                         @RequestBody Asset payload,
                                         Authentication auth) {
        return ResponseEntity.ok(assetService.updateAsset(id, payload, resolveActor(auth)));
    }

    @Operation(summary = "Assign an available asset to an active employee")
    @PostMapping("/{id}/assign")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'IT_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> assignAsset(@PathVariable Long id,
                                         @RequestBody Map<String, Object> payload,
                                         Authentication auth) {
        Long employeeId = payload.get("employeeId") instanceof Number n ? n.longValue() : null;
        String condition = payload.get("conditionStatus") != null ? payload.get("conditionStatus").toString() : null;
        String notes = payload.get("handoverNotes") != null ? payload.get("handoverNotes").toString() : null;
        return ResponseEntity.ok(assetService.assignAsset(id, employeeId, condition, notes, resolveActor(auth)));
    }

    @Operation(summary = "Request an asset handover for manager approval")
    @PostMapping("/{id}/request-handover")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'IT_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> requestHandover(@PathVariable Long id,
                                             @RequestBody Map<String, Object> payload,
                                             Authentication auth) {
        Long employeeId = payload.get("employeeId") instanceof Number n ? n.longValue() : null;
        String condition = payload.get("conditionStatus") != null ? payload.get("conditionStatus").toString() : null;
        String notes = payload.get("handoverNotes") != null ? payload.get("handoverNotes").toString() : null;
        return ResponseEntity.ok(assetService.requestHandover(id, employeeId, condition, notes, resolveActor(auth)));
    }

    @Operation(summary = "Record asset return and condition inspection")
    @PostMapping("/{id}/return")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'IT_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> returnAsset(@PathVariable Long id,
                                         @RequestBody(required = false) Map<String, Object> payload,
                                         Authentication auth) {
        String condition = payload != null && payload.get("returnCondition") != null
                ? payload.get("returnCondition").toString() : null;
        String notes = payload != null && payload.get("notes") != null
                ? payload.get("notes").toString() : null;
        return ResponseEntity.ok(assetService.returnAsset(id, condition, notes, resolveActor(auth)));
    }

    @Operation(summary = "Delete an asset (blocked with 409 Conflict if assigned to an active employee)")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'IT_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> deleteAsset(@PathVariable Long id, Authentication auth) {
        assetService.deleteAsset(id, resolveActor(auth));
        return ResponseEntity.ok(Map.of("message", "Asset deleted successfully", "id", id));
    }

    @Operation(summary = "Get handover and return history for an asset")
    @GetMapping("/{id}/history")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getAssetHistory(@PathVariable Long id) {
        return ResponseEntity.ok(assetService.getAssetHistory(id));
    }

    @Operation(summary = "List assets assigned to a specific employee")
    @GetMapping("/employee/{employeeId}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getEmployeeAssets(@PathVariable Long employeeId) {
        return ResponseEntity.ok(assetService.listAssets(null, employeeId));
    }

    private String resolveActor(Authentication auth) {
        return (auth != null && auth.getName() != null) ? auth.getName() : "SYSTEM";
    }
}