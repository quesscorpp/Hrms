package com.hrms.backend.controller;

import com.hrms.backend.entity.OffboardingRequest;
import com.hrms.backend.service.OffboardingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/offboarding")
@CrossOrigin(originPatterns = "*")
@Tag(name = "Offboarding Clearance Workflow (N-5.3)", description = "Exit checklist state machine, read-only employee handover notes, and F&F settlement clearance guard")
public class OffboardingController {

    private final OffboardingService offboardingService;

    public OffboardingController(OffboardingService offboardingService) {
        this.offboardingService = offboardingService;
    }

    @Operation(summary = "Initiate employee offboarding workflow")
    @PostMapping
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> initiate(@RequestBody OffboardingRequest request, Authentication auth) {
        OffboardingRequest created = offboardingService.initiate(request, resolveActor(auth));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @Operation(summary = "List offboarding requests with Kanban status, exitDate, employeeName, and blockers")
    @GetMapping
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'FINANCE_ADMIN', 'IT_ADMIN', 'MANAGER', 'SUPER_ADMIN')")
    public ResponseEntity<?> listRequests(@RequestParam(required = false) String status) {
        return ResponseEntity.ok(offboardingService.listKanbanCards(status));
    }

    @Operation(summary = "Update offboarding Kanban status (HR_PENDING, IT_PENDING, FINANCE_PENDING, COMPLETED)")
    @PatchMapping("/{id}")
    @PreAuthorize("hasAnyRole('HR_ADMIN', 'FINANCE_ADMIN', 'IT_ADMIN', 'MANAGER', 'SUPER_ADMIN')")
    public ResponseEntity<?> updateKanbanStatus(@PathVariable Long id,
                                                @RequestBody Map<String, Object> payload,
                                                Authentication auth) {
        String status = payload != null && payload.get("status") != null
                ? payload.get("status").toString() : null;
        return ResponseEntity.ok(offboardingService.updateKanbanStatus(id, status, resolveActor(auth)));
    }

    @Operation(summary = "Get offboarding clearance checklist summary including F&F blockers")
    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getSummary(@PathVariable Long id) {
        return ResponseEntity.ok(offboardingService.getChecklistSummary(id));
    }

    @Operation(summary = "Get latest offboarding record for an employee")
    @GetMapping("/employee/{employeeId}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getByEmployee(@PathVariable Long employeeId) {
        return ResponseEntity.ok(offboardingService.getByEmployee(employeeId));
    }

    @Operation(summary = "Submit employee handover notes (locks read-only after submission)")
    @PutMapping("/{id}/handover-notes")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> submitHandoverNotes(@PathVariable Long id,
                                                 @RequestBody Map<String, Object> payload,
                                                 Authentication auth) {
        String notes = payload.get("handoverNotes") != null ? payload.get("handoverNotes").toString() : null;
        return ResponseEntity.ok(offboardingService.submitHandoverNotes(id, notes, resolveActor(auth)));
    }

    @Operation(summary = "Mark IT department clearance as CLEARED")
    @PutMapping("/{id}/clearance/it")
    @PreAuthorize("hasAnyRole('IT_ADMIN', 'HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> clearIt(@PathVariable Long id,
                                     @RequestBody(required = false) Map<String, Object> payload,
                                     Authentication auth) {
        String notes = payload != null && payload.get("notes") != null ? payload.get("notes").toString() : null;
        return ResponseEntity.ok(offboardingService.clearIt(id, notes, resolveActor(auth)));
    }

    @Operation(summary = "Mark Finance department clearance as CLEARED")
    @PutMapping("/{id}/clearance/finance")
    @PreAuthorize("hasAnyRole('FINANCE_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> clearFinance(@PathVariable Long id,
                                          @RequestBody(required = false) Map<String, Object> payload,
                                          Authentication auth) {
        String notes = payload != null && payload.get("notes") != null ? payload.get("notes").toString() : null;
        return ResponseEntity.ok(offboardingService.clearFinance(id, notes, resolveActor(auth)));
    }

    @Operation(summary = "Mark Manager clearance as CLEARED")
    @PutMapping("/{id}/clearance/manager")
    @PreAuthorize("hasAnyRole('MANAGER', 'HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> clearManager(@PathVariable Long id,
                                          @RequestBody(required = false) Map<String, Object> payload,
                                          Authentication auth) {
        String notes = payload != null && payload.get("notes") != null ? payload.get("notes").toString() : null;
        return ResponseEntity.ok(offboardingService.clearManager(id, notes, resolveActor(auth)));
    }

    @Operation(summary = "Settle Full & Final (blocked with 409 Conflict if IT/Finance clearance is pending or assets are unreturned)")
    @PostMapping("/{id}/settle-fnf")
    @PreAuthorize("hasAnyRole('FINANCE_ADMIN', 'HR_ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> settleFnf(@PathVariable Long id,
                                       @RequestBody(required = false) Map<String, Object> payload,
                                       Authentication auth) {
        BigDecimal fnfAmount = null;
        if (payload != null && payload.get("fnfAmount") != null) {
            fnfAmount = new BigDecimal(payload.get("fnfAmount").toString());
        }
        return ResponseEntity.ok(offboardingService.settleFnf(id, fnfAmount, resolveActor(auth)));
    }

    private String resolveActor(Authentication auth) {
        return (auth != null && auth.getName() != null) ? auth.getName() : "SYSTEM";
    }
}