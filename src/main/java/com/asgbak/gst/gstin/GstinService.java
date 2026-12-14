package com.asgbak.gst.gstin;

import com.asgbak.gst.common.Db;
import java.util.regex.Pattern;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/**
 * GSTIN validation: format + check digit (Luhn mod-36).
 * Uses the Oracle package gst_pkg; the Java code below is only a fallback if the package is missing.
 * This is format validation, NOT confirmation of an official GST registration.
 */
@Service
public class GstinService {
    private static final Pattern FORMAT =
            Pattern.compile("^\\d{2}[A-Z]{5}\\d{4}[A-Z][1-9A-Z]Z[0-9A-Z]$");
    private static final String CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    private final Db db;

    public GstinService(Db db) {
        this.db = db;
    }

    public boolean isValid(String gstin) {
        if (gstin == null || !FORMAT.matcher(gstin).matches()) {
            return false;
        }
        try {
            Integer v = db.jdbc().queryForObject("SELECT gst_pkg.is_valid_gstin(?) FROM dual",
                    Integer.class, gstin);
            return v != null && v == 1;
        } catch (DataAccessException e) {
            return gstin.charAt(14) == checkChar(gstin.substring(0, 14));
        }
    }

    /** Reason why the GSTIN is wrong, or null when it is fine (gst_pkg.gstin_error). */
    public String explain(String gstin) {
        if (gstin == null || gstin.isBlank()) {
            return "GSTIN is required";
        }
        try {
            return db.jdbc().queryForObject("SELECT gst_pkg.gstin_error(?) FROM dual", String.class, gstin);
        } catch (DataAccessException e) {
            return javaError(gstin);
        }
    }

    static String javaError(String raw) {
        String g = raw == null ? "" : raw.trim().toUpperCase();
        if (g.isEmpty()) {
            return "GSTIN is required";
        }
        if (g.length() != 15) {
            return "GSTIN must be exactly 15 characters (found " + g.length() + ")";
        }
        if (!g.substring(0, 2).matches("[0-9]{2}")) {
            return "The first 2 characters must be digits (state code)";
        }
        int state = Integer.parseInt(g.substring(0, 2));
        if (state < 1 || state > 38) {
            return "State code must be between 01 and 38";
        }
        if (!g.substring(2, 12).matches("[A-Z]{5}[0-9]{4}[A-Z]")) {
            return "Characters 3 to 12 must follow the PAN pattern (5 letters, 4 digits, 1 letter)";
        }
        if (!g.substring(12, 13).matches("[1-9A-Z]")) {
            return "The 13th character (entity number) must be 1-9 or A-Z";
        }
        if (g.charAt(13) != 'Z') {
            return "The 14th character must be Z";
        }
        char expected = checkChar(g.substring(0, 14));
        if (expected == 0 || g.charAt(14) != expected) {
            return "Check digit mismatch: expected " + (expected == 0 ? "?" : String.valueOf(expected))
                    + " but found " + g.charAt(14);
        }
        return null;
    }

    /** Same algorithm as gst_pkg.gstin_check_char in Oracle. Returns 0 for an invalid character. */
    public static char checkChar(String first14) {
        int sum = 0;
        for (int i = 0; i < 14; i++) {
            int cp = CHARS.indexOf(first14.charAt(i));
            if (cp < 0) {
                return 0;
            }
            int digit = (i % 2 == 1 ? 2 : 1) * cp;
            sum += digit / 36 + digit % 36;
        }
        return CHARS.charAt((36 - sum % 36) % 36);
    }
}
