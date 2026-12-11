package com.beemdevelopment.aegis.helpers;

import android.app.LocaleManager;
import android.content.Context;
import android.os.Build;
import android.os.LocaleList;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.R;

import java.util.Locale;

/**
 * Keeps the app language in one place. On Android 13 and newer the system's per-app
 * language setting is the source of truth, so the choice in OTP Valid and the one in
 * the system settings are always the same. Older versions use the app preference.
 */
public final class AppLanguage {
    public static final String SYSTEM = "system";

    private AppLanguage() {

    }

    /**
     * Returns the locale the activity should apply itself, or null if the system already
     * applies the right one.
     */
    public static Locale localeToApply(@NonNull Context context, @NonNull Preferences prefs) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            migrate(context, prefs);
            return null;
        }
        return prefs.getLocale();
    }

    /**
     * Returns the chosen language as one of the values of R.array.pref_lang_values.
     */
    @NonNull
    public static String get(@NonNull Context context, @NonNull Preferences prefs) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            LocaleList locales = getManager(context).getApplicationLocales();
            if (locales.isEmpty()) {
                return SYSTEM;
            }
            return findValue(context, locales.get(0));
        }
        return prefs.getLanguage();
    }

    public static void set(@NonNull Context context, @NonNull Preferences prefs, @NonNull String value) {
        prefs.setLanguage(value);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setManagerLocale(context, value);
        }
    }

    /**
     * Whether the system recreates the activities itself after a call to set.
     */
    public static boolean systemAppliesChange() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU;
    }

    @NonNull
    public static Locale toLocale(@NonNull String value) {
        String[] parts = value.split("_");
        if (parts.length == 1) {
            return new Locale(parts[0]);
        }
        return new Locale(parts[0], parts[1]);
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private static void migrate(Context context, Preferences prefs) {
        if (prefs.isLanguageSynced()) {
            return;
        }
        String value = prefs.getLanguage();
        if (!value.equals(SYSTEM) && getManager(context).getApplicationLocales().isEmpty()) {
            setManagerLocale(context, value);
        }
        prefs.setLanguageSynced(true);
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private static void setManagerLocale(Context context, String value) {
        LocaleList locales = value.equals(SYSTEM)
                ? LocaleList.getEmptyLocaleList()
                : new LocaleList(toLocale(value));
        getManager(context).setApplicationLocales(locales);
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private static LocaleManager getManager(Context context) {
        return context.getSystemService(LocaleManager.class);
    }

    private static String findValue(Context context, Locale locale) {
        String language = new Locale(locale.getLanguage()).getLanguage();
        String[] values = context.getResources().getStringArray(R.array.pref_lang_values);

        String languageOnly = null;
        for (String value : values) {
            if (value.equals(SYSTEM)) {
                continue;
            }
            Locale candidate = toLocale(value);
            if (!new Locale(candidate.getLanguage()).getLanguage().equals(language)) {
                continue;
            }
            if (candidate.getCountry().isEmpty()) {
                if (languageOnly == null) {
                    languageOnly = value;
                }
            } else if (candidate.getCountry().equals(locale.getCountry())) {
                return value;
            }
        }

        if (languageOnly != null) {
            return languageOnly;
        }
        // Fall back to the first variant of the language, e.g. pt_PT for "pt"
        for (String value : values) {
            if (!value.equals(SYSTEM) && new Locale(toLocale(value).getLanguage()).getLanguage().equals(language)) {
                return value;
            }
        }
        return SYSTEM;
    }
}
