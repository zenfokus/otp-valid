package com.beemdevelopment.aegis.updater;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * OTP Valid: compares version names like "1.0.0" or tags like "v1.0.1".
 */
public final class Versions {
    private Versions() {

    }

    /**
     * @return the version without a leading "v" and without a suffix like "-beta", or null if it is
     * not made of numbers separated by dots
     */
    @Nullable
    static int[] parse(@Nullable String version) {
        if (version == null) {
            return null;
        }
        String value = version.trim();
        if (value.startsWith("v") || value.startsWith("V")) {
            value = value.substring(1);
        }
        int suffix = indexOfAny(value, '-', '+', ' ');
        if (suffix >= 0) {
            value = value.substring(0, suffix);
        }
        if (value.isEmpty()) {
            return null;
        }

        String[] parts = value.split("\\.", -1);
        int[] numbers = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            if (part.isEmpty() || part.length() > 9) {
                return null;
            }
            for (int j = 0; j < part.length(); j++) {
                if (part.charAt(j) < '0' || part.charAt(j) > '9') {
                    return null;
                }
            }
            numbers[i] = Integer.parseInt(part);
        }
        return numbers;
    }

    private static int indexOfAny(String value, char... chars) {
        int result = -1;
        for (char c : chars) {
            int i = value.indexOf(c);
            if (i >= 0 && (result < 0 || i < result)) {
                result = i;
            }
        }
        return result;
    }

    /**
     * Compares two versions part by part. Missing parts count as 0, so "1.0" equals "1.0.0".
     */
    static int compare(@NonNull int[] a, @NonNull int[] b) {
        int length = Math.max(a.length, b.length);
        for (int i = 0; i < length; i++) {
            int x = i < a.length ? a[i] : 0;
            int y = i < b.length ? b[i] : 0;
            if (x != y) {
                return x < y ? -1 : 1;
            }
        }
        return 0;
    }

    /**
     * @return whether the offered version is newer than the installed one. Unreadable versions are never newer.
     */
    public static boolean isNewer(@Nullable String offered, @Nullable String installed) {
        int[] a = parse(offered);
        int[] b = parse(installed);
        return a != null && b != null && compare(a, b) > 0;
    }
}
