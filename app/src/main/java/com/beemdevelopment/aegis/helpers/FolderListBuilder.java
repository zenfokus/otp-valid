package com.beemdevelopment.aegis.helpers;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.beemdevelopment.aegis.vault.VaultEntry;
import com.beemdevelopment.aegis.vault.VaultGroup;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Turns a flat, already filtered and sorted list of entries into a list of rows that
 * is grouped into folders. Every folder starts with a header row, followed by its
 * entries (unless the folder is collapsed).
 *
 * Folders are based on vault groups. The order of the folders is the order of the
 * groups in the vault. Favorites get their own folder at the top, and entries that
 * are not in any group end up in a folder at the bottom. An entry that is in
 * multiple groups is shown in each of them.
 */
public final class FolderListBuilder {
    public static final String KEY_FAVORITES = "favorites";
    public static final String KEY_UNGROUPED = "ungrouped";
    public static final String KEY_SYSTEM = "system";
    public static final String KEY_FOLDERS = "folders";
    public static final String KEY_FOLDER = "folder";

    private FolderListBuilder() {

    }

    /**
     * @param shownEntries   the entries to show, in the order they should be displayed
     * @param groups         the groups to create folders for, in display order
     * @param collapsedKeys  the keys of the folders that are collapsed
     * @param expandAll      whether to ignore the collapsed state (e.g. while searching)
     */
    @NonNull
    public static List<Row> build(@NonNull List<VaultEntry> shownEntries,
                                  @Nullable Collection<VaultGroup> groups,
                                  @NonNull Set<String> collapsedKeys,
                                  boolean expandAll) {
        List<Row> rows = new ArrayList<>();

        List<VaultEntry> favorites = new ArrayList<>();
        List<VaultEntry> others = new ArrayList<>();
        for (VaultEntry entry : shownEntries) {
            if (entry.isFavorite()) {
                favorites.add(entry);
            } else {
                others.add(entry);
            }
        }

        addSection(rows, Section.Type.FAVORITES, KEY_FAVORITES, null, favorites, collapsedKeys, expandAll);

        Set<UUID> knownGroups = new HashSet<>();
        if (groups != null) {
            for (VaultGroup group : groups) {
                knownGroups.add(group.getUUID());

                List<VaultEntry> members = new ArrayList<>();
                for (VaultEntry entry : others) {
                    if (entry.getGroups().contains(group.getUUID())) {
                        members.add(entry);
                    }
                }

                addSection(rows, Section.Type.GROUP, group.getUUID().toString(), group.getName(), members, collapsedKeys, expandAll);
            }
        }

        List<VaultEntry> ungrouped = new ArrayList<>();
        for (VaultEntry entry : others) {
            boolean inKnownGroup = false;
            for (UUID uuid : entry.getGroups()) {
                if (knownGroups.contains(uuid)) {
                    inKnownGroup = true;
                    break;
                }
            }

            if (!inKnownGroup) {
                ungrouped.add(entry);
            }
        }

        addSection(rows, Section.Type.UNGROUPED, KEY_UNGROUPED, null, ungrouped, collapsedKeys, expandAll);
        return rows;
    }

    /**
     * Builds the folder overview (the start screen): the pinned (favorite) entries with
     * their codes, links to "All accounts" and "No folder", a link per group (empty
     * groups included) and a row to add something new at the end.
     *
     * @param entries  all entries of the vault, in display order
     * @param groups   all groups of the vault, in display order
     */
    @NonNull
    public static List<Row> buildOverview(@NonNull List<VaultEntry> entries,
                                          @Nullable Collection<VaultGroup> groups) {
        List<Row> rows = new ArrayList<>();

        List<VaultEntry> pinned = new ArrayList<>();
        for (VaultEntry entry : entries) {
            if (entry.isFavorite()) {
                pinned.add(entry);
            }
        }
        if (!pinned.isEmpty()) {
            Section section = new Section(Section.Type.FAVORITES, KEY_FAVORITES, null, pinned.size(), false, false);
            rows.add(new Row(section, null));
            for (VaultEntry entry : pinned) {
                rows.add(new Row(section, entry));
            }
        }

        Set<UUID> knownGroups = new HashSet<>();
        if (groups != null) {
            for (VaultGroup group : groups) {
                knownGroups.add(group.getUUID());
            }
        }

        int ungroupedCount = 0;
        for (VaultEntry entry : entries) {
            boolean inKnownGroup = false;
            for (UUID uuid : entry.getGroups()) {
                if (knownGroups.contains(uuid)) {
                    inKnownGroup = true;
                    break;
                }
            }
            if (!inKnownGroup) {
                ungroupedCount++;
            }
        }

        Section system = new Section(Section.Type.SYSTEM, KEY_SYSTEM, null, entries.size(), false, false);
        rows.add(new Row(system, null));
        rows.add(Row.link(system, new FolderLink(FolderLink.Type.ALL, null, null, entries.size())));
        if (ungroupedCount > 0 && !knownGroups.isEmpty()) {
            rows.add(Row.link(system, new FolderLink(FolderLink.Type.UNGROUPED, null, null, ungroupedCount)));
        }

        if (groups != null && !groups.isEmpty()) {
            Section folders = new Section(Section.Type.FOLDERS, KEY_FOLDERS, null, groups.size(), false, false);
            rows.add(new Row(folders, null));
            for (VaultGroup group : groups) {
                int count = 0;
                for (VaultEntry entry : entries) {
                    if (entry.getGroups().contains(group.getUUID())) {
                        count++;
                    }
                }
                rows.add(Row.link(folders, new FolderLink(FolderLink.Type.GROUP, group.getUUID(), group.getName(), count)));
            }
        }

        rows.add(Row.add(system));
        return rows;
    }

    /**
     * Builds the content of one opened folder: a header with the number of entries,
     * the entries and a row to add an entry at the end.
     */
    @NonNull
    public static List<Row> buildFolder(@NonNull List<VaultEntry> shownEntries) {
        List<Row> rows = new ArrayList<>();
        Section section = new Section(Section.Type.FOLDER, KEY_FOLDER, null, shownEntries.size(), false, false);
        rows.add(new Row(section, null));
        for (VaultEntry entry : shownEntries) {
            rows.add(new Row(section, entry));
        }
        rows.add(Row.add(section));
        return rows;
    }

    private static void addSection(List<Row> rows, Section.Type type, String key, String name,
                                   List<VaultEntry> members, Set<String> collapsedKeys, boolean expandAll) {
        // Empty folders are not shown in the main list
        if (members.isEmpty()) {
            return;
        }

        boolean collapsed = !expandAll && collapsedKeys.contains(key);
        Section section = new Section(type, key, name, members.size(), collapsed);
        rows.add(new Row(section, null));
        if (!collapsed) {
            for (VaultEntry entry : members) {
                rows.add(new Row(section, entry));
            }
        }
    }

    public static final class Section {
        public enum Type {
            FAVORITES,
            GROUP,
            UNGROUPED,
            // Folder overview and opened folders
            SYSTEM,
            FOLDERS,
            FOLDER
        }

        private final Type _type;
        private final String _key;
        private final String _name;
        private final int _count;
        private final boolean _collapsed;
        private final boolean _collapsible;

        public Section(@NonNull Type type, @NonNull String key, @Nullable String name, int count, boolean collapsed) {
            this(type, key, name, count, collapsed, true);
        }

        public Section(@NonNull Type type, @NonNull String key, @Nullable String name, int count, boolean collapsed, boolean collapsible) {
            _type = type;
            _key = key;
            _name = name;
            _count = count;
            _collapsed = collapsed;
            _collapsible = collapsible;
        }

        public boolean isCollapsible() {
            return _collapsible;
        }

        @NonNull
        public Type getType() {
            return _type;
        }

        @NonNull
        public String getKey() {
            return _key;
        }

        /**
         * Returns the name of the group, or null for the favorites and ungrouped folders.
         */
        @Nullable
        public String getName() {
            return _name;
        }

        public int getCount() {
            return _count;
        }

        public boolean isCollapsed() {
            return _collapsed;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Section)) {
                return false;
            }

            Section other = (Section) o;
            return _type == other._type
                    && _key.equals(other._key)
                    && Objects.equals(_name, other._name)
                    && _count == other._count
                    && _collapsed == other._collapsed
                    && _collapsible == other._collapsible;
        }

        @Override
        public int hashCode() {
            return Objects.hash(_type, _key, _name, _count, _collapsed, _collapsible);
        }
    }

    /**
     * A link to a folder in the folder overview.
     */
    /**
     * Puts a new entry into the folder that is open, so that it shows up where it was added.
     * Nothing changes when no folder, "all accounts" or "no folder" is open.
     */
    public static void assignToOpenFolder(@Nullable FolderLink openFolder, @NonNull VaultEntry entry) {
        if (openFolder != null && openFolder.getType() == FolderLink.Type.GROUP && openFolder.getGroupUuid() != null) {
            entry.addGroup(openFolder.getGroupUuid());
        }
    }

    public static final class FolderLink {
        public enum Type {
            ALL,
            UNGROUPED,
            GROUP
        }

        private final Type _type;
        private final UUID _groupUuid;
        private final String _name;
        private final int _count;

        public FolderLink(@NonNull Type type, @Nullable UUID groupUuid, @Nullable String name, int count) {
            _type = type;
            _groupUuid = groupUuid;
            _name = name;
            _count = count;
        }

        @NonNull
        public Type getType() {
            return _type;
        }

        /**
         * Returns the UUID of the group, or null for the "all" and "ungrouped" links.
         */
        @Nullable
        public UUID getGroupUuid() {
            return _groupUuid;
        }

        /**
         * Returns the name of the group, or null for the "all" and "ungrouped" links.
         */
        @Nullable
        public String getName() {
            return _name;
        }

        public int getCount() {
            return _count;
        }

        @NonNull
        public String getKey() {
            return _type == Type.GROUP ? String.valueOf(_groupUuid) : _type.name().toLowerCase();
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof FolderLink)) {
                return false;
            }

            FolderLink other = (FolderLink) o;
            return _type == other._type
                    && Objects.equals(_groupUuid, other._groupUuid)
                    && Objects.equals(_name, other._name)
                    && _count == other._count;
        }

        @Override
        public int hashCode() {
            return Objects.hash(_type, _groupUuid, _name, _count);
        }
    }

    public static final class Row {
        public enum Kind {
            HEADER,
            ENTRY,
            LINK,
            ADD
        }

        private final Kind _kind;
        private final Section _section;
        private final VaultEntry _entry;
        private final FolderLink _link;

        public Row(@NonNull Section section, @Nullable VaultEntry entry) {
            this(entry == null ? Kind.HEADER : Kind.ENTRY, section, entry, null);
        }

        private Row(@NonNull Kind kind, @NonNull Section section, @Nullable VaultEntry entry, @Nullable FolderLink link) {
            _kind = kind;
            _section = section;
            _entry = entry;
            _link = link;
        }

        @NonNull
        public static Row link(@NonNull Section section, @NonNull FolderLink link) {
            return new Row(Kind.LINK, section, null, link);
        }

        @NonNull
        public static Row add(@NonNull Section section) {
            return new Row(Kind.ADD, section, null, null);
        }

        @NonNull
        public Kind getKind() {
            return _kind;
        }

        /**
         * Returns the folder link of this row, or null if this row is not a link.
         */
        @Nullable
        public FolderLink getLink() {
            return _link;
        }

        public boolean isLink() {
            return _kind == Kind.LINK;
        }

        public boolean isAdd() {
            return _kind == Kind.ADD;
        }

        /**
         * Reports whether this row shows the same thing as the given row (for DiffUtil).
         */
        public boolean hasSameContents(@NonNull Row other) {
            return _kind == other._kind
                    && _section.equals(other._section)
                    && Objects.equals(_entry, other._entry)
                    && Objects.equals(_link, other._link);
        }

        @NonNull
        public Section getSection() {
            return _section;
        }

        /**
         * Returns the entry of this row, or null if this row is not an entry.
         */
        @Nullable
        public VaultEntry getEntry() {
            return _entry;
        }

        public boolean isHeader() {
            return _kind == Kind.HEADER;
        }

        /**
         * Returns a key that uniquely identifies this row in the list.
         */
        @NonNull
        public String getId() {
            switch (_kind) {
                case HEADER:
                    return "header:" + _section.getKey();
                case LINK:
                    return "link:" + _link.getKey();
                case ADD:
                    return "add:" + _section.getKey();
                default:
                    return "entry:" + _section.getKey() + ":" + _entry.getUUID();
            }
        }
    }
}
