package com.beemdevelopment.aegis.updater;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class VersionsTest {
    @Test
    public void parsesVersionsAndTags() {
        assertArrayEquals(new int[]{1, 0, 0}, Versions.parse("1.0.0"));
        assertArrayEquals(new int[]{1, 2, 10}, Versions.parse("v1.2.10"));
        assertArrayEquals(new int[]{2, 0}, Versions.parse(" V2.0-beta1 "));
        assertArrayEquals(new int[]{1, 0, 1}, Versions.parse("1.0.1+build5"));
    }

    @Test
    public void rejectsUnreadableVersions() {
        assertNull(Versions.parse(null));
        assertNull(Versions.parse(""));
        assertNull(Versions.parse("v"));
        assertNull(Versions.parse("latest"));
        assertNull(Versions.parse("1..0"));
        assertNull(Versions.parse("1.0."));
        assertNull(Versions.parse("1.x"));
        assertNull(Versions.parse("1.٣"));
        assertNull(Versions.parse("1.9999999999"));
    }

    @Test
    public void comparesPartByPart() {
        assertTrue(Versions.isNewer("1.0.1", "1.0.0"));
        assertTrue(Versions.isNewer("v1.0.10", "1.0.9"));
        assertTrue(Versions.isNewer("1.1", "1.0.5"));
        assertTrue(Versions.isNewer("2.0.0", "1.99.99"));
        assertFalse(Versions.isNewer("1.0.0", "1.0.0"));
        assertFalse(Versions.isNewer("1.0", "1.0.0"));
        assertFalse(Versions.isNewer("v1.0.0", "1.0.1"));
        assertFalse(Versions.isNewer("0.1.1", "1.0.0"));
    }

    @Test
    public void unreadableVersionsAreNeverNewer() {
        assertFalse(Versions.isNewer("nightly", "1.0.0"));
        assertFalse(Versions.isNewer("1.0.1", null));
    }
}
