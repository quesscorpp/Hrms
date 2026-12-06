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

    @JsonAlias({"maxDays", "totalDays"})
    @Column(nullable = false)
    private Integer annualQuota; // e.g., 12

    @JsonAlias("carryForward")
    @Column(nullable = false)
    private Boolean carryForwardAllowed = false;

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
    public Integer getAnnualQuota() { return annualQuota; }
    public void setAnnualQuota(Integer annualQuota) { this.annualQuota = annualQuota; }
    public Boolean getCarryForwardAllowed() { return carryForwardAllowed; }
    public void setCarryForwardAllowed(Boolean carryForwardAllowed) {
        this.carryForwardAllowed = carryForwardAllowed != null ? carryForwardAllowed : false;
    }
}