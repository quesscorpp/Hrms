package com.hrms.backend.config;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.hrms.backend.entity.Role;
import com.hrms.backend.entity.User;
import com.hrms.backend.repository.RoleRepository;
import com.hrms.backend.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class InitialAdminBootstrapTest {

    private UserRepository userRepository;
    private RoleRepository roleRepository;
    private PasswordEncoder passwordEncoder;
    private ListAppender<ILoggingEvent> logAppender;
    private Logger bootstrapLogger;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        roleRepository = mock(RoleRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);

        bootstrapLogger = (Logger) LoggerFactory.getLogger(InitialAdminBootstrap.class);
        logAppender = new ListAppender<>();
        logAppender.start();
        bootstrapLogger.addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        bootstrapLogger.detachAppender(logAppender);
    }

    @Test
    void run_doesNothingWhenEnvVarsAreEmpty() {
        InitialAdminBootstrap bootstrap = new InitialAdminBootstrap(
                userRepository, roleRepository, passwordEncoder, "", "", "");

        bootstrap.run();

        verifyNoInteractions(userRepository, roleRepository, passwordEncoder);
    }

    @Test
    void run_doesNothingWhenOnlyEmailOrOnlyPasswordIsSet() {
        String secret = "SuperSecret#OnlyPwd99";

        new InitialAdminBootstrap(userRepository, roleRepository, passwordEncoder,
                "admin@quesscorp.com", "   ", "").run();
        new InitialAdminBootstrap(userRepository, roleRepository, passwordEncoder,
                "", secret, "Admin").run();

        verifyNoInteractions(userRepository, roleRepository, passwordEncoder);
        assertPasswordNotLogged(secret);
    }

    @Test
    void run_skipsWhenSuperAdminAlreadyExists() {
        String secret = "SuperSecret#ExistingAdmin88";
        when(userRepository.existsByRole_NameIgnoreCase("SUPER_ADMIN")).thenReturn(true);

        new InitialAdminBootstrap(userRepository, roleRepository, passwordEncoder,
                "admin@quesscorp.com", secret, "Staging Admin").run();

        verify(userRepository, never()).save(any(User.class));
        verifyNoInteractions(passwordEncoder);
        assertPasswordNotLogged(secret);
    }

    @Test
    void run_neverOverwritesExistingUserWithSameEmail() {
        String secret = "SuperSecret#NoOverwrite77";
        User existingEmployee = new User();
        existingEmployee.setEmail("admin@quesscorp.com");

        when(userRepository.existsByRole_NameIgnoreCase("SUPER_ADMIN")).thenReturn(false);
        when(userRepository.findByEmailIgnoreCase("admin@quesscorp.com"))
                .thenReturn(Optional.of(existingEmployee));

        new InitialAdminBootstrap(userRepository, roleRepository, passwordEncoder,
                "  Admin@Quesscorp.com  ", secret, "Staging Admin").run();

        verify(userRepository, never()).save(any(User.class));
        verifyNoInteractions(passwordEncoder);
        assertPasswordNotLogged(secret);
    }

    @Test
    void run_createsSuperAdminWhenNoneExistsAndNormalizesEmail() {
        String secret = "SuperSecret#CreateAdmin66";
        Role superAdminRole = new Role();
        superAdminRole.setName("SUPER_ADMIN");

        when(userRepository.existsByRole_NameIgnoreCase("SUPER_ADMIN")).thenReturn(false);
        when(userRepository.findByEmailIgnoreCase("admin@quesscorp.com")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("admin@quesscorp.com")).thenReturn(Optional.empty());
        when(roleRepository.findByName("SUPER_ADMIN")).thenReturn(Optional.of(superAdminRole));
        when(passwordEncoder.encode(secret)).thenReturn("$2a$10$encodedHash");

        new InitialAdminBootstrap(userRepository, roleRepository, passwordEncoder,
                "  Admin@Quesscorp.Com ", secret, "  Staging Super Admin  ").run();

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());

        User saved = captor.getValue();
        assertEquals("admin@quesscorp.com", saved.getEmail());
        assertEquals("$2a$10$encodedHash", saved.getPassword());
        assertEquals("Staging Super Admin", saved.getFullName());
        assertEquals("SUPER_ADMIN", saved.getRole().getName());
        assertTrue(saved.getActive());
        assertPasswordNotLogged(secret);
    }

    @Test
    void run_defaultsFullNameWhenInitialAdminNameIsBlank() {
        String secret = "SuperSecret#DefaultName55";
        Role superAdminRole = new Role();
        superAdminRole.setName("SUPER_ADMIN");

        when(userRepository.existsByRole_NameIgnoreCase("SUPER_ADMIN")).thenReturn(false);
        when(userRepository.findByEmailIgnoreCase("admin@quesscorp.com")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("admin@quesscorp.com")).thenReturn(Optional.empty());
        when(roleRepository.findByName("SUPER_ADMIN")).thenReturn(Optional.of(superAdminRole));
        when(passwordEncoder.encode(secret)).thenReturn("$2a$10$encodedHash");

        new InitialAdminBootstrap(userRepository, roleRepository, passwordEncoder,
                "admin@quesscorp.com", secret, "   ").run();

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertEquals("Super Admin", captor.getValue().getFullName());
        assertPasswordNotLogged(secret);
    }

    @Test
    void run_handlesConcurrentCreationGracefullyWithoutLeakingPassword() {
        String secret = "SuperSecret#ConcurrentRace44";
        Role superAdminRole = new Role();
        superAdminRole.setName("SUPER_ADMIN");

        when(userRepository.existsByRole_NameIgnoreCase("SUPER_ADMIN")).thenReturn(false);
        when(userRepository.findByEmailIgnoreCase("admin@quesscorp.com")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("admin@quesscorp.com")).thenReturn(Optional.empty());
        when(roleRepository.findByName("SUPER_ADMIN")).thenReturn(Optional.of(superAdminRole));
        when(passwordEncoder.encode(secret)).thenReturn("$2a$10$encodedHash");
        when(userRepository.save(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key: " + secret));

        new InitialAdminBootstrap(userRepository, roleRepository, passwordEncoder,
                "admin@quesscorp.com", secret, "Admin").run();

        assertPasswordNotLogged(secret);
    }

    private void assertPasswordNotLogged(String rawPassword) {
        for (ILoggingEvent event : logAppender.list) {
            assertFalse(event.getFormattedMessage().contains(rawPassword),
                    "Raw password must never appear in logs");
        }
    }
}