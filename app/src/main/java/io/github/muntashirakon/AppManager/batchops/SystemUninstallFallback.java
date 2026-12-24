// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.batchops;

import android.annotation.UserIdInt;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.UserHandleHidden;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat;
import io.github.muntashirakon.AppManager.compat.ActivityManagerCompat;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.utils.UIUtils;

/**
 * Android's own uninstaller, offered when AppManagerNG's uninstall of an app fails (#81). It asks the user itself, so
 * it works in any mode, and it's the same page Android shows when an app is uninstalled from its settings.
 */
public final class SystemUninstallFallback {
    public static final String TAG = SystemUninstallFallback.class.getSimpleName();

    private SystemUninstallFallback() {
    }

    /**
     * Whether a finished batch operation should offer Android's uninstaller for the apps it couldn't remove.
     */
    public static boolean isOffered(@BatchOpsManager.OpType int op, int failedCount) {
        return op == BatchOpsManager.OP_UNINSTALL && failedCount > 0;
    }

    /**
     * Whether Android's uninstaller can be launched for at least one failed target in the current
     * privilege mode (skipping cross-user targets in No-root mode, which Android always refuses).
     */
    public static boolean isOffered(@BatchOpsManager.OpType int op,
                                    int failedCount,
                                    @Nullable List<Integer> failedUsers) {
        if (!isOffered(op, failedCount)) {
            return false;
        }
        if (failedUsers == null || failedUsers.isEmpty()) {
            return true;
        }
        int selfUserId = UserHandleHidden.myUserId();
        for (Integer userId : failedUsers) {
            int targetUserId = userId != null ? userId : selfUserId;
            if (!PackageInstallerCompat.requiresPrivilegeForCrossUserUninstall(
                    targetUserId, selfUserId, SelfPermissions.checkCrossUserPermission(targetUserId, true))) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    public static Intent getIntent(@NonNull String packageName) {
        return new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + packageName));
    }

    /**
     * Opens Android's uninstaller for the app. Failures reach the user as a toast and the log.
     */
    @MainThread
    public static boolean launch(@NonNull Context context, @NonNull String packageName, @UserIdInt int userId) {
        if (PackageInstallerCompat.requiresPrivilegeForCrossUserUninstall(
                userId, UserHandleHidden.myUserId(), SelfPermissions.checkCrossUserPermission(userId, true))) {
            UIUtils.displayLongToast(context.getString(
                    R.string.batch_uninstall_other_user_requires_privilege, packageName, userId));
            return false;
        }
        Intent intent = getIntent(packageName);
        try {
            if (userId == UserHandleHidden.myUserId()) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
            } else {
                ActivityManagerCompat.startActivity(intent, userId);
            }
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Could not open Android's uninstaller for %s (user %d).", e, packageName, userId);
            UIUtils.displayLongToast(context.getString(R.string.error_with_details, e.getLocalizedMessage()));
            return false;
        }
    }
}
