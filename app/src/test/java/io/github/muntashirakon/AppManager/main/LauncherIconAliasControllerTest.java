// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.pm.PackageManager;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.github.muntashirakon.AppManager.main.LauncherIconAliasPlan.LauncherIconStyle;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class LauncherIconAliasControllerTest {

    @Test
    public void classNameFor_mapsEachStyleToItsManifestComponent() {
        assertEquals(LauncherIconAliasController.CLASS_DEFAULT,
                LauncherIconAliasController.classNameFor(LauncherIconStyle.DEFAULT));
        assertEquals(LauncherIconAliasController.CLASS_NG_MARK,
                LauncherIconAliasController.classNameFor(LauncherIconStyle.NG_MARK));
        assertEquals(LauncherIconAliasController.CLASS_NEUTRAL,
                LauncherIconAliasController.classNameFor(LauncherIconStyle.NEUTRAL_SQUARE));
        assertEquals(LauncherIconAliasController.CLASS_MONOCHROME,
                LauncherIconAliasController.classNameFor(LauncherIconStyle.MONOCHROME));
    }

    @Test
    public void classNameFor_everyStyleHasADistinctComponent() {
        Set<String> seen = new HashSet<>();
        for (LauncherIconStyle style : LauncherIconStyle.values()) {
            String name = LauncherIconAliasController.classNameFor(style);
            assertEquals("Component must be fully qualified", true,
                    name.startsWith("io.github.muntashirakon.AppManager.main."));
            assertEquals("Each style maps to a unique component", true, seen.add(name));
        }
        assertEquals(4, seen.size());
    }

    @Test
    public void classNames_defaultTargetsSplashActivity() {
        assertEquals("io.github.muntashirakon.AppManager.main.SplashActivity",
                LauncherIconAliasController.CLASS_DEFAULT);
        assertNotEquals(LauncherIconAliasController.CLASS_DEFAULT,
                LauncherIconAliasController.CLASS_NG_MARK);
        assertNotEquals(LauncherIconAliasController.CLASS_DEFAULT,
                LauncherIconAliasController.CLASS_TARGET);
    }

    @Test
    public void apply_enablesTargetBeforeDisablingPreviousAndNeverDisablesTargetActivity() {
        Context context = ApplicationProvider.getApplicationContext();
        PackageManager pm = context.getPackageManager();
        List<String> calls = new ArrayList<>();
        LauncherIconAliasController.ComponentStateWriter recordingWriter = (componentName, newState, flags) -> {
            String action = newState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ? "ENABLE" : "DISABLE";
            calls.add(action + ":" + componentName.getClassName() + ":" + flags);
            pm.setComponentEnabledSetting(componentName, newState, flags);
        };

        boolean changed = LauncherIconAliasController.apply(context, LauncherIconStyle.NEUTRAL_SQUARE, recordingWriter);
        assertTrue(changed);
        assertEquals(2, calls.size());
        assertEquals("ENABLE:" + LauncherIconAliasController.CLASS_NEUTRAL + ":" + PackageManager.DONT_KILL_APP,
                calls.get(0));
        assertEquals("DISABLE:" + LauncherIconAliasController.CLASS_DEFAULT + ":" + PackageManager.DONT_KILL_APP,
                calls.get(1));
        assertFalse(calls.stream().anyMatch(c -> c.contains("SplashTargetActivity") || c.contains("FmActivity")
                || c.contains("FilesActivity")));
        assertEquals(LauncherIconStyle.NEUTRAL_SQUARE, LauncherIconAliasController.currentStyle(context));

        // Re-applying the active style is a no-op
        assertFalse(LauncherIconAliasController.apply(context, LauncherIconStyle.NEUTRAL_SQUARE, recordingWriter));
        assertEquals(2, calls.size());

        // Switching back to DEFAULT enables SplashActivity before disabling Neutral
        assertTrue(LauncherIconAliasController.apply(context, LauncherIconStyle.DEFAULT, recordingWriter));
        assertEquals(4, calls.size());
        assertEquals("ENABLE:" + LauncherIconAliasController.CLASS_DEFAULT + ":" + PackageManager.DONT_KILL_APP,
                calls.get(2));
        assertEquals("DISABLE:" + LauncherIconAliasController.CLASS_NEUTRAL + ":" + PackageManager.DONT_KILL_APP,
                calls.get(3));
        assertEquals(LauncherIconStyle.DEFAULT, LauncherIconAliasController.currentStyle(context));
    }

    @Test
    public void manifestDeclaresAllLauncherStylesAsAliasesOfSplashTargetActivity() throws Exception {
        Path manifestPath = findManifest();
        String manifest = new String(Files.readAllBytes(manifestPath), StandardCharsets.UTF_8);
        assertTrue("Manifest must declare always-enabled SplashTargetActivity (#129)",
                manifest.contains("android:name=\".main.SplashTargetActivity\""));
        assertFalse("Aliases must not target the toggleable SplashActivity component (#129)",
                manifest.contains("android:targetActivity=\".main.SplashActivity\""));
        int targetRefs = manifest.split("android:targetActivity=\"\\.main\\.SplashTargetActivity\"", -1).length - 1;
        assertEquals("All 4 launcher aliases must target SplashTargetActivity", 4, targetRefs);
    }

    private static Path findManifest() {
        Path cursor = Paths.get("").toAbsolutePath();
        while (cursor != null) {
            Path direct = cursor.resolve("src/main/AndroidManifest.xml");
            if (Files.exists(direct)) {
                return direct;
            }
            Path nested = cursor.resolve("app/src/main/AndroidManifest.xml");
            if (Files.exists(nested)) {
                return nested;
            }
            cursor = cursor.getParent();
        }
        throw new IllegalStateException("AndroidManifest.xml not found");
    }
}
