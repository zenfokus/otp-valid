package com.beemdevelopment.aegis.icons;

import androidx.annotation.Nullable;

import com.beemdevelopment.aegis.util.IOUtils;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.beemdevelopment.aegis.vault.VaultEntryIcon;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * Gives entries without an icon the one icon from the installed icon packs that
 * clearly belongs to their issuer. Entries that already have an icon are never touched.
 */
public final class IconAutoAssign {
    private IconAutoAssign() {

    }

    static String normalize(@Nullable String value) {
        if (value == null) {
            return "";
        }

        StringBuilder builder = new StringBuilder();
        for (char c : value.toLowerCase(Locale.ROOT).toCharArray()) {
            if (Character.isLetterOrDigit(c)) {
                builder.append(c);
            }
        }
        return builder.toString();
    }

    /**
     * Returns the only icon across all packs whose issuer is the given issuer,
     * or null if there is none or more than one.
     */
    @Nullable
    public static IconPack.Icon findIcon(List<IconPack> packs, @Nullable String issuer) {
        String key = normalize(issuer);
        if (key.isEmpty()) {
            return null;
        }

        IconPack.Icon found = null;
        for (IconPack pack : packs) {
            for (IconPack.Icon icon : pack.getIcons()) {
                if (icon.hasIssuer(key)) {
                    if (found != null) {
                        return null;
                    }
                    found = icon;
                }
            }
        }
        return found;
    }

    /**
     * Returns how many of the entries without an icon have exactly one matching icon.
     */
    public static int countMatches(List<IconPack> packs, Collection<VaultEntry> entries) {
        if (packs.isEmpty()) {
            return 0;
        }

        int count = 0;
        for (VaultEntry entry : entries) {
            if (!entry.hasIcon() && findIcon(packs, entry.getIssuer()) != null) {
                count++;
            }
        }
        return count;
    }

    /**
     * Assigns icons to the entries that have none and returns how many got one.
     */
    public static int assign(List<IconPack> packs, Collection<VaultEntry> entries) {
        if (packs.isEmpty()) {
            return 0;
        }

        int count = 0;
        for (VaultEntry entry : entries) {
            if (entry.hasIcon()) {
                continue;
            }

            IconPack.Icon icon = findIcon(packs, entry.getIssuer());
            File file = icon != null ? icon.getFile() : null;
            if (file == null) {
                continue;
            }

            try (FileInputStream inStream = new FileInputStream(file)) {
                entry.setIcon(new VaultEntryIcon(IOUtils.readFile(inStream), icon.getIconType()));
                count++;
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
        return count;
    }
}
