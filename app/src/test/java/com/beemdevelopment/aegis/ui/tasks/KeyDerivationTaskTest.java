package com.beemdevelopment.aegis.ui.tasks;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.beemdevelopment.aegis.crypto.CryptoUtils;
import com.beemdevelopment.aegis.crypto.SCryptParameters;
import com.beemdevelopment.aegis.vault.slots.PasswordSlot;

import org.junit.Test;

import javax.crypto.SecretKey;

public class KeyDerivationTaskTest {
    @Test
    public void testDeriveKeyWipesPasswordOnSuccess() {
        char[] password = "my-secret-password".toCharArray();
        SCryptParameters params = new SCryptParameters(
                1 << 14,
                CryptoUtils.CRYPTO_SCRYPT_r,
                CryptoUtils.CRYPTO_SCRYPT_p,
                CryptoUtils.generateSalt()
        );
        PasswordSlot slot = new PasswordSlot();

        KeyDerivationTask.Result result = KeyDerivationTask.deriveKey(slot, password, params);

        assertNull(result.getError());
        assertNotNull(result.getKey());
        assertArrayEquals(new char[password.length], password);
    }

    @Test
    public void testDeriveKeyWipesPasswordAndReportsOom() {
        char[] password = "my-secret-password".toCharArray();
        SCryptParameters params = CryptoUtils.createNewSCryptParameters();
        PasswordSlot failingSlot = new PasswordSlot() {
            @Override
            public SecretKey deriveKey(char[] pw, SCryptParameters scryptParams) {
                throw new OutOfMemoryError("simulated OOM");
            }
        };

        KeyDerivationTask.Result result = KeyDerivationTask.deriveKey(failingSlot, password, params);

        assertNull(result.getKey());
        assertTrue(result.getError() instanceof OutOfMemoryError);
        assertArrayEquals(new char[password.length], password);
    }
}
