package com.hrms.backend.service;

import com.hrms.backend.controller.AuthController;
import com.hrms.backend.controller.ForgotPasswordOtpController;
import com.hrms.backend.entity.Role;
import com.hrms.backend.entity.User;
import com.hrms.backend.repository.RoleRepository;
import com.hrms.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:hrms-otp-test;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "app.storage.type=local",
        "app.otp.resend-cooldown-seconds=0"
})
class ForgotPasswordOtpIntegrationTest {

    @Autowired
    private ForgotPasswordOtpController otpController;

    @Autowired
    private ForgotPasswordOtpService otpService;

    @Autowired
    private AuthController authController;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final String accountEmail = "otp.user@hrms.test";

    @BeforeEach
    void setUp() {
        otpService.clearOtpStoreForTest();
        if (userRepository.findByEmail(accountEmail).isEmpty()) {
            Role role = roleRepository.findByName("EMPLOYEE")
                    .orElseGet(() -> {
                        Role r = new Role();
                        r.setName("EMPLOYEE");
                        return roleRepository.save(r);
                    });
            User user = new User();
            user.setEmail(accountEmail);
            user.setFullName("OTP Test User");
            user.setPassword(passwordEncoder.encode("OldPass@123"));
            user.setRole(role);
            userRepository.save(user);
        }
    }

    @Test
    void fullOtpForgotPasswordFlowSupportsMatchingPreferredEmailAndUpdatesPassword() {
        String preferredEmail = "OTP.USER@HRMS.TEST";

        ResponseEntity<ForgotPasswordOtpService.SendOtpResponse> sendResp = otpController.sendOtp(Map.of(
                "email", accountEmail,
                "preferredEmail", preferredEmail
        ));
        assertEquals(HttpStatus.OK, sendResp.getStatusCode());
        assertNotNull(sendResp.getBody());
        assertEquals(accountEmail, sendResp.getBody().sentTo());
        assertEquals(10, sendResp.getBody().expiresInMinutes());

        String generatedOtp = otpService.getActiveOtpForTest(accountEmail);
        assertNotNull(generatedOtp);
        assertEquals(6, generatedOtp.length());

        // Wrong OTP rejected
        ResponseStatusException wrongEx = assertThrows(ResponseStatusException.class, () ->
                otpController.verifyOtp(Map.of("email", accountEmail, "otp", "000000")));
        assertEquals(HttpStatus.BAD_REQUEST, wrongEx.getStatusCode());

        // Valid OTP verified
        ResponseEntity<ForgotPasswordOtpService.VerifyOtpResponse> verifyResp = otpController.verifyOtp(Map.of(
                "email", accountEmail,
                "otp", generatedOtp
        ));
        assertEquals(HttpStatus.OK, verifyResp.getStatusCode());
        assertTrue(verifyResp.getBody().valid());

        // Reset password using OTP
        ResponseEntity<?> resetResp = otpController.resetPassword(Map.of(
                "email", accountEmail,
                "otp", generatedOtp,
                "newPassword", "NewPass@456",
                "confirmPassword", "NewPass@456"
        ));
        assertEquals(HttpStatus.OK, resetResp.getStatusCode());

        // OTP cannot be reused after reset
        ResponseStatusException reuseEx = assertThrows(ResponseStatusException.class, () ->
                otpController.verifyOtp(Map.of("email", accountEmail, "otp", generatedOtp)));
        assertEquals(HttpStatus.BAD_REQUEST, reuseEx.getStatusCode());

        // Login succeeds with new password
        ResponseEntity<?> loginResp = authController.login(Map.of(
                "email", accountEmail,
                "password", "NewPass@456"
        ));
        assertEquals(HttpStatus.OK, loginResp.getStatusCode());
    }

    @Test
    void mismatchedPreferredEmailReturns403() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                otpController.sendOtp(Map.of(
                        "email", accountEmail,
                        "preferredEmail", "personal.inbox@example.com"
                )));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
    }

    @Test
    void unknownAccountEmailReturns404() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                otpController.sendOtp(Map.of("email", "does.not.exist@hrms.test")));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
    }
}