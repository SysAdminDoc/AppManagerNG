// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.utils;

import android.annotation.UserIdInt;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.RemoteException;
import android.os.UserHandleHidden;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.muntashirakon.AppManager.batchops.BatchOpsManager;
import io.github.muntashirakon.AppManager.batchops.BatchQueueItem;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.db.AppsDb;
import io.github.muntashirakon.AppManager.db.entity.App;
import io.github.muntashirakon.AppManager.db.entity.FreezeType;
import io.github.muntashirakon.AppManager.db.entity.OpHistory;
import io.github.muntashirakon.AppManager.dhizuku.DhizukuCapabilities;
import io.github.muntashirakon.AppManager.dhizuku.DhizukuOps;
import io.github.muntashirakon.AppManager.history.ops.OpHistoryManager;
import io.github.muntashirakon.AppManager.history.ops.SingleAppActionHistoryItem;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.settings.Ops;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.users.Users;

/**
 * Tracks per-user package suspensions initiated by AppManagerNG so {@link FreezeUtils#unfreeze}
 * and batch unfreeze-all operations lift only NG's own pauses and leave suspensions applied by
 * other tools (e.g. Digital Wellbeing, adb shell, or another manager) untouched.
 */
public final class OwnSuspensionStore {
    private static final String TAG = OwnSuspensionStore.class.getSimpleName();
    private static final String PREFS_NAME = "amng_own_suspensions";
    private static final String META_PREFIX = "__";
    private static final String KEY_LEGACY_MIGRATED = "__legacy_migrated_v1";
    private static final Object LOCK = new Object();

    @FunctionalInterface
    public interface SuspendedStateReader {
        boolean isSuspended(@NonNull String packageName, @UserIdInt int userId) throws RemoteException;
    }

    @Nullable
    private static Set<String> sCache;
    @Nullable
    private static Boolean sLegacyMigrated;

    private OwnSuspensionStore() {
    }

    @NonNull
    private static String key(@NonNull String packageName, @UserIdInt int userId) {
        return userId + ":" + packageName;
    }

    @NonNull
    private static Set<String> ensureLoadedLocked(@NonNull Context context) {
        if (sCache == null) {
            SharedPreferences prefs = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            Set<String> loaded = new HashSet<>();
            for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                String k = entry.getKey();
                if (k != null && !k.startsWith(META_PREFIX) && Boolean.TRUE.equals(entry.getValue())) {
                    loaded.add(k);
                }
            }
            sCache = loaded;
            sLegacyMigrated = prefs.getBoolean(KEY_LEGACY_MIGRATED, false);
        }
        return sCache;
    }

    public static boolean isLegacyMigrationCompleted(@NonNull Context context) {
        synchronized (LOCK) {
            ensureLoadedLocked(context);
            return Boolean.TRUE.equals(sLegacyMigrated);
        }
    }

    /**
     * One-time migration for upgrades from versions before {@link OwnSuspensionStore} existed.
     * Seeds currently suspended packages that AppManagerNG previously froze (recorded in
     * {@code freeze_type}, {@code op_history}, or pre-upgrade frozen rows in {@code app} when
     * the default freeze method is suspend) so Unfreeze continues lifting them after an update.
     */
    @WorkerThread
    public static void migratePreTrackingSuspensionsIfNeeded(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || isLegacyMigrationCompleted(context)) {
            return;
        }
        // Wait until a privileged mode (or Dhizuku) is active so Users.getAllUserIds()
        // and cross-user checks include work-profile and secondary-user apps.
        if (!Ops.isPrivileged()
                && !DhizukuOps.canRun(DhizukuCapabilities.Operation.SUSPEND_APPS, UserHandleHidden.myUserId())) {
            return;
        }
        Context appContext = context.getApplicationContext();
        migratePreTrackingSuspensionsIfNeeded(appContext, (pkg, userId) -> {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
                return false;
            }
            try {
                return PackageManagerCompat.isPackageSuspended(pkg, userId);
            } catch (Throwable primaryError) {
                if (userId == UserHandleHidden.myUserId()) {
                    try {
                        android.content.pm.ApplicationInfo ai = appContext.getPackageManager()
                                .getApplicationInfo(pkg, 0);
                        return io.github.muntashirakon.AppManager.compat.ApplicationInfoCompat.isSuspended(ai);
                    } catch (android.content.pm.PackageManager.NameNotFoundException notFound) {
                        return false;
                    }
                }
                if (primaryError instanceof RemoteException) {
                    throw (RemoteException) primaryError;
                }
                throw new RemoteException(primaryError.getMessage());
            }
        });
    }

    @WorkerThread
    public static void migratePreTrackingSuspensionsIfNeeded(@NonNull Context context,
                                                             @NonNull SuspendedStateReader reader) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || isLegacyMigrationCompleted(context)) {
            return;
        }
        Context appContext = context.getApplicationContext();
        Set<String> candidates = new HashSet<>();
        int[] knownUsers;
        try {
            knownUsers = Users.getAllUserIds();
        } catch (Throwable ignore) {
            knownUsers = null;
        }
        if (knownUsers == null || knownUsers.length == 0) {
            knownUsers = new int[]{UserHandleHidden.myUserId()};
        }
        boolean hadReadFailure = false;
        try {
            AppsDb db = AppsDb.getInstance();
            // 1. Packages with a saved Suspend / Advanced Suspend freeze method.
            List<FreezeType> freezeTypes = db.freezeTypeDao().getAll();
            for (FreezeType ft : freezeTypes) {
                if (ft == null || ft.packageName == null) {
                    continue;
                }
                if (ft.type == FreezeUtils.FREEZE_SUSPEND || ft.type == FreezeUtils.FREEZE_ADV_SUSPEND) {
                    for (int userId : knownUsers) {
                        candidates.add(key(ft.packageName, userId));
                    }
                }
            }
            // 2. Packages whose latest successful freeze/unfreeze record in op_history is a freeze.
            List<OpHistory> histories = new ArrayList<>(db.opHistoryDao().getAll());
            histories.sort(Comparator.comparingLong(h -> h.execTime));
            Map<String, Boolean> latestHistoryFrozen = new HashMap<>();
            for (OpHistory history : histories) {
                if (history == null || !OpHistoryManager.STATUS_SUCCESS.equals(history.status)) {
                    continue;
                }
                try {
                    if (OpHistoryManager.HISTORY_TYPE_SINGLE_APP_ACTION.equals(history.type)) {
                        JSONObject json = new JSONObject(history.serializedData);
                        String action = json.optString("action", "");
                        String pkg = json.optString("package_name", "");
                        int uid = json.optInt("user_id", UserHandleHidden.myUserId());
                        if (!pkg.isEmpty()) {
                            if (SingleAppActionHistoryItem.ACTION_FREEZE.equals(action)) {
                                latestHistoryFrozen.put(key(pkg, uid), Boolean.TRUE);
                            } else if (SingleAppActionHistoryItem.ACTION_UNFREEZE.equals(action)) {
                                latestHistoryFrozen.put(key(pkg, uid), Boolean.FALSE);
                            }
                        }
                    } else if (OpHistoryManager.HISTORY_TYPE_BATCH_OPS.equals(history.type)) {
                        BatchQueueItem item = BatchQueueItem.DESERIALIZER.deserialize(
                                new JSONObject(history.serializedData));
                        int op = item.getOp();
                        boolean isFreeze = op == BatchOpsManager.OP_FREEZE
                                || op == BatchOpsManager.OP_ADVANCED_FREEZE;
                        boolean isUnfreeze = op == BatchOpsManager.OP_UNFREEZE;
                        if (isFreeze || isUnfreeze) {
                            List<String> pkgs = item.getPackages();
                            List<Integer> users = item.getUsers();
                            int count = Math.min(pkgs.size(), users.size());
                            for (int i = 0; i < count; ++i) {
                                latestHistoryFrozen.put(key(pkgs.get(i), users.get(i)), isFreeze);
                            }
                        }
                    }
                } catch (Throwable ignore) {
                    // Ignore malformed legacy history rows.
                }
            }
            for (Map.Entry<String, Boolean> entry : latestHistoryFrozen.entrySet()) {
                if (Boolean.TRUE.equals(entry.getValue())) {
                    candidates.add(entry.getKey());
                }
            }
            // 3. Upgrade from a pre-tracking version where default freeze method was suspend and
            // AppsDb already holds cached frozen rows.
            long lastVersion = AppPref.getLong(AppPref.PrefKey.PREF_LAST_VERSION_CODE_LONG);
            int defaultFreezeMethod = Prefs.Blocking.getDefaultFreezingMethod();
            if (lastVersion > 0 && (defaultFreezeMethod == FreezeUtils.FREEZE_SUSPEND
                    || defaultFreezeMethod == FreezeUtils.FREEZE_ADV_SUSPEND)) {
                for (App app : db.appDao().getAll()) {
                    if (app != null && !app.isEnabled && app.packageName != null) {
                        candidates.add(key(app.packageName, app.userId));
                    }
                }
            }
        } catch (Throwable e) {
            Log.w(TAG, "Could not inspect database for pre-tracking suspensions.", e);
            hadReadFailure = true;
        }

        Set<String> confirmedSuspended = new HashSet<>();
        for (String candidate : candidates) {
            int sep = candidate.indexOf(':');
            if (sep <= 0 || sep + 1 >= candidate.length()) {
                continue;
            }
            try {
                int userId = Integer.parseInt(candidate.substring(0, sep));
                String pkg = candidate.substring(sep + 1);
                if (reader.isSuspended(pkg, userId)) {
                    confirmedSuspended.add(candidate);
                }
            } catch (Throwable ignore) {
                // Keep migration pending when privilege/IPC wasn't ready to inspect candidates.
                hadReadFailure = true;
            }
        }

        synchronized (LOCK) {
            Set<String> cache = ensureLoadedLocked(appContext);
            SharedPreferences.Editor editor = appContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit();
            for (String k : confirmedSuspended) {
                if (cache.add(k)) {
                    editor.putBoolean(k, true);
                }
            }
            if (!hadReadFailure) {
                sLegacyMigrated = true;
                editor.putBoolean(KEY_LEGACY_MIGRATED, true);
            }
            editor.apply();
        }
    }

    public static void recordSuspended(@NonNull Context context,
                                       @NonNull String packageName,
                                       @UserIdInt int userId) {
        String k = key(packageName, userId);
        synchronized (LOCK) {
            Set<String> cache = ensureLoadedLocked(context);
            if (cache.add(k)) {
                context.getApplicationContext()
                        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean(k, true)
                        .apply();
            }
        }
    }

    public static void clearSuspended(@NonNull Context context,
                                      @NonNull String packageName,
                                      @UserIdInt int userId) {
        String k = key(packageName, userId);
        synchronized (LOCK) {
            Set<String> cache = ensureLoadedLocked(context);
            if (cache.remove(k)) {
                context.getApplicationContext()
                        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .remove(k)
                        .apply();
            }
        }
    }

    public static boolean isOwnedByAppManager(@Nullable Context context,
                                              @NonNull String packageName,
                                              @UserIdInt int userId) {
        if (context == null) {
            return false;
        }
        String k = key(packageName, userId);
        synchronized (LOCK) {
            return ensureLoadedLocked(context).contains(k);
        }
    }

    /**
     * Returns {@code true} when at least one user in {@code userIds} (or {@link UserHandleHidden#myUserId()}
     * if empty) has an active suspension recorded by AppManagerNG for {@code packageName}.
     */
    public static boolean isAnyUserOwnedByAppManager(@Nullable Context context,
                                                     @NonNull String packageName,
                                                     @Nullable int[] userIds) {
        if (context == null) {
            return false;
        }
        synchronized (LOCK) {
            Set<String> cache = ensureLoadedLocked(context);
            if (userIds == null || userIds.length == 0) {
                return cache.contains(key(packageName, UserHandleHidden.myUserId()));
            }
            for (int userId : userIds) {
                if (cache.contains(key(packageName, userId))) {
                    return true;
                }
            }
            return false;
        }
    }

    public static boolean isSuspendedByAnotherApp(@Nullable Context context,
                                                  @NonNull String packageName,
                                                  @UserIdInt int userId,
                                                  boolean currentlySuspended) {
        return currentlySuspended && !isOwnedByAppManager(context, packageName, userId);
    }

    @VisibleForTesting
    public static void clearForTesting(@NonNull Context context) {
        clearForTesting(context, true);
    }

    @VisibleForTesting
    public static void clearForTesting(@NonNull Context context, boolean legacyMigrated) {
        synchronized (LOCK) {
            sCache = new HashSet<>();
            sLegacyMigrated = legacyMigrated;
            SharedPreferences.Editor editor = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .clear();
            if (legacyMigrated) {
                editor.putBoolean(KEY_LEGACY_MIGRATED, true);
            }
            editor.commit();
        }
    }
}
