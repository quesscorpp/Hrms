package com.hrms.backend.service;

import com.hrms.backend.entity.User;
import com.hrms.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.exception.SdkClientException;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ForgotPasswordOtpServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private HttpClient httpClient;
    @Mock private HttpResponse<String> httpResponse;

    private ForgotPasswordOtpService service;

    @BeforeEach
    void setUp() {
        service = new ForgotPasswordOtpService(userRepository, passwordEncoder);
        ReflectionTestUtils.setField(service, "httpClient", httpClient);
        ReflectionTestUtils.setField(service, "storageType", "local");
        ReflectionTestUtils.setField(service, "otpEmailMode", "local");
        ReflectionTestUtils.setField(service, "resendCooldownSeconds", 30L);
        ReflectionTestUtils.setField(service, "brevoApiKey", "");
        ReflectionTestUtils.setField(service, "brevoSenderEmail", "");
        ReflectionTestUtils.setField(service, "brevoSenderName", "HRMS Support");
        ReflectionTestUtils.setField(service, "smtpHost", "smtp.gmail.com");
        ReflectionTestUtils.setField(service, "smtpPort", 465);
        ReflectionTestUtils.setField(service, "smtpUsername", "");
        ReflectionTestUtils.setField(service, "smtpPassword", "");
        ReflectionTestUtils.setField(service, "senderEmail", "noreply@hrms.com");
        ReflectionTestUtils.setField(service, "region", "ap-south-1");
        service.clearOtpStoreForTest();
    }

    private User buildUser(String email, String fullName) {
        User u = new User();
        u.setEmail(email);
        u.setFullName(fullName);
        return u;
    }

    @Test
    void sendOtp_successLocalLogAndCooldown() {
        User user = buildUser("varma@hrms.test", "Varma");
        when(userRepository.findByEmail("varma@hrms.test")).thenReturn(Optional.of(user));

        ForgotPasswordOtpService.SendOtpResponse resp = service.sendOtp("VARMA@hrms.test", null);

        assertEquals("varma@hrms.test", resp.sentTo());
        assertEquals("LOCAL_LOG", resp.deliveryMode());
        assertNotNull(resp.devOtp());
        assertEquals(10, resp.expiresInMinutes());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.sendOtp("varma@hrms.test", "VARMA@hrms.test"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, ex.getStatusCode());
    }

    @Test
    void sendOtp_caseInsensitiveLookupAndAutoModes() {
        User user = buildUser("Varma@Hrms.Test", "Varma");
        when(userRepository.findByEmail("varma@hrms.test")).thenReturn(Optional.empty());
        when(userRepository.findAll()).thenReturn(List.of(user));
        ReflectionTestUtils.setField(service, "otpEmailMode", "auto");
        ReflectionTestUtils.setField(service, "storageType", "s3");
        ReflectionTestUtils.setField(service, "resendCooldownSeconds", 0L);

        assertThrows(SdkClientException.class, () -> service.sendOtp("varma@hrms.test", null));

        ReflectionTestUtils.setField(service, "storageType", "local");
        ForgotPasswordOtpService.SendOtpResponse resp = service.sendOtp("varma@hrms.test", "VARMA@HRMS.TEST");
        assertEquals("varma@hrms.test", resp.sentTo());
        assertEquals("LOCAL_LOG", resp.deliveryMode());
    }

    @Test
    void sendOtp_rejectsMismatchedPreferredEmail() {
        User user = buildUser("varma@hrms.test", "Varma");
        when(userRepository.findByEmail("varma@hrms.test")).thenReturn(Optional.of(user));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.sendOtp("varma@hrms.test", "other@hrms.test"));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
    }

    @Test
    void sendOtp_validationAndNotFoundErrors() {
        ResponseStatusException badEmail = assertThrows(ResponseStatusException.class,
                () -> service.sendOtp("invalid-email", null));
        assertEquals(HttpStatus.BAD_REQUEST, badEmail.getStatusCode());

        when(userRepository.findByEmail("missing@hrms.test")).thenReturn(Optional.empty());
        when(userRepository.findAll()).thenReturn(List.of());
        ResponseStatusException notFound = assertThrows(ResponseStatusException.class,
                () -> service.sendOtp("missing@hrms.test", null));
        assertEquals(HttpStatus.NOT_FOUND, notFound.getStatusCode());

        User user = buildUser("varma@hrms.test", "");
        when(userRepository.findByEmail("varma@hrms.test")).thenReturn(Optional.of(user));
        ResponseStatusException badPreferred = assertThrows(ResponseStatusException.class,
                () -> service.sendOtp("varma@hrms.test", "not-an-email"));
        assertEquals(HttpStatus.BAD_REQUEST, badPreferred.getStatusCode());
    }

    @Test
    void verifyOtp_successWrongOtpAndLockout() {
        User user = buildUser("varma@hrms.test", "Varma");
        when(userRepository.findByEmail("varma@hrms.test")).thenReturn(Optional.of(user));
        ReflectionTestUtils.setField(service, "resendCooldownSeconds", 0L);

        assertThrows(ResponseStatusException.class, () -> service.verifyOtp("varma@hrms.test", "123456"));

        service.sendOtp("varma@hrms.test", null);
        String validOtp = service.getActiveOtpForTest("varma@hrms.test");

        ForgotPasswordOtpService.VerifyOtpResponse ok = service.verifyOtp("varma@hrms.test", validOtp);
        assertTrue(ok.valid());

        ResponseStatusException missingInput = assertThrows(ResponseStatusException.class,
                () -> service.verifyOtp("", "123456"));
        assertEquals(HttpStatus.BAD_REQUEST, missingInput.getStatusCode());

        for (int i = 0; i < 4; i++) {
            ResponseStatusException wrong = assertThrows(ResponseStatusException.class,
                    () -> service.verifyOtp("varma@hrms.test", "000000"));
            assertEquals(HttpStatus.BAD_REQUEST, wrong.getStatusCode());
        }

        ResponseStatusException locked = assertThrows(ResponseStatusException.class,
                () -> service.verifyOtp("varma@hrms.test", "000000"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, locked.getStatusCode());
    }

    @Test
    void resetPasswordWithOtp_successAndValidationCases() throws Exception {
        ResponseStatusException blankEx = assertThrows(ResponseStatusException.class,
                () -> service.resetPasswordWithOtp("", "123456", "secret1", "secret1"));
        assertEquals(HttpStatus.BAD_REQUEST, blankEx.getStatusCode());

        ResponseStatusException shortPwEx = assertThrows(ResponseStatusException.class,
                () -> service.resetPasswordWithOtp("varma@hrms.test", "123456", "123", "123"));
        assertEquals(HttpStatus.BAD_REQUEST, shortPwEx.getStatusCode());

        ResponseStatusException mismatchEx = assertThrows(ResponseStatusException.class,
                () -> service.resetPasswordWithOtp("varma@hrms.test", "123456", "secret1", "secret2"));
        assertEquals(HttpStatus.BAD_REQUEST, mismatchEx.getStatusCode());

        ResponseStatusException invalidOtpEx = assertThrows(ResponseStatusException.class,
                () -> service.resetPasswordWithOtp("varma@hrms.test", "123456", "newSecret123", "newSecret123"));
        assertEquals(HttpStatus.BAD_REQUEST, invalidOtpEx.getStatusCode());

        User user = buildUser("varma@hrms.test", "Varma");
        when(userRepository.findByEmail("varma@hrms.test")).thenReturn(Optional.of(user));
        when(passwordEncoder.encode("newSecret123")).thenReturn("ENCODED_PW");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        service.sendOtp("varma@hrms.test", null);
        String otp = service.getActiveOtpForTest("varma@hrms.test");

        Map<String, Object> result = service.resetPasswordWithOtp(
                "varma@hrms.test", otp, "newSecret123", null);

        assertEquals("Password has been reset successfully", result.get("message"));
        assertEquals("ENCODED_PW", user.getPassword());
        assertNull(service.getActiveOtpForTest("varma@hrms.test"));
        verify(userRepository).save(user);
    }

    @Test
    void brevoAndSmtpModes_successAndErrors() throws Exception {
        User user = buildUser("varma@hrms.test", "Varma");
        when(userRepository.findByEmail("varma@hrms.test")).thenReturn(Optional.of(user));
        ReflectionTestUtils.setField(service, "resendCooldownSeconds", 0L);

        ReflectionTestUtils.setField(service, "otpEmailMode", "brevo");
        assertEquals(HttpStatus.BAD_GATEWAY,
                assertThrows(ResponseStatusException.class, () -> service.sendOtp("varma@hrms.test", null)).getStatusCode());

        ReflectionTestUtils.setField(service, "brevoApiKey", "test-key");
        ReflectionTestUtils.setField(service, "brevoSenderEmail", "noreply@example.com");
        assertEquals(HttpStatus.BAD_GATEWAY,
                assertThrows(ResponseStatusException.class, () -> service.sendOtp("varma@hrms.test", null)).getStatusCode());

        ReflectionTestUtils.setField(service, "brevoSenderEmail", "alerts@hrms.test");
        when(httpResponse.statusCode()).thenReturn(201);
        when(httpClient.<String>send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(httpResponse);

        ForgotPasswordOtpService.SendOtpResponse brevoOk = service.sendOtp("varma@hrms.test", null);
        assertEquals("BREVO_API", brevoOk.deliveryMode());

        when(httpResponse.statusCode()).thenReturn(500);
        when(httpResponse.body()).thenReturn("{\"error\":\"fail\"}");
        assertEquals(HttpStatus.BAD_GATEWAY,
                assertThrows(ResponseStatusException.class, () -> service.sendOtp("varma@hrms.test", null)).getStatusCode());

        ReflectionTestUtils.setField(service, "otpEmailMode", "smtp");
        assertEquals(HttpStatus.BAD_GATEWAY,
                assertThrows(ResponseStatusException.class, () -> service.sendOtp("varma@hrms.test", null)).getStatusCode());
    }
}