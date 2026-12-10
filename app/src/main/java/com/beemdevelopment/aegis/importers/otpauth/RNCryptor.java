package com.beemdevelopment.aegis.importers.otpauth;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Decryption of password based RNCryptor v3 messages, as used by OTP Auth.
 *
 * Layout: version (0x03), options (0x01), 8 byte encryption salt, 8 byte HMAC salt,
 * 16 byte IV, AES-256-CBC ciphertext (PKCS#7), 32 byte HMAC-SHA256 over everything before it.
 * Both keys are PBKDF2-HMAC-SHA1 with 10000 iterations over the UTF-8 password.
 */
public final class RNCryptor {
    private static final int HEADER_SIZE = 2 + 8 + 8 + 16;
    private static final int HMAC_SIZE = 32;
    private static final int ITERATIONS = 10000;
    private static final int KEY_SIZE = 32;

    private RNCryptor() {

    }

    public static byte[] decrypt(byte[] message, char[] password) throws RNCryptorException {
        if (message.length < HEADER_SIZE + 16 + HMAC_SIZE || message[0] != 3 || message[1] != 1) {
            throw new RNCryptorException("Unsupported encrypted data format");
        }

        byte[] encSalt = Arrays.copyOfRange(message, 2, 10);
        byte[] hmacSalt = Arrays.copyOfRange(message, 10, 18);
        byte[] iv = Arrays.copyOfRange(message, 18, 34);
        int hmacStart = message.length - HMAC_SIZE;

        byte[] passwordBytes = new String(password).getBytes(StandardCharsets.UTF_8);
        try {
            byte[] hmacKey = pbkdf2Sha1(passwordBytes, hmacSalt, ITERATIONS, KEY_SIZE);
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hmacKey, "HmacSHA256"));
            mac.update(message, 0, hmacStart);
            byte[] expected = mac.doFinal();
            byte[] actual = Arrays.copyOfRange(message, hmacStart, message.length);
            if (!MessageDigest.isEqual(expected, actual)) {
                throw new RNCryptorException("Wrong password or damaged file");
            }

            byte[] encKey = pbkdf2Sha1(passwordBytes, encSalt, ITERATIONS, KEY_SIZE);
            Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(encKey, "AES"), new IvParameterSpec(iv));
            return cipher.doFinal(message, HEADER_SIZE, hmacStart - HEADER_SIZE);
        } catch (GeneralSecurityException e) {
            throw new RNCryptorException("Wrong password or damaged file", e);
        } finally {
            Arrays.fill(passwordBytes, (byte) 0);
        }
    }

    /**
     * PBKDF2 with HMAC-SHA1 over raw bytes. Implemented here because the platform
     * implementations differ in how they turn a char[] password into bytes.
     */
    static byte[] pbkdf2Sha1(byte[] password, byte[] salt, int iterations, int length) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA1");
        // SecretKeySpec rejects an empty key. HMAC pads short keys with zero bytes,
        // so a single zero byte is equivalent to an empty password.
        mac.init(new SecretKeySpec(password.length == 0 ? new byte[1] : password, "HmacSHA1"));

        int hashLength = mac.getMacLength();
        int blocks = (length + hashLength - 1) / hashLength;
        byte[] result = new byte[blocks * hashLength];
        for (int block = 1; block <= blocks; block++) {
            mac.update(salt);
            mac.update(new byte[]{(byte) (block >>> 24), (byte) (block >>> 16), (byte) (block >>> 8), (byte) block});
            byte[] u = mac.doFinal();
            byte[] t = u.clone();
            for (int i = 1; i < iterations; i++) {
                u = mac.doFinal(u);
                for (int j = 0; j < t.length; j++) {
                    t[j] ^= u[j];
                }
            }
            System.arraycopy(t, 0, result, (block - 1) * hashLength, hashLength);
        }
        return Arrays.copyOf(result, length);
    }

    public static class RNCryptorException extends Exception {
        public RNCryptorException(String message) {
            super(message);
        }

        public RNCryptorException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
