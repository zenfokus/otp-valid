package com.beemdevelopment.aegis.vault;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.beemdevelopment.aegis.encoding.Base32;
import com.beemdevelopment.aegis.otp.TotpInfo;
import com.beemdevelopment.aegis.util.Cloner;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class RecoveryCodesTest {
    @Test
    public void entryWithoutCodesKeepsTheAegisFormat() throws Exception {
        VaultEntry entry = entry();
        assertFalse(entry.toJson().has("recovery_codes"));
        assertTrue(VaultEntry.fromJson(entry.toJson()).getRecoveryCodes().isEmpty());
    }

    @Test
    public void codesSurviveJsonAndCloning() throws Exception {
        VaultEntry entry = entry();
        entry.setRecoveryCodes(Arrays.asList(
                new RecoveryCode("abcd-efgh"),
                new RecoveryCode("ijkl-mnop", true, 1797110289L),
                new RecoveryCode("qrst-uvwx", true, 0)));

        JSONObject obj = entry.toJson();
        JSONArray codes = obj.getJSONArray("recovery_codes");
        assertEquals(3, codes.length());
        assertEquals("abcd-efgh", codes.getJSONObject(0).getString("code"));
        assertFalse(codes.getJSONObject(0).getBoolean("used"));
        assertTrue(codes.getJSONObject(0).isNull("used_at"));
        assertEquals(1797110289L, codes.getJSONObject(1).getLong("used_at"));
        assertTrue(codes.getJSONObject(2).isNull("used_at"));

        VaultEntry parsed = VaultEntry.fromJson(new JSONObject(obj.toString()));
        assertEquals(entry.getRecoveryCodes(), parsed.getRecoveryCodes());
        assertTrue(entry.equivalates(parsed));
        assertEquals(1, parsed.getUnusedRecoveryCodeCount());

        VaultEntry clone = Cloner.clone(entry);
        assertEquals(entry, clone);
        clone.getRecoveryCodes().get(0).setUsed(true, 1797110300L);
        assertNotEquals(entry, clone);
    }

    @Test
    public void toleratesMissingAndEmptyFields() throws Exception {
        JSONObject obj = entry().toJson();
        JSONArray codes = new JSONArray();
        codes.put(new JSONObject().put("code", "only-code"));
        codes.put(new JSONObject().put("code", "  ").put("used", true));
        obj.put("recovery_codes", codes);

        List<RecoveryCode> parsed = VaultEntry.fromJson(obj).getRecoveryCodes();
        assertEquals(1, parsed.size());
        assertEquals(new RecoveryCode("only-code"), parsed.get(0));
    }

    @Test
    public void codesSurviveTheVault() throws Exception {
        Vault vault = new Vault();
        VaultEntry entry = entry();
        entry.setRecoveryCodes(Arrays.asList(new RecoveryCode("1111 2222"), new RecoveryCode("3333 4444", true, 1797110289L)));
        vault.getEntries().add(entry);

        Vault loaded = Vault.fromJson(vault.toJson());
        assertEquals(entry.getRecoveryCodes(), loaded.getEntries().getByUUID(entry.getUUID()).getRecoveryCodes());
    }

    private static VaultEntry entry() throws Exception {
        TotpInfo info = new TotpInfo(Base32.decode("JBSWY3DPEHPK3PXP"));
        return new VaultEntry(info, "alex@example.com", "Acme");
    }
}
