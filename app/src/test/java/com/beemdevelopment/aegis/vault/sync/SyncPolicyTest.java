package com.beemdevelopment.aegis.vault.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.beemdevelopment.aegis.crypto.CryptoUtils;
import com.beemdevelopment.aegis.crypto.MasterKey;
import com.beemdevelopment.aegis.crypto.SCryptParameters;
import com.beemdevelopment.aegis.vault.VaultFileCredentials;
import com.beemdevelopment.aegis.vault.slots.BiometricSlot;
import com.beemdevelopment.aegis.vault.slots.PasswordSlot;
import com.beemdevelopment.aegis.vault.slots.SlotException;
import com.beemdevelopment.aegis.vault.slots.SlotList;

import org.junit.Test;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;

public class SyncPolicyTest {
    private static final char[] STRONG_PASSWORD = "xK9#mP2$vL7@qR4!nT8&wZ3".toCharArray();
    private static final char[] WEAK_PASSWORD = "123456".toCharArray();

    private final SyncPolicy _policy = new SyncPolicy();

    @Test
    public void testUnencryptedVaultRejected() {
        VaultFileCredentials creds = createCredsWithPasswordSlot(CryptoUtils.CRYPTO_SCRYPT_N_NEW, false, false);
        assertEquals(SyncPolicy.Status.VAULT_NOT_ENCRYPTED, _policy.checkVault(false, creds));
        assertEquals(SyncPolicy.Status.VAULT_NOT_ENCRYPTED, _policy.checkVault(true, null));
        assertFalse(_policy.evaluateForActivation(false, creds, STRONG_PASSWORD, false, null, false).isAllowed());
    }

    @Test
    public void testNoPasswordSlotRejected() {
        SlotList slots = new SlotList();
        slots.add(new BiometricSlot());
        VaultFileCredentials creds = new VaultFileCredentials(MasterKey.generate(), slots);

        assertEquals(SyncPolicy.Status.NO_PASSWORD_SLOT, _policy.checkVault(true, creds));
    }

    @Test
    public void testWeakScryptNRejected() {
        VaultFileCredentials creds = createCredsWithPasswordSlot(CryptoUtils.CRYPTO_SCRYPT_N, false, false);
        assertEquals(SyncPolicy.Status.SLOT_KDF_TOO_WEAK, _policy.checkVault(true, creds));
        assertEquals(
                SyncPolicy.Status.SLOT_KDF_TOO_WEAK,
                _policy.evaluateForActivation(true, creds, STRONG_PASSWORD, false, null, false)
        );
    }

    @Test
    public void testStrongScryptNAccepted() {
        VaultFileCredentials creds = createCredsWithPasswordSlot(CryptoUtils.CRYPTO_SCRYPT_N_NEW, false, false);
        assertEquals(SyncPolicy.Status.OK, _policy.checkVault(true, creds));
    }

    @Test
    public void testWeakPasswordRejectedAndStrongAccepted() {
        assertEquals(SyncPolicy.Status.PASSWORD_EMPTY, _policy.checkPassword(null, false));
        assertEquals(SyncPolicy.Status.PASSWORD_EMPTY, _policy.checkPassword(new char[0], false));
        assertEquals(SyncPolicy.Status.PASSWORD_TOO_WEAK, _policy.checkPassword(WEAK_PASSWORD, false));
        assertEquals(SyncPolicy.Status.OK, _policy.checkPassword(STRONG_PASSWORD, false));
    }

    @Test
    public void testGeneratedPassphraseAccepted() {
        assertEquals(SyncPolicy.Status.OK, _policy.checkPassword("short".toCharArray(), true));
        assertEquals(SyncPolicy.Status.PASSWORD_EMPTY, _policy.checkPassword(new char[0], true));
    }

    @Test
    public void testBackupPasswordCheckedWhenBackupSlotPresent() {
        VaultFileCredentials creds = createCredsWithPasswordSlot(CryptoUtils.CRYPTO_SCRYPT_N_NEW, false, false);
        addPasswordSlot(creds, CryptoUtils.CRYPTO_SCRYPT_N_NEW, true, false);

        assertEquals(
                SyncPolicy.Status.BACKUP_PASSWORD_REQUIRED,
                _policy.evaluateForActivation(true, creds, STRONG_PASSWORD, false, null, false)
        );
        assertEquals(
                SyncPolicy.Status.BACKUP_PASSWORD_TOO_WEAK,
                _policy.evaluateForActivation(true, creds, STRONG_PASSWORD, false, WEAK_PASSWORD, false)
        );
        assertTrue(
                _policy.evaluateForActivation(true, creds, STRONG_PASSWORD, false, STRONG_PASSWORD, false).isAllowed()
        );
    }

    @Test
    public void testWeakRegularSlotRejectedEvenWithStrongBackupSlot() {
        VaultFileCredentials creds = createCredsWithPasswordSlot(CryptoUtils.CRYPTO_SCRYPT_N, false, false);
        addPasswordSlot(creds, CryptoUtils.CRYPTO_SCRYPT_N_NEW, true, false);

        assertEquals(SyncPolicy.Status.SLOT_KDF_TOO_WEAK, _policy.checkVault(true, creds));
    }

    @Test
    public void testWeakRecoverySlotRejected() {
        VaultFileCredentials creds = createCredsWithPasswordSlot(CryptoUtils.CRYPTO_SCRYPT_N_NEW, false, false);
        addPasswordSlot(creds, CryptoUtils.CRYPTO_SCRYPT_N, false, true);

        assertEquals(SyncPolicy.Status.SLOT_KDF_TOO_WEAK, _policy.checkVault(true, creds));
    }

    @Test
    public void testWeakBackupSlotRejected() {
        VaultFileCredentials creds = createCredsWithPasswordSlot(CryptoUtils.CRYPTO_SCRYPT_N_NEW, false, false);
        addPasswordSlot(creds, CryptoUtils.CRYPTO_SCRYPT_N, true, false);
        assertEquals(SyncPolicy.Status.SLOT_KDF_TOO_WEAK, _policy.checkSlots(creds.getSlots()));
    }

    @Test
    public void testRawAndBiometricSlotsNotPasswordSlots() {
        SlotList slots = new SlotList();
        slots.add(new com.beemdevelopment.aegis.vault.slots.RawSlot());
        slots.add(new BiometricSlot());
        assertEquals(SyncPolicy.Status.NO_PASSWORD_SLOT, _policy.checkSlots(slots));
        slots.add(new PasswordSlot());
        assertEquals(SyncPolicy.Status.SLOT_KDF_TOO_WEAK, _policy.checkSlots(slots));
    }

    @Test
    public void testAllStrongPasswordCategoriesAccepted() {
        VaultFileCredentials creds = createCredsWithPasswordSlot(CryptoUtils.CRYPTO_SCRYPT_N_NEW, false, false);
        addPasswordSlot(creds, CryptoUtils.CRYPTO_SCRYPT_N_NEW, true, false);
        addPasswordSlot(creds, CryptoUtils.CRYPTO_SCRYPT_N_NEW, false, true);
        creds.getSlots().add(new BiometricSlot());
        creds.getSlots().add(new com.beemdevelopment.aegis.vault.slots.RawSlot());
        assertEquals(SyncPolicy.Status.OK, _policy.checkSlots(creds.getSlots()));
    }

    private static VaultFileCredentials createCredsWithPasswordSlot(int n, boolean isBackup, boolean isRecovery) {
        VaultFileCredentials creds = new VaultFileCredentials(MasterKey.generate(), new SlotList());
        addPasswordSlot(creds, n, isBackup, isRecovery);
        return creds;
    }

    private static void addPasswordSlot(VaultFileCredentials creds, int n, boolean isBackup, boolean isRecovery) {
        try {
            PasswordSlot slot = new PasswordSlot();
            slot.setIsBackup(isBackup);
            slot.setIsRecovery(isRecovery);
            SCryptParameters params = new SCryptParameters(
                    n,
                    CryptoUtils.CRYPTO_SCRYPT_r,
                    CryptoUtils.CRYPTO_SCRYPT_p,
                    CryptoUtils.generateSalt()
            );
            SecretKey key = slot.deriveKey(STRONG_PASSWORD, params);
            Cipher cipher = CryptoUtils.createEncryptCipher(key);
            slot.setKey(creds.getKey(), cipher);
            creds.getSlots().add(slot);
        } catch (SlotException | java.security.GeneralSecurityException e) {
            throw new RuntimeException(e);
        }
    }
}
