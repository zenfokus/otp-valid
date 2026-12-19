package com.beemdevelopment.aegis.vault.slots;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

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
}
