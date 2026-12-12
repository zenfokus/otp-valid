package com.beemdevelopment.aegis.helpers;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Locale;

public class WebsiteTest {
    @Test
    public void opensTheHomePageInTheAppLanguage() {
        assertHome("", "en-US");
        assertHome("de/", "de-DE");
        assertHome("de/", "de-AT");
        assertHome("pt-br/", "pt-BR");
        assertHome("pt-br/", "pt-PT");
        assertHome("zh-cn/", "zh-CN");
        assertHome("zh-cn/", "zh-Hans-HK");
        assertHome("uk/", "uk-UA");
    }

    @Test
    public void fallsBackToEnglish() {
        assertHome("", "da-DK");
        assertHome("", "zh-TW");
        assertHome("", "zh-Hant-TW");
    }

    @Test
    public void opensTheHelpInEnglishOrGerman() {
        assertEquals("https://otp-valid.com/docs/", Website.getHelpUrl(Locale.forLanguageTag("en-US")));
        assertEquals("https://otp-valid.com/docs/", Website.getHelpUrl(Locale.forLanguageTag("fr-FR")));
        assertEquals("https://otp-valid.com/de/docs/", Website.getHelpUrl(Locale.forLanguageTag("de-DE")));
    }

    @Test
    public void opensThePrivacyPolicyInEnglishOrGerman() {
        assertEquals("https://otp-valid.com/privacy/", Website.getPrivacyUrl(Locale.forLanguageTag("en-US")));
        assertEquals("https://otp-valid.com/privacy/", Website.getPrivacyUrl(Locale.forLanguageTag("fr-FR")));
        assertEquals("https://otp-valid.com/de/privacy/", Website.getPrivacyUrl(Locale.forLanguageTag("de-DE")));
    }

    private static void assertHome(String path, String language) {
        assertEquals("https://otp-valid.com/" + path, Website.getHomeUrl(Locale.forLanguageTag(language)));
    }
}
