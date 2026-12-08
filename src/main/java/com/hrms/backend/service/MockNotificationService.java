
package com.hrms.backend.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

/**
 * Mock notification implementation for local development.
 * Logs Email and SMS notifications without sending them externally.
 */
@Service
@Primary
public class MockNotificationService implements NotificationService {

    private static final Logger log =
            LoggerFactory.getLogger(MockNotificationService.class);

    @Override
    public void sendEmail(String recipient, String subject, String message) {
        log.info(
                "[MOCK EMAIL] To: {} | Subject: {} | Message: {}",
                recipient,
                subject,
                message
        );
    }

    @Override
    public void sendSms(String phoneNumber, String message) {
        log.info(
                "[MOCK SMS] To: {} | Message: {}",
                phoneNumber,
                message
        );
    }
}
