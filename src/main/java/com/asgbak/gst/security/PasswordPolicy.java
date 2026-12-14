package com.asgbak.gst.security;

/** Password rules shared by change-password and user administration. */
public final class PasswordPolicy {
    private PasswordPolicy() {
    }

    /** Returns an error message, or null when the password is acceptable. */
    public static String check(String password) {
        if (password == null || password.length() < 8) {
            return "Password must be at least 8 characters";
        }
        if (password.length() > 72) {
            return "Password must be at most 72 characters";
        }
        boolean letter = false;
        boolean digit = false;
        for (char c : password.toCharArray()) {
            if (Character.isLetter(c)) {
                letter = true;
            }
            if (Character.isDigit(c)) {
                digit = true;
            }
        }
        if (!letter || !digit) {
            return "Password must contain at least one letter and one digit";
        }
        return null;
    }
}
