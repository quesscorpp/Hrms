package com.hrms.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Entity
@Table(name = "time_regularization_requests")
public class TimeRegularizationRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id")
    private Long organizationId;

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Transient
    private String employeeName;

    @Column(name = "attendance_date", nullable = false)
    private LocalDate attendanceDate;

    @Column(name = "missed_type", nullable = false, length = 20)
    private String missedType = "CHECK_IN"; // CHECK_IN, CHECK_OUT, BOTH

    @Column(name = "requested_time")
    private LocalTime requestedTime;

    @Column(name = "original_check_in")
    private LocalTime originalCheckIn;

    @Column(name = "original_check_out")
    private LocalTime originalCheckOut;

    @Column(name = "requested_check_in")
    private LocalTime requestedCheckIn;

    @Column(name = "requested_check_out")
    private LocalTime requestedCheckOut;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(name = "proof_url", columnDefinition = "TEXT")
    private String proofUrl;

    @Column(nullable = false, length = 30)
    private String status = "PENDING_MANAGER"; // PENDING_MANAGER -> MANAGER_APPROVED -> REGULARIZED | REJECTED

    @Column(name = "manager_reviewed_by", length = 150)
    private String managerReviewedBy;

    @Column(name = "manager_reviewed_at")
    private LocalDateTime managerReviewedAt;

    @Column(name = "manager_comment", columnDefinition = "TEXT")
    private String managerComment;

    @Column(name = "hr_regularized_by", length = 150)
    private String hrRegularizedBy;

    @Column(name = "hr_regularized_at")
    private LocalDateTime hrRegularizedAt;

    @Column(name = "hr_comment", columnDefinition = "TEXT")
    private String hrComment;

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

    public LocalDate getAttendanceDate() { return attendanceDate; }
    public void setAttendanceDate(LocalDate attendanceDate) { this.attendanceDate = attendanceDate; }
    public LocalDate getDate() { return attendanceDate; }
    public void setDate(LocalDate date) { if (date != null) this.attendanceDate = date; }

    public String getMissedType() { return missedType; }
    public void setMissedType(String missedType) { this.missedType = missedType; }
    public LocalTime getRequestedTime() { return requestedTime; }
    public void setRequestedTime(LocalTime requestedTime) { this.requestedTime = requestedTime; }
    public LocalTime getOriginalCheckIn() { return originalCheckIn; }
    public void setOriginalCheckIn(LocalTime originalCheckIn) { this.originalCheckIn = originalCheckIn; }
    public LocalTime getOriginalCheckOut() { return originalCheckOut; }
    public void setOriginalCheckOut(LocalTime originalCheckOut) { this.originalCheckOut = originalCheckOut; }
    public LocalTime getRequestedCheckIn() { return requestedCheckIn; }
    public void setRequestedCheckIn(LocalTime requestedCheckIn) { this.requestedCheckIn = requestedCheckIn; }
    public LocalTime getRequestedCheckOut() { return requestedCheckOut; }
    public void setRequestedCheckOut(LocalTime requestedCheckOut) { this.requestedCheckOut = requestedCheckOut; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getProofUrl() { return proofUrl; }
    public void setProofUrl(String proofUrl) { this.proofUrl = proofUrl; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getManagerReviewedBy() { return managerReviewedBy; }
    public void setManagerReviewedBy(String managerReviewedBy) { this.managerReviewedBy = managerReviewedBy; }
    public LocalDateTime getManagerReviewedAt() { return managerReviewedAt; }
    public void setManagerReviewedAt(LocalDateTime managerReviewedAt) { this.managerReviewedAt = managerReviewedAt; }
    public String getManagerComment() { return managerComment; }
    public void setManagerComment(String managerComment) { this.managerComment = managerComment; }
    public String getHrRegularizedBy() { return hrRegularizedBy; }
    public void setHrRegularizedBy(String hrRegularizedBy) { this.hrRegularizedBy = hrRegularizedBy; }
    public LocalDateTime getHrRegularizedAt() { return hrRegularizedAt; }
    public void setHrRegularizedAt(LocalDateTime hrRegularizedAt) { this.hrRegularizedAt = hrRegularizedAt; }
    public String getHrComment() { return hrComment; }
    public void setHrComment(String hrComment) { this.hrComment = hrComment; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}