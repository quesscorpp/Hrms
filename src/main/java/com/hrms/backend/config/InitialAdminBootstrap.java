package com.hrms.backend.config;

import com.hrms.backend.entity.Role;
import com.hrms.backend.entity.User;
import com.hrms.backend.repository.RoleRepository;
import com.hrms.backend.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.regex.Pattern;

@Component
@Order(2)
public class InitialAdminBootstrap implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(InitialAdminBootstrap.class);
    private static final String SUPER_ADMIN_ROLE = "SUPER_ADMIN";
    private static final String DEFAULT_ADMIN_NAME = "Super Admin";
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final String initialAdminEmail;
    private final String initialAdminPassword;
    private final String initialAdminName;

    public InitialAdminBootstrap(
            UserRepository userRepository,
            RoleRepository roleRepository,
            PasswordEncoder passwordEncoder,
            @Value("${INITIAL_ADMIN_EMAIL:}") String initialAdminEmail,
            @Value("${INITIAL_ADMIN_PASSWORD:}") String initialAdminPassword,
            @Value("${INITIAL_ADMIN_NAME:}") String initialAdminName) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
        this.initialAdminEmail = initialAdminEmail;
        this.initialAdminPassword = initialAdminPassword;
        this.initialAdminName = initialAdminName;
    }

    @Override
    public void run(String... args) {
        String normalizedEmail = normalizeEmail(initialAdminEmail);
        boolean hasEmail = !normalizedEmail.isEmpty();
        boolean hasPassword = initialAdminPassword != null && !initialAdminPassword.isBlank();

        if (!hasEmail && !hasPassword) {
            return;
        }

        if (!hasEmail || !hasPassword) {
            log.warn("Initial {} bootstrap skipped: both INITIAL_ADMIN_EMAIL and INITIAL_ADMIN_PASSWORD must be provided.",
                    SUPER_ADMIN_ROLE);
            return;
        }

        if (!EMAIL_PATTERN.matcher(normalizedEmail).matches()) {
            log.warn("Initial {} bootstrap skipped: INITIAL_ADMIN_EMAIL is not a valid email format.",
                    SUPER_ADMIN_ROLE);
            return;
        }

        if (userRepository.existsByRole_NameIgnoreCase(SUPER_ADMIN_ROLE)) {
            log.info("Initial {} bootstrap skipped: a {} user already exists.", SUPER_ADMIN_ROLE, SUPER_ADMIN_ROLE);
            return;
        }

        if (userRepository.findByEmailIgnoreCase(normalizedEmail).isPresent()
                || userRepository.findByEmail(normalizedEmail).isPresent()) {
            log.warn("Initial {} bootstrap skipped: user {} already exists and will not be overwritten.",
                    SUPER_ADMIN_ROLE, normalizedEmail);
            return;
        }

        Role superAdminRole = roleRepository.findByName(SUPER_ADMIN_ROLE)
                .orElseGet(() -> {
                    Role role = new Role();
                    role.setName(SUPER_ADMIN_ROLE);
                    return roleRepository.save(role);
                });

        String fullName = (initialAdminName != null && !initialAdminName.isBlank())
                ? initialAdminName.trim()
                : DEFAULT_ADMIN_NAME;

        User admin = new User();
        admin.setEmail(normalizedEmail);
        admin.setPassword(passwordEncoder.encode(initialAdminPassword));
        admin.setFullName(fullName);
        admin.setRole(superAdminRole);
        admin.setActive(true);

        try {
            userRepository.save(admin);
            log.info("Initial {} user bootstrapped successfully for email {}.", SUPER_ADMIN_ROLE, normalizedEmail);
        } catch (DataIntegrityViolationException ex) {
            log.warn("Initial {} bootstrap skipped for email {} due to {}: account may already exist or violate a constraint.",
                    SUPER_ADMIN_ROLE, normalizedEmail, ex.getClass().getSimpleName());
        }
    }

    private String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}