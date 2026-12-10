package com.beemdevelopment.aegis.helpers;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.concurrent.TimeUnit;

public class SupportHintTest {
    private static final long NOW = 1_800_000_000_000L;
    private static final long DAY = TimeUnit.DAYS.toMillis(1);

    @Test
    public void testHiddenForNewUsers() {
        assertFalse(SupportHint.shouldShow(true, false, NOW - DAY, 3, NOW));
        assertFalse(SupportHint.shouldShow(true, false, NOW - 13 * DAY, 9, NOW));
        assertFalse(SupportHint.shouldShow(true, false, 0, 9, NOW));
    }

    @Test
    public void testShownAfterTwoWeeks() {
        assertTrue(SupportHint.shouldShow(true, false, NOW - 14 * DAY, 2, NOW));
    }

    @Test
    public void testShownAfterTenLaunches() {
        assertTrue(SupportHint.shouldShow(true, false, NOW - DAY, 10, NOW));
    }

    @Test
    public void testHiddenWhenTurnedOffOrHiddenUntilNextLaunch() {
        assertFalse(SupportHint.shouldShow(false, false, NOW - 30 * DAY, 50, NOW));
        assertFalse(SupportHint.shouldShow(true, true, NOW - 30 * DAY, 50, NOW));
    }

    @Test
    public void testClockGoingBackwardsDoesNotShowIt() {
        assertFalse(SupportHint.shouldShow(true, false, NOW + 30 * DAY, 1, NOW));
    }
}
