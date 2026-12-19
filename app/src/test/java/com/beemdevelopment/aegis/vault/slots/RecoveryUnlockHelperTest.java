package com.beemdevelopment.aegis.vault.slots;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.beemdevelopment.aegis.crypto.CryptoUtils;
import com.beemdevelopment.aegis.crypto.MasterKey;
import com.beemdevelopment.aegis.crypto.SCryptParameters;
import com.beemdevelopment.aegis.ui.tasks.PasswordSlotDecryptTask;

import org.junit.Before;
import org.junit.Test;

import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;

public class RecoveryUnlockHelperTest {
    private MasterKey _masterKey;

    @Before
    public void init() {
        _masterKey = MasterKey.generate();
    }

    @Test
    public void testRequiresPasswordReset() {
        PasswordSlot regularSlot = new PasswordSlot();
        PasswordSlot backupSlot = new PasswordSlot();
        backupSlot.setIsBackup(true);
        PasswordSlot recoverySlot = new PasswordSlot();
        recoverySlot.setIsRecovery(true);
        BiometricSlot biometricSlot = new BiometricSlot();

        assertFalse(RecoveryUnlockHelper.requiresPasswordReset(null));
        assertFalse(RecoveryUnlockHelper.requiresPasswordReset(regularSlot));
        assertFalse(RecoveryUnlockHelper.requiresPasswordReset(backupSlot));
        assertFalse(RecoveryUnlockHelper.requiresPasswordReset(biometricSlot));
        assertTrue(RecoveryUnlockHelper.requiresPasswordReset(recoverySlot));
    }

    @Test
    public void testReplaceRegularPasswordSlotsPreservesRecoveryBackupAndBiometrics() throws SlotException {
        PasswordSlot oldRegularSlot = createPasswordSlot("old-password".toCharArray(), false, false);
        PasswordSlot oldRegularSlot2 = createPasswordSlot("old-password-2".toCharArray(), false, false);
        PasswordSlot backupSlot = createPasswordSlot("backup-password".toCharArray(), true, false);
        PasswordSlot recoverySlot = createPasswordSlot("recovery-passphrase".toCharArray(), false, true);
        BiometricSlot biometricSlot = new BiometricSlot();

        SlotList slots = new SlotList();
        slots.add(oldRegularSlot);
        slots.add(oldRegularSlot2);
        slots.add(backupSlot);
        slots.add(recoverySlot);
        slots.add(biometricSlot);

        PasswordSlot newRegularSlot = createPasswordSlot("new-password".toCharArray(), false, false);
        RecoveryUnlockHelper.replaceRegularPasswordSlots(slots, newRegularSlot);

        List<PasswordSlot> passwordSlots = slots.findAll(PasswordSlot.class);

        PasswordSlotDecryptTask.Result newResult = PasswordSlotDecryptTask.decrypt(passwordSlots, "new-password".toCharArray());
        assertNotNull(newResult);
        assertArrayEquals(_masterKey.getBytes(), newResult.getKey().getBytes());

        assertNull(PasswordSlotDecryptTask.decrypt(passwordSlots, "old-password".toCharArray()));
        assertNull(PasswordSlotDecryptTask.decrypt(passwordSlots, "old-password-2".toCharArray()));

        PasswordSlotDecryptTask.Result recoveryResult = PasswordSlotDecryptTask.decrypt(passwordSlots, "recovery-passphrase".toCharArray());
        assertNotNull(recoveryResult);
        assertArrayEquals(_masterKey.getBytes(), recoveryResult.getKey().getBytes());
        assertTrue(recoveryResult.getSlot() instanceof PasswordSlot);
        assertTrue(((PasswordSlot) recoveryResult.getSlot()).isRecovery());

        PasswordSlotDecryptTask.Result backupResult = PasswordSlotDecryptTask.decrypt(passwordSlots, "backup-password".toCharArray());
        assertNotNull(backupResult);
        assertArrayEquals(_masterKey.getBytes(), backupResult.getKey().getBytes());
        assertTrue(backupResult.getSlot() instanceof PasswordSlot);
        assertTrue(((PasswordSlot) backupResult.getSlot()).isBackup());

        List<BiometricSlot> bioSlots = slots.findAll(BiometricSlot.class);
        assertEquals(1, bioSlots.size());
        assertEquals(biometricSlot.getUUID(), bioSlots.get(0).getUUID());

        assertEquals(1, slots.findRegularPasswordSlots().size());
        assertEquals(newRegularSlot.getUUID(), slots.findRegularPasswordSlots().get(0).getUUID());
        assertEquals(1, slots.findRecoverySlots().size());
        assertEquals(1, slots.findBackupPasswordSlots().size());
    }

    @Test
    public void testNormalizeRecoveryInput() {
        assertArrayEquals(new char[0], RecoveryUnlockHelper.normalizeRecoveryInput(null));
        assertArrayEquals(new char[0], RecoveryUnlockHelper.normalizeRecoveryInput(new char[0]));
        assertArrayEquals(new char[0], RecoveryUnlockHelper.normalizeRecoveryInput("   ---  ".toCharArray()));

        assertArrayEquals(
                "apple-banana-cherry".toCharArray(),
                RecoveryUnlockHelper.normalizeRecoveryInput("  Apple   Banana  CHERRY  ".toCharArray())
        );
        assertArrayEquals(
                "apple-banana-cherry".toCharArray(),
                RecoveryUnlockHelper.normalizeRecoveryInput("apple-banana-cherry".toCharArray())
        );
        assertArrayEquals(
                "apple-banana-cherry".toCharArray(),
                RecoveryUnlockHelper.normalizeRecoveryInput("--Apple-- _Banana_\tCherry\n".toCharArray())
        );
    }

    private PasswordSlot createPasswordSlot(char[] password, boolean isBackup, boolean isRecovery) throws SlotException {
        SCryptParameters params = new SCryptParameters(
                CryptoUtils.CRYPTO_SCRYPT_N,
                CryptoUtils.CRYPTO_SCRYPT_r,
                CryptoUtils.CRYPTO_SCRYPT_p,
                CryptoUtils.generateSalt()
        );
        PasswordSlot slot = new PasswordSlot();
        slot.setIsBackup(isBackup);
        slot.setIsRecovery(isRecovery);
        SecretKey key = slot.deriveKey(password, params);
        Cipher cipher = Slot.createEncryptCipher(key);
        slot.setKey(_masterKey, cipher);
        return slot;
    }
}
