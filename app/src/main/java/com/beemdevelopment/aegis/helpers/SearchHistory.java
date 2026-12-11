package com.beemdevelopment.aegis.helpers;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * The accounts last opened from the search. Only account ids are kept, never what was typed,
 * so names are only known once the vault is unlocked.
 */
public final class SearchHistory {
    public static final int MAX_SIZE = 5;

    private SearchHistory() {

    }

    /**
     * Returns the history with the given account in front, without duplicates.
     */
    public static List<UUID> add(List<UUID> history, UUID uuid) {
        List<UUID> result = new ArrayList<>(MAX_SIZE);
        result.add(uuid);
        for (UUID item : history) {
            if (result.size() >= MAX_SIZE) {
                break;
            }
            if (!item.equals(uuid)) {
                result.add(item);
            }
        }
        return result;
    }

    public static String serialize(List<UUID> history) {
        StringBuilder builder = new StringBuilder();
        for (UUID uuid : history) {
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append(uuid);
        }
        return builder.toString();
    }

    public static List<UUID> parse(@Nullable String value) {
        if (value == null || value.isEmpty()) {
            return Collections.emptyList();
        }

        List<UUID> result = new ArrayList<>();
        for (String part : value.split(",")) {
            try {
                UUID uuid = UUID.fromString(part.trim());
                if (!result.contains(uuid) && result.size() < MAX_SIZE) {
                    result.add(uuid);
                }
            } catch (IllegalArgumentException ignored) {
                // skip damaged values
            }
        }
        return result;
    }
}
