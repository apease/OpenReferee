package org.openreferee.common;

import java.nio.charset.StandardCharsets;

/** Password rules shared by registration, password changes and administrator resets. */
public final class Passwords {

    public static final int MIN_LENGTH = 12;
    /** BCrypt ignores input past 72 bytes, so longer passwords are rejected rather than truncated. */
    public static final int MAX_BYTES = 72;

    private Passwords() {}

    public static void check(String password) {
        if (password == null || password.codePointCount(0, password.length()) < MIN_LENGTH) {
            throw Errors.badRequest("Password must be at least " + MIN_LENGTH + " characters");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw Errors.badRequest("Password must be at most " + MAX_BYTES + " bytes");
        }
    }
}
