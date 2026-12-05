// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.main;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import io.github.muntashirakon.AppManager.misc.AdvancedSearchView;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.utils.CrossScriptSearch;

/** #31: an opt-in search that reads app names across the Cyrillic and Latin alphabets. */
@RunWith(RobolectricTestRunner.class)
public class MainListCrossScriptSearchTest {
    private static final int CONTAINS = AdvancedSearchView.SEARCH_TYPE_CONTAINS;

    @After
    public void tearDown() {
        Prefs.MainPage.setSearchAcrossScripts(false);
    }

    @Test
    public void itIsOffUntilTurnedOn() {
        assertFalse(Prefs.MainPage.searchAcrossScripts());
        Prefs.MainPage.setSearchAcrossScripts(true);
        assertTrue(Prefs.MainPage.searchAcrossScripts());
    }

    @Test
    public void namesAreFoundTypedInTheOtherAlphabet() {
        // Cyrillic typed for Latin names, by how they sound
        assertTrue(finds("телеграм", "Telegram", "org.telegram.messenger"));
        assertTrue(finds("апп", "AppManagerNG", "io.github.muntashirakon.AppManager"));
        assertTrue(finds("шазам", "Shazam", "com.shazam.android"));
        assertTrue(finds("яндекс", "Yandex Browser", "com.yandex.browser"));
        // And Latin typed for Cyrillic names
        assertTrue(finds("sber", "СберБанк", "ru.sberbankmobile"));
        assertTrue(finds("gosuslugi", "Госуслуги", "ru.rostel"));
        assertTrue(finds("yandex", "Яндекс Карты", "ru.yandex.yandexmaps"));
        // Ukrainian letters too
        assertTrue(finds("ukrzaliz", "Укрзалізниця", "ua.gov.uz"));

        assertFalse(finds("телеграм", "Signal", "org.thoughtcrime.securesms"));
        assertFalse(finds("sber", "Госуслуги", "ru.rostel"));
    }

    @Test
    public void lookAlikeLettersFromTheWrongLayoutStillMatch() {
        // A Cyrillic р and а typed in "paypal" read as p and a
        assertTrue(finds("рaypаl", "PayPal", "com.paypal.android.p2pmobile"));
        // A Cyrillic х, which sounds like h, still looks like x
        assertTrue(finds("хbox", "Xbox", "com.microsoft.xboxone.smartglass"));
        // Latin c and e typed into a Cyrillic name
        assertTrue(finds("cбeр", "СберБанк", "ru.sberbankmobile"));
        assertFalse(finds("хbox", "Steam", "com.valvesoftware.android.steam.community"));
    }

    @Test
    public void searchStaysAsItWasWhileItIsOff() {
        ApplicationItem telegram = item("Telegram", "org.telegram.messenger");
        assertFalse(MainViewModel.matchesQuery(telegram, "телеграм", CONTAINS, null));
        // Plain matches are the same either way
        assertTrue(MainViewModel.matchesQuery(telegram, "tele", CONTAINS, null));
        assertTrue(MainViewModel.matchesQuery(telegram, "tele", CONTAINS, CrossScriptSearch.forms("tele")));
    }

    @Test
    public void everyCyrillicLetterIsSpelledOut() {
        String[] forms = CrossScriptSearch.forms("Щука ЖЁЛТАЯ іїєґў");
        assertArrayEquals(new String[]{"щука жёлтая іїєґў", "shchuka zheltaya iyiyegu",
                "щyкa жёлтaя iїєґў"}, forms);
    }

    private static boolean finds(String query, String label, String packageName) {
        String normalized = MainViewModel.normalizeSearchQuery(query, CONTAINS);
        return MainViewModel.matchesQuery(item(label, packageName), normalized, CONTAINS,
                CrossScriptSearch.forms(normalized));
    }

    private static ApplicationItem item(String label, String packageName) {
        ApplicationItem item = new ApplicationItem();
        item.label = label;
        item.packageName = packageName;
        return item;
    }
}
