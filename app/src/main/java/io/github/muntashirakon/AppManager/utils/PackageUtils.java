// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.utils;

import static io.github.muntashirakon.AppManager.compat.PackageManagerCompat.MATCH_DISABLED_COMPONENTS;
import static io.github.muntashirakon.AppManager.compat.PackageManagerCompat.MATCH_UNINSTALLED_PACKAGES;
import static io.github.muntashirakon.AppManager.utils.UIUtils.getBoldString;
import static io.github.muntashirakon.AppManager.utils.UIUtils.getColoredText;
import static io.github.muntashirakon.AppManager.utils.UIUtils.getMonospacedText;
import static io.github.muntashirakon.AppManager.utils.UIUtils.getPrimaryText;
import static io.github.muntashirakon.AppManager.utils.UIUtils.getStyledKeyValue;
import static io.github.muntashirakon.AppManager.utils.UIUtils.getTitleText;

import android.annotation.SuppressLint;
import android.annotation.UserIdInt;
import android.app.AppOpsManager;
import android.app.usage.IStorageStatsManager;
import android.app.usage.StorageStats;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ComponentInfo;
import android.content.pm.IPackageManager;
import android.content.pm.IPackageStatsObserver;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PackageManager.NameNotFoundException;
import android.content.pm.SigningInfo;
import android.os.Build;
import android.os.PowerManager;
import android.os.RemoteException;
import android.os.UserHandleHidden;
import android.os.storage.StorageManagerHidden;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.util.Pair;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresPermission;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;
import androidx.core.content.pm.PackageInfoCompat;

import com.android.apksig.ApkVerifier;
import com.android.apksig.apk.ApkFormatException;

import org.jetbrains.annotations.Contract;

import java.io.File;
import java.io.IOException;
import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.security.cert.CertificateEncodingException;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateNotYetValidException;
import java.security.cert.X509Certificate;
import java.security.interfaces.ECPublicKey;
import java.security.interfaces.RSAPublicKey;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import aosp.libcore.util.EmptyArray;
import aosp.libcore.util.HexEncoding;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.apk.signing.Signer;
import io.github.muntashirakon.AppManager.apk.signing.SignerInfo;
import io.github.muntashirakon.AppManager.compat.AppOpsManagerCompat;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.db.entity.App;
import io.github.muntashirakon.AppManager.db.entity.Backup;
import io.github.muntashirakon.AppManager.db.utils.AppDb;
import io.github.muntashirakon.AppManager.db.utils.AppDbRefreshQueue;
import io.github.muntashirakon.AppManager.ipc.ProxyBinder;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.main.ApplicationItem;
import io.github.muntashirakon.AppManager.misc.OidMap;
import io.github.muntashirakon.AppManager.rules.RuleType;
import io.github.muntashirakon.AppManager.rules.compontents.ComponentUtils;
import io.github.muntashirakon.AppManager.runner.Runner;
import io.github.muntashirakon.AppManager.runner.RunnerUtils;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.types.PackageSizeInfo;
import io.github.muntashirakon.AppManager.types.UserPackagePair;
import io.github.muntashirakon.AppManager.users.Users;
import io.github.muntashirakon.AppManager.utils.appearance.ColorCodes;

public final class PackageUtils {
    public static final String TAG = PackageUtils.class.getSimpleName();

    @NonNull
    public static ArrayList<UserPackagePair> getUserPackagePairs(@NonNull List<ApplicationItem> applicationItems) {
        java.util.LinkedHashSet<UserPackagePair> uniquePairs = new java.util.LinkedHashSet<>();
        int currentUser = UserHandleHidden.myUserId();
        for (ApplicationItem item : applicationItems) {
            if (item.userIds.length > 0) {
                for (int userId : item.userIds) {
                    uniquePairs.add(new UserPackagePair(item.packageName, userId));
                }
            } else {
                uniquePairs.add(new UserPackagePair(item.packageName, currentUser));
            }
        }
        return new ArrayList<>(uniquePairs);
    }

    /**
     * List all applications stored in App Manager database as well as from the system.
     *
     * @param loadInBackground Retrieve applications from the system using the given thread instead of the current thread.
     * @param loadBackups      Load/List backup metadata
     * @return List of applications, which could be the cached version if the executor parameter is {@code null}.
     */
    @WorkerThread
    @NonNull
    public static List<ApplicationItem> getInstalledOrBackedUpApplicationsFromDb(@NonNull Context context,
                                                                                 boolean loadInBackground,
                                                                                 boolean loadBackups) {
        return getInstalledOrBackedUpApplicationsFromDb(context, loadInBackground, loadBackups, null);
    }

    @WorkerThread
    @NonNull
    public static List<ApplicationItem> getInstalledOrBackedUpApplicationsFromDb(
            @NonNull Context context, boolean loadInBackground, boolean loadBackups,
            @Nullable PackageEnumerationCallback enumerationCallback) {
        HashMap<String, ApplicationItem> applicationItems = new HashMap<>();
        AppDb appDb = new AppDb();
        List<App> apps = appDb.getAllApplications();
        if (loadInBackground && apps.isEmpty()) {
            // Force-load in foreground
            loadInBackground = false;
        }
        if (!loadInBackground) {
            PowerManager.WakeLock wakeLock = CpuUtils.getPartialWakeLock("appDbUpdater");
            try {
                wakeLock.acquire();
                // Load app list for the first time
                Log.d(TAG, "Loading apps for the first time.");
                PackageManagerCompat.PackageEnumerationWarning warning
                        = appDb.loadInstalledOrBackedUpApplications(context);
                if (enumerationCallback != null) {
                    enumerationCallback.onPackageEnumerationComplete(warning);
                }
                apps = appDb.getAllApplications();
            } finally {
                CpuUtils.releaseWakeLock(wakeLock);
            }
        }
        Map<String, Backup> backups = appDb.getBackups(false);
        mergeApplicationItems(applicationItems, apps, backups);
        // Add rest of the backups
        for (String packageName : backups.keySet()) {
            Backup backup = backups.get(packageName);
            if (backup == null) continue;
            ApplicationItem item = new ApplicationItem();
            item.packageName = backup.packageName;
            applicationItems.put(backup.packageName, item);
            item.backup = backup;
            item.versionName = backup.versionName;
            item.versionCode = backup.versionCode;
            item.label = backup.label;
            item.firstInstallTime = backup.backupTime;
            item.lastUpdateTime = backup.backupTime;
            item.isUser = !backup.isSystem;
            item.isDisabled = false;
            item.isInstalled = false;
            item.isOnlyDataInstalled = false;
            item.hasSplits = backup.hasSplits;
            item.hasKeystore = backup.hasKeyStore;
            item.generateOtherInfo();
        }
        if (loadInBackground) {
            // Update list of apps safely in the background. A refresh already running covers this load's request
            // through the one queued after it, so loads never stack up full refreshes (#93).
            AppDbRefreshHolder.QUEUE.request(loadBackups, enumerationCallback);
        }
        return new ArrayList<>(applicationItems.values());
    }

    private static final class AppDbRefreshHolder {
        static final AppDbRefreshQueue QUEUE = new AppDbRefreshQueue(ThreadUtils::postOnBackgroundThread,
                loadBackups -> {
                    Context context = ContextUtils.getContext();
                    PowerManager.WakeLock wakeLock = CpuUtils.getPartialWakeLock("appDbUpdater");
                    try {
                        wakeLock.acquire();
                        AppDb appDb = new AppDb();
                        if (loadBackups) {
                            return appDb.loadInstalledOrBackedUpApplications(context);
                        }
                        return appDb.updateApplications(context);
                    } finally {
                        CpuUtils.releaseWakeLock(wakeLock);
                    }
                });
    }

    /**
     * Folds the database's rows, one per package and user, into one list row per package. An
     * installed copy wins, the current user's first. A package installed for no user keeps its first
     * copy, with the current user's label when it has one, and the users it was found for, so an
     * archived copy can be looked up.
     */
    @VisibleForTesting(otherwise = VisibleForTesting.PACKAGE_PRIVATE)
    public static void mergeApplicationItems(@NonNull Map<String, ApplicationItem> applicationItems,
                                             @NonNull List<App> apps, @NonNull Map<String, Backup> backups) {
        int thisUser = UserHandleHidden.myUserId();
        // Get application items from apps
        for (App app : apps) {
            ApplicationItem item;
            ApplicationItem oldItem = applicationItems.get(app.packageName);
            if (app.isInstalled) {
                boolean newItem = oldItem == null || !oldItem.isInstalled;
                if (oldItem != null) {
                    // Item already exists
                    item = oldItem;
                } else {
                    // Item doesn't exist
                    item = new ApplicationItem();
                    applicationItems.put(app.packageName, item);
                    item.packageName = app.packageName;
                }
                if (newItem) {
                    // This load records no other per-user state for installed rows
                    item.uninstalledUserIds = EmptyArray.INT;
                    // Only installed copies count once one is found, whatever order the users come in
                    item.hasKeystore = false;
                }
                item.userIds = ArrayUtils.appendInt(item.userIds, app.userId);
                // Each installed copy's state, as a one-package refresh records it, so the row's
                // per-user summary and tint don't change with the next full load
                if (app.isEnabled) {
                    item.enabledUserIds = ArrayUtils.appendInt(item.enabledUserIds, app.userId);
                } else {
                    item.disabledUserIds = ArrayUtils.appendInt(item.disabledUserIds, app.userId);
                }
                item.isInstalled = true;
                item.isOnlyDataInstalled = false;
                item.openCount += app.openCount;
                item.screenTime += app.screenTime;
                if (item.lastUsageTime == 0L || item.lastUsageTime < app.lastUsageTime) {
                    item.lastUsageTime = app.lastUsageTime;
                }
                item.hasKeystore |= app.hasKeystore;
                item.usesSaf |= app.usesSaf;
                if (app.ssaid != null) {
                    item.ssaid = app.ssaid;
                }
                item.totalSize += app.codeSize + app.dataSize;
                item.dataUsage += app.wifiDataUsage + app.mobileDataUsage;
                if (!newItem && app.userId != thisUser) {
                    // This user has the highest priority
                    continue;
                }
            } else {
                // App not installed but may be installed in other profiles
                if (oldItem != null) {
                    if (oldItem.isInstalled) {
                        // Installed for another user, whose copy the row shows
                        continue;
                    }
                    oldItem.uninstalledUserIds = ArrayUtils.appendInt(oldItem.uninstalledUserIds, app.userId);
                    // Any user's copy counts, whichever comes first
                    oldItem.hasKeystore |= app.hasKeystore;
                    if (app.userId == thisUser && !app.packageName.equals(app.packageLabel)) {
                        // Android keeps an archived app's launcher name for the user it was archived
                        // for only, so only this user's copy has it
                        oldItem.label = app.packageLabel;
                    }
                    // Item exists, use the previous status
                    continue;
                } else {
                    // Item doesn't exist. Remember the user so an archived copy can be found.
                    item = new ApplicationItem();
                    item.packageName = app.packageName;
                    item.uninstalledUserIds = ArrayUtils.appendInt(item.uninstalledUserIds, app.userId);
                    applicationItems.put(app.packageName, item);
                    item.isInstalled = false;
                    item.isOnlyDataInstalled = app.isOnlyDataInstalled;
                    item.hasKeystore |= app.hasKeystore;
                }
            }
            Backup backup = backups.remove(item.packageName);
            if (backup != null) {
                // A second pass for this user's copy finds it already taken
                item.backup = backup;
            }
            item.flags = app.flags;
            item.uid = app.uid;
            item.debuggable = app.isDebuggable();
            item.isUser = !app.isSystemApp();
            item.isDisabled = !app.isEnabled;
            item.label = app.packageLabel;
            item.targetSdk = app.sdk;
            item.versionName = app.versionName;
            item.versionCode = app.versionCode;
            item.sharedUserId = app.sharedUserId;
            item.sha = new Pair<>(app.certName, app.certAlgo);
            item.firstInstallTime = app.firstInstallTime;
            item.lastUpdateTime = app.lastUpdateTime;
            item.hasActivities = app.hasActivities;
            item.hasSplits = app.hasSplits;
            item.blockedCount = app.rulesCount;
            item.trackerCount = app.trackerCount;
            item.lastActionTime = app.lastActionTime;
            item.generateOtherInfo();
        }
    }

    public interface PackageEnumerationCallback {
        void onPackageEnumerationComplete(
                @Nullable PackageManagerCompat.PackageEnumerationWarning warning);
    }

    @NonNull
    public static List<PackageInfo> getAllPackages(int flags) {
        return getAllPackages(flags, false);
    }

    @NonNull
    public static List<PackageInfo> getAllPackages(int flags, boolean currentUserOnly) {
        if (currentUserOnly) {
            return PackageManagerCompat.getInstalledPackages(flags, UserHandleHidden.myUserId());
        }
        List<PackageInfo> packageInfoList = new ArrayList<>();
        for (int userId : Users.getUsersIds()) {
            if (!SelfPermissions.checkCrossUserPermission(userId, false)) {
                // No support for cross user
                continue;
            }
            packageInfoList.addAll(PackageManagerCompat.getInstalledPackages(flags, userId));
            if (ThreadUtils.isInterrupted()) {
                break;
            }
        }
        return packageInfoList;
    }


    @NonNull
    public static List<ApplicationInfo> getAllApplications(int flags) {
        return getAllApplications(flags, false);
    }

    @NonNull
    public static List<ApplicationInfo> getAllApplications(int flags, boolean currentUserOnly) {
        if (currentUserOnly) {
            return ExUtils.requireNonNullElse(() -> PackageManagerCompat.getInstalledApplications(flags,
                    UserHandleHidden.myUserId()), Collections.emptyList());
        }
        List<ApplicationInfo> applicationInfoList = new ArrayList<>();
        for (int userId : Users.getUsersIds()) {
            try {
                applicationInfoList.addAll(PackageManagerCompat.getInstalledApplications(flags, userId));
                if (ThreadUtils.isInterrupted()) {
                    break;
                }
            } catch (RemoteException ignore) {
            }
        }
        return applicationInfoList;
    }

    @WorkerThread
    @RequiresPermission("android.permission.PACKAGE_USAGE_STATS")
    @Nullable
    public static PackageSizeInfo getPackageSizeInfo(@NonNull Context context, @NonNull String packageName,
                                                     @UserIdInt int userHandle, @Nullable UUID storageUuid) {
        AtomicReference<PackageSizeInfo> packageSizeInfo = new AtomicReference<>();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            CountDownLatch waitForStats = new CountDownLatch(1);
            try {
                IPackageManager pm;
                if (UserHandleHidden.myUserId() == userHandle) {
                    // Since GET_PACKAGE_SIZE is a normal permission, there's no need to use a privileged service
                    pm = PackageManagerCompat.getUnprivilegedPackageManager();
                } else {
                    // May return SecurityException in the ADB mode
                    pm = PackageManagerCompat.getPackageManager();
                }
                pm.getPackageSizeInfo(packageName, userHandle,
                        new IPackageStatsObserver.Stub() {
                            @Override
                            public void onGetStatsCompleted(final android.content.pm.PackageStats pStats, boolean succeeded) {
                                try {
                                    if (succeeded) packageSizeInfo.set(new PackageSizeInfo(pStats));
                                } finally {
                                    waitForStats.countDown();
                                }
                            }
                        });
                waitForStats.await(5, TimeUnit.SECONDS);
            } catch (RemoteException | InterruptedException | SecurityException e) {
                Log.e(TAG, e);
            }
        } else {
            try {
                IStorageStatsManager storageStatsManager = IStorageStatsManager.Stub.asInterface(ProxyBinder
                        .getService(Context.STORAGE_STATS_SERVICE));
                String uuidString = storageUuid != null ? StorageManagerHidden.convert(storageUuid) : null;
                StorageStats storageStats = storageStatsManager.queryStatsForPackage(uuidString, packageName,
                        userHandle, context.getPackageName());
                packageSizeInfo.set(new PackageSizeInfo(packageName, storageStats, userHandle));
            } catch (Throwable e) {
                Log.w(TAG, e);
            }
        }
        return packageSizeInfo.get();
    }

    @NonNull
    public static HashMap<String, RuleType> collectComponentClassNames(String packageName, @UserIdInt int userHandle) {
        try {
            PackageInfo packageInfo = PackageManagerCompat.getPackageInfo(packageName,
                    PackageManager.GET_ACTIVITIES | PackageManager.GET_RECEIVERS | PackageManager.GET_PROVIDERS
                            | MATCH_DISABLED_COMPONENTS | MATCH_UNINSTALLED_PACKAGES | PackageManager.GET_SERVICES
                            | PackageManagerCompat.MATCH_STATIC_SHARED_AND_SDK_LIBRARIES,
                    userHandle);
            return collectComponentClassNames(packageInfo);
        } catch (Throwable e) {
            Log.w(TAG, e);
        }
        return new HashMap<>();
    }

    @NonNull
    public static HashMap<String, RuleType> collectComponentClassNames(@Nullable PackageInfo packageInfo) {
        HashMap<String, RuleType> componentClasses = new HashMap<>();
        if (packageInfo == null) return componentClasses;
        // Add activities
        if (packageInfo.activities != null) {
            for (ActivityInfo activityInfo : packageInfo.activities) {
                componentClasses.put(activityInfo.name, RuleType.ACTIVITY);
            }
        }
        // Add others
        if (packageInfo.services != null) {
            for (ComponentInfo componentInfo : packageInfo.services)
                componentClasses.put(componentInfo.name, RuleType.SERVICE);
        }
        if (packageInfo.receivers != null) {
            for (ComponentInfo componentInfo : packageInfo.receivers)
                componentClasses.put(componentInfo.name, RuleType.RECEIVER);
        }
        if (packageInfo.providers != null) {
            for (ComponentInfo componentInfo : packageInfo.providers)
                componentClasses.put(componentInfo.name, RuleType.PROVIDER);
        }
        return componentClasses;
    }

    @NonNull
    public static HashMap<String, RuleType> getFilteredComponents(String packageName, @UserIdInt int userHandle, String[] signatures) {
        HashMap<String, RuleType> filteredComponents = new HashMap<>();
        HashMap<String, RuleType> components = collectComponentClassNames(packageName, userHandle);
        for (String componentName : components.keySet()) {
            for (String signature : signatures) {
                if (componentName.startsWith(signature) || componentName.contains(signature)) {
                    filteredComponents.put(componentName, components.get(componentName));
                }
            }
        }
        return filteredComponents;
    }

    @NonNull
    public static Collection<Integer> getFilteredAppOps(String packageName, @UserIdInt int userHandle, @NonNull int[] appOps, int mode) {
        List<Integer> filteredAppOps = new ArrayList<>();
        AppOpsManagerCompat appOpsManager = new AppOpsManagerCompat();
        int uid = PackageUtils.getAppUid(new UserPackagePair(packageName, userHandle));
        for (int appOp : appOps) {
            try {
                if (appOpsManager.checkOperationRaw(appOp, uid, packageName) != mode) {
                    filteredAppOps.add(appOp);
                }
            } catch (Exception e) {
                Log.w(TAG, e);
            }
        }
        return filteredAppOps;
    }

    @NonNull
    public static HashMap<String, RuleType> getUserDisabledComponentsForPackage(String packageName, @UserIdInt int userId) {
        HashMap<String, RuleType> componentClasses = collectComponentClassNames(packageName, userId);
        HashMap<String, RuleType> disabledComponents = new HashMap<>();
        for (String componentName : componentClasses.keySet()) {
            try {
                if (isComponentDisabledByUser(packageName, componentName, userId)) {
                    disabledComponents.put(componentName, componentClasses.get(componentName));
                }
            } catch (NameNotFoundException ignore) {
                // Component unavailable
            }
        }
        disabledComponents.putAll(ComponentUtils.getIFWRulesForPackage(packageName));
        return disabledComponents;
    }

    @SuppressLint("SwitchIntDef")
    public static boolean isComponentDisabledByUser(@NonNull String packageName, @NonNull String componentClassName,
                                                    @UserIdInt int userId)
            throws SecurityException, NameNotFoundException {
        try {
            ComponentName componentName = new ComponentName(packageName, componentClassName);
            switch (PackageManagerCompat.getComponentEnabledSetting(componentName, userId)) {
                case PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER:
                    return true;
                case PackageManager.COMPONENT_ENABLED_STATE_DISABLED:
                case PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED:
                case PackageManager.COMPONENT_ENABLED_STATE_ENABLED:
                case PackageManager.COMPONENT_ENABLED_STATE_DEFAULT:
                default:
                    return false;
            }
        } catch (IllegalArgumentException e) {
            throw (NameNotFoundException) new NameNotFoundException(e.getMessage()).initCause(e);
        }
    }

    @Nullable
    public static String[] getPermissionsForPackage(String packageName, @UserIdInt int userId)
            throws NameNotFoundException, RemoteException {
        PackageInfo info = PackageManagerCompat.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS
                | PackageManagerCompat.MATCH_STATIC_SHARED_AND_SDK_LIBRARIES, userId);
        return info.requestedPermissions;
    }

    @NonNull
    public static String getPackageLabel(@NonNull PackageManager pm, String packageName) {
        try {
            @SuppressLint("WrongConstant")
            ApplicationInfo applicationInfo = pm.getApplicationInfo(packageName, MATCH_UNINSTALLED_PACKAGES);
            return pm.getApplicationLabel(applicationInfo).toString();
        } catch (NameNotFoundException ignore) {
        }
        return packageName;
    }

    @NonNull
    public static CharSequence getPackageLabel(@NonNull PackageManager pm, String packageName, int userHandle) {
        try {
            ApplicationInfo applicationInfo = PackageManagerCompat.getApplicationInfo(packageName,
                    PackageManagerCompat.MATCH_STATIC_SHARED_AND_SDK_LIBRARIES, userHandle);
            return applicationInfo.loadLabel(pm);
        } catch (Exception ignore) {
        }
        return packageName;
    }

    @Nullable
    public static ArrayList<CharSequence> packagesToAppLabels(@NonNull PackageManager pm, @Nullable List<String> packages, @Nullable List<Integer> userHandles) {
        if (packages == null) return null;
        int currentUser = UserHandleHidden.myUserId();
        Map<Integer, String> userNames = new HashMap<>();
        Context ctx = ContextUtils.getContext();
        if (ctx != null) {
            try {
                for (io.github.muntashirakon.AppManager.users.UserInfo userInfo : Users.getAllUsers()) {
                    userNames.put(userInfo.id, userInfo.toLocalizedString(ctx).toString());
                }
            } catch (Throwable ignore) {
            }
        }
        return packagesToAppLabels(pm, packages, userHandles, userNames, currentUser);
    }

    @VisibleForTesting
    @NonNull
    public static ArrayList<CharSequence> packagesToAppLabels(@NonNull PackageManager pm,
                                                              @NonNull List<String> packages,
                                                              @Nullable List<Integer> userHandles,
                                                              @NonNull Map<Integer, String> userNames,
                                                              int currentUser) {
        boolean showUserLabel = false;
        if (userHandles != null) {
            Integer firstUser = null;
            for (int idx = 0; idx < packages.size(); ++idx) {
                int userHandle = idx < userHandles.size() && userHandles.get(idx) != null
                        ? userHandles.get(idx) : currentUser;
                if (userHandle != currentUser) {
                    showUserLabel = true;
                    break;
                }
                if (firstUser == null) {
                    firstUser = userHandle;
                } else if (firstUser != userHandle) {
                    showUserLabel = true;
                    break;
                }
            }
        }
        Context ctx = ContextUtils.getContext();
        ArrayList<CharSequence> appLabels = new ArrayList<>(packages.size());
        for (int i = 0; i < packages.size(); ++i) {
            String packageName = packages.get(i);
            int userHandle = userHandles != null && i < userHandles.size() && userHandles.get(i) != null
                    ? userHandles.get(i) : currentUser;
            String label = PackageUtils.getPackageLabel(pm, packageName, userHandle).toString();
            if (showUserLabel) {
                String userName = userNames.get(userHandle);
                if (userName == null || userName.isEmpty()) {
                    userName = "User " + userHandle;
                }
                if (ctx != null) {
                    label = ctx.getString(R.string.batch_app_label_with_user, label, userName);
                } else {
                    label = label + " (" + userName + ")";
                }
            }
            appLabels.add(label);
        }
        return appLabels;
    }

    public static int getAppUid(@NonNull UserPackagePair pair) {
        return ExUtils.requireNonNullElse(() -> PackageManagerCompat.getApplicationInfo(pair.getPackageName(),
                PackageManagerCompat.MATCH_STATIC_SHARED_AND_SDK_LIBRARIES, pair.getUserId()).uid, -1);
    }

    @NonNull
    public static String getSourceDir(@NonNull ApplicationInfo applicationInfo) {
        String sourceDir = new File(applicationInfo.publicSourceDir).getParent(); // or applicationInfo.sourceDir
        if (sourceDir == null) {
            throw new RuntimeException("Application source directory cannot be empty");
        }
        return sourceDir;
    }

    @Nullable
    @Contract("_,!null -> !null")
    public static String getHiddenCodePathOrDefault(@NonNull String packageName, @Nullable String defaultPath) {
        // Defense-in-depth: refuse to interpolate anything that isn't a plausible
        // package identifier into the shell-evaluated `pm dump ... | grep` pipeline.
        // Android package names match a strict pattern; rejecting outliers prevents
        // shell-metacharacter injection if a malformed PackageInfo ever reaches us
        // (e.g. crafted APK, replayed intent extra).
        if (!isPlausiblePackageName(packageName)) {
            return defaultPath != null ? new File(defaultPath).getParent() : null;
        }
        Runner.Result result = Runner.runCommand(RunnerUtils.CMD_PM + " dump " + packageName + " | grep codePath");
        if (result.isSuccessful()) {
            List<String> paths = result.getOutputAsList();
            if (!paths.isEmpty()) {
                // Get only the last path
                String codePath = paths.get(paths.size() - 1);
                int start = codePath.indexOf('=');
                if (start != -1) return codePath.substring(start + 1);
            }
        }
        return defaultPath != null ? new File(defaultPath).getParent() : null;
    }

    @VisibleForTesting
    static boolean isPlausiblePackageName(@NonNull String packageName) {
        int length = packageName.length();
        if (length == 0 || length > 255) {
            return false;
        }
        char first = packageName.charAt(0);
        if (!isAsciiLetter(first)) {
            return false;
        }
        for (int i = 0; i < length; ++i) {
            char c = packageName.charAt(i);
            if (!isAsciiLetter(c) && (c < '0' || c > '9') && c != '_' && c != '.') {
                return false;
            }
        }
        return true;
    }

    private static boolean isAsciiLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    /** Translated names of the given app op modes, for pickers and rows. */
    @NonNull
    public static CharSequence[] getAppOpModeNames(@NonNull Context context, @NonNull List<Integer> appOpModes) {
        CharSequence[] appOpModeNames = new CharSequence[appOpModes.size()];
        for (int i = 0; i < appOpModes.size(); ++i) {
            appOpModeNames[i] = getAppOpModeLabel(context, appOpModes.get(i));
        }
        return appOpModeNames;
    }

    /**
     * The translated name of an app op mode. Modes without a translation (vendor additions) keep the framework's
     * name, such as {@code mode=5}.
     */
    @NonNull
    public static String getAppOpModeLabel(@NonNull Context context, int mode) {
        @StringRes int label;
        switch (mode) {
            case AppOpsManager.MODE_ALLOWED:
                label = R.string.app_op_mode_allow;
                break;
            case AppOpsManager.MODE_IGNORED:
                label = R.string.app_op_mode_ignore;
                break;
            case AppOpsManager.MODE_ERRORED:
                label = R.string.app_op_mode_deny;
                break;
            case AppOpsManager.MODE_DEFAULT:
                label = R.string.app_op_mode_default;
                break;
            case AppOpsManager.MODE_FOREGROUND:
                label = R.string.app_op_mode_foreground;
                break;
            default:
                return AppOpsManagerCompat.modeToName(mode);
        }
        return context.getString(label);
    }

    /**
     * Read a mode typed or picked in a mode field: a translated name from {@code labels}, the framework's English
     * name ("allow", "ignore", ...) or a number.
     *
     * @throws IllegalArgumentException when it is none of these
     */
    public static int parseAppOpMode(@Nullable CharSequence input, @NonNull List<Integer> modes,
                                     @NonNull List<CharSequence> labels) throws IllegalArgumentException {
        if (input == null) throw new IllegalArgumentException("Mode cannot be null");
        String needle = input.toString().trim();
        for (int i = 0; i < modes.size() && i < labels.size(); ++i) {
            if (needle.equalsIgnoreCase(labels.get(i).toString())) {
                return modes.get(i);
            }
        }
        for (int mode : modes) {
            if (needle.equalsIgnoreCase(AppOpsManagerCompat.modeToName(mode))) {
                return mode;
            }
        }
        return Integer.parseInt(needle);
    }

    @NonNull
    public static CharSequence[] getAppOpNames(@NonNull List<Integer> appOps) {
        CharSequence[] appOpNames = new CharSequence[appOps.size()];
        for (int i = 0; i < appOps.size(); ++i) {
            appOpNames[i] = AppOpsManagerCompat.opToName(appOps.get(i));
        }
        return appOpNames;
    }

    /**
     * Whether the app may be using Play App Signing i.e. letting Google manage the app's signing keys.
     *
     * @param applicationInfo {@link PackageManager#GET_META_DATA} must be used while fetching application info.
     * @see <a href="https://support.google.com/googleplay/android-developer/answer/9842756#zippy=%2Capp-signing-process">Use Play App Signing</a>
     */
    public static boolean usesPlayAppSigning(@NonNull ApplicationInfo applicationInfo) {
        return applicationInfo.metaData != null
                && "STAMP_TYPE_DISTRIBUTION_APK".equals(applicationInfo.metaData
                .getString("com.android.stamp.type"))
                && "https://play.google.com/store".equals(applicationInfo.metaData
                .getString("com.android.stamp.source"));
    }

    @Nullable
    public static SignerInfo getSignerInfo(@NonNull PackageInfo packageInfo, boolean isExternal) {
        if (!isExternal || Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                SigningInfo signingInfo = packageInfo.signingInfo;
                if (signingInfo == null) {
                    if (!isExternal) {
                        return null;
                    } // else Could be a false-negative
                } else {
                    return new SignerInfo(signingInfo);
                }
            }
        }
        // Is an external app
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P || packageInfo.signatures == null) {
            // Could be a false-negative, try with apksig library
            String apkPath = packageInfo.applicationInfo.publicSourceDir;
            if (apkPath != null) {
                Log.w(TAG, "getSignerInfo: Using fallback method");
                return getSignerInfo(new File(apkPath));
            }
        }
        return new SignerInfo(packageInfo.signatures);
    }

    @Nullable
    private static SignerInfo getSignerInfo(@NonNull File apkFile) {
        ApkVerifier apkVerifier = checkedAt(new ApkVerifier.Builder(apkFile), Build.VERSION.SDK_INT).build();
        try {
            return new SignerInfo(apkVerifier.verify());
        } catch (IOException | ApkFormatException | NoSuchAlgorithmException | RuntimeException e) {
            Log.w(TAG, e);
            return null;
        }
    }

    /**
     * Has the verifier check a signature the way this device's package manager does: at this
     * device's Android version only. Left to itself, apksig checks every version from the APK's
     * own minimum up, which fails a v1 signature this device accepts, and throws when the APK
     * needs a newer Android than this device has.
     */
    @NonNull
    public static ApkVerifier.Builder checkedAtThisDevice(@NonNull ApkVerifier.Builder builder) {
        return checkedAt(builder, Build.VERSION.SDK_INT);
    }

    @NonNull
    private static ApkVerifier.Builder checkedAt(@NonNull ApkVerifier.Builder builder, int sdk) {
        return builder.setMinCheckedPlatformVersion(sdk).setMaxCheckedPlatformVersion(sdk);
    }

    /**
     * Signers of an APK file whose signature fully verifies on this device, or {@code null} when
     * it does not verify or cannot be read.
     */
    @WorkerThread
    @Nullable
    public static SignerInfo getVerifiedSignerInfo(@NonNull File apkFile) {
        return getVerifiedSignerInfo(apkFile, Build.VERSION.SDK_INT);
    }

    /**
     * Signers of an APK file whose signature verifies on Android {@code sdk}, or {@code null}.
     */
    @VisibleForTesting
    @WorkerThread
    @Nullable
    public static SignerInfo getVerifiedSignerInfo(@NonNull File apkFile, int sdk) {
        ApkVerifier apkVerifier = checkedAt(new ApkVerifier.Builder(apkFile), sdk).build();
        try {
            ApkVerifier.Result result = apkVerifier.verify();
            return result.isVerified() ? new SignerInfo(result) : null;
        } catch (IOException | ApkFormatException | NoSuchAlgorithmException | RuntimeException e) {
            // A malformed file from elsewhere counts as unsigned rather than crashing the caller
            Log.w(TAG, e);
            return null;
        }
    }

    @NonNull
    public static String[] getSigningCertSha256Checksum(@NonNull PackageInfo packageInfo) {
        return getSigningCertSha256Checksum(packageInfo, false);
    }

    public static boolean isSignatureDifferent(@NonNull PackageInfo newPkgInfo, @NonNull PackageInfo oldPkgInfo) {
        SignerInfo newSignerInfo = getSignerInfo(newPkgInfo, true);
        SignerInfo oldSignerInfo = getSignerInfo(oldPkgInfo, false);
        if (newSignerInfo == null && oldSignerInfo == null) {
            // No signers
            return false;
        }
        if (newSignerInfo == null || oldSignerInfo == null) {
            // One of them is signed, other doesn't
            return true;
        }
        String[] newChecksums;
        List<String> oldChecksums;
        newChecksums = getSigningCertChecksums(DigestUtils.SHA_256, newSignerInfo);
        oldChecksums = Arrays.asList(getSigningCertChecksums(DigestUtils.SHA_256, oldSignerInfo));
        if (newSignerInfo.hasMultipleSigners()) {
            // For multiple signers, all signatures must match.
            if (newChecksums.length != oldChecksums.size()) {
                // Signature is different if the number of signatures don't match
                return true;
            }
            for (String newChecksum : newChecksums) {
                oldChecksums.remove(newChecksum);
            }
            // Old checksums should contain no values if the checksums are the same
            return !oldChecksums.isEmpty();
        }
        // For single signer, there could be one or more extra certificates for rotation.
        if (newChecksums.length == 0 && oldChecksums.isEmpty()) {
            // No signers
            return false;
        }
        if (newChecksums.length == 0 || oldChecksums.isEmpty()) {
            // One of them is signed, other doesn't
            return true;
        }
        // Check if the user is downgrading or reinstalling
        long oldVersionCode = PackageInfoCompat.getLongVersionCode(oldPkgInfo);
        long newVersionCode = PackageInfoCompat.getLongVersionCode(newPkgInfo);
        if (oldVersionCode >= newVersionCode) {
            // Downgrading to an older version or reinstalling. Match only the first signature
            return !newChecksums[0].equals(oldChecksums.get(0));
        }
        // Updating or reinstalling. Match only one signature
        for (String newChecksum : newChecksums) {
            if (oldChecksums.contains(newChecksum)) {
                return false;
            }
        }
        return true;
    }

    @NonNull
    public static String[] getSigningCertSha256Checksum(PackageInfo packageInfo, boolean isExternal) {
        return getSigningCertChecksums(DigestUtils.SHA_256, packageInfo, isExternal);
    }

    @NonNull
    public static String[] getSigningCertChecksums(@DigestUtils.Algorithm String algo,
                                                   PackageInfo packageInfo, boolean isExternal) {
        SignerInfo signerInfo = getSignerInfo(packageInfo, isExternal);
        return getSigningCertChecksums(algo, signerInfo);
    }

    @NonNull
    public static String[] getSigningCertChecksums(@DigestUtils.Algorithm String algo,
                                                   @Nullable SignerInfo signerInfo) {
        X509Certificate[] signatureArray = signerInfo == null ? null : signerInfo.getAllSignerCerts();
        if (signatureArray != null) {
            ArrayList<String> checksums = new ArrayList<>();
            for (X509Certificate signature : signatureArray) {
                try {
                    checksums.add(DigestUtils.getHexDigest(algo, signature.getEncoded()));
                } catch (CertificateEncodingException e) {
                    Log.w(TAG, e);
                }
            }
            return checksums.toArray(new String[0]);
        }
        return EmptyArray.STRING;
    }

    @NonNull
    public static Spannable getSigningCertificateInfo(@NonNull Context ctx, @Nullable X509Certificate certificate)
            throws CertificateEncodingException {
        SpannableStringBuilder builder = new SpannableStringBuilder();
        if (certificate == null) return builder;
        final String separator = LangUtils.getSeparatorString();
        byte[] certBytes = certificate.getEncoded();
        builder.append(getStyledKeyValue(ctx, R.string.subject, certificate.getSubjectX500Principal().getName(), separator))
                .append("\n")
                .append(getStyledKeyValue(ctx, R.string.issuer, certificate.getIssuerX500Principal().getName(), separator))
                .append("\n")
                .append(getStyledKeyValue(ctx, R.string.issued_date, certificate.getNotBefore().toString(), separator))
                .append("\n")
                .append(getStyledKeyValue(ctx, R.string.expiry_date, certificate.getNotAfter().toString(), separator))
                .append("\n")
                .append(getStyledKeyValue(ctx, R.string.type, certificate.getType(), separator))
                .append(", ")
                .append(getStyledKeyValue(ctx, R.string.version, String.valueOf(certificate.getVersion()), separator))
                .append(", ");
        int validity;
        try {
            certificate.checkValidity();
            validity = R.string.valid;
        } catch (CertificateExpiredException e) {
            validity = R.string.expired;
        } catch (CertificateNotYetValidException e) {
            validity = R.string.not_yet_valid;
        }
        builder.append(getStyledKeyValue(ctx, R.string.validity, ctx.getText(validity), separator))
                .append("\n")
                .append(getPrimaryText(ctx, ctx.getString(R.string.serial_no) + separator))
                .append(getMonospacedText(HexEncoding.encodeToString(certificate.getSerialNumber().toByteArray(), false)))
                .append("\n");
        // Checksums
        builder.append(getTitleText(ctx, ctx.getString(R.string.checksums))).append("\n");
        Pair<String, String>[] digests = DigestUtils.getDigests(certBytes);
        for (Pair<String, String> digest : digests) {
            builder.append(getPrimaryText(ctx, digest.first + separator))
                    .append(getMonospacedText(digest.second))
                    .append("\n");
        }
        // Signature
        builder.append(getTitleText(ctx, ctx.getString(R.string.app_signing_signature)))
                .append("\n")
                .append(getStyledKeyValue(ctx, R.string.algorithm,
                        Utils.getCertificateSignatureAlgorithmName(certificate), separator))
                .append("\n")
                .append(getStyledKeyValue(ctx, "OID", certificate.getSigAlgOID(), separator))
                .append("\n")
                .append(getPrimaryText(ctx, ctx.getString(R.string.app_signing_signature) + separator))
                .append(getMonospacedText(HexEncoding.encodeToString(certificate.getSignature(), false))).append("\n");
        // Public key used by Google: https://github.com/google/conscrypt
        // 1. X509PublicKey (PublicKey)
        // 2. OpenSSLRSAPublicKey (RSAPublicKey)
        // 3. OpenSSLECPublicKey (ECPublicKey)
        PublicKey publicKey = certificate.getPublicKey();
        builder.append(getTitleText(ctx, ctx.getString(R.string.public_key)))
                .append("\n")
                .append(getStyledKeyValue(ctx, R.string.algorithm,
                        Utils.prettifyKeyAlgorithmName(publicKey.getAlgorithm()), separator))
                .append("\n")
                .append(getStyledKeyValue(ctx, R.string.format, publicKey.getFormat(), separator));
        if (publicKey instanceof RSAPublicKey) {
            RSAPublicKey rsaPublicKey = (RSAPublicKey) publicKey;
            builder.append("\n")
                    .append(getStyledKeyValue(ctx, R.string.rsa_exponent, rsaPublicKey.getPublicExponent().toString(), separator))
                    .append("\n")
                    .append(getPrimaryText(ctx, ctx.getString(R.string.rsa_modulus) + separator))
                    .append(getMonospacedText(HexEncoding.encodeToString(rsaPublicKey.getModulus().toByteArray(), false)));
        } else if (publicKey instanceof ECPublicKey) {
            ECPublicKey ecPublicKey = (ECPublicKey) publicKey;
            builder.append("\n")
                    .append(getStyledKeyValue(ctx, R.string.dsa_affine_x, ecPublicKey.getW().getAffineX().toString(), separator))
                    .append("\n")
                    .append(getStyledKeyValue(ctx, R.string.dsa_affine_y, ecPublicKey.getW().getAffineY().toString(), separator));
        }
        Set<String> critSet = certificate.getCriticalExtensionOIDs();
        if (critSet != null && !critSet.isEmpty()) {
            builder.append("\n").append(getTitleText(ctx, ctx.getString(R.string.critical_exts)));
            for (String oid : critSet) {
                builder.append("\n- ")
                        .append(getPrimaryText(ctx, getCertificateExtensionLabel(ctx, oid) + separator))
                        .append(getMonospacedText(HexEncoding.encodeToString(certificate.getExtensionValue(oid), false)));
            }
        }
        Set<String> nonCritSet = certificate.getNonCriticalExtensionOIDs();
        if (nonCritSet != null && !nonCritSet.isEmpty()) {
            builder.append("\n").append(getTitleText(ctx, ctx.getString(R.string.non_critical_exts)));
            for (String oid : nonCritSet) {
                builder.append("\n- ")
                        .append(getPrimaryText(ctx, getCertificateExtensionLabel(ctx, oid) + separator))
                        .append(getMonospacedText(HexEncoding.encodeToString(certificate.getExtensionValue(oid), false)));
            }
        }
        return builder;
    }

    @VisibleForTesting
    @NonNull
    static String getCertificateExtensionLabel(@NonNull Context context, @NonNull String oid) {
        String oidName = OidMap.getName(oid);
        int description = OidMap.getDescriptionRes(oid);
        String label = oidName != null ? oidName : oid;
        return description != 0 ? label + " (" + context.getString(description) + ")" : label;
    }

    @NonNull
    public static Spannable getApkVerifierInfo(@Nullable ApkVerifier.Result result, Context ctx) {
        SpannableStringBuilder builder = new SpannableStringBuilder();
        if (result == null) return builder;
        int colorFailure = ColorCodes.getFailureColor(ctx);
        int colorSuccess = ColorCodes.getSuccessColor(ctx);
        int warnCount = 0;
        List<CharSequence> errors = new ArrayList<>();
        for (ApkVerifier.IssueWithParams err : result.getErrors()) {
            errors.add(getColoredText(err.toString(), colorFailure));
        }
        warnCount += result.getWarnings().size();
        for (ApkVerifier.Result.V1SchemeSignerInfo signer : result.getV1SchemeIgnoredSigners()) {
            String name = signer.getName();
            for (ApkVerifier.IssueWithParams err : signer.getErrors()) {
                errors.add(getColoredText(new SpannableStringBuilder(getBoldString(name + LangUtils.getSeparatorString())).append(err.toString()), colorFailure));
            }
            warnCount += signer.getWarnings().size();
        }
        if (result.isVerified()) {
            if (warnCount == 0) {
                builder.append(getColoredText(getTitleText(ctx, "✔ " +
                        ctx.getString(R.string.verified)), colorSuccess));
            } else {
                builder.append(getColoredText(getTitleText(ctx, "✔ " + ctx.getResources()
                        .getQuantityString(R.plurals.verified_with_warning, warnCount, warnCount)), colorSuccess));
            }
            if (result.isSourceStampVerified()) {
                String source = Signer.getSourceStampSource(result.getSourceStampInfo());
                if (source != null) {
                    builder.append("\n✔ ").append(ctx.getString(R.string.source_stamp_verified_and_identified_to_be_from_source, source));
                } else builder.append("\n✔ ").append(ctx.getString(R.string.source_stamp_verified));
            }
            List<CharSequence> sigSchemes = new LinkedList<>();
            if (result.isVerifiedUsingV1Scheme()) sigSchemes.add("v1");
            if (result.isVerifiedUsingV2Scheme()) sigSchemes.add("v2");
            if (result.isVerifiedUsingV3Scheme()) sigSchemes.add("v3");
            if (result.isVerifiedUsingV31Scheme()) sigSchemes.add("v3.1");
            // TODO: add v3.2 (hybrid PQC) when apksig-android supports isVerifiedUsingV32Scheme()
            if (result.isVerifiedUsingV4Scheme()) sigSchemes.add("v4");
            builder.append("\n").append(getPrimaryText(ctx, ctx.getResources()
                    .getQuantityString(R.plurals.app_signing_signature_schemes_pl, sigSchemes.size()) + LangUtils.getSeparatorString()));
            builder.append(TextUtilsCompat.joinSpannable(", ", sigSchemes));
            if (isV1SchemeOnlySigning(result.isVerifiedUsingV1Scheme(), result.isVerifiedUsingV2Scheme(),
                    result.isVerifiedUsingV3Scheme(), result.isVerifiedUsingV31Scheme(),
                    result.isVerifiedUsingV4Scheme())) {
                builder.append("\n").append(getColoredText(getTitleText(ctx,
                        "⚠ " + ctx.getString(R.string.app_signing_v1_scheme_only_weak)), colorFailure));
            }
        } else {
            builder.append(getColoredText(getTitleText(ctx, "✘ " + ctx.getString(R.string.not_verified)), colorFailure));
        }
        builder.append("\n");
        // If there are errors, no certificate info will be loaded
        builder.append(TextUtilsCompat.joinSpannable("\n", errors)).append("\n");
        return builder;
    }

    /**
     * Whether an APK is verified using only the legacy v1 (JAR) signature scheme with none of the
     * stronger APK Signature Scheme v2/v3/v3.1/v4 present. v1-only APKs have no whole-file integrity
     * protection and are exposed to the Janus (CVE-2017-13156) class of tampering, so this is a
     * weak-signature signal worth surfacing to the user.
     */
    public static boolean isV1SchemeOnlySigning(boolean v1, boolean v2, boolean v3, boolean v31, boolean v4) {
        return v1 && !v2 && !v3 && !v31 && !v4;
    }

    /**
     * Check if the given package name is valid.
     *
     * @param packageName The name to check.
     * @return Success if it's valid.
     * @see <a href="https://cs.android.com/android/platform/superproject/main/+/main:frameworks/base/core/java/android/content/pm/parsing/FrameworkParsingPackageUtils.java;l=72;drc=1bc76ef01ec070d5155d99be0c495fd4ee60d074">FrameworkParsingPackageUtils.java</a>
     */
    public static boolean validateName(@NonNull String packageName) {
        if (packageName.equals("android")) {
            // platform package
            return true;
        }
        final int N = packageName.length();
        boolean hasSep = false;
        boolean front = true;
        for (int i = 0; i < N; i++) {
            final char c = packageName.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) {
                front = false;
                continue;
            }
            if (!front) {
                if ((c >= '0' && c <= '9') || c == '_') {
                    continue;
                }
            }
            if (c == '.') {
                if (front) {
                    return false;
                }
                hasSep = true;
                front = true;
                continue;
            }
            return false;
        }
        return hasSep && !front;
    }
}
