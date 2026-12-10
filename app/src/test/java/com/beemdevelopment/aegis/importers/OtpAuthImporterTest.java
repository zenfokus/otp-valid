package com.beemdevelopment.aegis.importers;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.beemdevelopment.aegis.otp.HotpInfo;
import com.beemdevelopment.aegis.otp.TotpInfo;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.beemdevelopment.aegis.vault.VaultGroup;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Test files are generated with made-up accounts by tools/otpauth-fixtures/make_fixtures.js.
 */
@RunWith(RobolectricTestRunner.class)
public class OtpAuthImporterTest {
    private static final char[] PASSWORD = "test".toCharArray();

    @Test
    public void testImportBackupV11() throws Exception {
        checkBackup(importFile("otpauth_backup_v11.otpauthdb", PASSWORD));
    }

    @Test
    public void testImportBackupV10() throws Exception {
        checkBackup(importFile("otpauth_backup_v10.otpauthdb", PASSWORD));
    }

    @Test
    public void testImportAccountV12() throws Exception {
        DatabaseImporter.Result result = importFile("otpauth_account_v12.otpauth", PASSWORD);
        assertEquals(0, result.getErrors().size());
        assertEquals(0, result.getGroups().getValues().size());
        List<VaultEntry> entries = List.copyOf(result.getEntries().getValues());
        assertEquals(1, entries.size());
        checkAcme(entries.get(0));
    }

    @Test
    public void testImportAccountV11() throws Exception {
        DatabaseImporter.Result result = importFile("otpauth_account_v11.otpauth", PASSWORD);
        assertEquals(0, result.getErrors().size());
        List<VaultEntry> entries = List.copyOf(result.getEntries().getValues());
        assertEquals(1, entries.size());
        checkContoso(entries.get(0));
    }

    @Test
    public void testWrongPassword() {
        assertThrows(DatabaseImporterException.class, () -> importFile("otpauth_backup_v11.otpauthdb", "wrong".toCharArray()));
        assertThrows(DatabaseImporterException.class, () -> importFile("otpauth_account_v12.otpauth", "wrong".toCharArray()));
    }

    @Test
    public void testWrongPasswordLegacyScheme() {
        // the old scheme has no MAC, a wrong key almost always breaks the padding or the archive
        assertThrows(DatabaseImporterException.class, () -> importFile("otpauth_backup_v10.otpauthdb", "wrong".toCharArray()));
    }

    @Test
    public void testTamperedBackupIsRejected() {
        DatabaseImporterException e = assertThrows(DatabaseImporterException.class,
                () -> importFile("otpauth_backup_tampered.otpauthdb", PASSWORD));
        assertNotNull(e.getMessage());
    }

    @Test
    public void testOtherFileIsRejected() {
        Context context = ApplicationProvider.getApplicationContext();
        DatabaseImporter importer = DatabaseImporter.create(context, OtpAuthImporter.class);
        assertThrows(DatabaseImporterException.class, () -> importer.read(
                new java.io.ByteArrayInputStream("[]".getBytes(StandardCharsets.UTF_8))));
        assertThrows(DatabaseImporterException.class, () -> {
            try (InputStream stream = getClass().getResourceAsStream("aegis_plain.json")) {
                importer.read(stream);
            }
        });
    }

    private void checkBackup(DatabaseImporter.Result result) throws Exception {
        // the MD5 account cannot be imported and is reported instead
        assertEquals(1, result.getErrors().size());
        assertTrue(result.getErrors().get(0).getText().contains("Legacy Portal"));

        Map<UUID, String> groupNames = new HashMap<>();
        for (VaultGroup group : result.getGroups()) {
            groupNames.put(group.getUUID(), group.getName());
        }
        // empty folders are not created
        assertEquals(List.of("Accounts", "Personal", "Work"), groupNames.values().stream().sorted().collect(Collectors.toList()));

        Map<String, VaultEntry> byIssuer = new HashMap<>();
        for (VaultEntry entry : result.getEntries()) {
            byIssuer.put(entry.getIssuer().isEmpty() ? entry.getName() : entry.getIssuer(), entry);
        }
        assertEquals(4, byIssuer.size());

        checkAcme(byIssuer.get("Acme Cloud"));
        assertEquals("Work", groupOf(byIssuer.get("Acme Cloud"), groupNames));

        VaultEntry northwind = byIssuer.get("Northwind");
        assertEquals("team@example.org", northwind.getName());
        TotpInfo northwindInfo = (TotpInfo) northwind.getInfo();
        assertEquals("SHA256", northwindInfo.getAlgorithm(false));
        assertEquals(8, northwindInfo.getDigits());
        assertEquals(60, northwindInfo.getPeriod());
        assertEquals("Work", groupOf(northwind, groupNames));

        checkContoso(byIssuer.get("Contoso Mail"));
        assertEquals("Personal", groupOf(byIssuer.get("Contoso Mail"), groupNames));

        VaultEntry vpn = byIssuer.get("Fabrikam VPN");
        assertEquals("", vpn.getIssuer());
        assertArrayEquals("abcdefghijklmnopqrst".getBytes(StandardCharsets.US_ASCII), vpn.getInfo().getSecret());
        assertEquals("Accounts", groupOf(vpn, groupNames));
    }

    private static String groupOf(VaultEntry entry, Map<UUID, String> groupNames) {
        assertEquals(1, entry.getGroups().size());
        return groupNames.get(entry.getGroups().iterator().next());
    }

    private static void checkAcme(VaultEntry entry) throws Exception {
        assertEquals("Acme Cloud", entry.getIssuer());
        assertEquals("alex@example.com", entry.getName());
        TotpInfo info = (TotpInfo) entry.getInfo();
        assertEquals("SHA1", info.getAlgorithm(false));
        assertEquals(6, info.getDigits());
        assertEquals(30, info.getPeriod());
        // RFC 6238 test vector for this secret
        assertEquals("287082", info.getOtp(59));
    }

    private static void checkContoso(VaultEntry entry) throws Exception {
        assertEquals("Contoso Mail", entry.getIssuer());
        assertEquals("alex", entry.getName());
        HotpInfo info = (HotpInfo) entry.getInfo();
        assertEquals("SHA512", info.getAlgorithm(false));
        assertEquals(6, info.getDigits());
        assertEquals(5, info.getCounter());
    }

    private DatabaseImporter.Result importFile(String name, char[] password) throws IOException, DatabaseImporterException {
        Context context = ApplicationProvider.getApplicationContext();
        DatabaseImporter importer = DatabaseImporter.create(context, OtpAuthImporter.class);
        try (InputStream stream = getClass().getResourceAsStream(name)) {
            DatabaseImporter.State state = importer.read(stream);
            assertTrue(state.isEncrypted());
            return ((OtpAuthImporter.EncryptedState) state).decrypt(password).convert();
        }
    }
}
