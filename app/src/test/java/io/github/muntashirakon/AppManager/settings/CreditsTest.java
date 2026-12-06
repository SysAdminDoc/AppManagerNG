// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.text.Spanned;
import android.text.style.URLSpan;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import org.json.JSONException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.utils.LangUtils;

/** #31: Settings > About > Credits names the people who helped, supporters first. */
@RunWith(RobolectricTestRunner.class)
public class CreditsTest {
    private static final String SAMPLE = "{\"people\": ["
            + "{\"name\": \"Tamsin\", \"link\": \"https://github.com/tamsin\", \"roles\": {\"code\": [\"#24\"]}},"
            + "{\"name\": \"Rook\", \"link\": \"https://github.com/rook\","
            + " \"roles\": {\"translation\": [\"ru\", \"uk\"], \"ideas\": [\"#31\", \"#48\"]}},"
            + "{\"name\": \"Ada\", \"roles\": {\"supporter\": []}}"
            + "]}";

    @Test
    public void supportersComeFirstThenEachKindOfHelp() throws JSONException {
        Context context = ApplicationProvider.getApplicationContext();
        String text = Credits.build(context, Credits.parse(SAMPLE)).toString();

        int supporters = text.indexOf(context.getString(R.string.credits_supporters));
        int translations = text.indexOf(context.getString(R.string.credits_translations));
        int code = text.indexOf(context.getString(R.string.credits_code) + "\n");
        int ideas = text.indexOf(context.getString(R.string.credits_reports_and_ideas));
        int upstream = text.indexOf(context.getString(R.string.credits_upstream_title));
        int projects = text.indexOf(context.getString(R.string.credits_projects_title));
        assertEquals(text, 0, supporters);
        assertTrue(text, supporters < translations && translations < code && code < ideas && ideas < upstream
                && upstream < projects);

        assertTrue(text, text.contains("\n- Ada\n"));
        assertTrue(text, text.contains("\n- Rook (Russian, Ukrainian)\n"));
        assertTrue(text, text.contains("\n- Tamsin (#24)\n"));
        assertTrue(text, text.contains("\n- Rook (#31, #48)\n"));
        // The original app and the projects it builds on are still there
        assertTrue(text, text.contains("Muntashir Al-Islam"));
        assertTrue(text, text.contains("Shizuku"));
    }

    @Test
    public void namesLinkToTheirProfiles() throws JSONException {
        Context context = ApplicationProvider.getApplicationContext();
        Spanned text = (Spanned) Credits.build(context, Credits.parse(SAMPLE));

        assertEquals("https://github.com/rook", linkOn(text, "Rook (Russian"));
        assertEquals("https://github.com/rook", linkOn(text, "Rook (#31"));
        assertEquals("https://github.com/tamsin", linkOn(text, "Tamsin"));
        // Nobody else's text is part of a link
        assertEquals(null, linkOn(text, "(#24)"));
        // Without a link, a name is plain text
        assertEquals(null, linkOn(text, "Ada"));
    }

    @Test
    public void aKindOfHelpNobodyGaveIsLeftOut() throws JSONException {
        Context context = ApplicationProvider.getApplicationContext();
        String text = Credits.build(context, Credits.parse("{\"people\": [{\"name\": \"Tamsin\","
                + " \"roles\": {\"code\": [\"#24\"]}}]}")).toString();

        assertFalse(text, text.contains(context.getString(R.string.credits_supporters)));
        assertFalse(text, text.contains(context.getString(R.string.credits_translations)));
        assertFalse(text, text.contains(context.getString(R.string.credits_reports_and_ideas)));
        assertTrue(text, text.startsWith(context.getString(R.string.credits_code) + "\n- Tamsin (#24)"));
    }

    @Test
    @Config(qualifiers = "ru")
    public void languagesAreNamedInTheAppsLanguage() throws JSONException {
        Context context = ApplicationProvider.getApplicationContext();
        String text = Credits.build(context, Credits.parse(SAMPLE)).toString();

        assertTrue(text, text.contains("Rook (русский, украинский)"));
    }

    @Test
    public void entriesThatCantBeShownAreRefused() {
        // No name, a link that isn't https, a role the screen has no section for, or no role
        assertThrows(JSONException.class, () -> Credits.parse("{\"people\": [{\"name\": \" \","
                + " \"roles\": {\"code\": []}}]}"));
        assertThrows(JSONException.class, () -> Credits.parse("{\"people\": [{\"name\": \"Rook\","
                + " \"link\": \"http://example.com\", \"roles\": {\"code\": []}}]}"));
        assertThrows(JSONException.class, () -> Credits.parse("{\"people\": [{\"name\": \"Rook\","
                + " \"roles\": {\"design\": []}}]}"));
        assertThrows(JSONException.class, () -> Credits.parse("{\"people\": [{\"name\": \"Rook\","
                + " \"roles\": {}}]}"));
    }

    @Test
    public void theShippedListReadsAndCreditsOnlyLanguagesTheAppHas() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        List<Credits.Person> people = Credits.load(context);
        assertFalse(people.isEmpty());
        List<String> languages = LangUtils.parseLocalesConfig(context);
        for (Credits.Person person : people) {
            assertNotNull(person.name, person.link);
            assertTrue(person.link, person.link.startsWith("https://github.com/"));
            List<String> translated = person.roles.get(Credits.ROLE_TRANSLATION);
            if (translated != null) {
                for (String language : translated) {
                    assertTrue(person.name + ": " + language, languages.contains(language));
                }
            }
        }
    }

    @Nullable
    private static String linkOn(@NonNull Spanned text, @NonNull String part) {
        int at = text.toString().indexOf(part);
        assertTrue(part, at >= 0);
        URLSpan[] spans = text.getSpans(at, at + 1, URLSpan.class);
        if (spans.length == 0) {
            return null;
        }
        // A span that ends where the part starts doesn't cover it
        return text.getSpanEnd(spans[0]) > at ? spans[0].getURL() : null;
    }
}
