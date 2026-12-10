package com.beemdevelopment.aegis.ui.models;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.beemdevelopment.aegis.otp.TotpInfo;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.beemdevelopment.aegis.vault.VaultGroup;

import org.junit.Before;
import org.junit.Test;

import java.util.List;

public class ImportSelectionTest {
    private VaultGroup _work;
    private VaultGroup _personal;
    private ImportEntry _a;
    private ImportEntry _b;
    private ImportEntry _c;
    private ImportEntry _loose;
    private ImportSelection _selection;

    @Before
    public void setUp() throws Exception {
        _work = new VaultGroup("Work");
        _personal = new VaultGroup("Personal");
        _a = entry("A", _work);
        _b = entry("B", _work);
        _c = entry("C", _personal);
        _loose = entry("D", null);
        _selection = new ImportSelection(List.of(_a, _b, _c, _loose), List.of(_work, _personal));
    }

    @Test
    public void testSectionsSortedWithUngroupedLast() {
        List<ImportSelection.Section> sections = _selection.getSections();
        assertEquals(3, sections.size());
        assertSame(_personal, sections.get(0).getGroup());
        assertSame(_work, sections.get(1).getGroup());
        assertNull(sections.get(2).getGroup());
        assertEquals(List.of(_a, _b), sections.get(1).getEntries());
        assertEquals(List.of(_loose), sections.get(2).getEntries());
    }

    @Test
    public void testFolderTriState() {
        ImportSelection.Section work = _selection.getSections().get(1);
        assertEquals(ImportSelection.CheckState.ALL, _selection.getState(work));

        _a.setIsChecked(false);
        assertEquals(ImportSelection.CheckState.SOME, _selection.getState(work));
        assertEquals(ImportSelection.CheckState.SOME, _selection.getState());

        // tapping a partially checked folder checks everything in it
        _selection.toggleSection(work);
        assertEquals(ImportSelection.CheckState.ALL, _selection.getState(work));

        // tapping a fully checked folder unchecks everything in it
        _selection.toggleSection(work);
        assertEquals(ImportSelection.CheckState.NONE, _selection.getState(work));
        assertFalse(_a.isChecked());
        assertFalse(_b.isChecked());
        assertTrue(_c.isChecked());
    }

    @Test
    public void testExcludedFolderIsNotCreated() {
        _selection.setSectionChecked(_selection.getSections().get(1), false);
        assertEquals(List.of(_c, _loose), _selection.getCheckedEntries());
        assertEquals(List.of(_personal), _selection.getSelectedGroups());

        // one entry is enough to keep the folder
        _b.setIsChecked(true);
        assertEquals(List.of(_personal, _work), _selection.getSelectedGroups());
    }

    @Test
    public void testSelectAllAndNone() {
        _selection.setAllChecked(false);
        assertEquals(0, _selection.getCheckedCount());
        assertEquals(ImportSelection.CheckState.NONE, _selection.getState());
        assertTrue(_selection.getSelectedGroups().isEmpty());

        _selection.setAllChecked(true);
        assertEquals(4, _selection.getCheckedCount());
        assertEquals(ImportSelection.CheckState.ALL, _selection.getState());
    }

    @Test
    public void testDuplicates() {
        _b.setIsDuplicate(true);
        _b.setIsChecked(false);
        assertEquals(1, _selection.getDuplicateCount());

        _selection.setDuplicatesChecked(true);
        assertTrue(_b.isChecked());
        _selection.setDuplicatesChecked(false);
        assertFalse(_b.isChecked());
        assertTrue(_a.isChecked());
    }

    @Test
    public void testEntryInTwoFoldersIsCountedOnce() throws Exception {
        ImportEntry both = entry("E", _work);
        both.getEntry().addGroup(_personal.getUUID());
        ImportSelection selection = new ImportSelection(List.of(both), List.of(_work, _personal));
        assertEquals(2, selection.getSections().size());
        assertEquals(1, selection.getCheckedCount());
        assertEquals(1, selection.getCheckedEntries().size());

        selection.setSectionChecked(selection.getSections().get(0), false);
        assertEquals(ImportSelection.CheckState.NONE, selection.getState(selection.getSections().get(1)));
    }

    @Test
    public void testUnknownFolderReferenceIsUngrouped() throws Exception {
        ImportEntry orphan = entry("F", new VaultGroup("Gone"));
        ImportSelection selection = new ImportSelection(List.of(orphan), List.of());
        assertEquals(1, selection.getSections().size());
        assertNull(selection.getSections().get(0).getGroup());
    }

    private static ImportEntry entry(String issuer, VaultGroup group) throws Exception {
        VaultEntry entry = new VaultEntry(new TotpInfo(issuer.getBytes()), "user", issuer);
        if (group != null) {
            entry.addGroup(group.getUUID());
        }
        return new ImportEntry(entry);
    }
}
