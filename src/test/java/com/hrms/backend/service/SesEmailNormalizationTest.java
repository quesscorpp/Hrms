package com.hrms.backend.service;

import com.hrms.backend.entity.User;
import com.hrms.backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.SendEmailRequest;
import software.amazon.awssdk.services.ses.model.SendEmailResponse;
import software.amazon.awssdk.services.ses.model.SendTemplatedEmailRequest;
import software.amazon.awssdk.services.ses.model.SendTemplatedEmailResponse;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SesEmailNormalizationTest {

    @Test
    void sendTemplatedEmail_normalizesRecipientAndSenderToLowercase() {
        SesClient sesClient = mock(SesClient.class);
        when(sesClient.sendTemplatedEmail(any(SendTemplatedEmailRequest.class)))
                .thenReturn(SendTemplatedEmailResponse.builder().messageId("tpl-msg-1").build());

        EmailService emailService = new EmailService() {
            @Override
            SesClient createSesClient() {
                return sesClient;
            }
        };
        ReflectionTestUtils.setField(emailService, "storageType", "s3");
        ReflectionTestUtils.setField(emailService, "senderEmail", "  Kovuru.Hemanth.Product@Qmail.Quesscorp.Com ");
        ReflectionTestUtils.setField(emailService, "region", "ap-south-1");

        String msgId = emailService.sendTemplatedEmail(
                "  Naresh.Veeranki.Product@Qmail.Quesscorp.Com  ",
                "PasswordResetTemplate",
                "{\"resetLink\":\"https://staging.example.com/reset-password?token=abc\"}"
        );

        assertEquals("tpl-msg-1", msgId);
        ArgumentCaptor<SendTemplatedEmailRequest> captor = ArgumentCaptor.forClass(SendTemplatedEmailRequest.class);
        verify(sesClient).sendTemplatedEmail(captor.capture());
        assertEquals("kovuru.hemanth.product@qmail.quesscorp.com", captor.getValue().source());
        assertEquals(List.of("naresh.veeranki.product@qmail.quesscorp.com"), captor.getValue().destination().toAddresses());
    }

    @Test
    void sendOtp_normalizesMixedCaseStoredUserEmailAndSenderToLowercase() {
        UserRepository userRepository = mock(UserRepository.class);
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        SesClient sesClient = mock(SesClient.class);

        User user = new User();
        user.setEmail("Naresh.Veeranki.Product@Qmail.Quesscorp.Com");
        user.setFullName("Naresh Staging Test");

        when(userRepository.findByEmailIgnoreCase("naresh.veeranki.product@qmail.quesscorp.com"))
                .thenReturn(Optional.of(user));
        when(sesClient.sendEmail(any(SendEmailRequest.class)))
                .thenReturn(SendEmailResponse.builder().messageId("otp-msg-1").build());

        ForgotPasswordOtpService otpService = new ForgotPasswordOtpService(userRepository, passwordEncoder) {
            @Override
            SesClient createSesClient() {
                return sesClient;
            }
        };
        ReflectionTestUtils.setField(otpService, "storageType", "s3");
        ReflectionTestUtils.setField(otpService, "otpEmailMode", "ses");
        ReflectionTestUtils.setField(otpService, "resendCooldownSeconds", 0L);
        ReflectionTestUtils.setField(otpService, "senderEmail", "  Kovuru.Hemanth.Product@Qmail.Quesscorp.Com ");
        ReflectionTestUtils.setField(otpService, "region", "ap-south-1");

        ForgotPasswordOtpService.SendOtpResponse response =
                otpService.sendOtp("Naresh.Veeranki.Product@Qmail.Quesscorp.Com", null);

        assertEquals("AWS_SES", response.deliveryMode());
        assertEquals("naresh.veeranki.product@qmail.quesscorp.com", response.sentTo());

        ArgumentCaptor<SendEmailRequest> captor = ArgumentCaptor.forClass(SendEmailRequest.class);
        verify(sesClient).sendEmail(captor.capture());
        assertEquals("kovuru.hemanth.product@qmail.quesscorp.com", captor.getValue().source());
        assertEquals(List.of("naresh.veeranki.product@qmail.quesscorp.com"), captor.getValue().destination().toAddresses());
    }
}