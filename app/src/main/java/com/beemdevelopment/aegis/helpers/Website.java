package com.beemdevelopment.aegis.helpers;

import androidx.annotation.NonNull;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * OTP Valid: the addresses of the website. Pages that exist in the language of the app are
 * opened in that language, all others in English.
 */
public final class Website {
    public static final String HOST = "otp-valid.com";
    private static final String BASE = "https://" + HOST + "/";

    // English is at the root of the website
    private static final Set<String> HOME_LANGUAGES = new HashSet<>(Arrays.asList(
            "de", "es", "fr", "it", "ja", "ko", "nl", "pl", "pt-br", "ru", "tr", "uk", "zh-cn"));
    // the help and the privacy policy
    private static final Set<String> DOCS_LANGUAGES = new HashSet<>(Arrays.asList("de"));

    private Website() {

    }

    @NonNull
    public static String getHomeUrl(@NonNull Locale locale) {
        return BASE + getPrefix(locale, HOME_LANGUAGES);
    }

    @NonNull
    public static String getHelpUrl(@NonNull Locale locale) {
        return BASE + getPrefix(locale, DOCS_LANGUAGES) + "docs/";
    }

    @NonNull
    public static String getPrivacyUrl(@NonNull Locale locale) {
        return BASE + getPrefix(locale, DOCS_LANGUAGES) + "privacy/";
    }

    private static String getPrefix(Locale locale, Set<String> available) {
        String code = getCode(locale);
        return available.contains(code) ? code + "/" : "";
    }

    private static String getCode(Locale locale) {
        String language = locale.getLanguage();
        switch (language) {
            case "pt":
                return "pt-br";
            case "zh":
                // the website only has Simplified Chinese
                boolean traditional = locale.getScript().equals("Hant")
                        || (locale.getScript().isEmpty() && Arrays.asList("TW", "HK", "MO").contains(locale.getCountry()));
                return traditional ? "zh-tw" : "zh-cn";
            default:
                return language;
        }
    }
}
