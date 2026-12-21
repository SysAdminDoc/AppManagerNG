// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.self;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.Process;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

import io.github.muntashirakon.AppManager.compat.AppOpsManagerCompat;
import io.github.muntashirakon.AppManager.settings.Ops;
import io.github.muntashirakon.AppManager.users.Users;

/**
 * Issue #180: ColorOS 16/17 (and OxygenOS/Realme UI) withhold GRANT_RUNTIME_PERMISSIONS from UID
 * 2000 (shell) when "Disable system optimization" is off, while keeping other shell capabilities
 * usable. AppManagerNG must stay connected in ADB and Shizuku modes under restricted shell
 * permissions and survive SecurityException from setMode during SelfPermissions.init().
 */
@RunWith(RobolectricTestRunner.class)
@Config(shadows = {
        SelfPermissionsShellAccessTest.RootExecutionIdentity.class,
        SelfPermissionsShellAccessTest.SecurityExceptionAppOps.class,
})
public class SelfPermissionsShellAccessTest {
    @Test
    public void evaluateShellAccessDistinguishesFullRestrictedAndIncomplete() {
        assertEquals(SelfPermissions.ShellAccessState.FULL,
                SelfPermissions.evaluateShellAccess(true, false));
        assertEquals(SelfPermissions.ShellAccessState.FULL,
                SelfPermissions.evaluateShellAccess(true, true));
        assertEquals(SelfPermissions.ShellAccessState.RESTRICTED_PERMISSIONS,
                SelfPermissions.evaluateShellAccess(false, true));
        assertEquals(SelfPermissions.ShellAccessState.INCOMPLETE,
                SelfPermissions.evaluateShellAccess(false, false));
    }

    @Test
    public void isShellRuntimePermissionRestrictedMatchesOnlyRestrictedShellUid() {
        assertTrue(SelfPermissions.isShellRuntimePermissionRestricted(Ops.SHELL_UID, false));
        assertFalse(SelfPermissions.isShellRuntimePermissionRestricted(Ops.SHELL_UID, true));
        assertFalse(SelfPermissions.isShellRuntimePermissionRestricted(Ops.ROOT_UID, false));
        assertFalse(SelfPermissions.isShellRuntimePermissionRestricted(Process.myUid(), false));
    }

    @Test
    public void selfPermissionsInitSurvivesSecurityExceptionFromUsageStatsSetMode() {
        // RootExecutionIdentity returns ROOT_UID so canModifyPermissions() is true, and
        // SecurityExceptionAppOps throws SecurityException on setMode(), mirroring ColorOS/OEM
        // permission monitoring blocking AppOps writes during connect.
        SelfPermissions.init();
    }

    @Implements(Users.class)
    public static class RootExecutionIdentity {
        @Implementation
        protected static int getSelfOrRemoteUid() {
            return Ops.ROOT_UID;
        }
    }

    @Implements(AppOpsManagerCompat.class)
    public static class SecurityExceptionAppOps {
        @Implementation
        protected void __constructor__() {
        }

        @Implementation
        protected void setMode(int op, int uid, String packageName, int mode) {
            throw new SecurityException("Permission monitoring blocked setMode on ColorOS");
        }
    }
}
