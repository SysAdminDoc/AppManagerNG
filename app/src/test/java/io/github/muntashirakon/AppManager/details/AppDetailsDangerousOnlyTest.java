// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import static org.junit.Assert.assertEquals;

import android.content.pm.PermissionInfo;

import androidx.annotation.NonNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import io.github.muntashirakon.AppManager.compat.AppOpsManagerCompat;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsPermissionItem;
import io.github.muntashirakon.AppManager.permission.ReadOnlyPermission;

/**
 * Issue 99: tapping the Dangerous permissions row on App Info opens Uses Permissions showing only the dangerous
 * ones, and the tab's menu can show all of them again.
 */
@RunWith(RobolectricTestRunner.class)
public class AppDetailsDangerousOnlyTest {
    private final AppDetailsPermissionItem mCamera = permission("android.permission.CAMERA",
            PermissionInfo.PROTECTION_DANGEROUS);
    private final AppDetailsPermissionItem mInternet = permission("android.permission.INTERNET",
            PermissionInfo.PROTECTION_NORMAL);
    private final List<AppDetailsPermissionItem> mAll = Arrays.asList(mInternet, mCamera);

    @Test
    public void dangerousOnlyKeepsTheDangerousOnes() {
        assertEquals(Collections.singletonList(mCamera), AppDetailsViewModel.keepDangerousOnly(mAll, true));
    }

    @Test
    public void otherwiseEveryPermissionIsListed() {
        assertEquals(mAll, AppDetailsViewModel.keepDangerousOnly(mAll, false));
    }

    @NonNull
    private static AppDetailsPermissionItem permission(@NonNull String name, int protection) {
        PermissionInfo info = new PermissionInfo();
        info.name = name;
        info.protectionLevel = protection;
        AppDetailsPermissionItem item = new AppDetailsPermissionItem(info,
                new ReadOnlyPermission(name, true, AppOpsManagerCompat.OP_NONE, false, 0), 0);
        item.name = name;
        return item;
    }
}
