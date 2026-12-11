package com.beemdevelopment.aegis.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public class SearchHistoryTest {
    @Test
    public void newestComesFirstWithoutDuplicates() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        List<UUID> history = SearchHistory.add(Collections.emptyList(), a);
        history = SearchHistory.add(history, b);
        history = SearchHistory.add(history, a);
        assertEquals(Arrays.asList(a, b), history);
    }

    @Test
    public void keepsAtMostFive() {
        List<UUID> history = new ArrayList<>();
        List<UUID> added = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            UUID uuid = UUID.randomUUID();
            added.add(0, uuid);
            history = SearchHistory.add(history, uuid);
        }
        assertEquals(SearchHistory.MAX_SIZE, history.size());
        assertEquals(added.subList(0, SearchHistory.MAX_SIZE), history);
    }

    @Test
    public void roundTripsAndSkipsDamagedValues() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        String value = SearchHistory.serialize(Arrays.asList(a, b));
        assertEquals(Arrays.asList(a, b), SearchHistory.parse(value));
        assertEquals(Arrays.asList(a, b), SearchHistory.parse(value + ",not-a-uuid," + a));
        assertTrue(SearchHistory.parse(null).isEmpty());
        assertTrue(SearchHistory.parse("").isEmpty());
    }

    @Test
    public void storesOnlyIds() {
        UUID a = UUID.randomUUID();
        assertEquals(a.toString(), SearchHistory.serialize(Collections.singletonList(a)));
    }
}
