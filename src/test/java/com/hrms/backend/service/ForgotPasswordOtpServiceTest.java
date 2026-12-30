package com.hrms.backend.service;

import com.hrms.backend.entity.User;
import com.hrms.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.SendEmailRequest;
import software.amazon.awssdk.services.ses.model.SendEmailResponse;
import software.amazon.awssdk.services.ses.model.SesException;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ForgotPasswordOtpServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private SesClient sesClient;

    private ForgotPasswordOtpService service;

    @BeforeEach
    void setUp() {
        service = new ForgotPasswordOtpService(userRepository, passwordEncoder) {
            @Override
            SesClient createSesClient() {
                return sesClient;
            }
        };
        ReflectionTestUtils.setField(service, "storageType", "local");
        ReflectionTestUtils.setField(service, "otpEmailMode", "local");
        ReflectionTestUtils.setField(service, "resendCooldownSeconds", 60L);
        ReflectionTestUtils.setField(service, "senderEmail", "kovuru.hemanth.product@qmail.quesscorp.com");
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
        when(userRepository.findByEmailIgnoreCase("varma@hrms.test")).thenReturn(Optional.of(user));

        ForgotPasswordOtpService.SendOtpResponse resp = service.sendOtp("VARMA@hrms.test", null);

        assertEquals("varma@hrms.test", resp.sentTo());
        assertEquals("LOCAL_LOG", resp.deliveryMode());
        assertNotNull(resp.devOtp());
        assertEquals(10, resp.expiresInMinutes());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.sendOtp("varma@hrms.test", "VARMA@hrms.test"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, ex.getStatusCode());
        String retryAfter = ex.getHeaders().getFirst(HttpHeaders.RETRY_AFTER);
        assertNotNull(retryAfter, "Retry-After header must be set on 429");
        long retrySeconds = Long.parseLong(retryAfter);
        assertTrue(retrySeconds >= 1 && retrySeconds <= 60, "Expected Retry-After in 1..60s, got " + retrySeconds);
        verify(userRepository, never()).findAll();
    }

    @Test
    void sendOtp_autoModeUsesAwsSesWhenStorageIsS3AndHidesDevOtp() {
        User user = buildUser("Naresh.veeranki.product@qmail.quesscorp.com", "Naresh");
        when(userRepository.findByEmailIgnoreCase("naresh.veeranki.product@qmail.quesscorp.com"))
                .thenReturn(Optional.of(user));
        when(sesClient.sendEmail(any(SendEmailRequest.class)))
                .thenReturn(SendEmailResponse.builder().messageId("ses-msg-123").build());

        ReflectionTestUtils.setField(service, "otpEmailMode", "auto");
        ReflectionTestUtils.setField(service, "storageType", "s3");
        ReflectionTestUtils.setField(service, "resendCooldownSeconds", 0L);

        ForgotPasswordOtpService.SendOtpResponse resp = service.sendOtp(
                "Naresh.veeranki.product@qmail.quesscorp.com", null);

        assertEquals("AWS_SES", resp.deliveryMode());
        assertNull(resp.devOtp());
        assertEquals("naresh.veeranki.product@qmail.quesscorp.com", resp.sentTo());

        ArgumentCaptor<SendEmailRequest> captor = ArgumentCaptor.forClass(SendEmailRequest.class);
        verify(sesClient).sendEmail(captor.capture());
        assertEquals("kovuru.hemanth.product@qmail.quesscorp.com", captor.getValue().source());
        assertEquals("naresh.veeranki.product@qmail.quesscorp.com",
                captor.getValue().destination().toAddresses().get(0));
    }

    @Test
    void sendOtp_awsSesErrorsReturnBadGateway() {
        User user = buildUser("varma@hrms.test", "Varma");
        when(userRepository.findByEmailIgnoreCase("varma@hrms.test")).thenReturn(Optional.of(user));
        ReflectionTestUtils.setField(service, "otpEmailMode", "ses");
        ReflectionTestUtils.setField(service, "resendCooldownSeconds", 0L);

        ReflectionTestUtils.setField(service, "senderEmail", "noreply@example.com");
        ResponseStatusException unconfigured = assertThrows(ResponseStatusException.class,
                () -> service.sendOtp("varma@hrms.test", null));
        assertEquals(HttpStatus.BAD_GATEWAY, unconfigured.getStatusCode());

        ReflectionTestUtils.setField(service, "senderEmail", "kovuru.hemanth.product@qmail.quesscorp.com");
        SesException sesEx = (SesException) SesException.builder()
                .awsErrorDetails(AwsErrorDetails.builder().errorMessage("Email address is not verified").build())
                .build();
        when(sesClient.sendEmail(any(SendEmailRequest.class))).thenThrow(sesEx);

        ResponseStatusException sesFailure = assertThrows(ResponseStatusException.class,
                () -> service.sendOtp("varma@hrms.test", null));
        assertEquals(HttpStatus.BAD_GATEWAY, sesFailure.getStatusCode());
        assertTrue(sesFailure.getReason().contains("Email address is not verified"));
    }

    @Test
    void sendOtp_rejectsMismatchedPreferredEmail() {
        User user = buildUser("varma@hrms.test", "Varma");
        when(userRepository.findByEmailIgnoreCase("varma@hrms.test")).thenReturn(Optional.of(user));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.sendOtp("varma@hrms.test", "other@hrms.test"));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
    }

    @Test
    void sendOtp_validationAndNotFoundErrors() {
        ResponseStatusException badEmail = assertThrows(ResponseStatusException.class,
                () -> service.sendOtp("invalid-email", null));
        assertEquals(HttpStatus.BAD_REQUEST, badEmail.getStatusCode());

        when(userRepository.findByEmailIgnoreCase("missing@hrms.test")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("missing@hrms.test")).thenReturn(Optional.empty());
        ResponseStatusException notFound = assertThrows(ResponseStatusException.class,
                () -> service.sendOtp("missing@hrms.test", null));
        assertEquals(HttpStatus.NOT_FOUND, notFound.getStatusCode());

        User user = buildUser("varma@hrms.test", "");
        when(userRepository.findByEmailIgnoreCase("varma@hrms.test")).thenReturn(Optional.of(user));
        ResponseStatusException badPreferred = assertThrows(ResponseStatusException.class,
                () -> service.sendOtp("varma@hrms.test", "not-an-email"));
        assertEquals(HttpStatus.BAD_REQUEST, badPreferred.getStatusCode());
    }

    @Test
    void verifyOtp_successWrongOtpAndLockout() {
        User user = buildUser("varma@hrms.test", "Varma");
        when(userRepository.findByEmailIgnoreCase("varma@hrms.test")).thenReturn(Optional.of(user));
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
    void resetPasswordWithOtp_successAndValidationCases() {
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
        when(userRepository.findByEmailIgnoreCase("varma@hrms.test")).thenReturn(Optional.of(user));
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
}