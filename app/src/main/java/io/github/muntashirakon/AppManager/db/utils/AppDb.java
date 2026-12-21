// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.db.utils;

import static io.github.muntashirakon.AppManager.compat.PackageManagerCompat.GET_SIGNING_CERTIFICATES;
import static io.github.muntashirakon.AppManager.compat.PackageManagerCompat.MATCH_DISABLED_COMPONENTS;
import static io.github.muntashirakon.AppManager.compat.PackageManagerCompat.MATCH_STATIC_SHARED_AND_SDK_LIBRARIES;
import static io.github.muntashirakon.AppManager.compat.PackageManagerCompat.MATCH_UNINSTALLED_PACKAGES;

import android.Manifest;
import android.annotation.UserIdInt;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.RemoteException;
import android.os.UserHandleHidden;
import android.text.TextUtils;
import android.util.ArrayMap;

import androidx.annotation.GuardedBy;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.Set;

import io.github.muntashirakon.AppManager.backup.BackupCryptoRecord;
import io.github.muntashirakon.AppManager.backup.BackupUtils;
import io.github.muntashirakon.AppManager.compat.AppOpsManagerCompat;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.db.AppsDb;
import io.github.muntashirakon.AppManager.db.dao.AppDao;
import io.github.muntashirakon.AppManager.db.dao.BackupDao;
import io.github.muntashirakon.AppManager.db.entity.App;
import io.github.muntashirakon.AppManager.db.entity.Backup;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.main.AdSourceSignals;
import io.github.muntashirakon.AppManager.rules.compontents.ComponentsBlocker;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.settings.FeatureController;
import io.github.muntashirakon.AppManager.ssaid.SsaidSettings;
import io.github.muntashirakon.AppManager.types.PackageSizeInfo;
import io.github.muntashirakon.AppManager.uri.UriManager;
import io.github.muntashirakon.AppManager.usage.AppUsageStatsManager;
import io.github.muntashirakon.AppManager.usage.PackageUsageInfo;
import io.github.muntashirakon.AppManager.usage.TimeInterval;
import io.github.muntashirakon.AppManager.usage.UsageUtils;
import io.github.muntashirakon.AppManager.users.Users;
import io.github.muntashirakon.AppManager.utils.ArrayUtils;
import io.github.muntashirakon.AppManager.utils.BroadcastUtils;
import io.github.muntashirakon.AppManager.utils.ExUtils;
import io.github.muntashirakon.AppManager.utils.FreezeUtils;
import io.github.muntashirakon.AppManager.utils.KeyStoreUtils;
import io.github.muntashirakon.AppManager.utils.PackageUtils;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;

public class AppDb {
    public static final String TAG = AppDb.class.getSimpleName();

    private static final Object sLock = new Object();

    private final AppDao mAppDao;
    private final BackupDao mBackupDao;

    public AppDb() {
        mAppDao = AppsDb.getInstance().appDao();
        mBackupDao = AppsDb.getInstance().backupDao();
    }

    // Reads don't take sLock. It only keeps one writer's read-compare-write from interleaving with another's, and a
    // full refresh holds it for minutes while it reads every package over IPC. Readers waiting on it left the
    // Debloater on "Loading recommendations" and the main list on "Failed to load apps" (#93). Each write that
    // removes rows lands in one transaction with its inserts, so a read sees the table before or after, never between.

    public List<App> getAllApplications() {
        return mAppDao.getAll();
    }

    public List<App> getAllInstalledApplications() {
        return mAppDao.getAllInstalled();
    }

    public List<App> getAllApplications(String packageName) {
        return mAppDao.getAll(packageName);
    }

    public List<App> getAllApplications(String packageName, @UserIdInt int userId) {
        return mAppDao.getAll(packageName, userId);
    }

    public List<Backup> getAllBackups() {
        return mBackupDao.getAll();
    }

    public List<Backup> getAllBackups(String packageName) {
        return mBackupDao.get(packageName);
    }

    /**
     * Fetch backups without a lock file. Necessary checks must be done to ensure that the backups actually exist.
     */
    public List<Backup> getAllBackupsNoLock(String packageName) {
        return mBackupDao.get(packageName);
    }

    public void insert(App app) {
        synchronized (sLock) {
            mAppDao.insert(app);
        }
    }

    public void insert(Backup backup) {
        synchronized (sLock) {
            mBackupDao.insert(backup);
        }
    }

    public void insertBackups(List<Backup> backups) {
        synchronized (sLock) {
            mBackupDao.insert(backups);
        }
    }

    public void deleteApplication(String packageName, int userId) {
        synchronized (sLock) {
            mAppDao.delete(packageName, userId);
        }
    }

    public void deleteAllApplications() {
        synchronized (sLock) {
            mAppDao.deleteAll();
        }
    }

    public void deleteAllBackups() {
        synchronized (sLock) {
            // The table is filled again from the backups' own info files, which anyone who can
            // write the backup folder can change, so the encrypted modes it held are kept first
            BackupCryptoRecord.keepEncryptedModes(mBackupDao.getAll());
            mBackupDao.deleteAll();
        }
    }

    /**
     * Replaces every backup row with {@code backups} in one transaction, so a read never finds the table empty
     * halfway through.
     */
    public void replaceAllBackups(@NonNull List<Backup> backups) {
        synchronized (sLock) {
            // As in deleteAllBackups(): the encrypted modes are kept before the rows are read again
            BackupCryptoRecord.keepEncryptedModes(mBackupDao.getAll());
            AppsDb.getInstance().runInTransaction(() -> {
                mBackupDao.deleteAll();
                mBackupDao.insert(backups);
            });
        }
    }

    public void deleteBackup(Backup backup) {
        synchronized (sLock) {
            mBackupDao.delete(backup);
        }
    }

    @WorkerThread
    @Nullable
    public PackageManagerCompat.PackageEnumerationWarning loadInstalledOrBackedUpApplications(@NonNull Context context) {
        getBackups(true);
        return updateApplications(context);
    }

    @WorkerThread
    public List<App> updateApplications(@NonNull Context context, @NonNull String[] packageNames) {
        synchronized (sLock) {
            List<App> appList = new ArrayList<>();
            List<App> removed = new ArrayList<>();
            for (String packageName : packageNames) {
                appList.addAll(updateApplicationInternal(context, packageName, removed));
            }
            // Update usage and others
            updateVariableData(context, appList);
            replaceApplications(removed, appList);
            return appList;
        }
    }

    /**
     * Finds packages whose installed state differs from the Room cache without building full {@link App} rows.
     * Uses a lightweight package list query (no component or signature flags) so newly installed, updated,
     * frozen/unfrozen, and uninstalled packages appear immediately without waiting for the full background refresh.
     */
    @WorkerThread
    @NonNull
    public String[] findChangedPackages() {
        List<App> oldApps = mAppDao.getAll();
        if (oldApps.isEmpty()) {
            // The initial foreground load reads everything anyway.
            return new String[0];
        }
        Map<Integer, List<PackageInfo>> scannedByUser = new LinkedHashMap<>();
        Set<Integer> fullyScannedUsers = new HashSet<>();
        for (int userId : Users.getUsersIds()) {
            if (ThreadUtils.isInterrupted()) return new String[0];
            if (!SelfPermissions.checkCrossUserPermission(userId, false)) {
                continue;
            }
            PackageManagerCompat.InstalledPackagesResult result = PackageManagerCompat.getInstalledPackagesWithStatus(
                    MATCH_UNINSTALLED_PACKAGES | MATCH_STATIC_SHARED_AND_SDK_LIBRARIES, userId);
            scannedByUser.put(userId, result.packages);
            if (result.warning == null) {
                fullyScannedUsers.add(userId);
            }
        }
        if (ThreadUtils.isInterrupted()) return new String[0];
        Set<String> changedPackages = diffChangedPackages(oldApps, scannedByUser, fullyScannedUsers);
        return changedPackages.toArray(new String[0]);
    }

    @VisibleForTesting
    @NonNull
    static Set<String> diffChangedPackages(
            @NonNull List<App> oldApps,
            @NonNull Map<Integer, List<PackageInfo>> scannedByUser,
            @NonNull Set<Integer> fullyScannedUsers) {
        if (oldApps.isEmpty()) {
            return Collections.emptySet();
        }
        Map<String, App> oldAppsByKey = new HashMap<>(oldApps.size() * 2);
        for (App oldApp : oldApps) {
            oldAppsByKey.put(appKey(oldApp.packageName, oldApp.userId), oldApp);
        }
        Set<String> changedPackages = new HashSet<>();
        for (Map.Entry<Integer, List<PackageInfo>> entry : scannedByUser.entrySet()) {
            List<PackageInfo> packages = entry.getValue();
            if (packages == null) {
                continue;
            }
            for (PackageInfo packageInfo : packages) {
                if (packageInfo == null || packageInfo.applicationInfo == null) {
                    continue;
                }
                App oldApp = oldAppsByKey.remove(appKey(packageInfo.packageName,
                        UserHandleHidden.getUserId(packageInfo.applicationInfo.uid)));
                if (oldApp == null || !isUpToDate(oldApp, packageInfo)) {
                    changedPackages.add(packageInfo.packageName);
                }
            }
        }
        // Rows marked installed that were absent from a complete scan were removed since the last refresh.
        for (App leftOver : oldAppsByKey.values()) {
            if (leftOver.isInstalled && fullyScannedUsers.contains(leftOver.userId)) {
                changedPackages.add(leftOver.packageName);
            }
        }
        return changedPackages;
    }

    /**
     * Updates only packages returned by {@link #findChangedPackages()} before reading the main list.
     */
    @WorkerThread
    public int syncChangedApplications(@NonNull Context context) {
        String[] changedPackages = findChangedPackages();
        if (changedPackages.length == 0) {
            return 0;
        }
        Log.d(TAG, "Quick sync: %d package(s) differ from the database", changedPackages.length);
        updateApplications(context, changedPackages);
        return changedPackages.length;
    }

    @WorkerThread
    public List<App> updateApplication(@NonNull Context context, @NonNull String packageName) {
        synchronized (sLock) {
            List<App> removed = new ArrayList<>();
            List<App> appList = updateApplicationInternal(context, packageName, removed);
            // Update usage and others
            updateVariableData(context, appList);
            replaceApplications(removed, appList);
            return appList;
        }
    }

    @WorkerThread
    @NonNull
    private List<App> updateApplicationInternal(@NonNull Context context, @NonNull String packageName,
                                                @NonNull List<App> removed) {
        int[] userIds = Users.getUsersIds();
        List<App> oldApps = new ArrayList<>(mAppDao.getAll(packageName));
        List<App> appList = new ArrayList<>(userIds.length);
        List<Backup> backups = new ArrayList<>(mBackupDao.get(packageName));
        for (int userId : userIds) {
            int oldAppIndex = findIndexOfApp(oldApps, packageName, userId);
            PackageInfo packageInfo = null;
            Backup backup = null;
            ListIterator<Backup> backupListIterator = backups.listIterator();
            while (backupListIterator.hasNext()) {
                Backup b = backupListIterator.next();
                if (b.userId == userId) {
                    // All of this user's backups are used up here, the latest standing for them as in
                    // the full update. One left for the rest below would be stored over this row.
                    if (backup == null || b.backupTime > backup.backupTime) {
                        backup = b;
                    }
                    backupListIterator.remove();
                }
            }
            try {
                packageInfo = PackageManagerCompat.getPackageInfo(packageName,
                        PackageManager.GET_META_DATA | GET_SIGNING_CERTIFICATES | PackageManager.GET_ACTIVITIES
                                | PackageManager.GET_RECEIVERS | PackageManager.GET_PROVIDERS
                                | PackageManager.GET_SERVICES | MATCH_DISABLED_COMPONENTS | MATCH_UNINSTALLED_PACKAGES
                                | MATCH_STATIC_SHARED_AND_SDK_LIBRARIES, userId);
            } catch (RemoteException | PackageManager.NameNotFoundException | SecurityException e) {
                // Package does not exist
            }
            if (backup == null && packageInfo == null) {
                // Neither backup nor package exist
                if (oldAppIndex >= 0) {
                    // Delete existing backup
                    removed.add(oldApps.get(oldAppIndex));
                }
                continue;
            }
            if (oldAppIndex >= 0) {
                // There's already existing app
                App oldApp = oldApps.get(oldAppIndex);
                removed.add(oldApp);
                // The package wins over its backup, as in the full update: a row read from the backup
                // while the app was gone must not outlive its reinstall
                if (packageInfo != null ? isUpToDate(oldApp, packageInfo) : isUpToDate(oldApp, backup)) {
                    // Up-to-date app
                    appList.add(oldApp);
                    oldApp.lastActionTime = System.currentTimeMillis();
                    continue;
                }
            }
            // New app
            App app = packageInfo != null ? App.fromPackageInfo(context, packageInfo) : App.fromBackup(backup);
            appList.add(app);
        }

        // Add the rest of the backups if any: users the device no longer has, one row each from their
        // latest, since a second row for a user would be stored over the first
        ArrayMap<Integer, Backup> latestByUser = new ArrayMap<>();
        for (Backup backup : backups) {
            Backup latest = latestByUser.get(backup.userId);
            if (latest == null || backup.backupTime > latest.backupTime) {
                latestByUser.put(backup.userId, backup);
            }
        }
        for (Backup backup : latestByUser.values()) {
            appList.add(App.fromBackup(backup));
        }

        // Return the list instead of triggering broadcast
        return appList;
    }

    @WorkerThread
    @Nullable
    public PackageManagerCompat.PackageEnumerationWarning updateApplications(@NonNull Context context) {
        synchronized (sLock) {
            Map<String, Backup> backups = getBackups(false);
            List<App> oldAppsList = new ArrayList<>(mAppDao.getAll());
            Map<String, App> oldAppsByKey = new HashMap<>(oldAppsList.size() * 2);
            for (App existing : oldAppsList) {
                oldAppsByKey.put(appKey(existing.packageName, existing.userId), existing);
            }
            List<App> modifiedApps = new ArrayList<>();
            Set<String> newApps = new HashSet<>();
            Set<String> updatedApps = new HashSet<>();
            PackageManagerCompat.PackageEnumerationWarning enumerationWarning = null;

            // Interrupt thread on request
            if (ThreadUtils.isInterrupted()) return null;

            for (int userId : Users.getUsersIds()) {
                // Interrupt thread on request
                if (ThreadUtils.isInterrupted()) return enumerationWarning;

                if (!SelfPermissions.checkCrossUserPermission(userId, false)) {
                    // No support for cross user
                    continue;
                }

                PackageManagerCompat.InstalledPackagesResult packagesResult
                        = PackageManagerCompat.getInstalledPackagesWithStatus(
                        GET_SIGNING_CERTIFICATES | PackageManager.GET_ACTIVITIES
                                | PackageManager.GET_RECEIVERS | PackageManager.GET_PROVIDERS
                                | PackageManager.GET_SERVICES | MATCH_DISABLED_COMPONENTS
                                | MATCH_UNINSTALLED_PACKAGES | MATCH_STATIC_SHARED_AND_SDK_LIBRARIES, userId);
                List<PackageInfo> packageInfoList = packagesResult.packages;
                if (packagesResult.warning != null) {
                    enumerationWarning = packagesResult.warning;
                }

                for (PackageInfo packageInfo : packageInfoList) {
                    // Interrupt thread on request
                    if (ThreadUtils.isInterrupted()) return enumerationWarning;

                    App oldApp = oldAppsByKey.remove(appKey(packageInfo.packageName,
                            UserHandleHidden.getUserId(packageInfo.applicationInfo.uid)));
                    if (oldApp != null) {
                        if (isUpToDate(oldApp, packageInfo)) {
                            // Up-to-date app
                            updatedApps.add(oldApp.packageName);
                            modifiedApps.add(oldApp);
                            backups.remove(packageInfo.packageName);
                            oldApp.lastActionTime = System.currentTimeMillis();
                            continue;
                        }
                    }
                    // New app
                    App app = App.fromPackageInfo(context, packageInfo);
                    backups.remove(packageInfo.packageName);
                    newApps.add(app.packageName);
                    modifiedApps.add(app);
                }
            }

            // Update usage and others
            updateVariableData(context, modifiedApps);
            // Never commit half-populated App entities when interrupted mid-refresh
            if (ThreadUtils.isInterrupted()) return enumerationWarning;

            // Add rest of the backup items, i.e., items that aren't installed
            for (Backup backup : backups.values()) {
                if (backup == null) continue;
                // Interrupt thread on request
                if (ThreadUtils.isInterrupted()) return enumerationWarning;

                App oldApp = oldAppsByKey.remove(appKey(backup.packageName, backup.userId));
                if (oldApp != null) {
                    if (isUpToDate(oldApp, backup)) {
                        // Up-to-date app
                        updatedApps.add(oldApp.packageName);
                        modifiedApps.add(oldApp);
                        continue;
                    }
                }
                // New app
                App app = App.fromBackup(backup);
                newApps.add(app.packageName);
                modifiedApps.add(app);
            }
            if (ThreadUtils.isInterrupted()) return enumerationWarning;
            List<App> removedApps = new ArrayList<>(oldAppsByKey.values());
            // Add new data
            replaceApplications(removedApps, modifiedApps);
            if (!removedApps.isEmpty()) {
                // Delete broadcast
                BroadcastUtils.sendDbPackageRemoved(context, getPackageNamesFromApps(removedApps));
            }
            if (!newApps.isEmpty()) {
                // New apps
                BroadcastUtils.sendDbPackageAdded(context, newApps.toArray(new String[0]));
            }
            if (!updatedApps.isEmpty()) {
                // Altered apps
                BroadcastUtils.sendDbPackageAltered(context, updatedApps.toArray(new String[0]));
            }
            return enumerationWarning;
        }
    }

    /**
     * Removes {@code removed} and stores {@code apps} in one transaction. A row in both is stored again, the stored
     * copy replacing the old one by package and user.
     */
    @GuardedBy("sLock")
    private void replaceApplications(@NonNull List<App> removed, @NonNull List<App> apps) {
        AppsDb.getInstance().runInTransaction(() -> {
            mAppDao.delete(removed);
            mAppDao.insert(apps);
        });
    }

    @WorkerThread
    @NonNull
    public Map<String, Backup> getBackups(boolean loadBackups) {
        if (loadBackups) {
            // Very long operation
            return BackupUtils.storeAllAndGetLatestBackupMetadata();
        } else {
            return BackupUtils.getAllLatestBackupMetadataFromDb();
        }
    }

    private static void updateVariableData(@NonNull Context context, @NonNull List<App> modifiedApps) {
        UriManager uriManager = new UriManager();
        ArrayMap<Integer, SsaidSettings> userIdSsaidSettingsMap = new ArrayMap<>();
        List<PackageUsageInfo> packageUsageInfoList = new ArrayList<>();
        boolean hasUsageAccess = FeatureController.isUsageAccessEnabled() && SelfPermissions.checkUsageStatsPermission();
        for (int userId : Users.getUsersIds()) {
            // Interrupt thread on request
            if (ThreadUtils.isInterrupted()) return;
            if (hasUsageAccess) {
                TimeInterval interval = UsageUtils.getLastWeek();
                List<PackageUsageInfo> usageInfoList = ExUtils.exceptionAsNull(() ->
                        AppUsageStatsManager.getInstance().getUsageStats(interval, userId));
                if (usageInfoList != null) {
                    packageUsageInfoList.addAll(usageInfoList);
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                try {
                    userIdSsaidSettingsMap.put(userId, new SsaidSettings(userId));
                } catch (IOException e) {
                    // The message is an argument: Log formats its first string, and a path can hold a '%'
                    Log.w(TAG, "Couldn't read the SSAIDs of user %d", e, userId);
                }
            }
        }
        // Index usage info once (O(N)) and cache permission protection levels (cuts ~6,000 IPCs -> ~60).
        Map<String, PackageUsageInfo> usageByKey = new HashMap<>(packageUsageInfoList.size() * 2);
        for (PackageUsageInfo usageInfo : packageUsageInfoList) {
            if (usageInfo != null && usageInfo.packageName != null) {
                usageByKey.put(appKey(usageInfo.packageName, usageInfo.userId), usageInfo);
            }
        }
        Map<String, Boolean> dangerousPermCache = new HashMap<>();
        android.content.pm.PackageManager pm = context.getPackageManager();
        // Read through the privileged server when there is one, so other users' apps are covered too
        AppOpsManagerCompat appOps = ExUtils.exceptionAsNull(AppOpsManagerCompat::new);
        Integer overlayOpCode = ExUtils.exceptionAsNull(() ->
                AppOpsManagerCompat.permissionToOpCode(Manifest.permission.SYSTEM_ALERT_WINDOW));
        int overlayOp = overlayOpCode != null ? overlayOpCode : AppOpsManagerCompat.OP_NONE;
        for (App app : modifiedApps) {
            if (!app.isInstalled && !app.isSystemApp()) {
                continue;
            }
            int userId = app.userId;
            try (ComponentsBlocker cb = ComponentsBlocker.getInstance(app.packageName, userId, false)) {
                app.rulesCount = cb.entryCount();
                // Count blocked tracker components so the main list can render a
                // "blocked X / N" badge. Reuses the already-open ComponentsBlocker
                // so this is one extra in-memory iteration per app, no new I/O.
                int blockedTrackers = 0;
                if (app.rulesCount > 0) {
                    for (io.github.muntashirakon.AppManager.rules.struct.ComponentRule rule
                            : cb.getAllComponents()) {
                        if (rule.isBlocked()
                                && io.github.muntashirakon.AppManager.rules.compontents
                                        .ComponentUtils.isTracker(rule.name)) {
                            blockedTrackers++;
                        }
                    }
                }
                app.trackerBlockedCount = blockedTrackers;
            }
            // Dangerous-permission scan: fetch a GET_PERMISSIONS-flagged
            // PackageInfo for this app, walk requestedPermissions, classify
            // each via PermissionInfoCompat, and tally REQUESTED_PERMISSION
            // _GRANTED bits from the parallel flags array. Lookup failures are
            // skipped so a single broken permission resolution doesn't drop the
            // whole count. Cost: one extra PackageManager.getPackageInfo per
            // installed app (~50-200ms total over a full scan).
            try {
                android.content.pm.PackageInfo packageInfoForPerms = io.github.muntashirakon
                        .AppManager.compat.PackageManagerCompat.getPackageInfo(
                                app.packageName,
                                android.content.pm.PackageManager.GET_PERMISSIONS,
                                userId);
                if (packageInfoForPerms != null) {
                    app.adSourceSignals = AdSourceSignals.compute(packageInfoForPerms.requestedPermissions,
                            packageInfoForPerms.requestedPermissionsFlags,
                            readOverlayMode(appOps, overlayOp, app, packageInfoForPerms.requestedPermissions));
                }
                if (packageInfoForPerms != null
                        && packageInfoForPerms.requestedPermissions != null) {
                    String[] perms = packageInfoForPerms.requestedPermissions;
                    int[] permFlags = packageInfoForPerms.requestedPermissionsFlags;
                    int total = 0;
                    int granted = 0;
                    for (int i = 0; i < perms.length; i++) {
                        if (ThreadUtils.isInterrupted()) return;
                        String permName = perms[i];
                        Boolean isDangerous = dangerousPermCache.get(permName);
                        if (isDangerous == null) {
                            try {
                                android.content.pm.PermissionInfo info = pm.getPermissionInfo(permName, 0);
                                int prot = androidx.core.content.pm.PermissionInfoCompat.getProtection(info);
                                isDangerous = (prot == android.content.pm.PermissionInfo.PROTECTION_DANGEROUS);
                            } catch (Exception ignore) {
                                // unknown / removed permission; skip and cache negative lookup
                                isDangerous = Boolean.FALSE;
                            }
                            dangerousPermCache.put(permName, isDangerous);
                        }
                        if (isDangerous) {
                            total++;
                            boolean isGranted = permFlags != null && i < permFlags.length
                                    && (permFlags[i] & android.content.pm.PackageInfo
                                            .REQUESTED_PERMISSION_GRANTED) != 0;
                            if (isGranted) granted++;
                        }
                    }
                    app.dangerousPermTotal = total;
                    app.dangerousPermGranted = granted;
                }
            } catch (Exception ignore) {
                // PackageInfo lookup failed; leave counts at 0
            }
            app.codeSize = app.dataSize = 0;
            if (hasUsageAccess) {
                PackageSizeInfo sizeInfo = PackageUtils.getPackageSizeInfo(context, app.packageName, userId, null);
                if (sizeInfo != null) {
                    app.codeSize = sizeInfo.codeSize + sizeInfo.obbSize;
                    app.dataSize = sizeInfo.dataSize + sizeInfo.mediaSize + sizeInfo.cacheSize;
                }
            }
            // Interrupt thread on request
            if (ThreadUtils.isInterrupted()) return;
            if (!app.isInstalled) {
                continue;
            }
            app.hasKeystore = KeyStoreUtils.hasKeyStore(app.uid);
            app.usesSaf = uriManager.getGrantedUris(app.packageName) != null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                SsaidSettings ssaidSettings = userIdSsaidSettingsMap.get(userId);
                if (ssaidSettings != null) {
                    String ssaid = ssaidSettings.getSsaid(app.packageName, app.uid);
                    app.ssaid = TextUtils.isEmpty(ssaid) ? null : ssaid;
                } else {
                    app.ssaid = null;
                }
            }
            PackageUsageInfo usageInfo = usageByKey.get(appKey(app.packageName, userId));
            if (usageInfo != null) {
                app.mobileDataUsage = usageInfo.mobileData != null ? usageInfo.mobileData.getTotal() : 0;
                app.wifiDataUsage = usageInfo.wifiData != null ? usageInfo.wifiData.getTotal() : 0;
                app.openCount = usageInfo.timesOpened;
                app.screenTime = usageInfo.screenTime;
                app.lastUsageTime = usageInfo.lastUsageTime;
            } else {
                app.mobileDataUsage = app.wifiDataUsage = app.screenTime = app.lastUsageTime = 0;
                app.openCount = 0;
            }
        }
    }

    /** The user's draw-over-apps switch for the app, read only when the app asks for that permission. */
    private static int readOverlayMode(@Nullable AppOpsManagerCompat appOps, int overlayOp, @NonNull App app,
                                       @Nullable String[] requested) {
        if (appOps == null || overlayOp == AppOpsManagerCompat.OP_NONE
                || !ArrayUtils.contains(requested, Manifest.permission.SYSTEM_ALERT_WINDOW)) {
            return AdSourceSignals.MODE_UNKNOWN;
        }
        try {
            return appOps.checkOperation(overlayOp, app.uid, app.packageName);
        } catch (RemoteException | RuntimeException e) {
            // The grant decides instead
            return AdSourceSignals.MODE_UNKNOWN;
        }
    }

    @NonNull
    private static String appKey(@NonNull String packageName, @UserIdInt int userId) {
        return userId + ":" + packageName;
    }

    private static int findIndexOfApp(@NonNull List<App> appList, @NonNull String packageName, @UserIdInt int userId) {
        for (int i = 0; i < appList.size(); ++i) {
            App app = appList.get(i);
            if (app.userId == userId && app.packageName.equals(packageName)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isUpToDate(@NonNull App currentApp, @NonNull PackageInfo installedPackageInfo) {
        if (!currentApp.isInstalled) {
            // The app was not installed earlier
            return false;
        }
        // App was installed. Disabling or hiding an app changes neither its update time nor its
        // flags, so the frozen state is compared too: the list shows it in words.
        return currentApp.lastUpdateTime == installedPackageInfo.lastUpdateTime
                && currentApp.flags == installedPackageInfo.applicationInfo.flags
                && currentApp.isEnabled == !FreezeUtils.isFrozen(installedPackageInfo.applicationInfo);
    }

    private static boolean isUpToDate(@NonNull App currentApp, @NonNull Backup backup) {
        if (currentApp.isInstalled) {
            // The app was installed earlier
            return false;
        }
        // App was not installed
        if (currentApp.sdk != 0) {
            // The app is a system app
            return true;
        }
        // The app is a backed up app
        return currentApp.lastUpdateTime == backup.backupTime;
    }

    @NonNull
    private static String[] getPackageNamesFromApps(@NonNull List<App> apps) {
        HashSet<String> packages = new HashSet<>(apps.size());
        for (App app : apps) {
            packages.add(app.packageName);
        }
        return packages.toArray(new String[0]);
    }
}
