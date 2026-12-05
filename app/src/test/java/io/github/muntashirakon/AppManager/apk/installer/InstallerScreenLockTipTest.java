// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.installer;

import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_ABORTED;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_BLOCKED;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_CONFLICT;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_SUCCESS;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.pm.PackageInstaller;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

@RunWith(RobolectricTestRunner.class)
public class InstallerScreenLockTipTest {
    @Test
    public void tipShowsOnlyForNoRootFailuresWithoutAScreenLock() {
        // Issue 31: Huawei and Honor ask for an account password when there's no screen lock
        assertTrue(PackageInstallerService.shouldShowScreenLockTip(STATUS_FAILURE_ABORTED, false, false));
        assertTrue(PackageInstallerService.shouldShowScreenLockTip(STATUS_FAILURE_BLOCKED, false, false));
        assertTrue(PackageInstallerService.shouldShowScreenLockTip(PackageInstaller.STATUS_FAILURE, false, false));
        // Unrelated failures, a screen lock, or a privileged installer keep it hidden
        assertFalse(PackageInstallerService.shouldShowScreenLockTip(STATUS_FAILURE_CONFLICT, false, false));
        assertFalse(PackageInstallerService.shouldShowScreenLockTip(STATUS_FAILURE_ABORTED, false, true));
        assertFalse(PackageInstallerService.shouldShowScreenLockTip(STATUS_FAILURE_ABORTED, true, false));
    }

    @Test
    public void screenLockStateComesFromKeyguard() {
        Context context = RuntimeEnvironment.getApplication();
        KeyguardManager keyguardManager = context.getSystemService(KeyguardManager.class);
        shadowOf(keyguardManager).setIsDeviceSecure(false);
        assertFalse(PackageInstallerService.isDeviceSecure(context));
        shadowOf(keyguardManager).setIsDeviceSecure(true);
        assertTrue(PackageInstallerService.isDeviceSecure(context));
    }

    @Test
    public void successNeverGetsTheTip() {
        Context context = RuntimeEnvironment.getApplication();
        shadowOf(context.getSystemService(KeyguardManager.class)).setIsDeviceSecure(false);
        assertNull(PackageInstallerService.getScreenLockTip(context, STATUS_SUCCESS));
    }
}
