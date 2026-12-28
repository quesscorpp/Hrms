package com.hrms.backend.config;

import com.hrms.backend.entity.Role;
import com.hrms.backend.repository.RoleRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(1)
public class RoleInitializer implements CommandLineRunner {

    private final RoleRepository roleRepository;

    public RoleInitializer(RoleRepository roleRepository) {
        this.roleRepository = roleRepository;
    }

    @Override
    public void run(String... args) {
        createRoleIfNotFound("SUPER_ADMIN");
        createRoleIfNotFound("HR_ADMIN");
        createRoleIfNotFound("FINANCE_ADMIN");
        createRoleIfNotFound("MANAGER");
        createRoleIfNotFound("EMPLOYEE");
    }

    private void createRoleIfNotFound(String roleName) {
        if (roleRepository.findByName(roleName).isEmpty()) {
            Role role = new Role();
            role.setName(roleName);
            roleRepository.save(role);
        }
    }
}