// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class AppLocaleOptionsTest {
    @Test
    public void buildOptions_deduplicatesAndKeepsSystemDefaultFirst() {
        List<AppLocaleOptions.Option> options = AppLocaleOptions.buildOptions(new Locale[]{
                Locale.forLanguageTag("en-US"),
                Locale.forLanguageTag("en-US"),
                Locale.forLanguageTag("fr-FR"),
                Locale.ROOT
        }, Locale.US, "System default");

        assertEquals(AppLocaleOptions.SYSTEM_DEFAULT_LANGUAGE_TAG, options.get(0).languageTag);
        assertEquals(3, options.size());
        assertTrue(containsTag(options, "en-US"));
        assertTrue(containsTag(options, "fr-FR"));
    }

    @Test
    public void describeLanguageTags_handlesDefaultAndMultipleTags() {
        assertEquals("System default", AppLocaleOptions.describeLanguageTags("", "System default", Locale.US));

        CharSequence description = AppLocaleOptions.describeLanguageTags("en-US,fr-FR",
                "System default", Locale.US);

        assertTrue(description.toString().contains("en-US"));
        assertTrue(description.toString().contains("fr-FR"));
    }

    /** #31: an app can be given several languages, tried in the order they were picked. */
    @Test
    public void severalLanguagesKeepTheOrderTheyWerePickedIn() {
        // The app had Ukrainian then English; English was unchecked, then Russian and English checked
        List<String> pickOrder = new ArrayList<>(AppLocaleOptions.splitTags("uk-UA, en-US,,uk-UA"));
        assertEquals(Arrays.asList("uk-UA", "en-US"), pickOrder);
        pickOrder.remove("en-US");
        pickOrder.add("ru-RU");
        pickOrder.add("en-US");
        // The picker hands back what's checked in its own list order
        List<String> picked = Arrays.asList("en-US", "ru-RU", "uk-UA");

        assertEquals(Arrays.asList("uk-UA", "ru-RU", "en-US"), AppLocaleOptions.inPickedOrder(pickOrder, picked));
        // Unchecked languages leave, and a checked one the order missed still goes in
        assertEquals(Arrays.asList("ru-RU", "fr-FR"),
                AppLocaleOptions.inPickedOrder(pickOrder, Arrays.asList("fr-FR", "ru-RU")));
        assertTrue(AppLocaleOptions.splitTags(null).isEmpty());
        assertTrue(AppLocaleOptions.splitTags(" ").isEmpty());
    }

    private static boolean containsTag(List<AppLocaleOptions.Option> options, String languageTag) {
        for (AppLocaleOptions.Option option : options) {
            if (languageTag.equals(option.languageTag)) {
                return true;
            }
        }
        return false;
    }
}
