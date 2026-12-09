package com.hrms.backend.service;

import com.hrms.backend.entity.User;
import com.hrms.backend.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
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

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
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

    @Value("${app.otp.resend-cooldown-seconds:30}")
    private long resendCooldownSeconds;

    @Value("${otp.smtp.host:smtp.gmail.com}")
    private String smtpHost;

    @Value("${otp.smtp.port:465}")
    private int smtpPort;

    @Value("${otp.smtp.username:}")
    private String smtpUsername;

    @Value("${otp.smtp.password:}")
    private String smtpPassword;

    @Value("${aws.ses.sender-email:noreply@hrms.com}")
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

        String recipientEmail = (preferredEmail != null && !preferredEmail.isBlank())
                ? normalizeEmail(preferredEmail)
                : normalizeEmail(user.getEmail());
        validateEmailFormat(recipientEmail, "Preferred email address is invalid");

        Instant now = Instant.now();
        OtpEntry existing = otpStore.get(normalizedAccount);
        if (existing != null && resendCooldownSeconds > 0
                && now.isBefore(existing.createdAt.plusSeconds(resendCooldownSeconds))) {
            long waitSeconds = ChronoUnit.SECONDS.between(now, existing.createdAt.plusSeconds(resendCooldownSeconds)) + 1;
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Please wait " + waitSeconds + " seconds before requesting a new OTP");
        }

        String otp = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
        OtpEntry entry = new OtpEntry(otp, now, now.plus(OTP_EXPIRY_MINUTES, ChronoUnit.MINUTES));
        otpStore.put(normalizedAccount, entry);

        String deliveryMode = deliverOtpEmail(user, recipientEmail, otp);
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

        String mode = resolveDeliveryMode();
        if ("SMTP".equals(mode)) {
            sendViaSmtps(recipientName, recipientEmail, otp);
            return "GMAIL_SMTP";
        }
        if ("SES".equals(mode)) {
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
        if ("smtp".equalsIgnoreCase(otpEmailMode)) {
            return "SMTP";
        }
        if ("ses".equalsIgnoreCase(otpEmailMode)) {
            return "SES";
        }
        if ("local".equalsIgnoreCase(otpEmailMode)) {
            return "LOCAL";
        }
        // auto mode: prefer configured SMTP credentials, else SES in cloud, else LOCAL_LOG
        if (smtpUsername != null && !smtpUsername.isBlank()
                && smtpPassword != null && !smtpPassword.isBlank()) {
            return "SMTP";
        }
        return !"local".equalsIgnoreCase(storageType) ? "SES" : "LOCAL";
    }

    private void sendViaSmtps(String recipientName, String recipientEmail, String otp) {
        if (smtpUsername == null || smtpUsername.isBlank() || smtpPassword == null || smtpPassword.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "OTP SMTP credentials are not configured (set OTP_SMTP_USERNAME and OTP_SMTP_PASSWORD)");
        }

        String fromEmail = smtpUsername.trim();
        String appPassword = smtpPassword.replaceAll("\\s+", "");
        String subject = "HRMS Password Reset OTP";
        String htmlBody = buildHtmlBody(recipientName, otp);

        SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
        try (SSLSocket socket = (SSLSocket) factory.createSocket(smtpHost, smtpPort)) {
            socket.setSoTimeout(15000);
            socket.startHandshake();

            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            BufferedWriter writer = new BufferedWriter(
                    new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));

            expectCode(readSmtpResponse(reader), 220, "SMTP greeting failed");
            sendSmtpCommand(writer, "EHLO localhost");
            expectCode(readSmtpResponse(reader), 250, "SMTP EHLO failed");

            sendSmtpCommand(writer, "AUTH LOGIN");
            expectCode(readSmtpResponse(reader), 334, "SMTP AUTH LOGIN failed");

            sendSmtpCommand(writer, Base64.getEncoder().encodeToString(fromEmail.getBytes(StandardCharsets.UTF_8)));
            expectCode(readSmtpResponse(reader), 334, "SMTP username rejected");

            sendSmtpCommand(writer, Base64.getEncoder().encodeToString(appPassword.getBytes(StandardCharsets.UTF_8)));
            expectCode(readSmtpResponse(reader), 235, "SMTP authentication failed (check Gmail App Password)");

            sendSmtpCommand(writer, "MAIL FROM:<" + fromEmail + ">");
            expectCode(readSmtpResponse(reader), 250, "SMTP MAIL FROM rejected");

            sendSmtpCommand(writer, "RCPT TO:<" + recipientEmail + ">");
            expectCode(readSmtpResponse(reader), 250, "SMTP RCPT TO rejected");

            sendSmtpCommand(writer, "DATA");
            expectCode(readSmtpResponse(reader), 354, "SMTP DATA rejected");

            StringBuilder data = new StringBuilder();
            data.append("From: HRMS Support <").append(fromEmail).append(">\r\n");
            data.append("To: <").append(recipientEmail).append(">\r\n");
            data.append("Subject: ").append(subject).append("\r\n");
            data.append("MIME-Version: 1.0\r\n");
            data.append("Content-Type: text/html; charset=UTF-8\r\n");
            data.append("\r\n");
            data.append(htmlBody).append("\r\n");
            data.append(".\r\n");

            writer.write(data.toString());
            writer.flush();
            expectCode(readSmtpResponse(reader), 250, "SMTP message send failed");

            sendSmtpCommand(writer, "QUIT");
            log.info("Password reset OTP email sent via SMTP ({}) to {}", smtpHost, recipientEmail);
        } catch (ResponseStatusException e) {
            throw e;
        } catch (IOException e) {
            log.error("Failed to send OTP email via SMTP to {}: {}", recipientEmail, e.getMessage());
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Failed to deliver OTP email via SMTP: " + e.getMessage());
        }
    }

    private void sendSmtpCommand(BufferedWriter writer, String command) throws IOException {
        writer.write(command);
        writer.write("\r\n");
        writer.flush();
    }

    private String readSmtpResponse(BufferedReader reader) throws IOException {
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            sb.append(line).append("\n");
            if (line.length() >= 4 && line.charAt(3) == ' ') {
                break;
            }
        }
        return sb.toString().trim();
    }

    private void expectCode(String response, int expectedCode, String errorContext) {
        String prefix = String.valueOf(expectedCode);
        if (response == null || !response.startsWith(prefix)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    errorContext + ": " + (response != null ? response : "no response"));
        }
    }

    private void sendViaAwsSes(String recipientName, String recipientEmail, String otp) {
        String subject = "HRMS Password Reset OTP";
        String textBody = "Hello " + recipientName + ",\n\n"
                + "Your one-time password (OTP) for resetting your HRMS account password is: " + otp + "\n\n"
                + "This OTP is valid for " + OTP_EXPIRY_MINUTES + " minutes. Do not share it with anyone.\n"
                + "If you did not request a password reset, please ignore this email.\n\n"
                + "Regards,\nHRMS Support";
        String htmlBody = buildHtmlBody(recipientName, otp);

        try (SesClient sesClient = SesClient.builder()
                .region(Region.of(region))
                .credentialsProvider(DefaultCredentialsProvider.create())
                .build()) {

            SendEmailRequest request = SendEmailRequest.builder()
                    .source(senderEmail)
                    .destination(Destination.builder().toAddresses(recipientEmail).build())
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
        Optional<User> exact = userRepository.findByEmail(normalizedEmail);
        if (exact.isPresent()) {
            return exact;
        }
        return userRepository.findAll().stream()
                .filter(u -> u.getEmail() != null && u.getEmail().trim().equalsIgnoreCase(normalizedEmail))
                .findFirst();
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