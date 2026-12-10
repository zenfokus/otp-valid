package com.beemdevelopment.aegis.ui.models;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.beemdevelopment.aegis.vault.VaultGroup;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The entries of an import, grouped by the folders they come with, and which of them
 * the user wants to import. An entry in more than one folder appears in each of them.
 */
public class ImportSelection {
    public enum CheckState {
        ALL, SOME, NONE
    }

    private final List<ImportEntry> _entries;
    private final Map<UUID, VaultGroup> _groups = new HashMap<>();
    private final List<Section> _sections = new ArrayList<>();

    public ImportSelection(@NonNull List<ImportEntry> entries, @NonNull Collection<VaultGroup> groups) {
        _entries = Collections.unmodifiableList(new ArrayList<>(entries));
        for (VaultGroup group : groups) {
            _groups.put(group.getUUID(), group);
        }

        List<VaultGroup> sortedGroups = new ArrayList<>(groups);
        Collator collator = Collator.getInstance();
        collator.setStrength(Collator.PRIMARY);
        sortedGroups.sort((a, b) -> collator.compare(a.getName(), b.getName()));

        List<ImportEntry> ungrouped = new ArrayList<>();
        Map<UUID, List<ImportEntry>> byGroup = new HashMap<>();
        for (ImportEntry entry : _entries) {
            boolean placed = false;
            for (UUID uuid : entry.getEntry().getGroups()) {
                if (_groups.containsKey(uuid)) {
                    byGroup.computeIfAbsent(uuid, k -> new ArrayList<>()).add(entry);
                    placed = true;
                }
            }
            if (!placed) {
                ungrouped.add(entry);
            }
        }

        for (VaultGroup group : sortedGroups) {
            List<ImportEntry> sectionEntries = byGroup.get(group.getUUID());
            if (sectionEntries != null) {
                _sections.add(new Section(group, sectionEntries));
            }
        }
        if (!ungrouped.isEmpty()) {
            _sections.add(new Section(null, ungrouped));
        }
    }

    public List<Section> getSections() {
        return Collections.unmodifiableList(_sections);
    }

    public List<ImportEntry> getEntries() {
        return _entries;
    }

    public CheckState getState(@NonNull Section section) {
        int checked = 0;
        for (ImportEntry entry : section.getEntries()) {
            if (entry.isChecked()) {
                checked++;
            }
        }
        if (checked == 0) {
            return CheckState.NONE;
        }
        return checked == section.getEntries().size() ? CheckState.ALL : CheckState.SOME;
    }

    /**
     * Checks every entry of the section, unless all of them are already checked:
     * then it unchecks them. This is how a tri-state checkbox behaves when tapped.
     */
    public void toggleSection(@NonNull Section section) {
        setSectionChecked(section, getState(section) != CheckState.ALL);
    }

    public void setSectionChecked(@NonNull Section section, boolean checked) {
        for (ImportEntry entry : section.getEntries()) {
            if (entry.isChecked() != checked) {
                entry.setIsChecked(checked);
            }
        }
    }

    public CheckState getState() {
        int checked = getCheckedCount();
        if (checked == 0) {
            return CheckState.NONE;
        }
        return checked == _entries.size() ? CheckState.ALL : CheckState.SOME;
    }

    public void setAllChecked(boolean checked) {
        for (ImportEntry entry : _entries) {
            if (entry.isChecked() != checked) {
                entry.setIsChecked(checked);
            }
        }
    }

    /**
     * Sets the checkbox of all entries that already exist in the vault.
     */
    public void setDuplicatesChecked(boolean checked) {
        for (ImportEntry entry : _entries) {
            if (entry.isDuplicate() && entry.isChecked() != checked) {
                entry.setIsChecked(checked);
            }
        }
    }

    public int getCheckedCount() {
        int count = 0;
        for (ImportEntry entry : _entries) {
            if (entry.isChecked()) {
                count++;
            }
        }
        return count;
    }

    public int getDuplicateCount() {
        int count = 0;
        for (ImportEntry entry : _entries) {
            if (entry.isDuplicate()) {
                count++;
            }
        }
        return count;
    }

    public List<ImportEntry> getCheckedEntries() {
        List<ImportEntry> checked = new ArrayList<>();
        for (ImportEntry entry : _entries) {
            if (entry.isChecked()) {
                checked.add(entry);
            }
        }
        return checked;
    }

    /**
     * @return the folders of the import that contain at least one checked entry.
     * Folders without checked entries are not created.
     */
    public List<VaultGroup> getSelectedGroups() {
        Set<UUID> uuids = new LinkedHashSet<>();
        for (ImportEntry entry : _entries) {
            if (entry.isChecked()) {
                uuids.addAll(entry.getEntry().getGroups());
            }
        }

        List<VaultGroup> groups = new ArrayList<>();
        for (Section section : _sections) {
            VaultGroup group = section.getGroup();
            if (group != null && uuids.contains(group.getUUID())) {
                groups.add(group);
            }
        }
        return groups;
    }

    public Set<UUID> getGroupUuids() {
        return new HashSet<>(_groups.keySet());
    }

    public static class Section {
        private final VaultGroup _group;
        private final List<ImportEntry> _entries;

        private Section(@Nullable VaultGroup group, @NonNull List<ImportEntry> entries) {
            _group = group;
            _entries = Collections.unmodifiableList(entries);
        }

        /**
         * @return the folder, or null for the entries without a folder.
         */
        @Nullable
        public VaultGroup getGroup() {
            return _group;
        }

        public List<ImportEntry> getEntries() {
            return _entries;
        }
    }
}
