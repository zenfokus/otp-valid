package com.beemdevelopment.aegis.vault.slots;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Arrays;

public final class RecoveryUnlockHelper {
    private RecoveryUnlockHelper() {
    }

    /**
     * Reports whether unlocking with the given slot requires setting a new regular password.
     */
    public static boolean requiresPasswordReset(@Nullable Slot unlockedSlot) {
        return unlockedSlot instanceof PasswordSlot && ((PasswordSlot) unlockedSlot).isRecovery();
    }

    /**
     * Replaces all regular password slots in {@code slots} with {@code newSlot},
     * leaving recovery, backup, and biometric slots untouched.
     */
    public static void replaceRegularPasswordSlots(@NonNull SlotList slots, @NonNull PasswordSlot newSlot) {
        for (PasswordSlot regularSlot : slots.findRegularPasswordSlots()) {
            slots.remove(regularSlot);
        }
        slots.add(newSlot);
    }

    /**
     * Normalizes a user-entered recovery passphrase to match the canonical
     * {@code word-word-...} format: trims leading/trailing separators, lowercases,
     * and collapses whitespace or separator runs ({@code -}, {@code _}) to {@code '-'}.
     */
    @NonNull
    public static char[] normalizeRecoveryInput(@Nullable char[] input) {
        if (input == null || input.length == 0) {
            return new char[0];
        }

        char[] buf = new char[input.length];
        int len = 0;
        boolean pendingSeparator = false;

        for (char c : input) {
            if (Character.isWhitespace(c) || c == '-' || c == '_') {
                if (len > 0) {
                    pendingSeparator = true;
                }
            } else {
                if (pendingSeparator) {
                    buf[len++] = '-';
                    pendingSeparator = false;
                }
                buf[len++] = Character.toLowerCase(c);
            }
        }

        char[] result = Arrays.copyOf(buf, len);
        Arrays.fill(buf, '\0');
        return result;
    }
}
