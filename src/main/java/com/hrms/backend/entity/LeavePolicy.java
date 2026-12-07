package com.hrms.backend.entity;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.persistence.*;

@Entity
@Table(name = "leave_policies")
public class LeavePolicy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonAlias("name")
    @Column(nullable = false, unique = true)
    private String leaveType; // e.g., "CASUAL", "SICK", "EARNED", "UNPAID"

    @Column(length = 20)
    private String code; // e.g., "CL", "SL", "EL"

    @JsonAlias({"maxDays", "totalDays"})
    @Column(nullable = false)
    private Integer annualQuota;

    @JsonAlias("carryForward")
    @Column(nullable = false)
    private Boolean carryForwardAllowed = false;

    @Column(name = "max_carry_forward_days", nullable = false)
    private Integer maxCarryForwardDays = 0;

    @Column(name = "requires_attachment", nullable = false)
    private Boolean requiresAttachment = false;

    @Column(nullable = false)
    private Boolean paid = true;

    public LeavePolicy() {}

    public LeavePolicy(String leaveType, Integer annualQuota, Boolean carryForwardAllowed) {
        this.leaveType = leaveType;
        this.annualQuota = annualQuota;
        this.carryForwardAllowed = carryForwardAllowed != null ? carryForwardAllowed : false;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getLeaveType() { return leaveType; }
    public void setLeaveType(String leaveType) { this.leaveType = leaveType; }
    public String getName() { return leaveType; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public Integer getAnnualQuota() { return annualQuota; }
    public void setAnnualQuota(Integer annualQuota) { this.annualQuota = annualQuota; }
    public Integer getTotalDays() { return annualQuota; }

    public Boolean getCarryForwardAllowed() { return carryForwardAllowed; }
    public void setCarryForwardAllowed(Boolean carryForwardAllowed) {
        this.carryForwardAllowed = carryForwardAllowed != null ? carryForwardAllowed : false;
    }
    public Boolean getCarryForward() { return carryForwardAllowed; }

    public Integer getMaxCarryForwardDays() { return maxCarryForwardDays; }
    public void setMaxCarryForwardDays(Integer maxCarryForwardDays) {
        this.maxCarryForwardDays = maxCarryForwardDays != null ? maxCarryForwardDays : 0;
    }

    public Boolean getRequiresAttachment() { return requiresAttachment; }
    public void setRequiresAttachment(Boolean requiresAttachment) {
        this.requiresAttachment = requiresAttachment != null ? requiresAttachment : false;
    }

    public Boolean getPaid() { return paid; }
    public void setPaid(Boolean paid) {
        this.paid = paid != null ? paid : true;
    }
}