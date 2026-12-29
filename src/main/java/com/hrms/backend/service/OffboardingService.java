package com.hrms.backend.service;

import com.hrms.backend.entity.Asset;
import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.OffboardingRequest;
import com.hrms.backend.repository.AssetRepository;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OffboardingRequestRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class OffboardingService {

    private final OffboardingRequestRepository offboardingRepository;
    private final EmployeeRepository employeeRepository;
    private final AssetRepository assetRepository;
    private final AuditLogRepository auditLogRepository;

    public OffboardingService(OffboardingRequestRepository offboardingRepository,
                              EmployeeRepository employeeRepository,
                              AssetRepository assetRepository,
                              AuditLogRepository auditLogRepository) {
        this.offboardingRepository = offboardingRepository;
        this.employeeRepository = employeeRepository;
        this.assetRepository = assetRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional
    public OffboardingRequest initiate(OffboardingRequest payload, String actor) {
        if (payload.getEmployeeId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "employeeId is required");
        }
        Employee employee = employeeRepository.findByIdForUpdate(payload.getEmployeeId())
                .or(() -> employeeRepository.findById(payload.getEmployeeId()))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Employee not found: " + payload.getEmployeeId()));

        if (offboardingRepository.existsByEmployeeIdAndStatusNotIn(
                employee.getId(), List.of("COMPLETED", "CANCELLED"))) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "An active offboarding workflow already exists for employeeId=" + employee.getId());
        }

        LocalDate resignDate = payload.getResignationDate() != null ? payload.getResignationDate() : LocalDate.now();
        LocalDate lwd = payload.getLastWorkingDay() != null ? payload.getLastWorkingDay() : resignDate.plusDays(30);
        if (lwd.isBefore(resignDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "lastWorkingDay cannot be before resignationDate");
        }

        OffboardingRequest req = new OffboardingRequest();
        req.setOrganizationId(payload.getOrganizationId() != null
                ? payload.getOrganizationId()
                : (employee.getOrganization() != null ? employee.getOrganization().getId() : null));
        req.setEmployeeId(employee.getId());
        req.setResignationDate(resignDate);
        req.setLastWorkingDay(lwd);
        req.setReason(payload.getReason() != null ? payload.getReason().trim() : null);
        req.setStatus("INITIATED");
        req.setItClearanceStatus("PENDING");
        req.setFinanceClearanceStatus("PENDING");
        req.setManagerClearanceStatus("PENDING");
        req.setFnfSettled(false);
        req.setCreatedBy(resolveActor(actor));
        req.setCreatedAt(LocalDateTime.now());
        req.setUpdatedAt(LocalDateTime.now());

        OffboardingRequest saved = offboardingRepository.save(req);
        auditLogRepository.save(new AuditLog(
                "OFFBOARDING_INITIATED", "OffboardingRequest", saved.getId(), resolveActor(actor),
                "Initiated offboarding for employeeId=" + employee.getId() + " LWD=" + lwd));
        return saved;
    }

    @Transactional
    public OffboardingRequest submitHandoverNotes(Long id, String notes, String actor) {
        if (notes == null || notes.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "handoverNotes cannot be empty");
        }
        OffboardingRequest req = getRequest(id);
        assertMutable(req);

        if (req.getHandoverSubmittedAt() != null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Handover notes have already been submitted and are now read-only");
        }

        req.setHandoverNotes(notes.trim());
        req.setHandoverSubmittedAt(LocalDateTime.now());
        if ("INITIATED".equalsIgnoreCase(req.getStatus())) {
            req.setStatus("IN_PROGRESS");
        }
        req.setUpdatedAt(LocalDateTime.now());

        OffboardingRequest saved = offboardingRepository.save(req);
        auditLogRepository.save(new AuditLog(
                "OFFBOARDING_HANDOVER_SUBMITTED", "OffboardingRequest", saved.getId(), resolveActor(actor),
                "Employee handover notes submitted and locked read-only"));
        return saved;
    }

    @Transactional
    public OffboardingRequest clearIt(Long id, String notes, String actor) {
        OffboardingRequest req = getRequest(id);
        assertMutable(req);

        req.setItClearanceStatus("CLEARED");
        req.setItClearedBy(resolveActor(actor));
        req.setItClearedAt(LocalDateTime.now());
        req.setItNotes(notes != null ? notes.trim() : null);
        refreshWorkflowStatus(req);
        req.setUpdatedAt(LocalDateTime.now());

        OffboardingRequest saved = offboardingRepository.save(req);
        auditLogRepository.save(new AuditLog(
                "OFFBOARDING_IT_CLEARED", "OffboardingRequest", saved.getId(), resolveActor(actor),
                "IT clearance marked CLEARED for offboardingId=" + saved.getId()));
        return saved;
    }

    @Transactional
    public OffboardingRequest clearFinance(Long id, String notes, String actor) {
        OffboardingRequest req = getRequest(id);
        assertMutable(req);

        req.setFinanceClearanceStatus("CLEARED");
        req.setFinanceClearedBy(resolveActor(actor));
        req.setFinanceClearedAt(LocalDateTime.now());
        req.setFinanceNotes(notes != null ? notes.trim() : null);
        refreshWorkflowStatus(req);
        req.setUpdatedAt(LocalDateTime.now());

        OffboardingRequest saved = offboardingRepository.save(req);
        auditLogRepository.save(new AuditLog(
                "OFFBOARDING_FINANCE_CLEARED", "OffboardingRequest", saved.getId(), resolveActor(actor),
                "Finance clearance marked CLEARED for offboardingId=" + saved.getId()));
        return saved;
    }

    @Transactional
    public OffboardingRequest clearManager(Long id, String notes, String actor) {
        OffboardingRequest req = getRequest(id);
        assertMutable(req);

        req.setManagerClearanceStatus("CLEARED");
        req.setManagerClearedBy(resolveActor(actor));
        req.setManagerClearedAt(LocalDateTime.now());
        req.setManagerNotes(notes != null ? notes.trim() : null);
        refreshWorkflowStatus(req);
        req.setUpdatedAt(LocalDateTime.now());

        OffboardingRequest saved = offboardingRepository.save(req);
        auditLogRepository.save(new AuditLog(
                "OFFBOARDING_MANAGER_CLEARED", "OffboardingRequest", saved.getId(), resolveActor(actor),
                "Manager clearance marked CLEARED for offboardingId=" + saved.getId()));
        return saved;
    }

    @Transactional
    public OffboardingRequest settleFnf(Long id, BigDecimal fnfAmount, String actor) {
        OffboardingRequest req = getRequest(id);
        assertMutable(req);

        List<String> blockers = computeFnfBlockers(req);
        if (!blockers.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "F&F settlement blocked - incomplete clearances: " + String.join("; ", blockers));
        }

        if (fnfAmount != null && fnfAmount.compareTo(BigDecimal.ZERO) < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "fnfAmount cannot be negative");
        }

        req.setFnfSettled(true);
        req.setFnfSettledBy(resolveActor(actor));
        req.setFnfSettledAt(LocalDateTime.now());
        req.setFnfAmount(fnfAmount != null ? fnfAmount.setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        req.setStatus("COMPLETED");
        req.setUpdatedAt(LocalDateTime.now());

        OffboardingRequest saved = offboardingRepository.save(req);

        employeeRepository.findById(req.getEmployeeId()).ifPresent(emp -> {
            emp.setStatus("EXITED");
            employeeRepository.save(emp);
        });

        auditLogRepository.save(new AuditLog(
                "OFFBOARDING_FNF_SETTLED", "OffboardingRequest", saved.getId(), resolveActor(actor),
                "Settled F&F amount=" + saved.getFnfAmount() + " and marked employeeId=" + req.getEmployeeId() + " EXITED"));
        return saved;
    }

    @Transactional
    public Map<String, Object> updateKanbanStatus(Long id, String targetStatus, String actor) {
        if (targetStatus == null || targetStatus.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "status is required");
        }
        String normalized = targetStatus.trim().toUpperCase(Locale.ROOT);
        OffboardingRequest req = getRequest(id);
        assertMutable(req);
        String resolvedActor = resolveActor(actor);

        switch (normalized) {
            case "HR_PENDING" -> {
                req.setStatus("HR_PENDING");
                req.setUpdatedAt(LocalDateTime.now());
                req = offboardingRepository.save(req);
            }
            case "IT_PENDING" -> {
                if (!"CLEARED".equalsIgnoreCase(req.getManagerClearanceStatus())) {
                    req.setManagerClearanceStatus("CLEARED");
                    req.setManagerClearedBy(resolvedActor);
                    req.setManagerClearedAt(LocalDateTime.now());
                }
                req.setStatus("IT_PENDING");
                req.setUpdatedAt(LocalDateTime.now());
                req = offboardingRepository.save(req);
            }
            case "FINANCE_PENDING" -> {
                if (!"CLEARED".equalsIgnoreCase(req.getManagerClearanceStatus())) {
                    req.setManagerClearanceStatus("CLEARED");
                    req.setManagerClearedBy(resolvedActor);
                    req.setManagerClearedAt(LocalDateTime.now());
                }
                if (!"CLEARED".equalsIgnoreCase(req.getItClearanceStatus())) {
                    req.setItClearanceStatus("CLEARED");
                    req.setItClearedBy(resolvedActor);
                    req.setItClearedAt(LocalDateTime.now());
                }
                req.setStatus("FINANCE_PENDING");
                req.setUpdatedAt(LocalDateTime.now());
                req = offboardingRepository.save(req);
            }
            case "COMPLETED" -> {
                List<String> preBlockers = new ArrayList<>();
                if (!"CLEARED".equalsIgnoreCase(req.getItClearanceStatus())) {
                    preBlockers.add("IT clearance is PENDING");
                }
                preBlockers.addAll(computeAssetBlockers(req.getEmployeeId()));
                if (!preBlockers.isEmpty()) {
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "Cannot complete offboarding - blockers: " + String.join("; ", preBlockers));
                }
                if (!"CLEARED".equalsIgnoreCase(req.getFinanceClearanceStatus())) {
                    req.setFinanceClearanceStatus("CLEARED");
                    req.setFinanceClearedBy(resolvedActor);
                    req.setFinanceClearedAt(LocalDateTime.now());
                    offboardingRepository.save(req);
                }
                req = settleFnf(id, req.getFnfAmount(), resolvedActor);
            }
            default -> throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Unsupported status: " + normalized + " (allowed: HR_PENDING, IT_PENDING, FINANCE_PENDING, COMPLETED)");
        }

        auditLogRepository.save(new AuditLog(
                "OFFBOARDING_STATUS_UPDATED", "OffboardingRequest", req.getId(), resolvedActor,
                "Updated offboarding status to " + normalized));

        String empName = employeeRepository.findById(req.getEmployeeId())
                .map(this::formatEmployeeName)
                .orElse("");
        return toKanbanCard(req, empName);
    }

    @Transactional(readOnly = true)
    public List<String> computeFnfBlockers(OffboardingRequest req) {
        List<String> blockers = new ArrayList<>();
        if (!"CLEARED".equalsIgnoreCase(req.getItClearanceStatus())) {
            blockers.add("IT clearance is PENDING");
        }
        if (!"CLEARED".equalsIgnoreCase(req.getFinanceClearanceStatus())) {
            blockers.add("Finance clearance is PENDING");
        }
        blockers.addAll(computeAssetBlockers(req.getEmployeeId()));
        return blockers;
    }

    private List<String> computeAssetBlockers(Long employeeId) {
        List<String> assetBlockers = new ArrayList<>();
        List<Asset> assigned = assetRepository.findByAssignedEmployeeIdOrderByUpdatedAtDesc(employeeId);
        for (Asset asset : assigned) {
            if ("ASSIGNED".equalsIgnoreCase(asset.getStatus()) || "PENDING_HANDOVER".equalsIgnoreCase(asset.getStatus())) {
                String label = (asset.getName() != null && !asset.getName().isBlank())
                        ? asset.getName() : "Asset " + asset.getAssetTag();
                assetBlockers.add(label + " not returned (unreturned asset)");
            }
        }
        return assetBlockers;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getChecklistSummary(Long id) {
        OffboardingRequest req = getRequest(id);
        List<String> blockers = computeFnfBlockers(req);
        long unreturnedAssets = assetRepository.countByAssignedEmployeeIdAndStatusIgnoreCase(req.getEmployeeId(), "ASSIGNED");

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("offboarding", req);
        summary.put("unreturnedAssetsCount", unreturnedAssets);
        summary.put("handoverReadOnly", req.getHandoverSubmittedAt() != null);
        summary.put("fnfReady", blockers.isEmpty() && !Boolean.TRUE.equals(req.getFnfSettled()));
        summary.put("blockers", blockers);
        return summary;
    }

    @Transactional(readOnly = true)
    public List<OffboardingRequest> listRequests(String status) {
        if (status != null && !status.isBlank()) {
            return offboardingRepository.findByStatusIgnoreCaseOrderByCreatedAtDesc(status.trim());
        }
        return offboardingRepository.findAllByOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public List<Object> listKanbanCards(String statusFilter) {
        List<OffboardingRequest> all = offboardingRepository.findAllByOrderByCreatedAtDesc();

        Set<Long> employeeIds = all.stream()
                .map(OffboardingRequest::getEmployeeId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<Long, String> names = new HashMap<>();
        if (!employeeIds.isEmpty()) {
            employeeRepository.findAllById(employeeIds)
                    .forEach(emp -> names.put(emp.getId(), formatEmployeeName(emp)));
        }

        List<Object> cards = new ArrayList<>();
        for (OffboardingRequest req : all) {
            String kanbanStatus = computeKanbanStatus(req);
            if (statusFilter != null && !statusFilter.isBlank()) {
                String f = statusFilter.trim();
                if (!f.equalsIgnoreCase(kanbanStatus) && !f.equalsIgnoreCase(req.getStatus())) {
                    continue;
                }
            }
            cards.add(toKanbanCard(req, names.getOrDefault(req.getEmployeeId(), "")));
        }
        return cards;
    }

    @Transactional(readOnly = true)
    public OffboardingRequest getRequest(Long id) {
        return offboardingRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Offboarding request not found: " + id));
    }

    @Transactional(readOnly = true)
    public OffboardingRequest getByEmployee(Long employeeId) {
        return offboardingRepository.findTopByEmployeeIdOrderByCreatedAtDesc(employeeId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No offboarding record for employee: " + employeeId));
    }

    public String computeKanbanStatus(OffboardingRequest req) {
        if ("COMPLETED".equalsIgnoreCase(req.getStatus())) {
            return "COMPLETED";
        }
        if ("HR_PENDING".equalsIgnoreCase(req.getStatus())) {
            return "HR_PENDING";
        }
        if ("IT_PENDING".equalsIgnoreCase(req.getStatus())) {
            return "IT_PENDING";
        }
        if ("FINANCE_PENDING".equalsIgnoreCase(req.getStatus())) {
            return "FINANCE_PENDING";
        }
        if ("INITIATED".equalsIgnoreCase(req.getStatus())
                && !"CLEARED".equalsIgnoreCase(req.getManagerClearanceStatus())
                && !"CLEARED".equalsIgnoreCase(req.getItClearanceStatus())
                && !"CLEARED".equalsIgnoreCase(req.getFinanceClearanceStatus())) {
            return "HR_PENDING";
        }
        if (!"CLEARED".equalsIgnoreCase(req.getItClearanceStatus())) {
            return "IT_PENDING";
        }
        return "FINANCE_PENDING";
    }

    private Map<String, Object> toKanbanCard(OffboardingRequest req, String employeeName) {
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("id", req.getId());
        card.put("organizationId", req.getOrganizationId());
        card.put("employeeId", req.getEmployeeId());
        card.put("employeeName", employeeName);
        card.put("resignationDate", req.getResignationDate());
        card.put("lastWorkingDay", req.getLastWorkingDay());
        card.put("exitDate", req.getLastWorkingDay());
        card.put("reason", req.getReason());
        card.put("status", computeKanbanStatus(req));
        card.put("workflowStatus", req.getStatus());
        card.put("itClearanceStatus", req.getItClearanceStatus());
        card.put("financeClearanceStatus", req.getFinanceClearanceStatus());
        card.put("managerClearanceStatus", req.getManagerClearanceStatus());
        card.put("fnfSettled", req.getFnfSettled());
        card.put("fnfAmount", req.getFnfAmount());
        card.put("blockers", computeFnfBlockers(req));
        card.put("createdAt", req.getCreatedAt());
        card.put("updatedAt", req.getUpdatedAt());
        return card;
    }

    private String formatEmployeeName(Employee emp) {
        String first = emp.getFirstName() != null ? emp.getFirstName().trim() : "";
        String last = emp.getLastName() != null ? emp.getLastName().trim() : "";
        return (first + " " + last).trim();
    }

    private void refreshWorkflowStatus(OffboardingRequest req) {
        if ("COMPLETED".equalsIgnoreCase(req.getStatus()) || "CANCELLED".equalsIgnoreCase(req.getStatus())) {
            return;
        }
        List<String> blockers = computeFnfBlockers(req);
        req.setStatus(blockers.isEmpty() ? "READY_FOR_FNF" : "CLEARANCE_PENDING");
    }

    private void assertMutable(OffboardingRequest req) {
        if ("COMPLETED".equalsIgnoreCase(req.getStatus()) || "CANCELLED".equalsIgnoreCase(req.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Offboarding request is already in terminal status: " + req.getStatus());
        }
    }

    private String resolveActor(String actor) {
        return (actor == null || actor.isBlank()) ? "SYSTEM" : actor.trim();
    }
}