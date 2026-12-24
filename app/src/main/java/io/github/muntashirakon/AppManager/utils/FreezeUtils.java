// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.utils;

import android.Manifest;
import android.annotation.UserIdInt;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.RemoteException;
import android.os.UserHandleHidden;

import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

import io.github.muntashirakon.AppManager.BuildConfig;
import io.github.muntashirakon.AppManager.compat.ApplicationInfoCompat;
import io.github.muntashirakon.AppManager.compat.ManifestCompat;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.db.AppsDb;
import io.github.muntashirakon.AppManager.db.entity.FreezeType;
import io.github.muntashirakon.AppManager.dhizuku.DhizukuCapabilities;
import io.github.muntashirakon.AppManager.dhizuku.DhizukuOps;
import io.github.muntashirakon.AppManager.revert.OsRevertMonitor;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.settings.Prefs;

public final class FreezeUtils {
    @IntDef({FREEZE_DISABLE, FREEZE_SUSPEND, FREEZE_HIDE, FREEZE_ADV_SUSPEND})
    @Retention(RetentionPolicy.SOURCE)
    public @interface FreezeMethod {
    }

    public static final int FREEZE_DISABLE = 1;
    public static final int FREEZE_SUSPEND = 1 << 1;
    public static final int FREEZE_HIDE = 1 << 2;
    public static final int FREEZE_ADV_SUSPEND = 1 << 3;

    @VisibleForTesting
    public interface FreezeBackend {
        boolean isHidden(@NonNull String packageName, @UserIdInt int userId) throws RemoteException;

        void setHidden(@NonNull String packageName, @UserIdInt int userId, boolean hide) throws RemoteException;

        boolean isSuspended(@NonNull String packageName, @UserIdInt int userId) throws RemoteException;

        void setSuspended(@NonNull String packageName, @UserIdInt int userId, boolean suspend) throws RemoteException;

        int getEnabledSetting(@NonNull String packageName, @UserIdInt int userId) throws RemoteException;

        void setEnabledSetting(@NonNull String packageName, @UserIdInt int userId, int newState) throws RemoteException;
    }

    private static final FreezeBackend SYSTEM_BACKEND = new FreezeBackend() {
        @Override
        public boolean isHidden(@NonNull String packageName, @UserIdInt int userId) throws RemoteException {
            return PackageManagerCompat.isPackageHidden(packageName, userId);
        }

        @Override
        public void setHidden(@NonNull String packageName, @UserIdInt int userId, boolean hide) throws RemoteException {
            PackageManagerCompat.hidePackage(packageName, userId, hide);
        }

        @Override
        public boolean isSuspended(@NonNull String packageName, @UserIdInt int userId) throws RemoteException {
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                    && PackageManagerCompat.isPackageSuspended(packageName, userId);
        }

        @Override
        public void setSuspended(@NonNull String packageName, @UserIdInt int userId, boolean suspend)
                throws RemoteException {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                PackageManagerCompat.suspendPackages(new String[]{packageName}, userId, suspend);
            }
        }

        @Override
        public int getEnabledSetting(@NonNull String packageName, @UserIdInt int userId) {
            return PackageManagerCompat.getApplicationEnabledSetting(packageName, userId);
        }

        @Override
        public void setEnabledSetting(@NonNull String packageName, @UserIdInt int userId, int newState)
                throws RemoteException {
            PackageManagerCompat.setApplicationEnabledSetting(packageName, newState, 0, userId);
        }
    };

    @Nullable
    private static volatile FreezeBackend sTestingBackend;

    @VisibleForTesting
    public static void setTestingBackend(@Nullable FreezeBackend backend) {
        sTestingBackend = backend;
    }

    @NonNull
    private static FreezeBackend backend() {
        FreezeBackend testing = sTestingBackend;
        return testing != null ? testing : SYSTEM_BACKEND;
    }

    /**
     * Whether {@code method} is exactly one of the defined freeze methods. Used to reject an
     * out-of-range value from an imported snapshot before it is written to the database.
     */
    public static boolean isValidFreezeMethod(int method) {
        return method == FREEZE_DISABLE || method == FREEZE_SUSPEND
                || method == FREEZE_HIDE || method == FREEZE_ADV_SUSPEND;
    }

    @WorkerThread
    public static void storeFreezeMethod(@NonNull String packageName, @FreezeMethod int freezeType) {
        AppsDb.getInstance().freezeTypeDao().insert(new FreezeType(packageName, freezeType));
    }

    @WorkerThread
    public static void deleteFreezeMethod(@NonNull String packageName) {
        AppsDb.getInstance().freezeTypeDao().delete(packageName);
    }

    @WorkerThread
    @FreezeMethod
    @Nullable
    public static Integer loadFreezeMethod(@Nullable String packageName) {
        if (packageName != null) {
            FreezeType freezeType;
            freezeType = AppsDb.getInstance().freezeTypeDao().get(packageName);
            if (freezeType != null) {
                return freezeType.type;
            }
        }
        // No package-specific freezing method exists
        return null;
    }

    public static boolean isFrozen(@NonNull ApplicationInfo applicationInfo) {
        // An app is frozen if one of the following operations return true: suspend, disable or hide
        if (!applicationInfo.enabled) {
            return true;
        }
        if (ApplicationInfoCompat.isSuspended(applicationInfo)) {
            return true;
        }
        return ApplicationInfoCompat.isHidden(applicationInfo);
    }

    public static boolean isFrozen(@NonNull String packageName, @UserIdInt int userId) {
        try {
            ApplicationInfo applicationInfo = PackageManagerCompat.getApplicationInfo(packageName,
                    PackageManagerCompat.MATCH_UNINSTALLED_PACKAGES
                            | PackageManagerCompat.MATCH_STATIC_SHARED_AND_SDK_LIBRARIES, userId);
            return isFrozen(applicationInfo);
        } catch (Throwable e) {
            return false;
        }
    }

    @Deprecated
    public static void freeze(@NonNull String packageName, @UserIdInt int userId) throws RemoteException {
        freeze(packageName, userId, Prefs.Blocking.getDefaultFreezingMethod());
    }

    public static void freeze(@NonNull String packageName, @UserIdInt int userId, @FreezeMethod int freezeType)
            throws RemoteException {
        if (BuildConfig.APPLICATION_ID.equals(packageName) && userId == UserHandleHidden.myUserId()) {
            throw new RemoteException("Could not freeze myself.");
        }
        Integer dhizukuMethod = getDhizukuFreezeMethod(freezeType, userId);
        if (dhizukuMethod != null) {
            if (freezeType == FREEZE_ADV_SUSPEND
                    && SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.FORCE_STOP_PACKAGES)) {
                PackageManagerCompat.forceStopPackage(packageName, userId);
            }
            if (dhizukuMethod == FREEZE_SUSPEND && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                DhizukuOps.setSuspended(packageName, userId, true);
                OwnSuspensionStore.recordSuspended(ContextUtils.getContext(), packageName, userId);
            } else {
                DhizukuOps.setHidden(packageName, userId, true);
            }
            OsRevertMonitor.watchFreeze(ContextUtils.getContext(), packageName, userId, true);
            return;
        }
        if (sTestingBackend != null) {
            if (freezeType == FREEZE_HIDE) {
                sTestingBackend.setHidden(packageName, userId, true);
                return;
            } else if ((freezeType == FREEZE_SUSPEND || freezeType == FREEZE_ADV_SUSPEND)
                    && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                sTestingBackend.setSuspended(packageName, userId, true);
                OwnSuspensionStore.recordSuspended(ContextUtils.getContext(), packageName, userId);
                return;
            }
            sTestingBackend.setEnabledSetting(packageName, userId,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER);
            return;
        }
        if (freezeType == FREEZE_HIDE) {
            if (SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.MANAGE_USERS)) {
                PackageManagerCompat.hidePackage(packageName, userId, true);
                OsRevertMonitor.watchFreeze(ContextUtils.getContext(), packageName, userId, true);
                return;
            }
            // No permission, fall-through
        } else if ((freezeType == FREEZE_SUSPEND || freezeType == FREEZE_ADV_SUSPEND) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            if (freezeType == FREEZE_ADV_SUSPEND) {
                // Force-stop app
                if (SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.FORCE_STOP_PACKAGES)) {
                    PackageManagerCompat.forceStopPackage(packageName, userId);
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                if (SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.SUSPEND_APPS)) {
                    PackageManagerCompat.suspendPackages(new String[]{packageName}, userId, true);
                    OwnSuspensionStore.recordSuspended(ContextUtils.getContext(), packageName, userId);
                    OsRevertMonitor.watchFreeze(ContextUtils.getContext(), packageName, userId, true);
                    return;
                }
                // No permission, fall-through
            } else {
                if (SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.MANAGE_USERS)) {
                    PackageManagerCompat.suspendPackages(new String[]{packageName}, userId, true);
                    OwnSuspensionStore.recordSuspended(ContextUtils.getContext(), packageName, userId);
                    OsRevertMonitor.watchFreeze(ContextUtils.getContext(), packageName, userId, true);
                    return;
                }
                // No permission, fall-through
            }
        }
        PackageManagerCompat.setApplicationEnabledSetting(packageName, PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER, 0, userId);
        OsRevertMonitor.watchFreeze(ContextUtils.getContext(), packageName, userId, true);
    }

    public static void unfreeze(@NonNull String packageName, @UserIdInt int userId) throws RemoteException {
        unfreezeRespectingExternalPause(packageName, userId);
    }

    /**
     * Unfreezes {@code packageName} for {@code userId} while leaving any suspension applied by
     * another app/tool untouched.
     *
     * @return {@code true} if no external suspension remains on the package, or {@code false} when
     *         an external pause was preserved untouched.
     */
    public static boolean unfreezeRespectingExternalPause(@NonNull String packageName, @UserIdInt int userId)
            throws RemoteException {
        return unfreezeInternal(packageName, userId, false);
    }

    /**
     * Explicitly lifts a suspension even when it was not recorded by AppManagerNG, leaving hidden
     * and disabled states untouched. Verifies via read-back that the package is no longer suspended.
     */
    public static void liftExternalSuspension(@NonNull String packageName, @UserIdInt int userId)
            throws RemoteException {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return;
        }
        if (sTestingBackend == null
                && !SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.MANAGE_USERS)
                && DhizukuOps.canRun(DhizukuCapabilities.Operation.SUSPEND_APPS, userId)) {
            if (DhizukuOps.isSuspended(packageName, userId)) {
                DhizukuOps.setSuspended(packageName, userId, false);
                if (DhizukuOps.isSuspended(packageName, userId)) {
                    throw new RemoteException("Package is still suspended after lift attempt: "
                            + packageName + " (user " + userId + ").");
                }
            }
            OwnSuspensionStore.clearSuspended(ContextUtils.getContext(), packageName, userId);
            if (!DhizukuOps.isHidden(packageName, userId) && !isPackageDisabledForUser(packageName, userId)) {
                OsRevertMonitor.watchFreeze(ContextUtils.getContext(), packageName, userId, false);
            }
            return;
        }
        FreezeBackend b = backend();
        if (b.isSuspended(packageName, userId)) {
            b.setSuspended(packageName, userId, false);
            if (b.isSuspended(packageName, userId)) {
                throw new RemoteException("Package is still suspended after lift attempt: "
                        + packageName + " (user " + userId + ").");
            }
        }
        OwnSuspensionStore.clearSuspended(ContextUtils.getContext(), packageName, userId);
        if (!b.isHidden(packageName, userId)
                && !isDisabledSetting(b.getEnabledSetting(packageName, userId))) {
            OsRevertMonitor.watchFreeze(ContextUtils.getContext(), packageName, userId, false);
        }
    }

    private static boolean isDisabledSetting(int enabledSetting) {
        return enabledSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                || enabledSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                || enabledSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED;
    }

    private static boolean isPackageDisabledForUser(@NonNull String packageName, @UserIdInt int userId) {
        try {
            return isDisabledSetting(PackageManagerCompat.getApplicationEnabledSetting(packageName, userId));
        } catch (Throwable ignored) {
            try {
                return isDisabledSetting(ContextUtils.getContext().getPackageManager()
                        .getApplicationEnabledSetting(packageName));
            } catch (Throwable ignored2) {
                return false;
            }
        }
    }

    private static boolean unfreezeInternal(@NonNull String packageName,
                                            @UserIdInt int userId,
                                            boolean includeExternalSuspension) throws RemoteException {
        if (sTestingBackend == null
                && !SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.MANAGE_USERS)
                && DhizukuOps.canRun(DhizukuCapabilities.Operation.HIDE_APPS, userId)) {
            boolean preservedExternal = unfreezeThroughDhizuku(packageName, userId, includeExternalSuspension);
            if (!preservedExternal) {
                OsRevertMonitor.watchFreeze(ContextUtils.getContext(), packageName, userId, false);
            }
            return !preservedExternal;
        }
        FreezeBackend b = backend();
        boolean preservedExternalSuspension = false;
        // Ignore checking preference, unfreeze for all types except external suspensions
        if (b.isHidden(packageName, userId)) {
            b.setHidden(packageName, userId, false);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            if (b.isSuspended(packageName, userId)) {
                OwnSuspensionStore.migratePreTrackingSuspensionsIfNeeded(ContextUtils.getContext(), b::isSuspended);
                boolean ownSuspension = OwnSuspensionStore.isOwnedByAppManager(
                        ContextUtils.getContext(), packageName, userId);
                if (includeExternalSuspension || ownSuspension) {
                    b.setSuspended(packageName, userId, false);
                    if (b.isSuspended(packageName, userId)) {
                        throw new RemoteException("Package is still suspended after unfreeze: "
                                + packageName + " (user " + userId + ").");
                    }
                    OwnSuspensionStore.clearSuspended(ContextUtils.getContext(), packageName, userId);
                } else {
                    preservedExternalSuspension = true;
                }
            } else {
                OwnSuspensionStore.clearSuspended(ContextUtils.getContext(), packageName, userId);
            }
        }
        if (b.getEnabledSetting(packageName, userId) != PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
            b.setEnabledSetting(packageName, userId, PackageManager.COMPONENT_ENABLED_STATE_ENABLED);
        }
        if (!preservedExternalSuspension) {
            OsRevertMonitor.watchFreeze(ContextUtils.getContext(), packageName, userId, false);
        }
        return !preservedExternalSuspension;
    }

    /**
     * The method to freeze with through Dhizuku, or {@code null} when the current mode can do
     * {@code freezeType} itself or Dhizuku can't help. Dhizuku can hide and suspend apps but can't
     * disable them, so the disable method hides when the mode can't disable.
     */
    @Nullable
    private static Integer getDhizukuFreezeMethod(@FreezeMethod int freezeType, @UserIdInt int userId) {
        if (!DhizukuOps.canRun(DhizukuCapabilities.Operation.HIDE_APPS, userId)) {
            return null;
        }
        if ((freezeType == FREEZE_SUSPEND || freezeType == FREEZE_ADV_SUSPEND)
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            boolean modeCanSuspend = SelfPermissions.checkSelfOrRemotePermission(
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                            ? ManifestCompat.permission.SUSPEND_APPS
                            : ManifestCompat.permission.MANAGE_USERS);
            if (modeCanSuspend) {
                return null;
            }
            if (DhizukuOps.canRun(DhizukuCapabilities.Operation.SUSPEND_APPS, userId)) {
                return FREEZE_SUSPEND;
            }
        } else if (freezeType == FREEZE_HIDE) {
            return SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.MANAGE_USERS)
                    ? null : FREEZE_HIDE;
        }
        // The old path disables the app when the mode can
        if (SelfPermissions.checkSelfOrRemotePermission(Manifest.permission.CHANGE_COMPONENT_ENABLED_STATE)) {
            return null;
        }
        return FREEZE_HIDE;
    }

    private static boolean unfreezeThroughDhizuku(@NonNull String packageName,
                                                  @UserIdInt int userId,
                                                  boolean includeExternalSuspension)
            throws RemoteException {
        boolean preservedExternalSuspension = false;
        if (DhizukuOps.isHidden(packageName, userId)) {
            DhizukuOps.setHidden(packageName, userId, false);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                && DhizukuOps.canRun(DhizukuCapabilities.Operation.SUSPEND_APPS, userId)) {
            if (DhizukuOps.isSuspended(packageName, userId)) {
                OwnSuspensionStore.migratePreTrackingSuspensionsIfNeeded(
                        ContextUtils.getContext(), DhizukuOps::isSuspended);
                boolean ownSuspension = OwnSuspensionStore.isOwnedByAppManager(
                        ContextUtils.getContext(), packageName, userId);
                if (includeExternalSuspension || ownSuspension) {
                    DhizukuOps.setSuspended(packageName, userId, false);
                    if (DhizukuOps.isSuspended(packageName, userId)) {
                        throw new RemoteException("Package is still suspended after unfreeze: "
                                + packageName + " (user " + userId + ").");
                    }
                    OwnSuspensionStore.clearSuspended(ContextUtils.getContext(), packageName, userId);
                } else {
                    preservedExternalSuspension = true;
                }
            } else {
                OwnSuspensionStore.clearSuspended(ContextUtils.getContext(), packageName, userId);
            }
        }
        int enabledSetting;
        try {
            enabledSetting = ContextUtils.getContext().getPackageManager().getApplicationEnabledSetting(packageName);
        } catch (IllegalArgumentException e) {
            // Not visible to this app, so there's nothing to re-enable that could be seen here
            return preservedExternalSuspension;
        }
        if (enabledSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                || enabledSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                || enabledSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED) {
            if (!SelfPermissions.checkSelfOrRemotePermission(Manifest.permission.CHANGE_COMPONENT_ENABLED_STATE)) {
                throw new RemoteException(packageName + " is disabled. Re-enabling a disabled app needs root, ADB or Shizuku.");
            }
            PackageManagerCompat.setApplicationEnabledSetting(packageName, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, 0, userId);
        }
        return preservedExternalSuspension;
    }
}
