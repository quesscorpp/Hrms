package com.hrms.backend.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.SendTemplatedEmailRequest;
import software.amazon.awssdk.services.ses.model.SendTemplatedEmailResponse;
import software.amazon.awssdk.services.ses.model.SesException;

import java.util.Locale;

@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    @Value("${app.storage.type:local}")
    private String storageType;

    @Value("${aws.ses.sender-email}")
    private String senderEmail;

    @Value("${aws.region}")
    private String region;

    SesClient createSesClient() {
        return SesClient.builder()
                .region(Region.of(region))
                .credentialsProvider(DefaultCredentialsProvider.create())
                .build();
    }

    public String sendTemplatedEmail(String toAddress, String templateName, String templateDataJson) {
        String normalizedTo = normalizeEmail(toAddress);
        if ("local".equalsIgnoreCase(storageType)) {
            log.info("[LOCAL EMAIL MOCK] To: {} | Template: {} | Data: {}", normalizedTo, templateName, templateDataJson);
            return "local-mock-email-id";
        }

        String normalizedSender = normalizeEmail(senderEmail);
        if (normalizedSender.isEmpty() || "noreply@example.com".equals(normalizedSender)) {
            throw new IllegalStateException("AWS SES sender email is not configured (set AWS_SES_SENDER_EMAIL)");
        }

        try (SesClient sesClient = createSesClient()) {
            SendTemplatedEmailRequest request = SendTemplatedEmailRequest.builder()
                    .source(normalizedSender)
                    .destination(d -> d.toAddresses(normalizedTo))
                    .template(templateName)
                    .templateData(templateDataJson)
                    .build();

            SendTemplatedEmailResponse response = sesClient.sendTemplatedEmail(request);
            log.info("Templated email '{}' sent via AWS SES to {} (messageId={})",
                    templateName, normalizedTo, response.messageId());
            return response.messageId();
        } catch (SesException e) {
            String awsMsg = e.awsErrorDetails() != null ? e.awsErrorDetails().errorMessage() : e.getMessage();
            log.error("Failed to send templated email '{}' via SES to {}: {}", templateName, normalizedTo, awsMsg);
            throw new RuntimeException("Failed to send email via SES: " + awsMsg, e);
        }
    }

    private String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}