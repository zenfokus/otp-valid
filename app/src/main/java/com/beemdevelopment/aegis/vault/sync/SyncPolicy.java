package com.beemdevelopment.aegis.vault.sync;

import androidx.annotation.Nullable;

import com.beemdevelopment.aegis.crypto.CryptoUtils;
import com.beemdevelopment.aegis.crypto.SCryptParameters;
import com.beemdevelopment.aegis.vault.VaultFileCredentials;
import com.beemdevelopment.aegis.vault.slots.PasswordSlot;
import com.beemdevelopment.aegis.vault.slots.SlotList;
import com.nulabinc.zxcvbn.Strength;
import com.nulabinc.zxcvbn.Zxcvbn;

import java.util.List;

/**
 * Gate policy deciding whether cloud sync may be enabled or used for a vault.
 */
public class SyncPolicy {
    public static final int MAX_PASSWORD_SLOTS = 16;
    public static final int MIN_ZXCVBN_SCORE = 3;
    public static final int MIN_SCRYPT_N = CryptoUtils.CRYPTO_SCRYPT_N_NEW;
    private static final int MAX_PASSWORD_LENGTH = 64;

    public enum Status {
        OK,
        VAULT_NOT_ENCRYPTED,
        NO_PASSWORD_SLOT,
        TOO_MANY_PASSWORD_SLOTS,
        SLOT_KDF_TOO_WEAK,
        PASSWORD_EMPTY,
        PASSWORD_TOO_WEAK,
        BACKUP_PASSWORD_REQUIRED,
        BACKUP_PASSWORD_TOO_WEAK;

        public boolean isAllowed() {
            return this == OK;
        }
    }

    private final Zxcvbn _zxcvbn;

    public SyncPolicy() {
        _zxcvbn = new Zxcvbn();
    }

    /**
     * Checks whether the vault's encryption state and all password slots meet sync requirements.
     */
    public Status checkVault(boolean encryptionEnabled, @Nullable VaultFileCredentials creds) {
        if (!encryptionEnabled || creds == null) {
            return Status.VAULT_NOT_ENCRYPTED;
        }

        return checkSlots(creds.getSlots());
    }

    public Status checkSlots(SlotList slots) {
        List<PasswordSlot> passwordSlots = slots.findAll(PasswordSlot.class);
        if (passwordSlots.size() > MAX_PASSWORD_SLOTS) { return Status.TOO_MANY_PASSWORD_SLOTS; }
        if (passwordSlots.isEmpty()) {
            return Status.NO_PASSWORD_SLOT;
        }

        for (PasswordSlot slot : passwordSlots) {
            SCryptParameters params = slot.getScryptParameters();
            if (params == null || params.getN() < MIN_SCRYPT_N) {
                return Status.SLOT_KDF_TOO_WEAK;
            }
        }

        return Status.OK;
    }

    /**
     * Checks whether a password or generated passphrase satisfies the minimum strength requirement.
     */
    public Status checkPassword(@Nullable char[] password, boolean isGeneratedPassphrase) {
        if (password == null || password.length == 0) {
            return Status.PASSWORD_EMPTY;
        }
        if (isGeneratedPassphrase) {
            return Status.OK;
        }
        return measureScore(password) >= MIN_ZXCVBN_SCORE
                ? Status.OK
                : Status.PASSWORD_TOO_WEAK;
    }

    /**
     * Evaluates all preconditions for activating sync: encrypted vault, KDF strength,
     * primary password strength, and backup password strength if backup slots exist.
     */
    public Status evaluateForActivation(
            boolean encryptionEnabled,
            @Nullable VaultFileCredentials creds,
            @Nullable char[] password,
            boolean isGeneratedPassphrase,
            @Nullable char[] backupPassword,
            boolean isBackupGeneratedPassphrase
    ) {
        Status vaultStatus = checkVault(encryptionEnabled, creds);
        if (!vaultStatus.isAllowed()) {
            return vaultStatus;
        }

        Status passwordStatus = checkPassword(password, isGeneratedPassphrase);
        if (!passwordStatus.isAllowed()) {
            return passwordStatus;
        }

        if (!creds.getSlots().findBackupPasswordSlots().isEmpty()) {
            if (backupPassword == null || backupPassword.length == 0) {
                return Status.BACKUP_PASSWORD_REQUIRED;
            }
            if (!checkPassword(backupPassword, isBackupGeneratedPassphrase).isAllowed()) {
                return Status.BACKUP_PASSWORD_TOO_WEAK;
            }
        }

        return Status.OK;
    }

    public int measureScore(@Nullable char[] password) {
        if (password == null || password.length == 0) {
            return 0;
        }
        int len = Math.min(password.length, MAX_PASSWORD_LENGTH);
        Strength strength = _zxcvbn.measure(new CharArraySequence(password, 0, len));
        int score = strength.getScore();
        strength.wipe();
        return score;
    }

    private static final class CharArraySequence implements CharSequence {
        private final char[] _chars;
        private final int _offset;
        private final int _length;

        CharArraySequence(char[] chars, int offset, int length) {
            _chars = chars;
            _offset = offset;
            _length = length;
        }

        @Override
        public int length() {
            return _length;
        }

        @Override
        public char charAt(int index) {
            if (index < 0 || index >= _length) {
                throw new IndexOutOfBoundsException("Index: " + index);
            }
            return _chars[_offset + index];
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            if (start < 0 || end < start || end > _length) {
                throw new IndexOutOfBoundsException();
            }
            return new CharArraySequence(_chars, _offset + start, end - start);
        }

        @Override
        public String toString() {
            return new String(_chars, _offset, _length);
        }
    }
}
