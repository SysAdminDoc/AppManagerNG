// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import io.github.muntashirakon.test.shadows.ShadowPackageManagerCompat;

/**
 * Issue 103: App Info counted granted dangerous permissions from the package info App Details loaded when it opened,
 * so a permission revoked in the permission tabs, or reset by clearing data, still counted as granted.
 */
@RunWith(RobolectricTestRunner.class)
@Config(shadows = ShadowPackageManagerCompat.class)
public class AppInfoDangerousCountTest {
    private static final String PACKAGE = "com.example.counted";
    private static final String CAMERA = "com.example.permission.CAMERA";
    private static final String LOCATION = "com.example.permission.LOCATION";
    private static final String NETWORK = "com.example.permission.NETWORK";
    private static final int GRANTED = PackageInfo.REQUESTED_PERMISSION_GRANTED;

    private PackageManager mPm;

    @Before
    public void setUp() {
        ShadowPackageManagerCompat.resetPackageInfo();
        mPm = RuntimeEnvironment.getApplication().getPackageManager();
        shadowOf(mPm).addPermissionInfo(permission(CAMERA, PermissionInfo.PROTECTION_DANGEROUS));
        shadowOf(mPm).addPermissionInfo(permission(LOCATION, PermissionInfo.PROTECTION_DANGEROUS));
        shadowOf(mPm).addPermissionInfo(permission(NETWORK, PermissionInfo.PROTECTION_NORMAL));
    }

    @After
    public void tearDown() {
        ShadowPackageManagerCompat.resetPackageInfo();
    }

    @Test
    public void anInstalledAppIsCountedFromItsCurrentGrants() {
        PackageInfo loaded = packageInfo(GRANTED, GRANTED, GRANTED);
        // LOCATION was revoked after App Details loaded
        ShadowPackageManagerCompat.setPackageInfoForUser(PACKAGE, 0, packageInfo(GRANTED, 0, GRANTED));

        int[] counts = AppInfoViewModel.countDangerousPermissions(mPm, loaded, false, 0);

        assertArrayEquals(new int[]{2, 1}, counts);
    }

    @Test
    public void anApkFileIsCountedFromItsOwnFlags() {
        int[] counts = AppInfoViewModel.countDangerousPermissions(mPm, packageInfo(GRANTED, 0, 0), true, 0);

        assertArrayEquals(new int[]{2, 1}, counts);
        assertTrue(ShadowPackageManagerCompat.getPackageInfoLookups().isEmpty());
    }

    @Test
    public void anAppThatChangedItsPermissionsKeepsTheLoadedGrants() {
        PackageInfo loaded = packageInfo(GRANTED, GRANTED, 0);
        PackageInfo updated = packageInfo(0, 0, 0);
        updated.requestedPermissions = new String[]{CAMERA};
        updated.requestedPermissionsFlags = new int[]{0};
        ShadowPackageManagerCompat.setPackageInfoForUser(PACKAGE, 0, updated);

        assertArrayEquals(new int[]{2, 2}, AppInfoViewModel.countDangerousPermissions(mPm, loaded, false, 0));
    }

    @Test
    public void anAppThatsGoneKeepsTheLoadedGrants() {
        ShadowPackageManagerCompat.setPackageInfoForUser(PACKAGE, 0, null);

        assertArrayEquals(new int[]{2, 1},
                AppInfoViewModel.countDangerousPermissions(mPm, packageInfo(0, GRANTED, GRANTED), false, 0));
    }

    private static PackageInfo packageInfo(int camera, int location, int network) {
        PackageInfo info = new PackageInfo();
        info.packageName = PACKAGE;
        info.requestedPermissions = new String[]{CAMERA, LOCATION, NETWORK};
        info.requestedPermissionsFlags = new int[]{camera, location, network};
        return info;
    }

    private static PermissionInfo permission(String name, int protection) {
        PermissionInfo info = new PermissionInfo();
        info.name = name;
        info.packageName = PACKAGE;
        info.protectionLevel = protection;
        return info;
    }
}
