// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Looper;

import androidx.annotation.NonNull;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.function.BooleanSupplier;

import io.github.muntashirakon.AppManager.rules.RulesStorageManager;
import io.github.muntashirakon.AppManager.rules.compontents.ComponentsBlocker;
import io.github.muntashirakon.AppManager.utils.ContextUtils;
import io.github.muntashirakon.io.Path;

/**
 * Issue 103: a permission switched in the permission tabs left App Info's dangerous permission count as it was until
 * a pull to refresh, since a grant changes no package and nothing told App Info to count again.
 */
@RunWith(RobolectricTestRunner.class)
public class AppDetailsPermOpRefreshTest {
    private static final String PACKAGE = "com.example.permissions";

    private AppDetailsViewModel mModel;

    @Before
    public void setUp() {
        Application app = RuntimeEnvironment.getApplication();
        mModel = new AppDetailsViewModel(app);
        mModel.setBlockerForTesting(PACKAGE, ComponentsBlocker.getInstance(PACKAGE, 0));
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.packageName = PACKAGE;
        packageInfo.applicationInfo = new ApplicationInfo();
        packageInfo.applicationInfo.packageName = PACKAGE;
        packageInfo.applicationInfo.uid = 10_123;
        mModel.setPackageInfoForTesting(packageInfo);
    }

    @After
    public void tearDown() {
        mModel.onCleared();
        Path rulesFile = RulesStorageManager.getConfDir(ContextUtils.getContext()).findFileOrNull(PACKAGE + ".tsv");
        if (rulesFile != null) {
            assertTrue(rulesFile.delete());
        }
    }

    @Test
    public void aPermissionChangeHasAppInfoCountAgain() {
        mModel.revokeDangerousPermissionsAsync(AppDetailsFragment.USES_PERMISSIONS);

        waitFor(() -> mModel.getPermOpResult().getValue() != null);
        AppDetailsViewModel.PermOpResult result = mModel.getPermOpResult().getValue();
        assertNotNull(result);
        assertTrue(result.success);
        // App Info reloads its tag cloud and summary rows when this changes
        assertEquals(Boolean.TRUE, mModel.getTagsAlteredLiveData().getValue());
    }

    private static void waitFor(@NonNull BooleanSupplier condition) {
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle();
            if (condition.getAsBoolean()) {
                return;
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        throw new AssertionError("timed out");
    }
}
