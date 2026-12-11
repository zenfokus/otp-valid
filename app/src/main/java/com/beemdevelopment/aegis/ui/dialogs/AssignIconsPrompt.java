package com.beemdevelopment.aegis.ui.dialogs;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.icons.IconAutoAssign;
import com.beemdevelopment.aegis.icons.IconPack;
import com.beemdevelopment.aegis.vault.VaultEntry;

import java.util.Collection;
import java.util.List;

/**
 * OTP Valid: asks before giving the accounts the icons that match their issuer exactly.
 * Nothing is asked when no account has a match.
 */
public final class AssignIconsPrompt {
    private AssignIconsPrompt() {

    }

    /**
     * @param onAssigned called after icons were assigned, to save the vault
     * @param onDone called when the prompt is done, whatever the answer, or right away without a match
     * @return whether there was a match to ask about
     */
    public static boolean show(@NonNull Context context, @NonNull List<IconPack> packs, @NonNull Collection<VaultEntry> entries,
                            @NonNull Runnable onAssigned, @Nullable Runnable onDone) {
        int count = IconAutoAssign.countMatches(packs, entries);
        if (count == 0) {
            run(onDone);
            return false;
        }

        new OptionsBottomSheet(context)
                .setTitle(context.getResources().getQuantityString(R.plurals.assign_icons_prompt_title, count, count))
                .addOption(R.drawable.ic_outline_check_24, R.string.assign_icons_prompt_assign, () -> {
                    if (IconAutoAssign.assign(packs, entries) > 0) {
                        onAssigned.run();
                    }
                    run(onDone);
                })
                .addExtraOption(0, R.string.icon_pack_offer_not_now, () -> run(onDone))
                .setOnCancel(() -> run(onDone))
                .show();
        return true;
    }

    private static void run(@Nullable Runnable action) {
        if (action != null) {
            action.run();
        }
    }
}
