package com.hrms.backend.mapper;

import com.hrms.backend.entity.Employee;

/**
 * S-FE1: masking rules for non-HR viewers, and the reverse check used on updates.
 *
 *   PAN / UAN / PF / ESI / bank account / IFSC : XXXXXX + last 4 characters
 *   Aadhaar (12 digits)                        : XXXX-XXXX-1234
 *
 * Change the rules here only. This class has no Spring or MapStruct code.
 */
public final class MaskingUtil {

    public static final char MASK_CHAR = 'X';
    private static final int VISIBLE = 4;

    private MaskingUtil() { }

    /** Keeps the last 4 characters and keeps the original length. Null stays null. */
    public static String maskKeepLast4(String value) {
        if (value == null) return null;
        String v = value.trim();
        if (v.isEmpty()) return v;
        if (v.length() <= VISIBLE) return String.valueOf(MASK_CHAR).repeat(v.length());
        return String.valueOf(MASK_CHAR).repeat(v.length() - VISIBLE) + v.substring(v.length() - VISIBLE);
    }

    /** 123412341234 becomes XXXX-XXXX-1234. Anything that is not 12 digits uses the default rule. */
    public static String maskAadhaar(String value) {
        if (value == null) return null;
        String v = value.trim();
        if (v.matches("\\d{12}")) return "XXXX-XXXX-" + v.substring(8);
        return maskKeepLast4(v);
    }

    /**
     * True when the text looks like a value this class produced (or a bullet / star mask
     * typed by a UI). Such a value must never overwrite real data.
     */
    public static boolean isMasked(String value) {
        if (value == null) return false;
        String v = value.trim();
        return v.startsWith("XXX") || v.contains("***") || v.contains("•••");
    }

    public static String nullIfMasked(String value) {
        return isMasked(value) ? null : value;
    }

    /**
     * Sets every masked sensitive field of an incoming update to null. The service only
     * copies non-null fields, so a masked placeholder can never reach the database.
     */
    public static void stripMaskedFields(Employee updates) {
        if (updates == null) return;
        updates.setPanNumber(nullIfMasked(updates.getPanNumber()));
        updates.setAadhaarNumber(nullIfMasked(updates.getAadhaarNumber()));
        updates.setUanNumber(nullIfMasked(updates.getUanNumber()));
        updates.setPfNumber(nullIfMasked(updates.getPfNumber()));
        updates.setEsiNumber(nullIfMasked(updates.getEsiNumber()));
        updates.setBankAccountNumber(nullIfMasked(updates.getBankAccountNumber()));
        updates.setIfscCode(nullIfMasked(updates.getIfscCode()));
    }
}
