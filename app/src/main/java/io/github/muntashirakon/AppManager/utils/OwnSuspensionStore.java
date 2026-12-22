// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.utils;

import android.annotation.UserIdInt;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.UserHandleHidden;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Tracks per-user package suspensions initiated by AppManagerNG so {@link FreezeUtils#unfreeze}
 * and batch unfreeze-all operations lift only NG's own pauses and leave suspensions applied by
 * other tools (e.g. Digital Wellbeing, adb shell, or another manager) untouched.
 */
public final class OwnSuspensionStore {
    private static final String PREFS_NAME = "amng_own_suspensions";
    private static final Object LOCK = new Object();

    @Nullable
    private static Set<String> sCache;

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
                if (Boolean.TRUE.equals(entry.getValue())) {
                    loaded.add(entry.getKey());
                }
            }
            sCache = loaded;
        }
        return sCache;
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
        synchronized (LOCK) {
            sCache = new HashSet<>();
            context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .clear()
                    .commit();
        }
    }
}
