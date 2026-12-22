// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.users;

import android.annotation.UserIdInt;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.IUserManager;
import android.os.Process;
import android.os.RemoteException;
import android.os.UserHandle;
import android.os.UserHandleHidden;
import android.os.UserManager;
import android.text.TextUtils;

import androidx.annotation.IntDef;
import androidx.annotation.IntRange;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.ArrayList;
import java.util.List;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.compat.ManifestCompat;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.ipc.LocalServices;
import io.github.muntashirakon.AppManager.ipc.ProxyBinder;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.settings.Ops;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.utils.ArrayUtils;
import io.github.muntashirakon.AppManager.utils.ExUtils;

public final class Users {
    public static final String TAG = "Users";

    public static final class UnreachableProfile {
        public static final int REASON_DEBUGGING_DISALLOWED = 1;
        public static final int REASON_SECURITY_EXCEPTION = 2;

        @IntDef({REASON_DEBUGGING_DISALLOWED, REASON_SECURITY_EXCEPTION})
        @Retention(RetentionPolicy.SOURCE)
        public @interface ReasonCode {
        }

        @NonNull
        public final UserInfo userInfo;
        @ReasonCode
        public final int reasonCode;
        @Nullable
        public final String detail;

        public UnreachableProfile(@NonNull UserInfo userInfo, @ReasonCode int reasonCode, @Nullable String detail) {
            this.userInfo = userInfo;
            this.reasonCode = reasonCode;
            this.detail = detail;
        }

        @NonNull
        public String describeReason(@NonNull Context context) {
            if (reasonCode == REASON_DEBUGGING_DISALLOWED) {
                return context.getString(R.string.user_profile_unreachable_debugging_disallowed);
            }
            if (!TextUtils.isEmpty(detail)) {
                return context.getString(R.string.user_profile_unreachable_security_error, detail);
            }
            return context.getString(R.string.user_profile_unreachable_security_generic);
        }
    }

    @VisibleForTesting
    interface UserReachabilityProbe {
        void checkReachable(@UserIdInt int userId) throws RemoteException, SecurityException;
    }

    private static final UserReachabilityProbe DEFAULT_REACHABILITY_PROBE = userId -> {
        try {
            PackageManagerCompat.getApplicationInfo("android", 0, userId);
        } catch (PackageManager.NameNotFoundException ignore) {
            // Package lookup reached the user cleanly; only SecurityException means user access is refused.
        }
    };

    private static final List<UserInfo> sUserInfoList = new ArrayList<>();
    private static final List<UnreachableProfile> sUnreachableProfiles = new ArrayList<>();
    // Guards the compound check-then-populate (clear()+add()) on sUserInfoList and
    // the sUnprivilegedMode flip below. Without it, two subsystems on different
    // threads (e.g. an AppDb worker and the widget-update binder callback) can both
    // pass the empty/unprivileged guard and mutate the list while a third iterates
    // it, yielding ConcurrentModificationException or duplicate/partial population.
    private static final Object sLock = new Object();
    private static boolean sUnprivilegedMode = false;
    private static int sCachedUid = -1;

    @NonNull
    public static List<UserInfo> getAllUsers() {
        synchronized (sLock) {
            return getAllUsersLocked();
        }
    }

    /**
     * Profiles discovered on the device that the current operating mode (such as ADB or Shizuku
     * running as shell) cannot access, paired with the reason Android refused access.
     */
    @NonNull
    public static List<UnreachableProfile> getUnreachableProfiles() {
        synchronized (sLock) {
            getAllUsersLocked();
            return new ArrayList<>(sUnreachableProfiles);
        }
    }

    public static void clearCache() {
        synchronized (sLock) {
            sUserInfoList.clear();
            sUnreachableProfiles.clear();
            sUnprivilegedMode = false;
            sCachedUid = -1;
        }
    }

    @NonNull
    private static List<UserInfo> getAllUsersLocked() {
        int uid = getSelfOrRemoteUid();
        if (sUserInfoList.isEmpty() || sUnprivilegedMode || sCachedUid != uid) {
            sCachedUid = uid;
            sUserInfoList.clear();
            sUnreachableProfiles.clear();
            IUserManager userManager = IUserManager.Stub.asInterface(ProxyBinder.getService(Context.USER_SERVICE));
            if (SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.MANAGE_USERS)
                    || SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.CREATE_USERS)) {
                sUnprivilegedMode = false;
                List<android.content.pm.UserInfo> userInfoList = null;
                try {
                    userInfoList = userManager.getUsers(true);
                } catch (RemoteException | NoSuchMethodError e) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        userInfoList = ExUtils.exceptionAsNull(() -> userManager.getUsers(true, true, true));
                    }
                }
                if (userInfoList != null) {
                    partitionUsers(uid, UserHandleHidden.getUserId(uid), userManager, userInfoList,
                            DEFAULT_REACHABILITY_PROBE, sUserInfoList, sUnreachableProfiles);
                }
            }
            if (sUserInfoList.isEmpty()) {
                sUnprivilegedMode = true;
                // The above didn't succeed, try no-root mode
                Log.d(TAG, "Missing required permission: MANAGE_USERS or CREATE_USERS (7+). Falling back to unprivileged mode.");
                List<android.content.pm.UserInfo> userInfoList = userManager.getProfiles(
                        UserHandleHidden.getUserId(uid), false);
                for (android.content.pm.UserInfo userInfo : userInfoList) {
                    sUserInfoList.add(new UserInfo(userInfo));
                }
                removeReachableFromUnreachable(sUserInfoList, sUnreachableProfiles);
            }
        }
        // Defensive copy: callers iterate the result, so never hand out the live
        // mutable field (a concurrent re-population would CME their iteration).
        return new ArrayList<>(sUserInfoList);
    }

    @VisibleForTesting
    static void removeReachableFromUnreachable(@NonNull List<UserInfo> reachable,
                                               @NonNull List<UnreachableProfile> unreachable) {
        if (reachable.isEmpty() || unreachable.isEmpty()) {
            return;
        }
        java.util.Iterator<UnreachableProfile> it = unreachable.iterator();
        while (it.hasNext()) {
            int unreachableId = it.next().userInfo.id;
            for (UserInfo info : reachable) {
                if (info.id == unreachableId) {
                    it.remove();
                    break;
                }
            }
        }
    }

    @VisibleForTesting
    static void partitionUsers(int uid,
                               @UserIdInt int selfUserId,
                               @NonNull IUserManager userManager,
                               @NonNull List<android.content.pm.UserInfo> rawUsers,
                               @Nullable UserReachabilityProbe probe,
                               @NonNull List<UserInfo> outReachable,
                               @NonNull List<UnreachableProfile> outUnreachable) {
        for (android.content.pm.UserInfo raw : rawUsers) {
            UserInfo info = new UserInfo(raw);
            if (uid == Ops.SHELL_UID) {
                try {
                    if (userManager.hasUserRestriction(UserManager.DISALLOW_DEBUGGING_FEATURES, raw.id)) {
                        Log.w(TAG, "Shell cannot access user %s as debugging is disallowed.", raw.id);
                        outUnreachable.add(new UnreachableProfile(info,
                                UnreachableProfile.REASON_DEBUGGING_DISALLOWED, null));
                        continue;
                    }
                } catch (SecurityException e) {
                    Log.w(TAG, "Shell cannot query restrictions for user %s.", e, raw.id);
                    outUnreachable.add(new UnreachableProfile(info,
                            UnreachableProfile.REASON_SECURITY_EXCEPTION, e.getMessage()));
                    continue;
                } catch (RemoteException e) {
                    ExUtils.rethrowFromSystemServer(e);
                }
                if (raw.id != selfUserId && probe != null) {
                    try {
                        probe.checkReachable(raw.id);
                    } catch (SecurityException e) {
                        Log.w(TAG, "Shell cannot access user %s.", e, raw.id);
                        outUnreachable.add(new UnreachableProfile(info,
                                UnreachableProfile.REASON_SECURITY_EXCEPTION, e.getMessage()));
                        continue;
                    } catch (RemoteException e) {
                        Log.w(TAG, "Transient IPC failure probing user %s.", e, raw.id);
                    }
                }
            }
            outReachable.add(info);
        }
    }

    @NonNull
    @UserIdInt
    public static int[] getAllUserIds() {
        List<UserInfo> all = getAllUsers();
        List<Integer> users = new ArrayList<>();
        for (UserInfo userInfo : all) {
            users.add(userInfo.id);
        }
        return ArrayUtils.convertToIntArray(users);
    }

    @NonNull
    public static List<UserInfo> getUsers() {
        List<UserInfo> all = getAllUsers();
        int[] selectedUserIds = Prefs.Misc.getSelectedUsers();
        List<UserInfo> users = new ArrayList<>();
        for (UserInfo userInfo : all) {
            if (selectedUserIds == null || ArrayUtils.contains(selectedUserIds, userInfo.id)) {
                users.add(userInfo);
            }
        }
        return users;
    }

    @NonNull
    @UserIdInt
    public static int[] getUsersIds() {
        List<UserInfo> all = getAllUsers();
        int[] selectedUserIds = Prefs.Misc.getSelectedUsers();
        List<Integer> users = new ArrayList<>();
        for (UserInfo userInfo : all) {
            if (selectedUserIds == null || ArrayUtils.contains(selectedUserIds, userInfo.id)) {
                users.add(userInfo.id);
            }
        }
        return ArrayUtils.convertToIntArray(users);
    }

    @Nullable
    public static UserHandle getUserHandle(@UserIdInt int userId) {
        List<UserInfo> all = getAllUsers();
        for (UserInfo userInfo : all) {
            if (userInfo.id == userId) {
                return userInfo.userHandle;
            }
        }
        return null;
    }

    @IntRange(from = 0)
    public static int getSelfOrRemoteUid() {
        if (!Ops.isPrivileged()) {
            return Process.myUid();
        }
        try {
            return LocalServices.getAmService().getUid();
        } catch (RemoteException e) {
            return Process.myUid();
        }
    }
}
