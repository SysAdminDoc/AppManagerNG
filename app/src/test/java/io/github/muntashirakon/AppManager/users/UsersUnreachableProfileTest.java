// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.users;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.IUserManager;
import android.os.UserManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.settings.Ops;
import io.github.muntashirakon.AppManager.settings.PrivilegeHealthPreferences;

@RunWith(RobolectricTestRunner.class)
public class UsersUnreachableProfileTest {

    @Test
    public void shellModeRecordsWorkProfileBlockedByDebuggingRestriction() {
        Context context = RuntimeEnvironment.getApplication();
        android.content.pm.UserInfo mainUser = rawUser(0, "Owner", 0);
        android.content.pm.UserInfo workProfile = rawUser(
                10, "Work", android.content.pm.UserInfo.FLAG_MANAGED_PROFILE);
        IUserManager userManager = fakeUserManager((restriction, userId) ->
                UserManager.DISALLOW_DEBUGGING_FEATURES.equals(restriction) && userId == 10);

        List<UserInfo> reachable = new ArrayList<>();
        List<Users.UnreachableProfile> unreachable = new ArrayList<>();
        Users.partitionUsers(Ops.SHELL_UID, 0, userManager, Arrays.asList(mainUser, workProfile),
                userId -> {}, reachable, unreachable);

        assertEquals(1, reachable.size());
        assertEquals(0, reachable.get(0).id);
        assertEquals(1, unreachable.size());
        assertEquals(10, unreachable.get(0).userInfo.id);
        assertEquals(Users.UnreachableProfile.REASON_DEBUGGING_DISALLOWED, unreachable.get(0).reasonCode);
        assertEquals(context.getString(R.string.user_profile_unreachable_debugging_disallowed),
                unreachable.get(0).describeReason(context));

        String healthSummary = PrivilegeHealthPreferences.formatUnreachableProfilesSummary(context, unreachable);
        assertTrue("Privilege Health summary must name the work profile", healthSummary.contains("Work (10)"));
        assertTrue("Privilege Health summary must include the debugging-disallowed reason",
                healthSummary.contains(context.getString(R.string.user_profile_unreachable_debugging_disallowed)));
    }

    @Test
    public void shellModeFallsBackToSecurityExceptionWhenRestrictionIsNotReadable() {
        Context context = RuntimeEnvironment.getApplication();
        android.content.pm.UserInfo mainUser = rawUser(0, "Owner", 0);
        android.content.pm.UserInfo workProfile = rawUser(
                10, "Work", android.content.pm.UserInfo.FLAG_MANAGED_PROFILE);
        IUserManager userManager = fakeUserManager((restriction, userId) -> false);

        List<UserInfo> reachable = new ArrayList<>();
        List<Users.UnreachableProfile> unreachable = new ArrayList<>();
        Users.partitionUsers(Ops.SHELL_UID, 0, userManager, Arrays.asList(mainUser, workProfile),
                userId -> {
                    if (userId == 10) {
                        throw new SecurityException("Shell does not have permission to access user 10");
                    }
                }, reachable, unreachable);

        assertEquals(1, reachable.size());
        assertEquals(0, reachable.get(0).id);
        assertEquals(1, unreachable.size());
        assertEquals(10, unreachable.get(0).userInfo.id);
        assertEquals(Users.UnreachableProfile.REASON_SECURITY_EXCEPTION, unreachable.get(0).reasonCode);
        String reason = unreachable.get(0).describeReason(context);
        assertTrue("Reason must include the SecurityException message: " + reason,
                reason.contains("Shell does not have permission to access user 10"));
    }

    @Test
    public void shellModeRecordsSecurityExceptionThrownByRestrictionQuery() {
        Context context = RuntimeEnvironment.getApplication();
        android.content.pm.UserInfo mainUser = rawUser(0, "Owner", 0);
        android.content.pm.UserInfo workProfile = rawUser(
                10, "Work", android.content.pm.UserInfo.FLAG_MANAGED_PROFILE);
        IUserManager userManager = fakeUserManager((restriction, userId) -> {
            if (userId == 10) {
                throw new SecurityException("Cannot check user restriction for user 10");
            }
            return false;
        });

        List<UserInfo> reachable = new ArrayList<>();
        List<Users.UnreachableProfile> unreachable = new ArrayList<>();
        Users.partitionUsers(Ops.SHELL_UID, 0, userManager, Arrays.asList(mainUser, workProfile),
                userId -> {}, reachable, unreachable);

        assertEquals(1, reachable.size());
        assertEquals(1, unreachable.size());
        assertEquals(Users.UnreachableProfile.REASON_SECURITY_EXCEPTION, unreachable.get(0).reasonCode);
        assertTrue(unreachable.get(0).describeReason(context)
                .contains("Cannot check user restriction for user 10"));
    }

    @Test
    public void rootModeLeavesWorkProfileReachableUnchanged() {
        android.content.pm.UserInfo mainUser = rawUser(0, "Owner", 0);
        android.content.pm.UserInfo workProfile = rawUser(
                10, "Work", android.content.pm.UserInfo.FLAG_MANAGED_PROFILE);
        IUserManager userManager = fakeUserManager((restriction, userId) ->
                UserManager.DISALLOW_DEBUGGING_FEATURES.equals(restriction) && userId == 10);

        List<UserInfo> reachable = new ArrayList<>();
        List<Users.UnreachableProfile> unreachable = new ArrayList<>();
        Users.partitionUsers(Ops.ROOT_UID, 0, userManager, Arrays.asList(mainUser, workProfile),
                userId -> {
                    throw new SecurityException("must not be invoked in root mode");
                }, reachable, unreachable);

        assertEquals(2, reachable.size());
        assertEquals(0, reachable.get(0).id);
        assertEquals(10, reachable.get(1).id);
        assertTrue("Root mode must not mark work profiles unreachable", unreachable.isEmpty());
    }

    @Test
    public void unprivilegedFallbackDeduplicatesUnreachableProfiles() {
        android.content.pm.UserInfo mainUser = rawUser(0, "Owner", 0);
        android.content.pm.UserInfo workProfile = rawUser(
                10, "Work", android.content.pm.UserInfo.FLAG_MANAGED_PROFILE);
        List<UserInfo> reachable = new ArrayList<>();
        reachable.add(new UserInfo(mainUser));
        List<Users.UnreachableProfile> unreachable = new ArrayList<>();
        unreachable.add(new Users.UnreachableProfile(
                new UserInfo(mainUser), Users.UnreachableProfile.REASON_SECURITY_EXCEPTION, "denied"));
        unreachable.add(new Users.UnreachableProfile(
                new UserInfo(workProfile), Users.UnreachableProfile.REASON_DEBUGGING_DISALLOWED, null));

        Users.removeReachableFromUnreachable(reachable, unreachable);

        assertEquals(1, unreachable.size());
        assertEquals(10, unreachable.get(0).userInfo.id);
    }

    private static android.content.pm.UserInfo rawUser(int id, String name, int flags) {
        android.content.pm.UserInfo user = new android.content.pm.UserInfo();
        user.id = id;
        user.name = name;
        user.flags = flags;
        return user;
    }

    private interface RestrictionChecker {
        boolean hasRestriction(String restriction, int userId);
    }

    private static IUserManager fakeUserManager(RestrictionChecker checker) {
        return (IUserManager) Proxy.newProxyInstance(
                IUserManager.class.getClassLoader(),
                new Class<?>[]{IUserManager.class},
                (proxy, method, args) -> {
                    if ("hasUserRestriction".equals(method.getName()) && args != null && args.length == 2) {
                        return checker.hasRestriction((String) args[0], (Integer) args[1]);
                    }
                    throw new UnsupportedOperationException("Unexpected IUserManager call: " + method.getName());
                });
    }
}
