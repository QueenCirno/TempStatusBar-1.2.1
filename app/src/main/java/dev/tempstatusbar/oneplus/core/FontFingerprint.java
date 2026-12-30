package dev.tempstatusbar.oneplus.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/** Stable fingerprint ("first 8 SHA-256 bytes : size") used to validate imported font files. */
public final class FontFingerprint {
    private FontFingerprint() {
    }

    public static String of(File file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IOException("SHA-256 unavailable");
        }
        byte[] buffer = new byte[16 * 1024];
        long total = 0;
        try (InputStream in = new FileInputStream(file)) {
            int read;
            while ((read = in.read(buffer)) >= 0) {
                if (read > 0) {
                    digest.update(buffer, 0, read);
                    total += read;
                }
            }
        }
        byte[] hash = digest.digest();
        StringBuilder hex = new StringBuilder(16);
        for (int i = 0; i < 8; i++) {
            hex.append(String.format(Locale.ROOT, "%02x", hash[i]));
        }
        return hex + ":" + total;
    }

    public static boolean matches(File file, String expected) {
        if (file == null || !file.isFile() || expected == null || expected.isEmpty()) {
            return false;
        }
        try {
            return expected.equals(of(file));
        } catch (IOException | RuntimeException ignored) {
            return false;
        }
    }
}
