package com.beemdevelopment.aegis.vault.slots;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.beemdevelopment.aegis.crypto.CryptoUtils;
import com.beemdevelopment.aegis.crypto.MasterKey;
import com.beemdevelopment.aegis.crypto.SCryptParameters;
import com.beemdevelopment.aegis.ui.tasks.PasswordSlotDecryptTask;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

import java.security.InvalidAlgorithmParameterException;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.NoSuchPaddingException;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

public class SlotTest {
    private MasterKey _masterKey;

    @Before
    public void init() {
        _masterKey = MasterKey.generate();
    }

    @Test
    public void testRawSlotCrypto() throws
            InvalidAlgorithmParameterException, NoSuchAlgorithmException,
            InvalidKeyException, NoSuchPaddingException,
            SlotException, SlotIntegrityException {
        RawSlot slot = new RawSlot();
        SecretKey rawKey = CryptoUtils.generateKey();
        Cipher cipher = CryptoUtils.createEncryptCipher(rawKey);
        slot.setKey(_masterKey, cipher);

        cipher = slot.createDecryptCipher(rawKey);
        MasterKey decryptedKey = slot.getKey(cipher);

        assertArrayEquals(_masterKey.getBytes(), decryptedKey.getBytes());
    }

    @Test
    public void testPasswordSlotCrypto() throws
            InvalidAlgorithmParameterException, NoSuchAlgorithmException,
            InvalidKeyException, NoSuchPaddingException,
            SlotException, SlotIntegrityException {
        final char[] password = "test".toCharArray();
        final SCryptParameters scryptParams = new SCryptParameters(
                CryptoUtils.CRYPTO_SCRYPT_N,
                CryptoUtils.CRYPTO_SCRYPT_p,
                CryptoUtils.CRYPTO_SCRYPT_r,
                new byte[CryptoUtils.CRYPTO_AEAD_KEY_SIZE]
        );

        PasswordSlot slot = new PasswordSlot();
        SecretKey passwordKey = slot.deriveKey(password, scryptParams);
        Cipher cipher = CryptoUtils.createEncryptCipher(passwordKey);
        slot.setKey(_masterKey, cipher);

        cipher = slot.createDecryptCipher(passwordKey);
        MasterKey decryptedKey = slot.getKey(cipher);

        assertArrayEquals(_masterKey.getBytes(), decryptedKey.getBytes());
    }

    @Test
    public void testSlotIntegrity() throws
            InvalidAlgorithmParameterException, NoSuchAlgorithmException,
            InvalidKeyException, NoSuchPaddingException,
            SlotException, SlotIntegrityException {
        RawSlot slot = new RawSlot();
        SecretKey rawKey = CryptoUtils.generateKey();
        Cipher cipher = CryptoUtils.createEncryptCipher(rawKey);
        slot.setKey(_masterKey, cipher);

        // try to decrypt with good key/ciphertext first
        final Cipher decryptCipher = slot.createDecryptCipher(rawKey);
        slot.getKey(decryptCipher);

        // garble the first byte of the key and try to decrypt
        byte[] garbledKeyBytes = rawKey.getEncoded();
        garbledKeyBytes[0] = (byte) ~garbledKeyBytes[0];
        SecretKey garbledKey = new SecretKeySpec(garbledKeyBytes, "AES");
        final Cipher garbledDecryptCipher = slot.createDecryptCipher(garbledKey);
        assertThrows(SlotIntegrityException.class, () -> slot.getKey(garbledDecryptCipher));

        // garble the first byte of the ciphertext and try to decrypt
        byte[] garbledCiphertext = slot.getEncryptedMasterKey();
        garbledCiphertext[0] = (byte) ~garbledCiphertext[0];
        assertThrows(SlotIntegrityException.class, () -> slot.getKey(decryptCipher));
    }

    @Test
    public void testNonExportableSlotsExclusion() {
        // If a backup password slot, multiple regular password slots and a biometric slot are present:
        // -> The Regular password slots and the biometric slot get stripped
        Slot passwordSlot = new PasswordSlot();
        Slot passwordSlot2 = new PasswordSlot();
        Slot biometricSlot = new BiometricSlot();
        PasswordSlot backupSlot = new PasswordSlot();
        backupSlot.setIsBackup(true);
        SlotList slots = new SlotList();
        slots.add(passwordSlot);
        slots.add(passwordSlot2);
        slots.add(biometricSlot);
        slots.add(backupSlot);
        SlotList actual = slots.exportable();
        SlotList expected = new SlotList();
        expected.add(backupSlot);
        assertArrayEquals(expected.getValues().toArray(), actual.getValues().toArray());

        // If a backup password slot, a regular password slot and a biometric slot are present:
        // -> The Regular password slot and the biometric slot get stripped
        slots = new SlotList();
        slots.add(passwordSlot);
        slots.add(biometricSlot);
        slots.add(backupSlot);
        actual = slots.exportable();
        expected = new SlotList();
        expected.add(backupSlot);
        assertArrayEquals(expected.getValues().toArray(), actual.getValues().toArray());

        // If a backup password slot and a regular password slot are present:
        // -> The regular password slot get stripped
        slots = new SlotList();
        slots.add(passwordSlot);
        slots.add(backupSlot);
        actual = slots.exportable();
        expected = new SlotList();
        expected.add(backupSlot);
        assertArrayEquals(expected.getValues().toArray(), actual.getValues().toArray());

        // If a backup password slot and multiple regular password slot are present:
        // -> The regular password slots get stripped
        slots = new SlotList();
        slots.add(passwordSlot);
        slots.add(passwordSlot2);
        slots.add(backupSlot);
        actual = slots.exportable();
        expected = new SlotList();
        expected.add(backupSlot);
        assertArrayEquals(expected.getValues().toArray(), actual.getValues().toArray());

        // If multiple regular password slots and a biometric slot are present:
        // -> The biometric slot gets stripped
        slots = new SlotList();
        slots.add(passwordSlot);
        slots.add(passwordSlot2);
        slots.add(biometricSlot);
        actual = slots.exportable();
        expected = new SlotList();
        expected.add(passwordSlot);
        expected.add(passwordSlot2);
        assertArrayEquals(expected.getValues().toArray(), actual.getValues().toArray());

        // If a regular password slot and a biometric slot are present
        // -> The biometric slot gets stripped
        slots = new SlotList();
        slots.add(passwordSlot);
        slots.add(biometricSlot);
        actual = slots.exportable();
        expected = new SlotList();
        expected.add(passwordSlot);
        assertArrayEquals(expected.getValues().toArray(), actual.getValues().toArray());

        // If a regular password slot is present
        // -> No slots get stripped
        slots = new SlotList();
        slots.add(passwordSlot);
        actual = slots.exportable();
        expected = new SlotList();
        expected.add(passwordSlot);
        assertArrayEquals(expected.getValues().toArray(), actual.getValues().toArray());

        // If a recovery slot, regular password slot, backup password slot and biometric slot are present:
        // -> The regular password slot and biometric slot get stripped, backup and recovery slots are kept
        PasswordSlot recoverySlot = new PasswordSlot();
        recoverySlot.setIsRecovery(true);
        slots = new SlotList();
        slots.add(passwordSlot);
        slots.add(biometricSlot);
        slots.add(backupSlot);
        slots.add(recoverySlot);
        actual = slots.exportable();
        expected = new SlotList();
        expected.add(backupSlot);
        expected.add(recoverySlot);
        assertArrayEquals(expected.getValues().toArray(), actual.getValues().toArray());

        // If a recovery slot, regular password slot and biometric slot are present (no backup slot):
        // -> The biometric slot gets stripped, regular and recovery slots are kept
        slots = new SlotList();
        slots.add(passwordSlot);
        slots.add(biometricSlot);
        slots.add(recoverySlot);
        actual = slots.exportable();
        expected = new SlotList();
        expected.add(passwordSlot);
        expected.add(recoverySlot);
        assertArrayEquals(expected.getValues().toArray(), actual.getValues().toArray());
    }

    @Test
    public void testRecoverySlotJsonRoundTripAndBackwardsCompatibility() throws
            InvalidAlgorithmParameterException, NoSuchAlgorithmException,
            InvalidKeyException, NoSuchPaddingException,
            SlotException, JSONException {
        PasswordSlot slot = createInitializedPasswordSlot("recovery-passphrase".toCharArray());
        slot.setIsRecovery(true);

        JSONObject json = slot.toJson();
        assertTrue(json.getBoolean("is_recovery"));

        Slot parsed = Slot.fromJson(json);
        assertTrue(parsed instanceof PasswordSlot);
        PasswordSlot parsedPasswordSlot = (PasswordSlot) parsed;
        assertTrue(parsedPasswordSlot.isRecovery());
        assertFalse(parsedPasswordSlot.isBackup());

        // Legacy file without is_recovery field must default to regular slot
        json.remove("is_recovery");
        Slot legacyParsed = Slot.fromJson(json);
        assertTrue(legacyParsed instanceof PasswordSlot);
        PasswordSlot legacyPasswordSlot = (PasswordSlot) legacyParsed;
        assertFalse(legacyPasswordSlot.isRecovery());
        assertFalse(legacyPasswordSlot.isBackup());

        SlotList legacyList = new SlotList();
        legacyList.add(legacyPasswordSlot);
        assertEquals(1, legacyList.findRegularPasswordSlots().size());
        assertEquals(0, legacyList.findBackupPasswordSlots().size());
        assertEquals(0, legacyList.findRecoverySlots().size());
    }

    @Test
    public void testRecoverySlotFindersAndDecrypt() throws
            InvalidAlgorithmParameterException, NoSuchAlgorithmException,
            InvalidKeyException, NoSuchPaddingException,
            SlotException {
        PasswordSlot regularSlot = createInitializedPasswordSlot("regular-password".toCharArray());
        PasswordSlot backupSlot = createInitializedPasswordSlot("backup-password".toCharArray());
        backupSlot.setIsBackup(true);
        PasswordSlot recoverySlot = createInitializedPasswordSlot("recovery-passphrase".toCharArray());
        recoverySlot.setIsRecovery(true);

        SlotList slots = new SlotList();
        slots.add(regularSlot);
        slots.add(backupSlot);
        slots.add(recoverySlot);

        List<PasswordSlot> regularSlots = slots.findRegularPasswordSlots();
        assertEquals(1, regularSlots.size());
        assertEquals(regularSlot, regularSlots.get(0));

        List<PasswordSlot> backupSlots = slots.findBackupPasswordSlots();
        assertEquals(1, backupSlots.size());
        assertEquals(backupSlot, backupSlots.get(0));

        List<PasswordSlot> recoverySlots = slots.findRecoverySlots();
        assertEquals(1, recoverySlots.size());
        assertEquals(recoverySlot, recoverySlots.get(0));

        PasswordSlotDecryptTask.Result result = PasswordSlotDecryptTask.decrypt(
                slots.findAll(PasswordSlot.class),
                "recovery-passphrase".toCharArray()
        );
        assertNotNull(result);
        assertTrue(result.getSlot() instanceof PasswordSlot);
        assertTrue(((PasswordSlot) result.getSlot()).isRecovery());
        assertArrayEquals(_masterKey.getBytes(), result.getKey().getBytes());
    }

    @Test
    public void testPasswordChangeAndRecoveryReplaceKeepOtherSlotsIntact() throws
            InvalidAlgorithmParameterException, NoSuchAlgorithmException,
            InvalidKeyException, NoSuchPaddingException,
            SlotException {
        PasswordSlot regularSlot = createInitializedPasswordSlot("old-password".toCharArray());
        PasswordSlot backupSlot = createInitializedPasswordSlot("backup-password".toCharArray());
        backupSlot.setIsBackup(true);
        PasswordSlot recoverySlot = createInitializedPasswordSlot("recovery-one".toCharArray());
        recoverySlot.setIsRecovery(true);

        SlotList slots = new SlotList();
        slots.add(regularSlot);
        slots.add(backupSlot);
        slots.add(recoverySlot);

        // Multi-password lock must only count regular password slots
        assertEquals(1, slots.findRegularPasswordSlots().size());

        // Simulate SetPasswordListener: remove regular slot by index 0 and add new regular slot
        List<PasswordSlot> passSlots = slots.findRegularPasswordSlots();
        assertEquals(1, passSlots.size());
        slots.remove(passSlots.get(0));
        PasswordSlot newRegularSlot = createInitializedPasswordSlot("new-password".toCharArray());
        slots.add(newRegularSlot);

        assertEquals(1, slots.findRegularPasswordSlots().size());
        assertEquals(1, slots.findBackupPasswordSlots().size());
        assertEquals(1, slots.findRecoverySlots().size());
        assertEquals(recoverySlot, slots.findRecoverySlots().get(0));
        assertNull(PasswordSlotDecryptTask.decrypt(slots.findAll(PasswordSlot.class), "old-password".toCharArray()));
        assertNotNull(PasswordSlotDecryptTask.decrypt(slots.findAll(PasswordSlot.class), "new-password".toCharArray()));
        assertNotNull(PasswordSlotDecryptTask.decrypt(slots.findAll(PasswordSlot.class), "recovery-one".toCharArray()));

        // Simulate replacing all recovery slots
        for (PasswordSlot oldRecovery : slots.findRecoverySlots()) {
            slots.remove(oldRecovery);
        }
        PasswordSlot newRecoverySlot = createInitializedPasswordSlot("recovery-two".toCharArray());
        newRecoverySlot.setIsRecovery(true);
        slots.add(newRecoverySlot);

        assertEquals(1, slots.findRegularPasswordSlots().size());
        assertEquals(newRegularSlot, slots.findRegularPasswordSlots().get(0));
        assertEquals(1, slots.findBackupPasswordSlots().size());
        assertEquals(1, slots.findRecoverySlots().size());
        assertEquals(newRecoverySlot, slots.findRecoverySlots().get(0));
        assertNull(PasswordSlotDecryptTask.decrypt(slots.findAll(PasswordSlot.class), "recovery-one".toCharArray()));
        assertNotNull(PasswordSlotDecryptTask.decrypt(slots.findAll(PasswordSlot.class), "recovery-two".toCharArray()));
    }

    @Test
    public void testNewPasswordSlotUsesHardenedKdf() throws
            InvalidAlgorithmParameterException, NoSuchAlgorithmException,
            InvalidKeyException, NoSuchPaddingException,
            SlotException, JSONException {
        SCryptParameters scryptParams = CryptoUtils.createNewSCryptParameters();
        assertEquals(1 << 16, scryptParams.getN());
        assertEquals(8, scryptParams.getR());
        assertEquals(1, scryptParams.getP());
        assertEquals(CryptoUtils.CRYPTO_AEAD_KEY_SIZE, scryptParams.getSalt().length);

        char[] password = "hardened-password".toCharArray();
        PasswordSlot slot = new PasswordSlot();
        SecretKey key = slot.deriveKey(password, scryptParams);
        Cipher cipher = CryptoUtils.createEncryptCipher(key);
        slot.setKey(_masterKey, cipher);

        JSONObject json = slot.toJson();
        assertEquals(1 << 16, json.getInt("n"));
        assertEquals(8, json.getInt("r"));
        assertEquals(1, json.getInt("p"));

        PasswordSlot parsed = (PasswordSlot) Slot.fromJson(json);
        PasswordSlotDecryptTask.Result result = PasswordSlotDecryptTask.decrypt(
                List.of(parsed),
                password
        );
        assertNotNull(result);
        assertArrayEquals(_masterKey.getBytes(), result.getKey().getBytes());
    }

    @Test
    public void testLegacyN15PasswordSlotUnlocks() throws JSONException, SlotException {
        JSONObject slotJson = new JSONObject()
                .put("type", Slot.TYPE_PASSWORD)
                .put("uuid", "a8325752-c1be-458a-9b3e-5e0a8154d9ec")
                .put("key", "491d44550430ba248986b904b8cffd3a6c5755d176ac877bd11b82c934225017")
                .put("key_params", new JSONObject()
                        .put("nonce", "e9705513ba4951fa7a0608d2")
                        .put("tag", "931237af257b83c693ddb8f9a7eddaf0"))
                .put("n", 32768)
                .put("r", 8)
                .put("p", 1)
                .put("salt", "27ea9ae53fa2f08a8dcd201615a8229422647b3058f9f36b08f9457e62888be1")
                .put("repaired", true);

        PasswordSlot slot = (PasswordSlot) Slot.fromJson(slotJson);
        assertEquals(32768, slot.toJson().getInt("n"));

        PasswordSlotDecryptTask.Result result = PasswordSlotDecryptTask.decrypt(
                List.of(slot),
                "test".toCharArray()
        );
        assertNotNull(result);
        assertNotNull(result.getKey());
        assertFalse(result.isSlotRepaired());
    }

    @Test
    public void testFromJsonValidatesSCryptParameters() throws JSONException, SlotException {
        JSONObject base = new JSONObject()
                .put("type", Slot.TYPE_PASSWORD)
                .put("uuid", "a8325752-c1be-458a-9b3e-5e0a8154d9ec")
                .put("salt", "27ea9ae53fa2f08a8dcd201615a8229422647b3058f9f36b08f9457e62888be1")
                .put("key", "491d44550430ba248986b904b8cffd3a6c5755d176ac877bd11b82c934225017")
                .put("key_params", new JSONObject()
                        .put("nonce", "e9705513ba4951fa7a0608d2")
                        .put("tag", "931237af257b83c693ddb8f9a7eddaf0"));

        // Valid boundaries: n = 2^14, n = 2^17, r = 8, p = 1..4
        for (int n : new int[]{1 << 14, 1 << 15, 1 << 16, 1 << 17}) {
            JSONObject valid = new JSONObject(base.toString())
                    .put("n", n)
                    .put("r", 8)
                    .put("p", 4);
            assertNotNull(Slot.fromJson(valid));
        }

        // Invalid n: too small, too large, not power of two
        for (int badN : new int[]{0, 1 << 13, (1 << 15) + 1, 1 << 18}) {
            JSONObject invalid = new JSONObject(base.toString())
                    .put("n", badN)
                    .put("r", 8)
                    .put("p", 1);
            assertThrows(SlotException.class, () -> Slot.fromJson(invalid));
        }

        // Invalid r != 8
        for (int badR : new int[]{0, 4, 16}) {
            JSONObject invalid = new JSONObject(base.toString())
                    .put("n", 1 << 15)
                    .put("r", badR)
                    .put("p", 1);
            assertThrows(SlotException.class, () -> Slot.fromJson(invalid));
        }

        // Invalid p: < 1 or > 4
        for (int badP : new int[]{0, 5, 16}) {
            JSONObject invalid = new JSONObject(base.toString())
                    .put("n", 1 << 15)
                    .put("r", 8)
                    .put("p", badP);
            assertThrows(SlotException.class, () -> Slot.fromJson(invalid));
        }
    }

    private PasswordSlot createInitializedPasswordSlot(char[] password) throws
            InvalidAlgorithmParameterException, NoSuchAlgorithmException,
            InvalidKeyException, NoSuchPaddingException,
            SlotException {
        SCryptParameters scryptParams = new SCryptParameters(
                CryptoUtils.CRYPTO_SCRYPT_N,
                CryptoUtils.CRYPTO_SCRYPT_r,
                CryptoUtils.CRYPTO_SCRYPT_p,
                new byte[CryptoUtils.CRYPTO_AEAD_KEY_SIZE]
        );
        PasswordSlot slot = new PasswordSlot();
        SecretKey key = slot.deriveKey(password, scryptParams);
        Cipher cipher = CryptoUtils.createEncryptCipher(key);
        slot.setKey(_masterKey, cipher);
        return slot;
    }
}
