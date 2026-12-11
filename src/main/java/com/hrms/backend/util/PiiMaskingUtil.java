package com.hrms.backend.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PiiMaskingUtil {

    // Indian PAN: 5 letters + 4 digits + 1 letter
    private static final Pattern PAN_PATTERN = Pattern.compile("\\b([A-Z]{2})[A-Z]{3}\\d{3}(\\d[A-Z])\\b");
    // Indian Aadhaar: 12 digits (optionally grouped as 4-4-4 with space or hyphen)
    private static final Pattern AADHAAR_PATTERN = Pattern.compile("\\b\\d{4}[\\s-]?\\d{4}[\\s-]?(\\d{4})\\b");
    // Email addresses
    private static final Pattern EMAIL_PATTERN = Pattern.compile("\\b([a-zA-Z0-9._%+-])([a-zA-Z0-9._%+-]*)(@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,})\\b");
    // Indian mobile numbers (+91 / 10-digit starting 6-9)
    private static final Pattern PHONE_PATTERN = Pattern.compile("(?<!\\d)(?:\\+91[\\s-]?)?[6-9]\\d{5}(\\d{4})(?!\\d)");
    // Bank account numbers (9 to 18 consecutive digits not already masked)
    private static final Pattern BANK_ACCT_PATTERN = Pattern.compile("(?<!\\d)\\d{5,14}(\\d{4})(?!\\d)");

    private PiiMaskingUtil() {}

    public static String maskPii(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        String masked = PAN_PATTERN.matcher(input).replaceAll("$1******$2");
        masked = EMAIL_PATTERN.matcher(masked).replaceAll("$1***$3");
        masked = AADHAAR_PATTERN.matcher(masked).replaceAll("XXXX-XXXX-$1");
        masked = PHONE_PATTERN.matcher(masked).replaceAll("******$1");

        Matcher bankMatcher = BANK_ACCT_PATTERN.matcher(masked);
        masked = bankMatcher.replaceAll("******$1");
        return masked;
    }
}