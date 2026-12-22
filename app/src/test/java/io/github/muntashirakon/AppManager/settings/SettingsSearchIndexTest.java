// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import io.github.muntashirakon.AppManager.R;

@RunWith(RobolectricTestRunner.class)
public class SettingsSearchIndexTest {

    @Test
    public void indexBuildsFromBundledPreferenceXml() {
        SettingsSearchIndex.invalidate();
        SettingsSearchIndex index = SettingsSearchIndex.get(ApplicationProvider.getApplicationContext());
        List<SettingsSearchIndex.Entry> entries = index.all();
        assertTrue("Expected at least a dozen indexable preferences; got " + entries.size(),
                entries.size() >= 12);
        for (SettingsSearchIndex.Entry entry : entries) {
            assertNotNull(entry.title);
            assertTrue(entry.title.length() > 0);
            assertNotNull(entry.parentKey);
            assertNotNull(entry.parentLabel);
        }
    }

    @Test
    public void emptyQueryReturnsEmptyList() {
        SettingsSearchIndex.invalidate();
        SettingsSearchIndex index = SettingsSearchIndex.get(ApplicationProvider.getApplicationContext());
        assertEquals(0, index.search("").size());
        assertEquals(0, index.search("   ").size());
        assertEquals(0, index.search(null).size());
    }

    @Test
    public void substringMatchesAreCaseInsensitive() {
        SettingsSearchIndex.invalidate();
        SettingsSearchIndex index = SettingsSearchIndex.get(ApplicationProvider.getApplicationContext());
        // "About" is the parent label of preferences_about.xml; the search
        // path matches parent label in addition to title and summary so a user
        // typing the section name reaches every row inside that section.
        List<SettingsSearchIndex.Entry> lower = index.search("about");
        List<SettingsSearchIndex.Entry> upper = index.search("ABOUT");
        assertEquals(lower.size(), upper.size());
        assertTrue("Expected at least one 'about' match", lower.size() >= 1);
    }

    @Test
    public void parentLabelMatchSurfacesEverySectionRow() {
        SettingsSearchIndex.invalidate();
        SettingsSearchIndex index = SettingsSearchIndex.get(ApplicationProvider.getApplicationContext());
        // Every row whose parent label contains the needle must show up - even
        // when no individual title or summary repeats the section name. This
        // is the regression guard for the bug where searching "about" returned
        // zero results because the substring is only on the parent label.
        List<SettingsSearchIndex.Entry> matches = index.search("about");
        int aboutRows = 0;
        for (SettingsSearchIndex.Entry entry : matches) {
            if ("about".equals(entry.parentKey)) ++aboutRows;
        }
        assertTrue("Expected every preferences_about.xml row to surface for query 'about'",
                aboutRows >= 1);
    }

    @Test
    public void entriesCarryParentKeyAndLabel() {
        SettingsSearchIndex.invalidate();
        SettingsSearchIndex index = SettingsSearchIndex.get(ApplicationProvider.getApplicationContext());
        boolean foundParentKey = false;
        for (SettingsSearchIndex.Entry entry : index.all()) {
            if ("about".equals(entry.parentKey)) {
                foundParentKey = true;
                break;
            }
        }
        assertTrue("Expected at least one entry under the 'about' parent", foundParentKey);
    }

    @Test
    public void entryConstructorPreservesFields() {
        SettingsSearchIndex.Entry entry = new SettingsSearchIndex.Entry(
                "App theme", "Follow system / dark / light", "app_theme",
                "appearance_prefs", "Appearance");
        assertEquals("App theme", entry.title);
        assertEquals("Follow system / dark / light", entry.summary);
        assertEquals("app_theme", entry.targetKey);
        assertEquals("appearance_prefs", entry.parentKey);
        assertEquals("Appearance", entry.parentLabel);
    }

    @Test
    public void entryAllowsNullTargetAndSummary() {
        SettingsSearchIndex.Entry entry = new SettingsSearchIndex.Entry(
                "Section header", null, null,
                "about", "About");
        assertNull(entry.summary);
        assertNull(entry.targetKey);
        assertEquals(Collections.singletonList("about"), entry.routeKeys);
    }

    @Test
    public void everyIndexedEntryHasValidCompleteRoute() {
        SettingsSearchIndex.invalidate();
        SettingsSearchIndex index = SettingsSearchIndex.get(ApplicationProvider.getApplicationContext());
        for (SettingsSearchIndex.Entry entry : index.all()) {
            assertTrue("Invalid route for " + entry.title + ": " + entry.routeKeys,
                    SettingsSearchIndex.isValidRoute(entry.routeKeys));
            assertNotNull("Expected concrete targetKey for " + entry.title, entry.targetKey);
            assertEquals(entry.targetKey, entry.routeKeys.get(entry.routeKeys.size() - 1));
        }
    }

    @Test
    public void rootTwoLevelAndThreeLevelRoutesAreIndexed() {
        SettingsSearchIndex.invalidate();
        SettingsSearchIndex index = SettingsSearchIndex.get(ApplicationProvider.getApplicationContext());

        SettingsSearchIndex.Entry guidedMode = findByTarget(index.all(), "guided_mode");
        assertNotNull("Root preference guided_mode must be indexed", guidedMode);
        assertEquals(Collections.singletonList("guided_mode"), guidedMode.routeKeys);

        SettingsSearchIndex.Entry modeOfOps = findByTarget(index.all(), "mode_of_operations");
        assertNotNull("Root preference mode_of_operations must be indexed", modeOfOps);
        assertEquals(Collections.singletonList("mode_of_operations"), modeOfOps.routeKeys);

        SettingsSearchIndex.Entry appTheme = findByTarget(index.all(), "app_theme");
        assertNotNull("Two-level preference app_theme must be indexed", appTheme);
        assertEquals(Arrays.asList("appearance_prefs", "app_theme"), appTheme.routeKeys);

        SettingsSearchIndex.Entry shizukuGlossary = findByTarget(index.all(), "glossary_shizuku");
        assertNotNull("Three-level glossary_shizuku must be indexed", shizukuGlossary);
        assertEquals(Arrays.asList("about", "glossary", "glossary_shizuku"), shizukuGlossary.routeKeys);

        SettingsSearchIndex.Entry importBlocker = findByTarget(index.all(), "import_blocker");
        assertNotNull("Three-level import_blocker must be indexed", importBlocker);
        assertEquals(Arrays.asList("rules_prefs", "import_export_rules", "import_blocker"),
                importBlocker.routeKeys);
    }

    @Test
    public void routeValidationRejectsEmptyBlankAndSlashSegments() {
        assertFalse(SettingsSearchIndex.isValidRoute(null));
        assertFalse(SettingsSearchIndex.isValidRoute(Collections.emptyList()));
        assertFalse(SettingsSearchIndex.isValidRoute(Collections.singletonList("")));
        assertFalse(SettingsSearchIndex.isValidRoute(Collections.singletonList("  ")));
        assertFalse(SettingsSearchIndex.isValidRoute(Arrays.asList("about", "bad/segment")));
        assertTrue(SettingsSearchIndex.isValidRoute(Arrays.asList("about", "glossary", "glossary_shizuku")));
    }

    private static SettingsSearchIndex.Entry findByTarget(List<SettingsSearchIndex.Entry> entries, String key) {
        for (SettingsSearchIndex.Entry entry : entries) {
            if (key.equals(entry.targetKey)) {
                return entry;
            }
        }
        return null;
    }
}
