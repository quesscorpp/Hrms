package com.hrms.backend.config;

import com.hrms.backend.entity.LeavePolicy;
import com.hrms.backend.repository.LeavePolicyRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
public class LeavePolicySeeder implements CommandLineRunner {

    private final LeavePolicyRepository policyRepository;

    public LeavePolicySeeder(LeavePolicyRepository policyRepository) {
        this.policyRepository = policyRepository;
    }

    @Override
    public void run(String... args) {
        seedIfMissing("CASUAL", 12, false);
        seedIfMissing("SICK", 10, false);
        seedIfMissing("EARNED", 15, true);
    }

    private void seedIfMissing(String leaveType, int annualQuota, boolean carryForwardAllowed) {
        if (!policyRepository.existsByLeaveTypeIgnoreCase(leaveType)) {
            policyRepository.save(new LeavePolicy(leaveType, annualQuota, carryForwardAllowed));
        }
    }
}