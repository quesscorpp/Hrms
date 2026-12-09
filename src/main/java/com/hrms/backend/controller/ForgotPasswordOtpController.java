package com.hrms.backend.controller;

import com.hrms.backend.service.ForgotPasswordOtpService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth/forgot-password")
@CrossOrigin(originPatterns = "*")
public class ForgotPasswordOtpController {

    private final ForgotPasswordOtpService otpService;

    public ForgotPasswordOtpController(ForgotPasswordOtpService otpService) {
        this.otpService = otpService;
    }

    @PostMapping("/send-otp")
    public ResponseEntity<ForgotPasswordOtpService.SendOtpResponse> sendOtp(@RequestBody Map<String, String> body) {
        String email = body != null ? body.get("email") : null;
        String preferredEmail = body != null
                ? (body.get("preferredEmail") != null ? body.get("preferredEmail") : body.get("deliveryEmail"))
                : null;
        return ResponseEntity.ok(otpService.sendOtp(email, preferredEmail));
    }

    @PostMapping("/verify-otp")
    public ResponseEntity<ForgotPasswordOtpService.VerifyOtpResponse> verifyOtp(@RequestBody Map<String, String> body) {
        String email = body != null ? body.get("email") : null;
        String otp = body != null ? body.get("otp") : null;
        return ResponseEntity.ok(otpService.verifyOtp(email, otp));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<?> resetPassword(@RequestBody Map<String, String> body) {
        String email = body != null ? body.get("email") : null;
        String otp = body != null ? body.get("otp") : null;
        String newPassword = body != null ? body.get("newPassword") : null;
        String confirmPassword = body != null ? body.get("confirmPassword") : null;
        return ResponseEntity.ok(otpService.resetPasswordWithOtp(email, otp, newPassword, confirmPassword));
    }
}