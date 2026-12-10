package com.beemdevelopment.aegis.vault;

import androidx.annotation.NonNull;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Adds imported entries and folders to a vault.
 */
public final class VaultImport {
    private VaultImport() {

    }

    /**
     * @param vault           the vault to import into
     * @param entries         the entries the user selected
     * @param importedGroups  the folders of the import that the selected entries use
     * @param replaceContents whether to remove all existing entries and folders first
     */
    public static void apply(@NonNull VaultRepository vault, @NonNull Collection<VaultEntry> entries,
                             @NonNull Collection<VaultGroup> importedGroups, boolean replaceContents) {
        if (replaceContents) {
            vault.wipeContents();
        }

        // Create the folders of the import. If a folder with the same name already exists,
        // the imported entries go into that one instead.
        Map<UUID, UUID> groupMapping = new HashMap<>();
        for (VaultGroup importedGroup : importedGroups) {
            VaultGroup existing = vault.findGroupByUUID(importedGroup.getUUID());
            if (existing == null) {
                existing = vault.findGroupByName(importedGroup.getName());
            }

            if (existing == null) {
                vault.addGroup(importedGroup);
                groupMapping.put(importedGroup.getUUID(), importedGroup.getUUID());
            } else {
                groupMapping.put(importedGroup.getUUID(), existing.getUUID());
            }
        }

        for (VaultEntry entry : entries) {
            // Point the entry at the folders that now exist in the vault. References to
            // folders that were left out of the import are dropped.
            Set<UUID> groups = new HashSet<>();
            for (UUID uuid : entry.getGroups()) {
                UUID mapped = groupMapping.get(uuid);
                if (mapped != null) {
                    groups.add(mapped);
                } else if (vault.findGroupByUUID(uuid) != null && !replaceContents) {
                    groups.add(uuid);
                }
            }
            entry.setGroups(groups);

            // An entry with the same UUID may already exist; keep both
            if (vault.isEntryDuplicate(entry)) {
                entry.resetUUID();
            }

            vault.addEntry(entry);
        }
    }
}
