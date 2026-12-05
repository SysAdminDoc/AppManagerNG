// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.scanner;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Locale;

/** Issue 31: the Exodus report opens in the app's language when Exodus has that language. */
public class TrackerInfoDialogTest {
    @Test
    public void reportUrlUsesTheAppLanguage() {
        assertEquals("https://reports.exodus-privacy.eu.org/ru/reports/com.example.app/latest/",
                TrackerInfoDialog.getExodusReportUrl(Locale.forLanguageTag("ru-RU"), "com.example.app"));
        assertEquals("https://reports.exodus-privacy.eu.org/en/reports/com.example.app/latest/",
                TrackerInfoDialog.getExodusReportUrl(Locale.forLanguageTag("ko"), "com.example.app"));
    }

    @Test
    public void everySupportedLanguageMapsToItself() {
        for (String code : new String[]{"cs", "de", "el", "en", "es", "et", "fr", "id", "it", "ja", "nl", "no", "pl",
                "pt", "ro", "ru", "sv", "tr", "uk"}) {
            assertEquals(code, TrackerInfoDialog.getExodusLanguage(Locale.forLanguageTag(code)));
        }
    }

    @Test
    public void regionalAndLegacyCodesMapToTheExodusCode() {
        assertEquals("no", TrackerInfoDialog.getExodusLanguage(Locale.forLanguageTag("nb")));
        assertEquals("no", TrackerInfoDialog.getExodusLanguage(Locale.forLanguageTag("nb-NO")));
        assertEquals("pt-br", TrackerInfoDialog.getExodusLanguage(Locale.forLanguageTag("pt-BR")));
        assertEquals("pt", TrackerInfoDialog.getExodusLanguage(Locale.forLanguageTag("pt-PT")));
        assertEquals("zh-hans", TrackerInfoDialog.getExodusLanguage(Locale.forLanguageTag("zh")));
        assertEquals("zh-hans", TrackerInfoDialog.getExodusLanguage(Locale.forLanguageTag("zh-CN")));
        assertEquals("zh-hans", TrackerInfoDialog.getExodusLanguage(Locale.forLanguageTag("zh-Hans")));
        assertEquals("zh-hans", TrackerInfoDialog.getExodusLanguage(Locale.forLanguageTag("zh-Hans-HK")));
        assertEquals("de", TrackerInfoDialog.getExodusLanguage(Locale.forLanguageTag("de-AT")));
        // Android before 14 reports Indonesian as "in"
        assertEquals("id", TrackerInfoDialog.getExodusLanguage(new Locale("in", "ID")));
    }

    @Test
    public void unsupportedLanguagesFallBackToEnglish() {
        assertEquals("en", TrackerInfoDialog.getExodusLanguage(Locale.forLanguageTag("zh-TW")));
        assertEquals("en", TrackerInfoDialog.getExodusLanguage(Locale.forLanguageTag("zh-Hant")));
        assertEquals("en", TrackerInfoDialog.getExodusLanguage(Locale.forLanguageTag("ar")));
        assertEquals("en", TrackerInfoDialog.getExodusLanguage(Locale.forLanguageTag("fa-IR")));
        assertEquals("en", TrackerInfoDialog.getExodusLanguage(Locale.ROOT));
    }
}
