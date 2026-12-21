// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.db.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Process;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.muntashirakon.AppManager.db.entity.App;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AppDbQuickSyncTest {

    @Test
    public void emptyDatabaseReturnsEmptyDelta() {
        Map<Integer, List<PackageInfo>> scanned = new LinkedHashMap<>();
        scanned.put(0, Collections.singletonList(
                pkg("com.example.new", 0, 1000L, ApplicationInfo.FLAG_INSTALLED, true)));

        assertTrue(AppDb.diffChangedPackages(Collections.emptyList(), scanned, Collections.singleton(0)).isEmpty());
    }

    @Test
    public void detectsAddedUpdatedFrozenAndRemovedPackages() {
        List<App> cached = Arrays.asList(
                app("com.example.unchanged", 0, 1000L, ApplicationInfo.FLAG_INSTALLED, true, true),
                app("com.example.updated", 0, 1000L, ApplicationInfo.FLAG_INSTALLED, true, true),
                app("com.example.frozen", 0, 1000L, ApplicationInfo.FLAG_INSTALLED, true, true),
                app("com.example.removed", 0, 1000L, ApplicationInfo.FLAG_INSTALLED, true, true),
                app("com.example.backup_only", 0, 1000L, 0, true, false)
        );
        Map<Integer, List<PackageInfo>> scanned = new LinkedHashMap<>();
        scanned.put(0, Arrays.asList(
                pkg("com.example.unchanged", 0, 1000L, ApplicationInfo.FLAG_INSTALLED, true),
                pkg("com.example.updated", 0, 2000L, ApplicationInfo.FLAG_INSTALLED, true),
                pkg("com.example.frozen", 0, 1000L, ApplicationInfo.FLAG_INSTALLED, false),
                pkg("com.example.added", 0, 3000L, ApplicationInfo.FLAG_INSTALLED, true)
        ));

        Set<String> changed = AppDb.diffChangedPackages(cached, scanned, Collections.singleton(0));
        assertEquals(new HashSet<>(Arrays.asList(
                "com.example.updated",
                "com.example.frozen",
                "com.example.removed",
                "com.example.added"
        )), changed);
    }

    @Test
    public void partialScanDoesNotMarkMissingRowsAsRemoved() {
        List<App> cached = Arrays.asList(
                app("com.example.present", 0, 1000L, ApplicationInfo.FLAG_INSTALLED, true, true),
                app("com.example.not_returned", 0, 1000L, ApplicationInfo.FLAG_INSTALLED, true, true)
        );
        Map<Integer, List<PackageInfo>> scanned = new LinkedHashMap<>();
        scanned.put(0, Collections.singletonList(
                pkg("com.example.present", 0, 1000L, ApplicationInfo.FLAG_INSTALLED, true)));

        // User 0 is NOT in fullyScannedUsers (partial scan with warning)
        assertTrue(AppDb.diffChangedPackages(cached, scanned, Collections.emptySet()).isEmpty());
    }

    private static App app(String pkgName, int userId, long lastUpdateTime, int flags,
                           boolean enabled, boolean installed) {
        App app = new App();
        app.packageName = pkgName;
        app.userId = userId;
        app.lastUpdateTime = lastUpdateTime;
        app.flags = flags;
        app.isEnabled = enabled;
        app.isInstalled = installed;
        return app;
    }

    private static PackageInfo pkg(String pkgName, int userId, long lastUpdateTime, int flags, boolean enabled) {
        PackageInfo info = new PackageInfo();
        info.packageName = pkgName;
        info.lastUpdateTime = lastUpdateTime;
        ApplicationInfo ai = new ApplicationInfo();
        ai.packageName = pkgName;
        ai.uid = userId * 100_000 + Process.FIRST_APPLICATION_UID + 1;
        ai.flags = flags;
        ai.enabled = enabled;
        info.applicationInfo = ai;
        return info;
    }
}
