package com.hrms.backend.service;

import com.hrms.backend.entity.Asset;
import com.hrms.backend.entity.AssetHistory;
import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.repository.AssetHistoryRepository;
import com.hrms.backend.repository.AssetRepository;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.EmployeeRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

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
public class AssetService {

    private static final String HANDOVER_APPROVED_MARKER = "[HANDOVER_APPROVED";

    private final AssetRepository assetRepository;
    private final AssetHistoryRepository assetHistoryRepository;
    private final EmployeeRepository employeeRepository;
    private final AuditLogRepository auditLogRepository;

    public AssetService(AssetRepository assetRepository,
                        AssetHistoryRepository assetHistoryRepository,
                        EmployeeRepository employeeRepository,
                        AuditLogRepository auditLogRepository) {
        this.assetRepository = assetRepository;
        this.assetHistoryRepository = assetHistoryRepository;
        this.employeeRepository = employeeRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional
    public Asset createAsset(Asset request, String actor) {
        if (request.getAssetTag() == null || request.getAssetTag().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "assetTag is required");
        }
        if (request.getName() == null || request.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Asset name is required");
        }
        if (request.getCategory() == null || request.getCategory().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Asset category is required");
        }

        String normalizedTag = request.getAssetTag().trim().toUpperCase(Locale.ROOT);
        if (assetRepository.existsByAssetTagIgnoreCase(normalizedTag)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Asset tag already exists: " + normalizedTag);
        }

        Asset asset = new Asset();
        asset.setOrganizationId(request.getOrganizationId());
        asset.setAssetTag(normalizedTag);
        asset.setName(request.getName().trim());
        asset.setCategory(request.getCategory().trim().toUpperCase(Locale.ROOT));
        asset.setSerialNumber(request.getSerialNumber() != null ? request.getSerialNumber().trim() : null);
        asset.setModel(request.getModel() != null ? request.getModel().trim() : null);
        asset.setStatus("AVAILABLE");
        asset.setConditionStatus(normalizeCondition(request.getConditionStatus(), "GOOD"));
        asset.setCreatedBy(resolveActor(actor));
        asset.setCreatedAt(LocalDateTime.now());
        asset.setUpdatedAt(LocalDateTime.now());

        Asset saved = assetRepository.save(asset);
        assetHistoryRepository.save(new AssetHistory(
                saved.getId(), null, "CREATED", saved.getConditionStatus(),
                "Asset registered in inventory", resolveActor(actor)));
        auditLogRepository.save(new AuditLog(
                "ASSET_CREATED", "Asset", saved.getId(), resolveActor(actor),
                "Created asset " + saved.getAssetTag() + " (" + saved.getName() + ")"));
        return saved;
    }

    @Transactional(readOnly = true)
    public List<Asset> listAssets(String status, Long employeeId) {
        List<Asset> assets;
        if (employeeId != null) {
            assets = assetRepository.findByAssignedEmployeeIdOrderByUpdatedAtDesc(employeeId);
        } else if (status != null && !status.isBlank()) {
            assets = assetRepository.findByStatusIgnoreCaseOrderByUpdatedAtDesc(status.trim());
        } else {
            assets = assetRepository.findAllByOrderByUpdatedAtDesc();
        }
        return enrichAssignedEmployeeNames(assets);
    }

    @Transactional(readOnly = true)
    public Asset getAsset(Long id) {
        Asset asset = assetRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Asset not found: " + id));
        return enrichAssignedEmployeeName(asset);
    }

    private Asset enrichAssignedEmployeeName(Asset asset) {
        if (asset != null && asset.getAssignedEmployeeId() != null) {
            employeeRepository.findById(asset.getAssignedEmployeeId())
                    .ifPresent(emp -> asset.setAssignedEmployeeName(
                            com.hrms.backend.controller.ManagerController.resolveFullName(emp)));
        }
        return asset;
    }

    private List<Asset> enrichAssignedEmployeeNames(List<Asset> assets) {
        if (assets == null || assets.isEmpty()) return assets;
        java.util.Set<Long> empIds = assets.stream()
                .map(Asset::getAssignedEmployeeId)
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());
        if (empIds.isEmpty()) return assets;

        java.util.Map<Long, String> namesById = new java.util.HashMap<>();
        for (Employee emp : employeeRepository.findAllById(empIds)) {
            if (emp != null && emp.getId() != null) {
                namesById.put(emp.getId(), com.hrms.backend.controller.ManagerController.resolveFullName(emp));
            }
        }
        for (Asset asset : assets) {
            if (asset.getAssignedEmployeeId() != null) {
                asset.setAssignedEmployeeName(namesById.get(asset.getAssignedEmployeeId()));
            }
        }
        return assets;
    }

    @Transactional
    public Asset updateAsset(Long id, Asset payload, String actor) {
        Asset existing = getAsset(id);
        String oldCondition = existing.getConditionStatus();

        if (payload.getName() != null && !payload.getName().isBlank()) {
            existing.setName(payload.getName().trim());
        }
        if (payload.getCategory() != null && !payload.getCategory().isBlank()) {
            existing.setCategory(payload.getCategory().trim().toUpperCase(Locale.ROOT));
        }
        if (payload.getSerialNumber() != null) {
            existing.setSerialNumber(payload.getSerialNumber().trim());
        }
        if (payload.getModel() != null) {
            existing.setModel(payload.getModel().trim());
        }
        if (payload.getConditionStatus() != null && !payload.getConditionStatus().isBlank()) {
            existing.setConditionStatus(normalizeCondition(payload.getConditionStatus(), existing.getConditionStatus()));
        }
        if (payload.getStatus() != null && !payload.getStatus().isBlank()) {
            String requestedStatus = payload.getStatus().trim().toUpperCase(Locale.ROOT);
            if ("ASSIGNED".equalsIgnoreCase(existing.getStatus()) && !"ASSIGNED".equals(requestedStatus)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Use the return endpoint to unassign an assigned asset");
            }
            existing.setStatus(requestedStatus);
        }
        existing.setUpdatedAt(LocalDateTime.now());
        Asset saved = assetRepository.save(existing);

        if (!oldCondition.equalsIgnoreCase(saved.getConditionStatus())) {
            assetHistoryRepository.save(new AssetHistory(
                    saved.getId(), saved.getAssignedEmployeeId(), "CONDITION_UPDATED",
                    saved.getConditionStatus(),
                    "Condition changed from " + oldCondition + " to " + saved.getConditionStatus(),
                    resolveActor(actor)));
        }
        return saved;
    }

    @Transactional
    public Asset assignAsset(Long assetId, Long employeeId, String conditionStatus, String handoverNotes, String actor) {
        if (employeeId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "employeeId is required");
        }
        Asset asset = getAsset(assetId);
        if (!"AVAILABLE".equalsIgnoreCase(asset.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Asset " + asset.getAssetTag() + " cannot be assigned from status " + asset.getStatus());
        }

        Employee employee = employeeRepository.findById(employeeId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Employee not found: " + employeeId));

        if (employee.getStatus() != null && !"ACTIVE".equalsIgnoreCase(employee.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot assign asset to non-active employee (status=" + employee.getStatus() + ")");
        }

        String effectiveCondition = normalizeCondition(conditionStatus, asset.getConditionStatus());
        asset.setStatus("ASSIGNED");
        asset.setAssignedEmployeeId(employee.getId());
        asset.setAssignedAt(LocalDateTime.now());
        asset.setConditionStatus(effectiveCondition);
        asset.setHandoverNotes(handoverNotes != null ? handoverNotes.trim() : null);
        asset.setReturnedAt(null);
        asset.setReturnCondition(null);
        asset.setUpdatedAt(LocalDateTime.now());

        Asset saved = assetRepository.save(asset);
        assetHistoryRepository.save(new AssetHistory(
                saved.getId(), employee.getId(), "ASSIGNED", effectiveCondition,
                handoverNotes != null ? handoverNotes.trim() : "Assigned to employee " + employee.getEmployeeCode(),
                resolveActor(actor)));
        auditLogRepository.save(new AuditLog(
                "ASSET_ASSIGNED", "Asset", saved.getId(), resolveActor(actor),
                "Assigned asset " + saved.getAssetTag() + " to employeeId=" + employee.getId()));
        return saved;
    }

    @Transactional
    public Asset requestHandover(Long assetId, Long employeeId, String conditionStatus, String handoverNotes, String actor) {
        if (employeeId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "employeeId is required");
        }
        Asset asset = getAsset(assetId);
        if (!"AVAILABLE".equalsIgnoreCase(asset.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Asset " + asset.getAssetTag() + " cannot start handover from status " + asset.getStatus());
        }

        Employee employee = employeeRepository.findById(employeeId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Employee not found: " + employeeId));

        if (employee.getStatus() != null && !"ACTIVE".equalsIgnoreCase(employee.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot hand over asset to non-active employee (status=" + employee.getStatus() + ")");
        }

        String effectiveCondition = normalizeCondition(conditionStatus, asset.getConditionStatus());
        asset.setStatus("PENDING_HANDOVER");
        asset.setAssignedEmployeeId(employee.getId());
        asset.setAssignedAt(LocalDateTime.now());
        asset.setConditionStatus(effectiveCondition);
        asset.setHandoverNotes(handoverNotes != null ? handoverNotes.trim() : null);
        asset.setReturnedAt(null);
        asset.setReturnCondition(null);
        asset.setUpdatedAt(LocalDateTime.now());

        Asset saved = assetRepository.save(asset);
        assetHistoryRepository.save(new AssetHistory(
                saved.getId(), employee.getId(), "HANDOVER_REQUESTED", effectiveCondition,
                handoverNotes != null ? handoverNotes.trim() : "Handover awaiting manager approval",
                resolveActor(actor)));
        auditLogRepository.save(new AuditLog(
                "ASSET_HANDOVER_REQUESTED", "Asset", saved.getId(), resolveActor(actor),
                "Requested handover of asset " + saved.getAssetTag() + " to employeeId=" + employee.getId()));
        return saved;
    }

    @Transactional(readOnly = true)
    public List<Object> listPendingHandovers() {
        List<Asset> candidates = new ArrayList<>();
        candidates.addAll(assetRepository.findByStatusIgnoreCaseOrderByUpdatedAtDesc("PENDING_HANDOVER"));
        for (Asset assigned : assetRepository.findByStatusIgnoreCaseOrderByUpdatedAtDesc("ASSIGNED")) {
            String notes = assigned.getHandoverNotes();
            if (assigned.getAssignedEmployeeId() != null
                    && (notes == null || !notes.contains(HANDOVER_APPROVED_MARKER))) {
                candidates.add(assigned);
            }
        }

        Set<Long> employeeIds = candidates.stream()
                .map(Asset::getAssignedEmployeeId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<Long, String> employeeNames = new HashMap<>();
        if (!employeeIds.isEmpty()) {
            employeeRepository.findAllById(employeeIds).forEach(emp -> {
                String full = ((emp.getFirstName() != null ? emp.getFirstName().trim() : "") + " "
                        + (emp.getLastName() != null ? emp.getLastName().trim() : "")).trim();
                employeeNames.put(emp.getId(), full);
            });
        }

        List<Object> result = new ArrayList<>();
        for (Asset asset : candidates) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", asset.getId());
            item.put("assetId", asset.getId());
            item.put("assetTag", asset.getAssetTag());
            item.put("assetName", asset.getName());
            item.put("category", asset.getCategory());
            item.put("serialNumber", asset.getSerialNumber());
            item.put("employeeId", asset.getAssignedEmployeeId());
            item.put("employeeName", employeeNames.getOrDefault(asset.getAssignedEmployeeId(), ""));
            item.put("status", "PENDING_APPROVAL");
            item.put("assetStatus", asset.getStatus());
            item.put("conditionStatus", asset.getConditionStatus());
            item.put("handoverNotes", asset.getHandoverNotes());
            item.put("assignedAt", asset.getAssignedAt());
            item.put("updatedAt", asset.getUpdatedAt());
            result.add(item);
        }
        return result;
    }

    @Transactional
    public Asset approveHandover(Long assetId, String comment, String actor) {
        Asset asset = getAsset(assetId);
        boolean validStatus = "PENDING_HANDOVER".equalsIgnoreCase(asset.getStatus())
                || "ASSIGNED".equalsIgnoreCase(asset.getStatus());
        if (!validStatus || asset.getAssignedEmployeeId() == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Asset " + asset.getAssetTag() + " has no pending handover to approve");
        }
        if (asset.getHandoverNotes() != null && asset.getHandoverNotes().contains(HANDOVER_APPROVED_MARKER)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Asset handover for " + asset.getAssetTag() + " is already approved");
        }

        String resolvedActor = resolveActor(actor);
        String approvalStamp = HANDOVER_APPROVED_MARKER + " by " + resolvedActor + "]"
                + (comment != null && !comment.isBlank() ? " " + comment.trim() : "");
        String existingNotes = asset.getHandoverNotes();
        String updatedNotes = (existingNotes == null || existingNotes.isBlank())
                ? approvalStamp
                : existingNotes.trim() + " | " + approvalStamp;

        asset.setStatus("ASSIGNED");
        if (asset.getAssignedAt() == null) {
            asset.setAssignedAt(LocalDateTime.now());
        }
        asset.setHandoverNotes(updatedNotes);
        asset.setUpdatedAt(LocalDateTime.now());

        Asset saved = assetRepository.save(asset);
        assetHistoryRepository.save(new AssetHistory(
                saved.getId(), saved.getAssignedEmployeeId(), "HANDOVER_APPROVED", saved.getConditionStatus(),
                comment != null && !comment.isBlank() ? comment.trim() : "Handover approved by manager",
                resolvedActor));
        auditLogRepository.save(new AuditLog(
                "ASSET_HANDOVER_APPROVED", "Asset", saved.getId(), resolvedActor,
                "Approved handover of asset " + saved.getAssetTag() + " for employeeId=" + saved.getAssignedEmployeeId()));
        return saved;
    }

    @Transactional
    public Asset returnAsset(Long assetId, String returnCondition, String notes, String actor) {
        Asset asset = getAsset(assetId);
        if (!"ASSIGNED".equalsIgnoreCase(asset.getStatus()) || asset.getAssignedEmployeeId() == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Asset " + asset.getAssetTag() + " is not currently assigned");
        }

        Long previousEmployeeId = asset.getAssignedEmployeeId();
        String effectiveCondition = normalizeCondition(returnCondition, asset.getConditionStatus());

        asset.setAssignedEmployeeId(null);
        asset.setReturnedAt(LocalDateTime.now());
        asset.setReturnCondition(effectiveCondition);
        asset.setConditionStatus(effectiveCondition);
        asset.setStatus("DAMAGED".equalsIgnoreCase(effectiveCondition) ? "MAINTENANCE" : "AVAILABLE");
        asset.setHandoverNotes(null);
        asset.setUpdatedAt(LocalDateTime.now());

        Asset saved = assetRepository.save(asset);
        assetHistoryRepository.save(new AssetHistory(
                saved.getId(), previousEmployeeId, "RETURNED", effectiveCondition,
                notes != null ? notes.trim() : "Asset returned",
                resolveActor(actor)));
        auditLogRepository.save(new AuditLog(
                "ASSET_RETURNED", "Asset", saved.getId(), resolveActor(actor),
                "Returned asset " + saved.getAssetTag() + " from employeeId=" + previousEmployeeId + " (condition=" + effectiveCondition + ")"));
        return saved;
    }

    @Transactional
    public void deleteAsset(Long assetId, String actor) {
        Asset asset = getAsset(assetId);

        if (("ASSIGNED".equalsIgnoreCase(asset.getStatus()) || "PENDING_HANDOVER".equalsIgnoreCase(asset.getStatus()))
                && asset.getAssignedEmployeeId() != null) {
            Employee assignee = employeeRepository.findById(asset.getAssignedEmployeeId()).orElse(null);
            boolean isActive = assignee == null || assignee.getStatus() == null
                    || "ACTIVE".equalsIgnoreCase(assignee.getStatus());
            if (isActive) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Cannot delete asset " + asset.getAssetTag()
                                + " because it is currently assigned to an active employee (employeeId="
                                + asset.getAssignedEmployeeId() + "). Process asset return first.");
            }
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot delete asset " + asset.getAssetTag()
                            + " while status is " + asset.getStatus() + ". Process asset return first.");
        }

        assetRepository.delete(asset);
        auditLogRepository.save(new AuditLog(
                "ASSET_DELETED", "Asset", assetId, resolveActor(actor),
                "Deleted asset " + asset.getAssetTag()));
    }

    @Transactional(readOnly = true)
    public List<AssetHistory> getAssetHistory(Long assetId) {
        getAsset(assetId);
        return assetHistoryRepository.findByAssetIdOrderByPerformedAtDesc(assetId);
    }

    private String normalizeCondition(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback != null ? fallback : "GOOD";
        }
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    private String resolveActor(String actor) {
        return (actor == null || actor.isBlank()) ? "SYSTEM" : actor.trim();
    }
}