package com.hrms.backend.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.SendTemplatedEmailRequest;
import software.amazon.awssdk.services.ses.model.SendTemplatedEmailResponse;
import software.amazon.awssdk.services.ses.model.SesException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmailServiceTest {

    @Mock private SesClient sesClient;

    private EmailService emailService;

    @BeforeEach
    void setUp() {
        emailService = new EmailService() {
            @Override
            SesClient createSesClient() {
                return sesClient;
            }
        };
        ReflectionTestUtils.setField(emailService, "storageType", "s3");
        ReflectionTestUtils.setField(emailService, "senderEmail", "kovuru.hemanth.product@qmail.quesscorp.com");
        ReflectionTestUtils.setField(emailService, "region", "ap-south-1");
    }

    @Test
    void sendTemplatedEmail_localModeReturnsMockIdWithoutCallingSes() {
        ReflectionTestUtils.setField(emailService, "storageType", "local");

        String msgId = emailService.sendTemplatedEmail(
                "user@hrms.test", "PasswordResetTemplate", "{\"resetLink\":\"http://localhost:3000/reset\"}");

        assertEquals("local-mock-email-id", msgId);
        verifyNoInteractions(sesClient);
    }

    @Test
    void sendTemplatedEmail_s3ModeSendsViaAwsSes() {
        when(sesClient.sendTemplatedEmail(any(SendTemplatedEmailRequest.class)))
                .thenReturn(SendTemplatedEmailResponse.builder().messageId("ses-tpl-99").build());

        String msgId = emailService.sendTemplatedEmail(
                "Naresh.veeranki.product@qmail.quesscorp.com",
                "PasswordResetTemplate",
                "{\"resetLink\":\"https://staging.example.com/reset?token=abc\"}");

        assertEquals("ses-tpl-99", msgId);
        ArgumentCaptor<SendTemplatedEmailRequest> captor = ArgumentCaptor.forClass(SendTemplatedEmailRequest.class);
        verify(sesClient).sendTemplatedEmail(captor.capture());
        assertEquals("kovuru.hemanth.product@qmail.quesscorp.com", captor.getValue().source());
        assertEquals("PasswordResetTemplate", captor.getValue().template());
        assertEquals("Naresh.veeranki.product@qmail.quesscorp.com",
                captor.getValue().destination().toAddresses().get(0));
    }

    @Test
    void sendTemplatedEmail_rejectsPlaceholderSenderAndWrapsSesError() {
        ReflectionTestUtils.setField(emailService, "senderEmail", "noreply@example.com");
        assertThrows(IllegalStateException.class, () ->
                emailService.sendTemplatedEmail("user@hrms.test", "PasswordResetTemplate", "{}"));

        ReflectionTestUtils.setField(emailService, "senderEmail", "kovuru.hemanth.product@qmail.quesscorp.com");
        SesException sesEx = (SesException) SesException.builder()
                .awsErrorDetails(AwsErrorDetails.builder().errorMessage("Template does not exist").build())
                .build();
        when(sesClient.sendTemplatedEmail(any(SendTemplatedEmailRequest.class))).thenThrow(sesEx);

        RuntimeException ex = assertThrows(RuntimeException.class, () ->
                emailService.sendTemplatedEmail("user@hrms.test", "PasswordResetTemplate", "{}"));
        assertTrue(ex.getMessage().contains("Template does not exist"));
    }
}