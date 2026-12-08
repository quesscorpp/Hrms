
package com.hrms.backend.service;

/**
 * Interface for HRMS notification operations.
 * Supports Email and SMS notifications.
 */
public interface NotificationService {

    /**
     * Sends an email notification.
     *
     * @param recipient recipient email address
     * @param subject email subject
     * @param message email message body
     */
    void sendEmail(String recipient, String subject, String message);

    /**
     * Sends an SMS notification.
     *
     * @param phoneNumber recipient mobile number
     * @param message SMS message body
     */
    void sendSms(String phoneNumber, String message);
}
