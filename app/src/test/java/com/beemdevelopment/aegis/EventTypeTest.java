package com.beemdevelopment.aegis;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

public class EventTypeTest {
    @Test
    public void testRecoveryEventTypesAppendedAtEnd() {
        EventType[] values = EventType.values();
        assertEquals(EventType.VAULT_UNLOCKED_RECOVERY, values[values.length - 3]);
        assertEquals(EventType.RECOVERY_SET, values[values.length - 2]);
        assertEquals(EventType.RECOVERY_REMOVED, values[values.length - 1]);

        assertEquals(EventType.RECOVERY_SET, EventType.fromInteger(EventType.RECOVERY_SET.ordinal()));
        assertEquals(EventType.RECOVERY_REMOVED, EventType.fromInteger(EventType.RECOVERY_REMOVED.ordinal()));

        assertNotEquals(R.string.event_unknown, EventType.getEventTitleRes(EventType.RECOVERY_SET));
        assertNotEquals(R.string.event_unknown, EventType.getEventTitleRes(EventType.RECOVERY_REMOVED));
    }
}
