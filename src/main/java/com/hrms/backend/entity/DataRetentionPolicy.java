package com.hrms.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "data_retention_policies", uniqueConstraints = {
        @UniqueConstraint(name = "uk_org_retention_category", columnNames = {"organization_id", "data_category"})
})
public class DataRetentionPolicy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id", nullable = false)
    private Long organizationId;

    @Column(name = "data_category", nullable = false, length = 60)
    private String dataCategory; // DOCUMENTS, RESUMES, RECEIPTS, PAYSLIPS

    @Column(name = "s3_prefix", nullable = false, length = 120)
    private String s3Prefix;

    @Column(name = "retention_days", nullable = false)
    private Integer retentionDays = 2555; // ~7 years statutory default

    @Column(name = "auto_purge_enabled", nullable = false)
    private Boolean autoPurgeEnabled = Boolean.TRUE;

    @Column(name = "last_applied_at")
    private LocalDateTime lastAppliedAt;

    @Column(name = "updated_by")
    private String updatedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getOrganizationId() { return organizationId; }
    public void setOrganizationId(Long organizationId) { this.organizationId = organizationId; }
    public String getDataCategory() { return dataCategory; }
    public void setDataCategory(String dataCategory) { this.dataCategory = dataCategory; }
    public String getS3Prefix() { return s3Prefix; }
    public void setS3Prefix(String s3Prefix) { this.s3Prefix = s3Prefix; }
    public Integer getRetentionDays() { return retentionDays; }
    public void setRetentionDays(Integer retentionDays) { this.retentionDays = retentionDays; }
    public Boolean getAutoPurgeEnabled() { return autoPurgeEnabled == null ? Boolean.TRUE : autoPurgeEnabled; }
    public void setAutoPurgeEnabled(Boolean autoPurgeEnabled) { this.autoPurgeEnabled = autoPurgeEnabled == null ? Boolean.TRUE : autoPurgeEnabled; }
    public LocalDateTime getLastAppliedAt() { return lastAppliedAt; }
    public void setLastAppliedAt(LocalDateTime lastAppliedAt) { this.lastAppliedAt = lastAppliedAt; }
    public String getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(String updatedBy) { this.updatedBy = updatedBy; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}