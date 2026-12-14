package com.beemdevelopment.aegis.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ClipboardHelperTest {
    private static final String TOKEN = "0123456789abcdef";

    @Test
    public void testClearsOwnClip() {
        assertTrue(ClipboardHelper.shouldClear(TOKEN, true, ClipboardHelper.LABEL_PREFIX + TOKEN));
    }

    @Test
    public void testKeepsClipCopiedByUserAfterwards() {
        assertFalse(ClipboardHelper.shouldClear(TOKEN, true, "text/plain"));
        assertFalse(ClipboardHelper.shouldClear(TOKEN, true, null));
        assertFalse(ClipboardHelper.shouldClear(TOKEN, true, ClipboardHelper.LABEL_PREFIX + "fedcba9876543210"));
    }

    @Test
    public void testClearsWhenClipboardUnreadable() {
        assertTrue(ClipboardHelper.shouldClear(TOKEN, false, null));
    }

    @Test
    public void testIgnoresMissingToken() {
        assertFalse(ClipboardHelper.shouldClear(null, false, null));
        assertFalse(ClipboardHelper.shouldClear(null, true, ClipboardHelper.LABEL_PREFIX));
    }

    @Test
    public void testClearTimes() {
        assertEquals(0, ClipboardHelper.CLEAR_TIMES[0]);
        assertEquals(6, ClipboardHelper.CLEAR_TIMES.length);
    }
}
