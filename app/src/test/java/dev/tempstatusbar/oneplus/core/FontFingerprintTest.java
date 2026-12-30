package dev.tempstatusbar.oneplus.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

public class FontFingerprintTest {
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void fingerprintMatchesSameContentAndChangesWithIt() throws Exception {
        File first = folder.newFile("first.ttf");
        try (FileOutputStream out = new FileOutputStream(first)) {
            out.write("not-a-real-font-but-deterministic".getBytes(StandardCharsets.UTF_8));
        }
        File copy = folder.newFile("copy.ttf");
        try (FileOutputStream out = new FileOutputStream(copy)) {
            out.write("not-a-real-font-but-deterministic".getBytes(StandardCharsets.UTF_8));
        }
        File other = folder.newFile("other.ttf");
        try (FileOutputStream out = new FileOutputStream(other)) {
            out.write("different-bytes".getBytes(StandardCharsets.UTF_8));
        }

        String fingerprint = FontFingerprint.of(first);
        assertEquals(fingerprint, FontFingerprint.of(copy));
        assertTrue(fingerprint.endsWith(":33"));
        assertTrue(FontFingerprint.matches(first, fingerprint));
        assertFalse(FontFingerprint.matches(other, fingerprint));
        assertFalse(FontFingerprint.matches(first, ""));
        assertNotEquals(fingerprint, FontFingerprint.of(other));
    }
}
