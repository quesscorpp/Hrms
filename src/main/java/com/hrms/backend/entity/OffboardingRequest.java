package com.hrms.backend.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Entity
@Table(name = "offboarding_requests")
public class OffboardingRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id")
    private Long organizationId;

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Transient
    private String employeeName;

    @Transient
    private String kanbanStatus;

    @Transient
    private List<String> blockers;

    @Column(name = "resignation_date", nullable = false)
    private LocalDate resignationDate;

    @Column(name = "last_working_day", nullable = false)
    private LocalDate lastWorkingDay;

    @Column(columnDefinition = "TEXT")
    private String reason;

    @Column(nullable = false, length = 30)
    private String status = "INITIATED";

    @Column(name = "it_clearance_status", nullable = false, length = 20)
    private String itClearanceStatus = "PENDING";

    @Column(name = "it_cleared_by")
    private String itClearedBy;

    @Column(name = "it_cleared_at")
    private LocalDateTime itClearedAt;

    @Column(name = "it_notes", columnDefinition = "TEXT")
    private String itNotes;

    @Column(name = "finance_clearance_status", nullable = false, length = 20)
    private String financeClearanceStatus = "PENDING";

    @Column(name = "finance_cleared_by")
    private String financeClearedBy;

    @Column(name = "finance_cleared_at")
    private LocalDateTime financeClearedAt;

    @Column(name = "finance_notes", columnDefinition = "TEXT")
    private String financeNotes;

    @Column(name = "manager_clearance_status", nullable = false, length = 20)
    private String managerClearanceStatus = "PENDING";

    @Column(name = "manager_cleared_by")
    private String managerClearedBy;

    @Column(name = "manager_cleared_at")
    private LocalDateTime managerClearedAt;

    @Column(name = "manager_notes", columnDefinition = "TEXT")
    private String managerNotes;

    @Column(name = "handover_notes", columnDefinition = "TEXT")
    private String handoverNotes;

    @Column(name = "handover_submitted_at")
    private LocalDateTime handoverSubmittedAt;

    @Column(name = "fnf_settled", nullable = false)
    private Boolean fnfSettled = Boolean.FALSE;

    @Column(name = "fnf_settled_by")
    private String fnfSettledBy;

    @Column(name = "fnf_settled_at")
    private LocalDateTime fnfSettledAt;

    @Column(name = "fnf_amount", precision = 12, scale = 2)
    private BigDecimal fnfAmount;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getOrganizationId() { return organizationId; }
    public void setOrganizationId(Long organizationId) { this.organizationId = organizationId; }
    public Long getEmployeeId() { return employeeId; }
    public void setEmployeeId(Long employeeId) { this.employeeId = employeeId; }
    public String getEmployeeName() { return employeeName; }
    public void setEmployeeName(String employeeName) { this.employeeName = employeeName; }
    public String getKanbanStatus() { return kanbanStatus; }
    public void setKanbanStatus(String kanbanStatus) { this.kanbanStatus = kanbanStatus; }
    public List<String> getBlockers() { return blockers; }
    public void setBlockers(List<String> blockers) { this.blockers = blockers; }
    public LocalDate getResignationDate() { return resignationDate; }
    public void setResignationDate(LocalDate resignationDate) { this.resignationDate = resignationDate; }
    public LocalDate getLastWorkingDay() { return lastWorkingDay; }
    public void setLastWorkingDay(LocalDate lastWorkingDay) { this.lastWorkingDay = lastWorkingDay; }
    public LocalDate getExitDate() { return lastWorkingDay; }
    public void setExitDate(LocalDate exitDate) {
        if (this.lastWorkingDay == null) {
            this.lastWorkingDay = exitDate;
        }
    }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getItClearanceStatus() { return itClearanceStatus; }
    public void setItClearanceStatus(String itClearanceStatus) { this.itClearanceStatus = itClearanceStatus; }
    public String getItClearedBy() { return itClearedBy; }
    public void setItClearedBy(String itClearedBy) { this.itClearedBy = itClearedBy; }
    public LocalDateTime getItClearedAt() { return itClearedAt; }
    public void setItClearedAt(LocalDateTime itClearedAt) { this.itClearedAt = itClearedAt; }
    public String getItNotes() { return itNotes; }
    public void setItNotes(String itNotes) { this.itNotes = itNotes; }
    public String getFinanceClearanceStatus() { return financeClearanceStatus; }
    public void setFinanceClearanceStatus(String financeClearanceStatus) { this.financeClearanceStatus = financeClearanceStatus; }
    public String getFinanceClearedBy() { return financeClearedBy; }
    public void setFinanceClearedBy(String financeClearedBy) { this.financeClearedBy = financeClearedBy; }
    public LocalDateTime getFinanceClearedAt() { return financeClearedAt; }
    public void setFinanceClearedAt(LocalDateTime financeClearedAt) { this.financeClearedAt = financeClearedAt; }
    public String getFinanceNotes() { return financeNotes; }
    public void setFinanceNotes(String financeNotes) { this.financeNotes = financeNotes; }
    public String getManagerClearanceStatus() { return managerClearanceStatus; }
    public void setManagerClearanceStatus(String managerClearanceStatus) { this.managerClearanceStatus = managerClearanceStatus; }
    public String getManagerClearedBy() { return managerClearedBy; }
    public void setManagerClearedBy(String managerClearedBy) { this.managerClearedBy = managerClearedBy; }
    public LocalDateTime getManagerClearedAt() { return managerClearedAt; }
    public void setManagerClearedAt(LocalDateTime managerClearedAt) { this.managerClearedAt = managerClearedAt; }
    public String getManagerNotes() { return managerNotes; }
    public void setManagerNotes(String managerNotes) { this.managerNotes = managerNotes; }
    public String getHandoverNotes() { return handoverNotes; }
    public void setHandoverNotes(String handoverNotes) { this.handoverNotes = handoverNotes; }
    public LocalDateTime getHandoverSubmittedAt() { return handoverSubmittedAt; }
    public void setHandoverSubmittedAt(LocalDateTime handoverSubmittedAt) { this.handoverSubmittedAt = handoverSubmittedAt; }
    public Boolean getFnfSettled() { return fnfSettled == null ? Boolean.FALSE : fnfSettled; }
    public void setFnfSettled(Boolean fnfSettled) { this.fnfSettled = fnfSettled == null ? Boolean.FALSE : fnfSettled; }
    public String getFnfSettledBy() { return fnfSettledBy; }
    public void setFnfSettledBy(String fnfSettledBy) { this.fnfSettledBy = fnfSettledBy; }
    public LocalDateTime getFnfSettledAt() { return fnfSettledAt; }
    public void setFnfSettledAt(LocalDateTime fnfSettledAt) { this.fnfSettledAt = fnfSettledAt; }
    public BigDecimal getFnfAmount() { return fnfAmount; }
    public void setFnfAmount(BigDecimal fnfAmount) { this.fnfAmount = fnfAmount; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}