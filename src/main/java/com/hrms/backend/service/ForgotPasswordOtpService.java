package com.hrms.backend.service;

import com.hrms.backend.entity.User;
import com.hrms.backend.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.Body;
import software.amazon.awssdk.services.ses.model.Content;
import software.amazon.awssdk.services.ses.model.Destination;
import software.amazon.awssdk.services.ses.model.Message;
import software.amazon.awssdk.services.ses.model.SendEmailRequest;
import software.amazon.awssdk.services.ses.model.SendEmailResponse;
import software.amazon.awssdk.services.ses.model.SesException;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

@Service
public class ForgotPasswordOtpService {

    private static final Logger log = LoggerFactory.getLogger(ForgotPasswordOtpService.class);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final int OTP_EXPIRY_MINUTES = 10;
    private static final int MAX_VERIFY_ATTEMPTS = 5;

    public record SendOtpResponse(
            String message,
            String sentTo,
            int expiresInMinutes,
            String deliveryMode,
            String devOtp
    ) {}

    public record VerifyOtpResponse(
            boolean valid,
            String message
    ) {}

    private static final class OtpEntry {
        private final String otp;
        private final Instant createdAt;
        private final Instant expiresAt;
        private int failedAttempts;

        private OtpEntry(String otp, Instant createdAt, Instant expiresAt) {
            this.otp = otp;
            this.createdAt = createdAt;
            this.expiresAt = expiresAt;
            this.failedAttempts = 0;
        }
    }

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final Map<String, OtpEntry> otpStore = new ConcurrentHashMap<>();

    @Value("${app.storage.type:local}")
    private String storageType;

    @Value("${app.otp.email-mode:auto}")
    private String otpEmailMode;

    @Value("${app.otp.resend-cooldown-seconds:60}")
    private long resendCooldownSeconds = 60L;

    @Value("${aws.ses.sender-email:}")
    private String senderEmail;

    @Value("${aws.region:ap-south-1}")
    private String region;

    public ForgotPasswordOtpService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public SendOtpResponse sendOtp(String accountEmail, String preferredEmail) {
        String normalizedAccount = normalizeEmail(accountEmail);
        validateEmailFormat(normalizedAccount, "A valid account email is required");

        User user = findUserCaseInsensitive(normalizedAccount)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "No account found with email: " + normalizedAccount));

        String registeredEmail = normalizeEmail(user.getEmail());
        validateEmailFormat(registeredEmail, "Registered account email address is invalid");

        String recipientEmail = registeredEmail;
        if (preferredEmail != null && !preferredEmail.isBlank()) {
            String normalizedPreferred = normalizeEmail(preferredEmail);
            validateEmailFormat(normalizedPreferred, "Preferred email address is invalid");
            if (!normalizedPreferred.equals(registeredEmail)) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Preferred email does not belong to this account");
            }
            recipientEmail = normalizedPreferred;
        }

        Instant now = Instant.now();
        String otp = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
        OtpEntry newEntry = new OtpEntry(otp, now, now.plus(OTP_EXPIRY_MINUTES, ChronoUnit.MINUTES));
        final long[] waitSecondsHolder = new long[]{-1L};

        otpStore.compute(normalizedAccount, (key, existing) -> {
            if (existing != null && resendCooldownSeconds > 0) {
                Instant unlockAt = existing.createdAt.plusSeconds(resendCooldownSeconds);
                if (now.isBefore(unlockAt)) {
                    long remainingMillis = Duration.between(now, unlockAt).toMillis();
                    waitSecondsHolder[0] = Math.max(
                            1L,
                            Math.min(resendCooldownSeconds, (remainingMillis + 999L) / 1000L)
                    );
                    return existing;
                }
            }
            return newEntry;
        });

        if (waitSecondsHolder[0] >= 0) {
            long waitSeconds = waitSecondsHolder[0];
            HttpHeaders headers = new HttpHeaders();
            headers.set(HttpHeaders.RETRY_AFTER, String.valueOf(waitSeconds));
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Please wait " + waitSeconds + " seconds before requesting a new OTP") {
                @Override
                public HttpHeaders getHeaders() {
                    return headers;
                }
            };
        }

        String deliveryMode;
        try {
            deliveryMode = deliverOtpEmail(user, recipientEmail, otp);
        } catch (RuntimeException ex) {
            otpStore.remove(normalizedAccount, newEntry);
            throw ex;
        }
        return new SendOtpResponse(
                "OTP sent successfully to " + recipientEmail,
                recipientEmail,
                OTP_EXPIRY_MINUTES,
                deliveryMode,
                "LOCAL_LOG".equals(deliveryMode) ? otp : null
        );
    }

    public VerifyOtpResponse verifyOtp(String accountEmail, String otp) {
        String normalizedAccount = normalizeEmail(accountEmail);
        if (normalizedAccount.isEmpty() || otp == null || otp.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email and OTP are required");
        }

        validateOtpWithoutConsuming(normalizedAccount, otp.trim());
        return new VerifyOtpResponse(true, "OTP verified successfully");
    }

    public Map<String, Object> resetPasswordWithOtp(String accountEmail, String otp, String newPassword, String confirmPassword) {
        String normalizedAccount = normalizeEmail(accountEmail);
        if (normalizedAccount.isEmpty() || otp == null || otp.isBlank() || newPassword == null || newPassword.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "email, otp, and newPassword are required");
        }
        if (newPassword.length() < 6) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must be at least 6 characters long");
        }
        if (confirmPassword != null && !confirmPassword.isBlank() && !newPassword.equals(confirmPassword)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Passwords do not match");
        }

        validateOtpWithoutConsuming(normalizedAccount, otp.trim());

        User user = findUserCaseInsensitive(normalizedAccount)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "No account found with email: " + normalizedAccount));

        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        otpStore.remove(normalizedAccount);

        return Map.of("message", "Password has been reset successfully");
    }

    String getActiveOtpForTest(String accountEmail) {
        OtpEntry entry = otpStore.get(normalizeEmail(accountEmail));
        return entry != null ? entry.otp : null;
    }

    void clearOtpStoreForTest() {
        otpStore.clear();
    }

    SesClient createSesClient() {
        return SesClient.builder()
                .region(Region.of(region))
                .credentialsProvider(DefaultCredentialsProvider.create())
                .build();
    }

    private void validateOtpWithoutConsuming(String normalizedAccount, String suppliedOtp) {
        OtpEntry entry = otpStore.get(normalizedAccount);
        if (entry == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or expired OTP");
        }
        if (Instant.now().isAfter(entry.expiresAt)) {
            otpStore.remove(normalizedAccount);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "OTP has expired. Please request a new one");
        }
        if (!entry.otp.equals(suppliedOtp)) {
            entry.failedAttempts++;
            if (entry.failedAttempts >= MAX_VERIFY_ATTEMPTS) {
                otpStore.remove(normalizedAccount);
                throw new ResponseStatusException(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "Too many invalid OTP attempts. Please request a new OTP");
            }
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid OTP");
        }
    }

    private String deliverOtpEmail(User user, String recipientEmail, String otp) {
        String recipientName = (user.getFullName() != null && !user.getFullName().isBlank())
                ? user.getFullName().trim()
                : "User";

        if ("SES".equals(resolveDeliveryMode())) {
            sendViaAwsSes(recipientName, recipientEmail, otp);
            return "AWS_SES";
        }

        log.info("==========================================================");
        log.info("[LOCAL OTP EMAIL MOCK] To: {} (Account: {})", recipientEmail, user.getEmail());
        log.info("OTP CODE (expires in {} mins): {}", OTP_EXPIRY_MINUTES, otp);
        log.info("==========================================================");
        return "LOCAL_LOG";
    }

    private String resolveDeliveryMode() {
        if ("ses".equalsIgnoreCase(otpEmailMode)) {
            return "SES";
        }
        if ("local".equalsIgnoreCase(otpEmailMode)) {
            return "LOCAL";
        }
        return !"local".equalsIgnoreCase(storageType) ? "SES" : "LOCAL";
    }

    private void sendViaAwsSes(String recipientName, String recipientEmail, String otp) {
        if (senderEmail == null || senderEmail.isBlank()
                || "noreply@example.com".equalsIgnoreCase(senderEmail.trim())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "AWS SES sender email is not configured (set AWS_SES_SENDER_EMAIL)");
        }

        String subject = "HRMS Password Reset OTP";
        String textBody = buildTextBody(recipientName, otp);
        String htmlBody = buildHtmlBody(recipientName, otp);

        String normalizedSender = normalizeEmail(senderEmail);
        String normalizedRecipient = normalizeEmail(recipientEmail);
        try (SesClient sesClient = createSesClient()) {
            SendEmailRequest request = SendEmailRequest.builder()
                    .source(normalizedSender)
                    .destination(Destination.builder().toAddresses(normalizedRecipient).build())
                    .message(Message.builder()
                            .subject(Content.builder().charset("UTF-8").data(subject).build())
                            .body(Body.builder()
                                    .text(Content.builder().charset("UTF-8").data(textBody).build())
                                    .html(Content.builder().charset("UTF-8").data(htmlBody).build())
                                    .build())
                            .build())
                    .build();

            SendEmailResponse response = sesClient.sendEmail(request);
            log.info("Password reset OTP email sent via AWS SES to {} (messageId={})", recipientEmail, response.messageId());
        } catch (SesException e) {
            String awsMsg = e.awsErrorDetails() != null ? e.awsErrorDetails().errorMessage() : e.getMessage();
            log.error("Failed to send OTP email via AWS SES to {}: {}", recipientEmail, awsMsg);
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Failed to deliver OTP email via SES: " + awsMsg);
        }
    }

    private String buildTextBody(String recipientName, String otp) {
        return "Hello " + recipientName + ",\n\n"
                + "Your one-time password (OTP) for resetting your HRMS account password is: " + otp + "\n\n"
                + "This OTP is valid for " + OTP_EXPIRY_MINUTES + " minutes. Do not share it with anyone.\n"
                + "If you did not request a password reset, please ignore this email.\n\n"
                + "Regards,\nHRMS Support";
    }

    private String buildHtmlBody(String recipientName, String otp) {
        return "<div style=\"font-family:Arial,sans-serif;max-width:520px;margin:0 auto;padding:24px;border:1px solid #e5e7eb;border-radius:8px;\">"
                + "<h2 style=\"margin:0 0 12px;color:#111827;\">Password Reset OTP</h2>"
                + "<p style=\"color:#374151;font-size:14px;\">Hello " + escapeHtml(recipientName) + ",</p>"
                + "<p style=\"color:#374151;font-size:14px;\">Use the verification code below to reset your HRMS password:</p>"
                + "<div style=\"margin:20px 0;padding:16px;background:#f3f4f6;border-radius:6px;text-align:center;\">"
                + "<span style=\"font-size:28px;font-weight:700;letter-spacing:6px;color:#111827;\">" + otp + "</span>"
                + "</div>"
                + "<p style=\"color:#6b7280;font-size:12px;\">This OTP expires in " + OTP_EXPIRY_MINUTES
                + " minutes. If you did not request this, you can safely ignore this email.</p>"
                + "</div>";
    }

    private Optional<User> findUserCaseInsensitive(String normalizedEmail) {
        return userRepository.findByEmailIgnoreCase(normalizedEmail)
                .or(() -> userRepository.findByEmail(normalizedEmail));
    }

    private void validateEmailFormat(String email, String message) {
        if (email.isEmpty() || !EMAIL_PATTERN.matcher(email).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
    }

    private String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private String escapeHtml(String input) {
        return input.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}