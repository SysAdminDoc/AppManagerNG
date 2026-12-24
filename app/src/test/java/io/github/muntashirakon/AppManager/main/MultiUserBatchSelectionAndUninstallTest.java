// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat;
import io.github.muntashirakon.AppManager.batchops.BatchOpsManager;
import io.github.muntashirakon.AppManager.batchops.SystemUninstallFallback;
import io.github.muntashirakon.AppManager.debloat.RootlessDebloat;
import io.github.muntashirakon.AppManager.settings.Ops;
import io.github.muntashirakon.AppManager.types.UserPackagePair;
import io.github.muntashirakon.AppManager.utils.PackageUtils;

@RunWith(RobolectricTestRunner.class)
public class MultiUserBatchSelectionAndUninstallTest {

    private Application mApp;

    @Before
    public void setUp() {
        mApp = ApplicationProvider.getApplicationContext();
        RootlessDebloat.resetTestingHooks();
        Ops.setMode(Ops.MODE_NO_ROOT);
    }

    @After
    public void tearDown() {
        RootlessDebloat.resetTestingHooks();
    }

    @Test
    public void selectedPackagesWithUsersDeduplicatesPairsAndHonorsSelectedUserFilter() {
        ApplicationItem dualApp = new ApplicationItem();
        dualApp.packageName = "com.example.dual";
        // Simulate duplicate user 10 entry in userIds plus main user 0
        dualApp.userIds = new int[]{0, 10, 10};

        ApplicationItem workOnlyApp = new ApplicationItem();
        workOnlyApp.packageName = "com.example.workonly";
        workOnlyApp.userIds = new int[]{10, 10};

        // 1. No active user filter -> each (pkg, user) appears exactly once
        List<UserPackagePair> allPairs = MainViewModel.buildSelectedPackagesWithUsers(
                Arrays.asList(dualApp, workOnlyApp),
                null,
                new int[]{0, 10},
                0);
        assertEquals(
                Arrays.asList(
                        new UserPackagePair("com.example.dual", 0),
                        new UserPackagePair("com.example.dual", 10),
                        new UserPackagePair("com.example.workonly", 10)),
                allPairs);

        // 2. Filtered to user 10 -> only user 10 copies are queued, each once
        List<UserPackagePair> user10Only = MainViewModel.buildSelectedPackagesWithUsers(
                Arrays.asList(dualApp, workOnlyApp),
                new int[]{10},
                new int[]{0, 10},
                0);
        assertEquals(
                Arrays.asList(
                        new UserPackagePair("com.example.dual", 10),
                        new UserPackagePair("com.example.workonly", 10)),
                user10Only);

        // 3. PackageUtils.getUserPackagePairs also deduplicates duplicate userIds
        List<UserPackagePair> helperPairs = PackageUtils.getUserPackagePairs(
                Collections.singletonList(dualApp));
        assertEquals(
                Arrays.asList(
                        new UserPackagePair("com.example.dual", 0),
                        new UserPackagePair("com.example.dual", 10)),
                helperPairs);
    }

    @Test
    public void packagesToAppLabelsNamesUserForMultiUserEntriesAndLeavesSingleUserPlain() {
        PackageInfo pi = new PackageInfo();
        pi.packageName = "com.example.dual";
        ApplicationInfo ai = new ApplicationInfo();
        ai.packageName = "com.example.dual";
        ai.nonLocalizedLabel = "Dual App";
        pi.applicationInfo = ai;
        Shadows.shadowOf(mApp.getPackageManager()).installPackage(pi);

        Map<Integer, String> userNames = new HashMap<>();
        userNames.put(0, "Owner");
        userNames.put(10, "Work");

        List<CharSequence> multiUserLabels = PackageUtils.packagesToAppLabels(
                mApp.getPackageManager(),
                Arrays.asList("com.example.dual", "com.example.dual"),
                Arrays.asList(0, 10),
                userNames,
                0);
        assertEquals(2, multiUserLabels.size());
        assertEquals("Dual App (Owner)", multiUserLabels.get(0).toString());
        assertEquals("Dual App (Work)", multiUserLabels.get(1).toString());

        List<CharSequence> singleUserLabels = PackageUtils.packagesToAppLabels(
                mApp.getPackageManager(),
                Collections.singletonList("com.example.dual"),
                Collections.singletonList(0),
                userNames,
                0);
        assertEquals(1, singleUserLabels.size());
        assertEquals("Dual App", singleUserLabels.get(0).toString());
    }

    @Test
    public void noRootBatchUninstallOfSecondUsersCopyFailsWithClearPrivilegeMessage() {
        // Ensure No-root mode (not shell pm uninstall, no cross-user privilege)
        RootlessDebloat.setTestingHooks(null, null, null, false);
        assertTrue(PackageInstallerCompat.requiresPrivilegeForCrossUserUninstall(10, 0, false));
        assertFalse(PackageInstallerCompat.requiresPrivilegeForCrossUserUninstall(0, 0, false));
        assertFalse(PackageInstallerCompat.requiresPrivilegeForCrossUserUninstall(10, 0, true));

        BatchOpsManager manager = new BatchOpsManager();
        BatchOpsManager.Result result = manager.performOp(
                BatchOpsManager.BatchOpsInfo.fromUserPackagePair(
                        BatchOpsManager.OP_UNINSTALL,
                        Collections.singletonList(new UserPackagePair("com.example.workonly", 10)),
                        null),
                null);

        assertFalse("No-root cross-user uninstall must report failure", result.isSuccessful());
        assertEquals(Collections.singletonList("com.example.workonly"), result.getFailedPackages());
        assertEquals(Collections.singletonList(10), result.getAssociatedUsers());
        assertEquals(1, result.getWarnings().size());
        String warning = result.getWarnings().get(0);
        assertTrue("Warning must clearly state Root, Shizuku, or ADB is required: " + warning,
                warning.contains("Root") && warning.contains("Shizuku") && warning.contains("ADB"));
        assertFalse("SystemUninstallFallback must not be offered when every failure is cross-user No-root",
                SystemUninstallFallback.isOffered(BatchOpsManager.OP_UNINSTALL, 1, Collections.singletonList(10)));
        assertTrue("SystemUninstallFallback stays offered when a current-user target failed",
                SystemUninstallFallback.isOffered(BatchOpsManager.OP_UNINSTALL, 2, Arrays.asList(0, 10)));
        assertFalse("SystemUninstallFallback.launch must refuse cross-user No-root cleanly",
                SystemUninstallFallback.launch(mApp, "com.example.workonly", 10));
    }
}
