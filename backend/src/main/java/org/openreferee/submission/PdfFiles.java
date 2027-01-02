package org.openreferee.submission;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Checks on uploaded paper files. */
final class PdfFiles {

    private PdfFiles() {}

    static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }

    /** A safe display name for an uploaded paper: no path, no control characters, bounded length. */
    static String cleanFileName(String original) {
        return cleanFileName(original, "paper.pdf");
    }

    /** As {@link #cleanFileName(String)}, with the name to use when nothing is left. */
    static String cleanFileName(String original, String fallback) {
        String name = original == null ? "" : original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}\"]", "").strip();
        if (name.isEmpty()) {
            name = fallback;
        }
        return name.length() > 200 ? name.substring(name.length() - 200) : name;
    }
}
