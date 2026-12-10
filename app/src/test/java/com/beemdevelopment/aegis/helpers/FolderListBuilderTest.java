package com.beemdevelopment.aegis.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.beemdevelopment.aegis.encoding.Base32;
import com.beemdevelopment.aegis.encoding.EncodingException;
import com.beemdevelopment.aegis.otp.OtpInfoException;
import com.beemdevelopment.aegis.otp.TotpInfo;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.beemdevelopment.aegis.vault.VaultGroup;

import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

public class FolderListBuilderTest {
    private VaultGroup _work;
    private VaultGroup _private;
    private VaultEntry _github;
    private VaultEntry _mail;
    private VaultEntry _bank;
    private VaultEntry _loose;

    @Before
    public void setUp() throws EncodingException, OtpInfoException {
        _work = new VaultGroup("Work");
        _private = new VaultGroup("Private");

        _github = createEntry("GitHub");
        _github.addGroup(_work.getUUID());
        _github.addGroup(_private.getUUID());

        _mail = createEntry("Mail");
        _mail.addGroup(_work.getUUID());

        _bank = createEntry("Bank");
        _bank.addGroup(_private.getUUID());
        _bank.setIsFavorite(true);

        _loose = createEntry("Loose");
    }

    @Test
    public void testFoldersFollowGroupOrder() {
        List<FolderListBuilder.Row> rows = FolderListBuilder.build(
                Arrays.asList(_bank, _github, _mail, _loose),
                Arrays.asList(_work, _private),
                Collections.emptySet(),
                false);

        // Favorites, Work (2), Private (1, the favorite is only shown in favorites), No group (1)
        assertEquals(4 + 5, rows.size());
        assertHeader(rows.get(0), FolderListBuilder.KEY_FAVORITES, 1);
        assertSame(_bank, rows.get(1).getEntry());
        assertHeader(rows.get(2), _work.getUUID().toString(), 2);
        assertSame(_github, rows.get(3).getEntry());
        assertSame(_mail, rows.get(4).getEntry());
        assertHeader(rows.get(5), _private.getUUID().toString(), 1);
        assertSame(_github, rows.get(6).getEntry());
        assertHeader(rows.get(7), FolderListBuilder.KEY_UNGROUPED, 1);
        assertSame(_loose, rows.get(8).getEntry());
    }

    @Test
    public void testCollapsedFolderHidesEntries() {
        List<FolderListBuilder.Row> rows = FolderListBuilder.build(
                Arrays.asList(_github, _mail),
                Collections.singletonList(_work),
                new HashSet<>(Collections.singletonList(_work.getUUID().toString())),
                false);

        assertEquals(1, rows.size());
        assertHeader(rows.get(0), _work.getUUID().toString(), 2);
        assertTrue(rows.get(0).getSection().isCollapsed());
    }

    @Test
    public void testExpandAllIgnoresCollapsedState() {
        List<FolderListBuilder.Row> rows = FolderListBuilder.build(
                Arrays.asList(_github, _mail),
                Collections.singletonList(_work),
                new HashSet<>(Collections.singletonList(_work.getUUID().toString())),
                true);

        assertEquals(3, rows.size());
        assertFalse(rows.get(0).getSection().isCollapsed());
    }

    @Test
    public void testEmptyFoldersAreHidden() {
        List<FolderListBuilder.Row> rows = FolderListBuilder.build(
                Collections.singletonList(_mail),
                Arrays.asList(_work, _private),
                Collections.emptySet(),
                false);

        assertEquals(2, rows.size());
        assertHeader(rows.get(0), _work.getUUID().toString(), 1);
    }

    @Test
    public void testUnknownGroupCountsAsUngrouped() {
        // Groups that are not passed in (e.g. not used) should not hide an entry
        List<FolderListBuilder.Row> rows = FolderListBuilder.build(
                Collections.singletonList(_mail),
                Collections.singletonList(_private),
                Collections.emptySet(),
                false);

        assertEquals(2, rows.size());
        assertHeader(rows.get(0), FolderListBuilder.KEY_UNGROUPED, 1);
    }

    @Test
    public void testRowIdsAreUniqueForDuplicatedEntries() {
        List<FolderListBuilder.Row> rows = FolderListBuilder.build(
                Collections.singletonList(_github),
                Arrays.asList(_work, _private),
                Collections.emptySet(),
                false);

        HashSet<String> ids = new HashSet<>();
        for (FolderListBuilder.Row row : rows) {
            assertTrue(ids.add(row.getId()));
        }
        assertEquals(4, ids.size());
    }

    @Test
    public void testOverviewListsPinnedSystemAndAllFolders() {
        VaultGroup empty = new VaultGroup("Empty");
        List<FolderListBuilder.Row> rows = FolderListBuilder.buildOverview(
                Arrays.asList(_bank, _github, _mail, _loose),
                Arrays.asList(_work, _private, empty));

        // Pinned (1), System (all + no folder), Own folders (3, the empty one too), add row
        assertEquals(2 + 3 + 4 + 1, rows.size());
        assertHeader(rows.get(0), FolderListBuilder.KEY_FAVORITES, 1);
        assertSame(_bank, rows.get(1).getEntry());
        assertHeader(rows.get(2), FolderListBuilder.KEY_SYSTEM, 4);
        assertLink(rows.get(3), FolderListBuilder.FolderLink.Type.ALL, 4);
        assertLink(rows.get(4), FolderListBuilder.FolderLink.Type.UNGROUPED, 1);
        assertHeader(rows.get(5), FolderListBuilder.KEY_FOLDERS, 3);
        assertLink(rows.get(6), FolderListBuilder.FolderLink.Type.GROUP, 2);
        assertEquals(_work.getUUID(), rows.get(6).getLink().getGroupUuid());
        assertLink(rows.get(7), FolderListBuilder.FolderLink.Type.GROUP, 2);
        assertLink(rows.get(8), FolderListBuilder.FolderLink.Type.GROUP, 0);
        assertEquals("Empty", rows.get(8).getLink().getName());
        assertTrue(rows.get(9).isAdd());

        HashSet<String> ids = new HashSet<>();
        for (FolderListBuilder.Row row : rows) {
            assertTrue(ids.add(row.getId()));
        }
    }

    @Test
    public void testOverviewWithoutGroupsOrPins() {
        List<FolderListBuilder.Row> rows = FolderListBuilder.buildOverview(
                Collections.singletonList(_loose),
                Collections.emptyList());

        // System header, "all accounts" (no "no folder" link without any folders), add row
        assertEquals(3, rows.size());
        assertHeader(rows.get(0), FolderListBuilder.KEY_SYSTEM, 1);
        assertLink(rows.get(1), FolderListBuilder.FolderLink.Type.ALL, 1);
        assertTrue(rows.get(2).isAdd());
    }

    @Test
    public void testFolderHasCountHeaderEntriesAndAddRow() {
        List<FolderListBuilder.Row> rows = FolderListBuilder.buildFolder(Arrays.asList(_github, _mail));

        assertEquals(4, rows.size());
        assertHeader(rows.get(0), FolderListBuilder.KEY_FOLDER, 2);
        assertFalse(rows.get(0).getSection().isCollapsible());
        assertSame(_github, rows.get(1).getEntry());
        assertSame(_mail, rows.get(2).getEntry());
        assertTrue(rows.get(3).isAdd());
        assertNull(rows.get(3).getEntry());
    }

    private static void assertLink(FolderListBuilder.Row row, FolderListBuilder.FolderLink.Type type, int count) {
        assertTrue(row.isLink());
        assertFalse(row.isHeader());
        assertNull(row.getEntry());
        assertEquals(type, row.getLink().getType());
        assertEquals(count, row.getLink().getCount());
    }

    private static void assertHeader(FolderListBuilder.Row row, String key, int count) {
        assertTrue(row.isHeader());
        assertNull(row.getEntry());
        assertEquals(key, row.getSection().getKey());
        assertEquals(count, row.getSection().getCount());
    }

    @Test
    public void assignToOpenFolderAddsTheOpenGroup() throws EncodingException, OtpInfoException {
        VaultEntry entry = createEntry("New");
        FolderListBuilder.FolderLink link = new FolderListBuilder.FolderLink(FolderListBuilder.FolderLink.Type.GROUP, _work.getUUID(), _work.getName(), 0);
        FolderListBuilder.assignToOpenFolder(link, entry);
        assertEquals(Collections.singleton(_work.getUUID()), entry.getGroups());
    }

    @Test
    public void assignToOpenFolderLeavesOtherViewsAlone() throws EncodingException, OtpInfoException {
        VaultEntry entry = createEntry("New");
        FolderListBuilder.assignToOpenFolder(null, entry);
        FolderListBuilder.assignToOpenFolder(new FolderListBuilder.FolderLink(FolderListBuilder.FolderLink.Type.ALL, null, null, 0), entry);
        FolderListBuilder.assignToOpenFolder(new FolderListBuilder.FolderLink(FolderListBuilder.FolderLink.Type.UNGROUPED, null, null, 0), entry);
        assertTrue(entry.getGroups().isEmpty());
    }

    private static VaultEntry createEntry(String issuer) throws EncodingException, OtpInfoException {
        return new VaultEntry(new TotpInfo(Base32.decode("4SJHB4GSD43FZBAI7C2HLRJGPQ")), "user", issuer);
    }
}
