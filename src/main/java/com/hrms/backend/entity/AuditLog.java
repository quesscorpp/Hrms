package com.hrms.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "audit_logs")
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private String userId;

    @Column(nullable = false)
    private String action; // e.g., "LEAVE_APPROVED", "LEAVE_REJECTED", "SALARY_STRUCTURE_UPDATED", "PAYROLL_MANUAL_ADJUSTMENT"

    @Column(nullable = false)
    private String entityType; // e.g., "LeaveRequest", "SalaryStructure", "Payroll"

    @Column(nullable = false)
    private Long entityId;

    @Column(nullable = false)
    private String performedBy;

    @Column(length = 1000)
    private String details;

    @Column(name = "previous_value", columnDefinition = "TEXT")
    private String previousValue;

    @Column(name = "new_value", columnDefinition = "TEXT")
    private String newValue;

    @Column(nullable = false)
    private LocalDateTime timestamp = LocalDateTime.now();

    public AuditLog() {}

    public AuditLog(String action, String entityType, Long entityId, String performedBy, String details) {
        this(action, entityType, entityId, performedBy, details, null, null);
    }

    public AuditLog(String action, String entityType, Long entityId, String performedBy,
                    String details, String previousValue, String newValue) {
        this.userId = performedBy;
        this.action = action;
        this.entityType = entityType;
        this.entityId = entityId;
        this.performedBy = performedBy;
        this.details = details;
        this.previousValue = previousValue;
        this.newValue = newValue;
        this.timestamp = LocalDateTime.now();
    }

    @PrePersist
    protected void onCreate() {
        if (this.timestamp == null) {
            this.timestamp = LocalDateTime.now();
        }
        if (this.userId == null && this.performedBy != null) {
            this.userId = this.performedBy;
        }
    }

    public Long getId() { return id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getAction() { return action; }
    public String getEntityType() { return entityType; }
    public Long getEntityId() { return entityId; }
    public String getPerformedBy() { return performedBy; }
    public String getDetails() { return details; }
    public String getPreviousValue() { return previousValue; }
    public void setPreviousValue(String previousValue) { this.previousValue = previousValue; }
    public String getNewValue() { return newValue; }
    public void setNewValue(String newValue) { this.newValue = newValue; }
    public LocalDateTime getTimestamp() { return timestamp; }
}