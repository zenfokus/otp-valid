package com.beemdevelopment.aegis.icons;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.beemdevelopment.aegis.encoding.Base32;
import com.beemdevelopment.aegis.otp.TotpInfo;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.beemdevelopment.aegis.vault.VaultEntryIcon;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;

public class IconAutoAssignTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void matchesIssuerIgnoringCaseAndPunctuation() throws JSONException {
        IconPack pack = pack("Pack A", icon("acme.svg", "Acme Cloud"), icon("north.svg", "Northwind"));
        IconPack.Icon icon = IconAutoAssign.findIcon(Collections.singletonList(pack), "acme-cloud");
        assertNotNull(icon);
        assertEquals("acme.svg", icon.getRelativeFilename());
    }

    @Test
    public void partialMatchesAreNotUsed() throws JSONException {
        IconPack pack = pack("Pack A", icon("acme.svg", "Acme Cloud"));
        assertNull(IconAutoAssign.findIcon(Collections.singletonList(pack), "Acme"));
        assertNull(IconAutoAssign.findIcon(Collections.singletonList(pack), "Acme Cloud Mail"));
        assertNull(IconAutoAssign.findIcon(Collections.singletonList(pack), ""));
        assertNull(IconAutoAssign.findIcon(Collections.singletonList(pack), null));
    }

    @Test
    public void ambiguousMatchesAreSkipped() throws JSONException {
        IconPack one = pack("Pack A", icon("a.svg", "Contoso"), icon("b.svg", "Contoso"));
        assertNull(IconAutoAssign.findIcon(Collections.singletonList(one), "Contoso"));

        IconPack first = pack("Pack A", icon("a.svg", "Contoso"));
        IconPack second = pack("Pack B", icon("b.svg", "Contoso"));
        assertNull(IconAutoAssign.findIcon(Arrays.asList(first, second), "Contoso"));
    }

    @Test
    public void assignsOnlyEntriesWithoutIcon() throws Exception {
        IconPack pack = pack("Pack A", icon("acme.svg", "Acme Cloud"), icon("fab.svg", "Fabrikam"));
        byte[] acmeBytes = attachFile(pack, "acme.svg", "<svg>acme</svg>");
        attachFile(pack, "fab.svg", "<svg>fab</svg>");

        VaultEntry plain = entry("Acme Cloud");
        VaultEntry withIcon = entry("Fabrikam");
        VaultEntryIcon existing = new VaultEntryIcon("<svg>own</svg>".getBytes(StandardCharsets.UTF_8), IconType.SVG);
        withIcon.setIcon(existing);
        VaultEntry unknown = entry("Tailspin Toys");

        assertEquals(1, IconAutoAssign.countMatches(Collections.singletonList(pack), Arrays.asList(plain, withIcon, unknown)));
        assertFalse(plain.hasIcon());

        int count = IconAutoAssign.assign(Collections.singletonList(pack), Arrays.asList(plain, withIcon, unknown));

        assertEquals(1, count);
        assertTrue(plain.hasIcon());
        assertArrayEquals(acmeBytes, plain.getIcon().getBytes());
        assertEquals(IconType.SVG, plain.getIcon().getType());
        assertSame(existing, withIcon.getIcon());
        assertFalse(unknown.hasIcon());
    }

    @Test
    public void nothingHappensWithoutIconPacks() throws Exception {
        VaultEntry plain = entry("Acme Cloud");
        assertEquals(0, IconAutoAssign.countMatches(Collections.emptyList(), Collections.singletonList(plain)));
        assertEquals(0, IconAutoAssign.assign(Collections.emptyList(), Collections.singletonList(plain)));
        assertFalse(plain.hasIcon());
    }

    private byte[] attachFile(IconPack pack, String name, String contents) throws IOException {
        byte[] bytes = contents.getBytes(StandardCharsets.UTF_8);
        File file = tmp.newFile(name);
        Files.write(file.toPath(), bytes);
        for (IconPack.Icon icon : pack.getIcons()) {
            if (icon.getRelativeFilename().equals(name)) {
                icon.setFile(file);
            }
        }
        return bytes;
    }

    private static VaultEntry entry(String issuer) throws Exception {
        return new VaultEntry(new TotpInfo(Base32.decode("4SJHB4GSD43FZBAI7C2HLRJGPQ")), "user", issuer);
    }

    private static JSONObject icon(String filename, String... issuers) throws JSONException {
        JSONArray array = new JSONArray();
        for (String issuer : issuers) {
            array.put(issuer);
        }
        JSONObject obj = new JSONObject();
        obj.put("filename", filename);
        obj.put("issuer", array);
        obj.put("category", JSONObject.NULL);
        return obj;
    }

    private static IconPack pack(String name, JSONObject... icons) throws JSONException {
        JSONArray array = new JSONArray();
        for (JSONObject icon : icons) {
            array.put(icon);
        }
        JSONObject obj = new JSONObject();
        obj.put("uuid", java.util.UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)).toString());
        obj.put("name", name);
        obj.put("version", 1);
        obj.put("icons", array);
        return IconPack.fromJson(obj);
    }
}
