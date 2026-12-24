// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.debloat;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;

import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class DebloatAssetsSafetyTest {
    private Map<String, DebloatObject> mByPackage;

    @Before
    public void setUp() throws IOException {
        Path asset = findRepoRoot().resolve("app/src/main/assets/debloat.json");
        String json = new String(Files.readAllBytes(asset), StandardCharsets.UTF_8);
        DebloatObject[] all = new Gson().fromJson(json, DebloatObject[].class);
        assertNotNull("assets/debloat.json failed to parse as DebloatObject[]", all);
        assertTrue("Expected non-empty debloat.json", all.length > 0);
        mByPackage = new HashMap<>(all.length);
        for (DebloatObject obj : all) {
            mByPackage.put(obj.packageName, obj);
        }
    }

    @Test
    public void iwnnKeyboardIsNotRecommendedAndWarnsAboutLockout() {
        DebloatObject obj = require("jp.co.omronsoft.iwnnime.ml");
        assertNotEquals("iWnn IME must not be rated safe/recommended for deletion",
                DebloatObject.REMOVAL_SAFE, obj.getRemoval());
        assertTrue("iWnn IME must require at least caution",
                obj.getRemoval() >= DebloatObject.REMOVAL_CAUTION);
        String warning = requireWarning(obj);
        assertTrue("Warning must name the lock screen lockout risk: " + warning,
                warning.toLowerCase(Locale.ROOT).contains("lock screen"));

        DebloatObject installed = obj.copyDefinition(null);
        installed.setInstalledForTesting(true);
        assertFalse("iWnn IME must not match the Minimal OEM preset",
                DebloatPreset.MINIMAL_OEM.matches(installed));
    }

    @Test
    public void samsungAodServiceWarnsAboutOneUi8SystemUiCrash() {
        DebloatObject obj = require("com.samsung.android.app.aodservice");
        assertTrue("Always On Display must require at least caution",
                obj.getRemoval() >= DebloatObject.REMOVAL_CAUTION);
        String warning = requireWarning(obj);
        String lower = warning.toLowerCase(Locale.ROOT);
        assertTrue("Warning must name SystemUI crash on One UI 8: " + warning,
                lower.contains("systemui") && lower.contains("one ui 8"));
    }

    @Test
    public void vivoLauncherWarnsAboutHomeScreenBreakage() {
        DebloatObject obj = require("com.bbk.launcher2");
        assertTrue("Vivo launcher must require at least caution",
                obj.getRemoval() >= DebloatObject.REMOVAL_CAUTION);
        String warning = requireWarning(obj);
        assertTrue("Warning must name the home screen risk: " + warning,
                warning.toLowerCase(Locale.ROOT).contains("home screen"));
    }

    @Test
    public void calendarProviderWarnsAboutCalendarStorageBreakage() {
        DebloatObject obj = require("com.android.providers.calendar");
        assertTrue("Calendar Storage must require at least caution",
                obj.getRemoval() >= DebloatObject.REMOVAL_CAUTION);
        String warning = requireWarning(obj);
        assertTrue("Warning must name calendar storage/sync breakage: " + warning,
                warning.toLowerCase(Locale.ROOT).contains("calendar"));
    }

    private DebloatObject require(String packageName) {
        DebloatObject obj = mByPackage.get(packageName);
        assertNotNull("Expected entry in assets/debloat.json: " + packageName, obj);
        return obj;
    }

    private static String requireWarning(DebloatObject obj) {
        String warning = obj.getWarning();
        assertNotNull("Expected warning for " + obj.packageName, warning);
        assertFalse("Expected non-empty warning for " + obj.packageName, warning.trim().isEmpty());
        return warning;
    }

    private static Path findRepoRoot() {
        Path cursor = Paths.get("").toAbsolutePath();
        while (cursor != null) {
            if (Files.isDirectory(cursor.resolve("app/src/main/assets"))) {
                return cursor;
            }
            cursor = cursor.getParent();
        }
        throw new IllegalStateException("Unable to locate repository root");
    }
}
