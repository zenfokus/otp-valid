package com.beemdevelopment.aegis.vault;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.beemdevelopment.aegis.otp.TotpInfo;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@RunWith(RobolectricTestRunner.class)
public class VaultImportTest {
    private VaultRepository _vault;
    private VaultGroup _existingWork;
    private VaultEntry _existingEntry;

    @Before
    public void setUp() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        _vault = new VaultRepository(context, new Vault(), null);
        _existingWork = new VaultGroup("Work");
        _vault.addGroup(_existingWork);
        _vault.addGroup(new VaultGroup("Old"));
        _existingEntry = entry("Existing", _existingWork);
        _vault.addEntry(_existingEntry);
    }

    @Test
    public void testAddReusesFoldersWithTheSameName() throws Exception {
        VaultGroup importedWork = new VaultGroup("Work");
        VaultGroup importedNew = new VaultGroup("New");
        VaultEntry a = entry("A", importedWork);
        VaultEntry b = entry("B", importedNew);

        VaultImport.apply(_vault, List.of(a, b), List.of(importedWork, importedNew), false);

        assertEquals(3, _vault.getEntries().size());
        assertEquals(3, _vault.getGroups().size());
        assertEquals(Set.of(_existingWork.getUUID()), a.getGroups());
        assertNotNull(_vault.findGroupByUUID(importedNew.getUUID()));
        assertEquals(Set.of(importedNew.getUUID()), b.getGroups());
        assertNull(_vault.findGroupByUUID(importedWork.getUUID()));
        assertTrue(_vault.getEntries().contains(_existingEntry));
    }

    @Test
    public void testReplaceRemovesOldEntriesAndFolders() throws Exception {
        VaultGroup importedWork = new VaultGroup("Work");
        VaultEntry a = entry("A", importedWork);

        VaultImport.apply(_vault, List.of(a), List.of(importedWork), true);

        assertEquals(1, _vault.getEntries().size());
        assertEquals(1, _vault.getGroups().size());
        assertEquals("Work", _vault.getGroups().iterator().next().getName());
        assertEquals(Set.of(importedWork.getUUID()), a.getGroups());
        assertNull(_vault.findGroupByName("Old"));
    }

    @Test
    public void testFolderReferencesOutsideTheImportAreDropped() throws Exception {
        VaultGroup leftOut = new VaultGroup("Left out");
        VaultEntry a = entry("A", leftOut);

        VaultImport.apply(_vault, List.of(a), List.of(), false);

        assertTrue(a.getGroups().isEmpty());
        assertNull(_vault.findGroupByName("Left out"));
    }

    @Test
    public void testSameUuidIsKeptAsSeparateEntry() throws Exception {
        VaultEntry copy = VaultEntry.fromJson(_existingEntry.toJson());
        UUID original = copy.getUUID();

        VaultImport.apply(_vault, List.of(copy), List.of(), false);

        assertEquals(2, _vault.getEntries().size());
        assertNotEquals(original, copy.getUUID());
    }

    private static VaultEntry entry(String issuer, VaultGroup group) throws Exception {
        VaultEntry entry = new VaultEntry(new TotpInfo(issuer.getBytes()), "user", issuer);
        if (group != null) {
            entry.addGroup(group.getUUID());
        }
        return entry;
    }
}
