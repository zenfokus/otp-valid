package com.beemdevelopment.aegis.updater;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public class UpdateVerifierTest {
    // SHA-256 of the ASCII text "abc"
    private static final String ABC_SHA256 = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    @Rule
    public TemporaryFolder _folder = new TemporaryFolder();

    @Test
    public void findsTheChecksumOfAFile() {
        String sums = ABC_SHA256 + "  otp-valid-1.0.1.apk\n"
                + "0000000000000000000000000000000000000000000000000000000000000000 *other.apk\r\n";
        assertEquals(ABC_SHA256, UpdateVerifier.findChecksum(sums, "otp-valid-1.0.1.apk"));
        assertEquals("0000000000000000000000000000000000000000000000000000000000000000",
                UpdateVerifier.findChecksum(sums, "other.apk"));
        assertNull(UpdateVerifier.findChecksum(sums, "otp-valid-1.0.2.apk"));
        assertEquals(ABC_SHA256, UpdateVerifier.findChecksum(ABC_SHA256.toUpperCase() + " *otp-valid-1.0.1.apk", "otp-valid-1.0.1.apk"));
    }

    @Test
    public void ignoresBrokenChecksumLines() {
        assertNull(UpdateVerifier.findChecksum("abc  otp-valid-1.0.1.apk", "otp-valid-1.0.1.apk"));
        assertNull(UpdateVerifier.findChecksum(ABC_SHA256 + "otp-valid-1.0.1.apk", "otp-valid-1.0.1.apk"));
        assertNull(UpdateVerifier.findChecksum("", "otp-valid-1.0.1.apk"));
        assertNull(UpdateVerifier.findChecksum(ABC_SHA256.replace('b', 'g') + "  x.apk", "x.apk"));
    }

    @Test
    public void checksTheDownloadAgainstItsChecksum() throws IOException {
        File file = _folder.newFile("otp-valid-1.0.1.apk");
        Files.write(file.toPath(), "abc".getBytes(StandardCharsets.US_ASCII));
        assertEquals(ABC_SHA256, UpdateVerifier.sha256(file));
        UpdateVerifier.checkChecksum(file, ABC_SHA256.toUpperCase());

        Files.write(file.toPath(), "abd".getBytes(StandardCharsets.US_ASCII));
        try {
            UpdateVerifier.checkChecksum(file, ABC_SHA256);
            fail("A changed file must not pass");
        } catch (IOException ignored) {
        }
    }

    @Test
    public void acceptsOnlyTheAllowedCertificates() {
        byte[] release = "test release certificate".getBytes(StandardCharsets.US_ASCII);
        byte[] other = "some other certificate".getBytes(StandardCharsets.US_ASCII);
        Set<String> allowed = new HashSet<>(Collections.singletonList(UpdateVerifier.sha256(release)));

        assertTrue(UpdateVerifier.isSignedByAllowed(Collections.singletonList(release), allowed));
        assertFalse(UpdateVerifier.isSignedByAllowed(Collections.singletonList(other), allowed));
        assertFalse(UpdateVerifier.isSignedByAllowed(Arrays.asList(release, other), allowed));
        assertFalse(UpdateVerifier.isSignedByAllowed(Collections.emptyList(), allowed));
    }

    @Test
    public void pinsTheReleaseCertificate() {
        assertEquals("fe7453501475aa158aa207c4ba919790a52f258e9a55d27ead86d05b3f836167",
                com.beemdevelopment.aegis.BuildConfig.UPDATE_CERT_SHA256);
        assertTrue(UpdateVerifier.isSha256Hex(com.beemdevelopment.aegis.BuildConfig.UPDATE_CERT_SHA256));
    }

    @Test
    public void checksAtMostOnceADay() {
        long now = 1_000_000_000_000L;
        assertTrue(Updater.isCheckDue(0, now));
        assertFalse(Updater.isCheckDue(now - 60_000, now));
        assertTrue(Updater.isCheckDue(now - Updater.CHECK_INTERVAL_MS, now));
        // a clock that was set back must not block the check for good
        assertTrue(Updater.isCheckDue(now + 60_000, now));
    }
}
