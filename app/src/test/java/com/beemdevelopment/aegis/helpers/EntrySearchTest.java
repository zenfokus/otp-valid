package com.beemdevelopment.aegis.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.encoding.Base32;
import com.beemdevelopment.aegis.otp.TotpInfo;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.beemdevelopment.aegis.vault.VaultGroup;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class EntrySearchTest {
    private static final int ISSUER_AND_NAME = Preferences.SEARCH_IN_ISSUER | Preferences.SEARCH_IN_NAME;

    @Test
    public void everyWordMustMatch() throws Exception {
        VaultEntry entry = entry("Acme Cloud", "alex@example.com");
        assertTrue(EntrySearch.matches(entry, "acme alex", ISSUER_AND_NAME, Collections.emptyList()));
        assertFalse(EntrySearch.matches(entry, "acme sam", ISSUER_AND_NAME, Collections.emptyList()));
        assertTrue(EntrySearch.matches(entry, "  ", ISSUER_AND_NAME, Collections.emptyList()));
    }

    @Test
    public void followsTheSearchSettings() throws Exception {
        VaultEntry entry = entry("Acme Cloud", "alex@example.com");
        entry.setNote("backup codes in drawer");
        assertFalse(EntrySearch.matches(entry, "alex", Preferences.SEARCH_IN_ISSUER, Collections.emptyList()));
        assertFalse(EntrySearch.matches(entry, "drawer", ISSUER_AND_NAME, Collections.emptyList()));
        assertTrue(EntrySearch.matches(entry, "drawer", Preferences.SEARCH_IN_NOTE, Collections.emptyList()));
    }

    @Test
    public void matchesFolderNames() throws Exception {
        VaultGroup work = new VaultGroup("Work");
        VaultEntry entry = entry("Contoso Mail", "alex");
        entry.addGroup(work.getUUID());
        List<VaultGroup> groups = Collections.singletonList(work);
        assertFalse(EntrySearch.matches(entry, "work", ISSUER_AND_NAME, groups));
        assertTrue(EntrySearch.matches(entry, "work", Preferences.SEARCH_IN_GROUPS, groups));
    }

    @Test
    public void filtersAList() throws Exception {
        VaultEntry a = entry("Acme Cloud", "alex");
        VaultEntry b = entry("Northwind", "team");
        assertEquals(Collections.singletonList(b), EntrySearch.filter(Arrays.asList(a, b), "north", ISSUER_AND_NAME, Collections.emptyList()));
    }

    private static VaultEntry entry(String issuer, String name) throws Exception {
        return new VaultEntry(new TotpInfo(Base32.decode("4SJHB4GSD43FZBAI7C2HLRJGPQ")), name, issuer);
    }
}
