package com.hrms.backend.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.hrms.backend.controller.ManagerController;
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

@Service
public class EmployeeSalaryBreakdownService {

    public record ComponentBreakdownDto(
            Long componentId,
            String name,
            String type,
            Double calculatedAmount,
            Double overrideAmount
    ) {}

    public record SalaryBreakdownResponse(
            String employeeName,
            String employeeCode,
            String designation,
            String currency,
            List<ComponentBreakdownDto> components,
            Double grossEarnings,
            Double totalDeductions,
            Double netPay
    ) {}

    public record OverrideItemRequest(
            Long componentId,
            Double amount
    ) {}

    public record UpdateOverridesRequest(
            String reason,
            List<OverrideItemRequest> overrides
    ) {}

    public record SalaryAuditLogDto(
            Long id,
            String componentName,
            Double oldAmount,
            Double newAmount,
            String reason,
            String changedBy,
            LocalDateTime changedAt
    ) {}

    private final EmployeeRepository employeeRepository;
    private final SalaryStructureRepository structureRepository;
    private final SalaryComponentRepository componentRepository;
    private final EmployeeSalaryOverrideRepository overrideRepository;
    private final SalaryOverrideAuditLogRepository auditLogRepository;
    private final AuditTrailService auditTrailService;

    public EmployeeSalaryBreakdownService(
            EmployeeRepository employeeRepository,
            SalaryStructureRepository structureRepository,
            SalaryComponentRepository componentRepository,
            EmployeeSalaryOverrideRepository overrideRepository,
            SalaryOverrideAuditLogRepository auditLogRepository,
            AuditTrailService auditTrailService) {
        this.employeeRepository = employeeRepository;
        this.structureRepository = structureRepository;
        this.componentRepository = componentRepository;
        this.overrideRepository = overrideRepository;
        this.auditLogRepository = auditLogRepository;
        this.auditTrailService = auditTrailService;
    }

    @Transactional
    public SalaryBreakdownResponse getSalaryBreakdown(Long employeeId) {
        Employee employee = employeeRepository.findById(employeeId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Employee not found with id: " + employeeId));

        return buildBreakdown(employee);
    }

    @Transactional
    public SalaryBreakdownResponse updateSalaryOverrides(Long employeeId, UpdateOverridesRequest request, String actor) {
        Employee employee = employeeRepository.findById(employeeId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Employee not found with id: " + employeeId));

        if (request == null || request.reason() == null || request.reason().trim().length() < 5) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Reason is required and must be at least 5 characters");
        }
        if (request.overrides() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "overrides list is required");
        }

        String trimmedReason = request.reason().trim();
        String changedBy = (actor != null && !actor.isBlank()) ? actor : "HR_ADMIN";

        SalaryBreakdownResponse before = buildBreakdown(employee);
        Map<Long, ComponentBreakdownDto> beforeByCompId = new HashMap<>();
        for (ComponentBreakdownDto c : before.components()) {
            beforeByCompId.put(c.componentId(), c);
        }

        LocalDateTime now = LocalDateTime.now();
        List auditChanges = new ArrayList();
        
        for (OverrideItemRequest item : request.overrides()) {
            if (item == null || item.componentId() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "componentId is required for each override");
            }
            if (item.amount() != null && item.amount() < 0.0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Override amount cannot be negative");
            }

            SalaryComponent component = componentRepository.findById(item.componentId())
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND, "Salary component not found with id: " + item.componentId()));

            ComponentBreakdownDto previous = beforeByCompId.get(component.getId());
            double baseCalculated = previous != null ? previous.calculatedAmount() : round2(component.getDefaultValue());
            Double prevOverride = previous != null ? previous.overrideAmount() : null;
            double oldEffective = prevOverride != null ? prevOverride : baseCalculated;

            Optional<EmployeeSalaryOverride> existingOpt =
                    overrideRepository.findByEmployeeIdAndComponentId(employeeId, component.getId());

            Double newOverride = item.amount() != null ? round2(item.amount()) : null;
            double newEffective = newOverride != null ? newOverride : baseCalculated;

            if (newOverride == null) {
                existingOpt.ifPresent(overrideRepository::delete);
            } else {
                EmployeeSalaryOverride entity = existingOpt.orElseGet(EmployeeSalaryOverride::new);
                entity.setEmployeeId(employeeId);
                entity.setComponentId(component.getId());
                entity.setOverrideAmount(newOverride);
                entity.setReason(trimmedReason);
                entity.setUpdatedBy(changedBy);
                entity.setUpdatedAt(now);
                overrideRepository.save(entity);
            }

            if (!Objects.equals(prevOverride, newOverride)) {
                SalaryOverrideAuditLog logEntry = new SalaryOverrideAuditLog();
                logEntry.setEmployeeId(employeeId);
                logEntry.setComponentId(component.getId());
                logEntry.setComponentName(component.getName());
                logEntry.setOldAmount(round2(oldEffective));
                logEntry.setNewAmount(round2(newEffective));
                logEntry.setReason(trimmedReason);
                logEntry.setChangedBy(changedBy);
                logEntry.setChangedAt(now);
                auditLogRepository.save(logEntry);

                Map<String, Object> changeEntry = new HashMap<>();
                changeEntry.put("componentId", component.getId());
                changeEntry.put("componentName", component.getName());
                changeEntry.put("oldAmount", round2(oldEffective));
                changeEntry.put("newAmount", round2(newEffective));
                changeEntry.put("overrideAmount", newOverride);
                auditChanges.add(changeEntry);
            }
        }

        SalaryBreakdownResponse after = buildBreakdown(employee);

        if (!auditChanges.isEmpty()) {
            Map<String, Object> oldSnapshot = new HashMap<>();
            oldSnapshot.put("employeeId", employeeId);
            oldSnapshot.put("grossEarnings", before.grossEarnings());
            oldSnapshot.put("totalDeductions", before.totalDeductions());
            oldSnapshot.put("netPay", before.netPay());

            Map<String, Object> newSnapshot = new HashMap<>();
            newSnapshot.put("employeeId", employeeId);
            newSnapshot.put("grossEarnings", after.grossEarnings());
            newSnapshot.put("totalDeductions", after.totalDeductions());
            newSnapshot.put("netPay", after.netPay());
            newSnapshot.put("changes", auditChanges);

            auditTrailService.recordMutation(
                    "SALARY_OVERRIDES_UPDATED",
                    "EmployeeSalaryBreakdown",
                    employeeId,
                    oldSnapshot,
                    newSnapshot,
                    "Salary overrides updated for employee " + employeeId + ": " + trimmedReason
            );
        }

        return after;
    }

    @Transactional(readOnly = true)
    public List<SalaryAuditLogDto> getSalaryAuditLog(Long employeeId) {
        if (!employeeRepository.existsById(employeeId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Employee not found with id: " + employeeId);
        }

        return auditLogRepository.findByEmployeeIdOrderByChangedAtDescIdDesc(employeeId).stream()
                .map(log -> new SalaryAuditLogDto(
                        log.getId(),
                        log.getComponentName(),
                        round2(log.getOldAmount()),
                        round2(log.getNewAmount()),
                        log.getReason(),
                        log.getChangedBy(),
                        log.getChangedAt()
                ))
                .toList();
    }

    private SalaryBreakdownResponse buildBreakdown(Employee employee) {
        List<SalaryComponent> allCatalog = componentRepository.findAll();
        Map<String, SalaryComponent> catalogByLowerName = new LinkedHashMap<>();
        Map<Long, SalaryComponent> catalogById = new HashMap<>();
        for (SalaryComponent sc : allCatalog) {
            if (sc.getName() != null) {
                catalogByLowerName.put(sc.getName().trim().toLowerCase(Locale.ROOT), sc);
            }
            catalogById.put(sc.getId(), sc);
        }

        Map<Long, EmployeeSalaryOverride> overridesByCompId = new HashMap<>();
        for (EmployeeSalaryOverride ov : overrideRepository.findByEmployeeId(employee.getId())) {
            overridesByCompId.put(ov.getComponentId(), ov);
        }

        SalaryStructure structure = resolveStructureForEmployee(employee);
        Map<Long, ComponentBreakdownDto> rowsByCompId = new LinkedHashMap<>();

        if (structure != null && structure.getComponents() != null && !structure.getComponents().isEmpty()) {
            for (Map.Entry<String, Double> entry : structure.getComponents().entrySet()) {
                String compName = entry.getKey() != null ? entry.getKey().trim() : "";
                if (compName.isEmpty()) continue;

                double calcAmount = round2(entry.getValue());
                SalaryComponent sc = ensureComponentExists(compName, calcAmount, catalogByLowerName, catalogById);
                EmployeeSalaryOverride ov = overridesByCompId.get(sc.getId());
                Double ovAmount = ov != null ? round2(ov.getOverrideAmount()) : null;

                rowsByCompId.put(sc.getId(), new ComponentBreakdownDto(
                        sc.getId(),
                        sc.getName(),
                        normalizeType(sc.getType(), sc.getName()),
                        calcAmount,
                        ovAmount
                ));
            }
        } else {
            for (SalaryComponent sc : allCatalog) {
                double calcAmount = round2(sc.getDefaultValue());
                EmployeeSalaryOverride ov = overridesByCompId.get(sc.getId());
                Double ovAmount = ov != null ? round2(ov.getOverrideAmount()) : null;

                rowsByCompId.put(sc.getId(), new ComponentBreakdownDto(
                        sc.getId(),
                        sc.getName(),
                        normalizeType(sc.getType(), sc.getName()),
                        calcAmount,
                        ovAmount
                ));
            }
        }

        for (EmployeeSalaryOverride ov : overridesByCompId.values()) {
            if (!rowsByCompId.containsKey(ov.getComponentId())) {
                SalaryComponent sc = catalogById.get(ov.getComponentId());
                if (sc != null) {
                    rowsByCompId.put(sc.getId(), new ComponentBreakdownDto(
                            sc.getId(),
                            sc.getName(),
                            normalizeType(sc.getType(), sc.getName()),
                            round2(sc.getDefaultValue()),
                            round2(ov.getOverrideAmount())
                    ));
                }
            }
        }

        double grossEarnings = 0.0;
        double totalDeductions = 0.0;
        List<ComponentBreakdownDto> components = new ArrayList<>(rowsByCompId.values());

        for (ComponentBreakdownDto comp : components) {
            double effective = comp.overrideAmount() != null ? comp.overrideAmount() : comp.calculatedAmount();
            if ("DEDUCTION".equalsIgnoreCase(comp.type())) {
                totalDeductions += effective;
            } else {
                grossEarnings += effective;
            }
        }

        double finalGross = round2(grossEarnings);
        double finalDeductions = round2(totalDeductions);
        double finalNet = round2(Math.max(0.0, finalGross - finalDeductions));

        return new SalaryBreakdownResponse(
                ManagerController.resolveFullName(employee),
                employee.getEmployeeCode(),
                employee.getDesignation(),
                "INR",
                components,
                finalGross,
                finalDeductions,
                finalNet
        );
    }

    private SalaryStructure resolveStructureForEmployee(Employee employee) {
        if (employee.getDesignation() != null && !employee.getDesignation().isBlank()) {
            Optional<SalaryStructure> exact = structureRepository.findByDesignationIgnoreCase(employee.getDesignation().trim());
            if (exact.isPresent()) {
                return exact.get();
            }
        }
        List<SalaryStructure> all = structureRepository.findAll();
        return all.isEmpty() ? null : all.get(0);
    }

    private SalaryComponent ensureComponentExists(
            String compName,
            double defaultAmount,
            Map<String, SalaryComponent> catalogByLowerName,
            Map<Long, SalaryComponent> catalogById) {
        String key = compName.toLowerCase(Locale.ROOT);
        SalaryComponent existing = catalogByLowerName.get(key);
        if (existing != null) {
            return existing;
        }
        SalaryComponent created = new SalaryComponent();
        created.setName(compName);
        created.setType(inferComponentType(compName));
        created.setCalculationType("FIXED");
        created.setDefaultValue(defaultAmount);
        SalaryComponent saved = componentRepository.save(created);
        catalogByLowerName.put(key, saved);
        catalogById.put(saved.getId(), saved);

        Map<String, Object> newCompState = new HashMap<>();
        newCompState.put("id", saved.getId());
        newCompState.put("name", saved.getName());
        newCompState.put("type", saved.getType());
        newCompState.put("defaultValue", saved.getDefaultValue());

        auditTrailService.recordMutation(
                "SALARY_COMPONENT_CREATED",
                "SalaryComponent",
                saved.getId(),
                null,
                newCompState,
                "Auto-created salary component '" + saved.getName() + "'"
        );

        return saved;
    }

    private String normalizeType(String type, String name) {
        if (type != null && ("EARNING".equalsIgnoreCase(type) || "DEDUCTION".equalsIgnoreCase(type))) {
            return type.toUpperCase(Locale.ROOT);
        }
        return inferComponentType(name);
    }

    private String inferComponentType(String name) {
        String n = name != null ? name.toLowerCase(Locale.ROOT) : "";
        if (n.contains("pf") || n.contains("provident") || n.contains("esi")
                || n.contains("tax") || n.contains("tds") || n.contains("deduction")) {
            return "DEDUCTION";
        }
        return "EARNING";
    }

    private double round2(Double value) {
        double safe = value != null ? value : 0.0;
        return BigDecimal.valueOf(safe).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}