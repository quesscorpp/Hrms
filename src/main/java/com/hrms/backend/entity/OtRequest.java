package com.hrms.backend.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.hrms.backend.controller.ManagerController;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(
    name = "ot_requests",
    indexes = {
        @Index(name = "idx_ot_requests_employee_date", columnList = "employee_id, ot_date"),
        @Index(name = "idx_ot_requests_status", columnList = "status")
    }
)
public class OtRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id")
    private Long organizationId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "employee_id", nullable = false)
    private Employee employee;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "attendance_id")
    private Attendance attendance;

    @Column(name = "ot_date", nullable = false)
    private LocalDate otDate;

    @Column(name = "ot_hours", nullable = false, precision = 5, scale = 2)
    private BigDecimal otHours;

    @Column(name = "approved_hours", precision = 5, scale = 2)
    private BigDecimal approvedHours;

    @Column(name = "reason", length = 500)
    private String reason;

    @Column(name = "status", nullable = false, length = 32)
    private String status = "PENDING"; // PENDING, APPROVED, REJECTED

    @Column(name = "approved_by", length = 255)
    private String approvedBy;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "review_comment", columnDefinition = "TEXT")
    private String reviewComment;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Transient
    private Long requestedEmployeeId;

    @Transient
    private String employeeName;

    @PrePersist
    public void onCreate() {
        if (this.createdAt == null) this.createdAt = LocalDateTime.now();
        if (this.status == null) this.status = "PENDING";
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public OtRequest() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getOrganizationId() { return organizationId; }
    public void setOrganizationId(Long organizationId) { this.organizationId = organizationId; }
    public Employee getEmployee() { return employee; }
    public void setEmployee(Employee employee) { this.employee = employee; }
    public Attendance getAttendance() { return attendance; }
    public void setAttendance(Attendance attendance) { this.attendance = attendance; }

    @Transient
    public Long getEmployeeId() {
        return employee != null ? employee.getId() : requestedEmployeeId;
    }

    @Transient
    public void setEmployeeId(Long employeeId) {
        this.requestedEmployeeId = employeeId;
    }

    @Transient
    public String getEmployeeName() {
        if (employeeName != null && !employeeName.isBlank()) return employeeName;
        return employee != null ? ManagerController.resolveFullName(employee) : null;
    }

    @Transient
    public void setEmployeeName(String employeeName) {
        this.employeeName = employeeName;
    }

    public LocalDate getOtDate() { return otDate; }
    public void setOtDate(LocalDate otDate) { this.otDate = otDate; }

    @Transient
    public LocalDate getDate() { return otDate; }

    @Transient
    public void setDate(LocalDate date) { if (date != null) this.otDate = date; }

    public BigDecimal getOtHours() { return otHours; }
    public void setOtHours(BigDecimal otHours) { this.otHours = otHours; }

    @Transient
    public BigDecimal getHours() { return otHours; }

    @Transient
    public void setHours(BigDecimal hours) { if (hours != null) this.otHours = hours; }

    @Transient
    public BigDecimal getRequestedHours() { return otHours; }

    @Transient
    public void setRequestedHours(BigDecimal requestedHours) { if (requestedHours != null) this.otHours = requestedHours; }

    public BigDecimal getApprovedHours() { return approvedHours; }
    public void setApprovedHours(BigDecimal approvedHours) { this.approvedHours = approvedHours; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getApprovedBy() { return approvedBy; }
    public void setApprovedBy(String approvedBy) { this.approvedBy = approvedBy; }
    public LocalDateTime getApprovedAt() { return approvedAt; }
    public void setApprovedAt(LocalDateTime approvedAt) { this.approvedAt = approvedAt; }

    @Transient
    public String getReviewedBy() { return approvedBy; }

    @Transient
    public LocalDateTime getReviewedAt() { return approvedAt; }

    public String getReviewComment() { return reviewComment; }
    public void setReviewComment(String reviewComment) { this.reviewComment = reviewComment; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}