package com.hrms.backend.controller;

import com.hrms.backend.dto.NotificationDto;
import com.hrms.backend.dto.NotificationFeedResponse;
import com.hrms.backend.service.EmailService;
import com.hrms.backend.service.NotificationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/notifications")
@CrossOrigin(originPatterns = "*")
public class NotificationController {

    private final EmailService emailService;
    private final NotificationService notificationService;

    public NotificationController(EmailService emailService, NotificationService notificationService) {
        this.emailService = emailService;
        this.notificationService = notificationService;
    }

    @GetMapping
    public ResponseEntity<NotificationFeedResponse> getNotifications(
            Authentication authentication,
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        String email = requireAuthenticatedEmail(authentication);
        return ResponseEntity.ok(notificationService.getNotifications(email, unreadOnly, page, size));
    }

    @PatchMapping("/{id}/read")
    public ResponseEntity<NotificationDto> markAsRead(
            @PathVariable Long id,
            Authentication authentication) {
        String email = requireAuthenticatedEmail(authentication);
        return ResponseEntity.ok(notificationService.markAsRead(id, email));
    }

    @PatchMapping("/read-all")
    public Map<String, Integer> markAllAsRead(Authentication authentication) {
        String email = requireAuthenticatedEmail(authentication);
        int updated = notificationService.markAllAsRead(email);
        return Map.of("updated", updated);
    }

    @PostMapping("/test-email")
    public ResponseEntity<String> sendTestEmail(@RequestBody Map<String, String> payload) {
        String toAddress = payload.get("email");
        String templateName = payload.get("template");
        String templateData = payload.get("templateData");

        String messageId = emailService.sendTemplatedEmail(toAddress, templateName, templateData);
        return ResponseEntity.ok("Email successfully triggered! SES Message ID: " + messageId);
    }

    private String requireAuthenticatedEmail(Authentication authentication) {
        if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        return authentication.getName();
    }
}