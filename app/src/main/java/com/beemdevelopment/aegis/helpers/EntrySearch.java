package com.beemdevelopment.aegis.helpers;

import androidx.annotation.Nullable;

import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.beemdevelopment.aegis.vault.VaultGroup;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Matches entries against a search text, with the same rules as the entry list: every
 * word must appear in one of the fields chosen in the search settings.
 */
public final class EntrySearch {
    private EntrySearch() {

    }

    public static boolean matches(VaultEntry entry, @Nullable String query, int mask, Collection<VaultGroup> groups) {
        if (query == null || query.trim().isEmpty()) {
            return true;
        }

        String issuer = entry.getIssuer().toLowerCase(Locale.ROOT);
        String name = entry.getName().toLowerCase(Locale.ROOT);
        String note = entry.getNote().toLowerCase(Locale.ROOT);
        Set<UUID> entryGroups = entry.getGroups();

        for (String token : query.trim().toLowerCase(Locale.ROOT).split("\\s+")) {
            boolean found = ((mask & Preferences.SEARCH_IN_ISSUER) != 0 && issuer.contains(token))
                    || ((mask & Preferences.SEARCH_IN_NAME) != 0 && name.contains(token))
                    || ((mask & Preferences.SEARCH_IN_NOTE) != 0 && note.contains(token))
                    || ((mask & Preferences.SEARCH_IN_GROUPS) != 0 && anyGroupMatches(entryGroups, groups, token));
            if (!found) {
                return false;
            }
        }
        return true;
    }

    public static List<VaultEntry> filter(Collection<VaultEntry> entries, @Nullable String query, int mask, Collection<VaultGroup> groups) {
        List<VaultEntry> result = new ArrayList<>();
        for (VaultEntry entry : entries) {
            if (matches(entry, query, mask, groups)) {
                result.add(entry);
            }
        }
        return result;
    }

    private static boolean anyGroupMatches(Set<UUID> entryGroups, Collection<VaultGroup> groups, String token) {
        for (VaultGroup group : groups) {
            if (entryGroups.contains(group.getUUID()) && group.getName().toLowerCase(Locale.ROOT).contains(token)) {
                return true;
            }
        }
        return false;
    }
}
