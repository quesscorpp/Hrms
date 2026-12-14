package com.hrms.backend.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.nio.charset.StandardCharsets;

public class WifiSsidValidator implements ConstraintValidator<ValidWifiSsid, String> {
    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isEmpty()) return true;
        if (value.trim().length() != value.length()) return false;
        byte[] utf8 = value.getBytes(StandardCharsets.UTF_8);
        if (utf8.length < 1 || utf8.length > 32) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < 0x20 || c == 0x7F) return false;
        }
        return true;
    }
}