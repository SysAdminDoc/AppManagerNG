// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.backup.schedule;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;
import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.Operation;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;

import com.google.common.util.concurrent.ListenableFuture;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.backup.BackupUtils;
import io.github.muntashirakon.AppManager.db.entity.Backup;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.main.ApplicationItem;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.types.UserPackagePair;
import io.github.muntashirakon.AppManager.utils.PackageUtils;

public final class AutoBackupScheduler {
    public static final String UNIQUE_WORK_NAME = "scheduled_auto_backup";
    public static final String MANUAL_WORK_NAME = "manual_scheduled_auto_backup";
    public static final String CATCH_UP_WORK_NAME = "catch_up_scheduled_auto_backup";
    public static final String WORK_TAG = "auto_backup";
    public static final int DEFAULT_HOUR = 2;
    public static final int DEFAULT_MINUTE = 0;
    public static final int DEFAULT_MINIMUM_AGE_DAYS = 1;
    public static final int MAX_MINIMUM_AGE_DAYS = 365;

    public static final int NETWORK_NOT_REQUIRED = 0;
    public static final int NETWORK_CONNECTED = 1;
    public static final int NETWORK_UNMETERED = 2;
    public static final long NEXT_RUN_NOT_SCHEDULED = -1L;
    public static final long NEXT_RUN_UNKNOWN = Long.MIN_VALUE;

    @VisibleForTesting
    static final long CATCH_UP_BACKOFF_MINUTES = 15;
    private static final String TAG = AutoBackupScheduler.class.getSimpleName();
    private static final long DAILY_INTERVAL_MILLIS = TimeUnit.DAYS.toMillis(1);
    private static final int MAX_PERSISTED_SKIPPED_PACKAGES = 100;
    private static final String JSON_PACKAGE = "package";
    private static final String JSON_USER = "user";
    private static final String JSON_REASON = "reason";
    private static final String JSON_LAST_BACKUP = "last_backup";

    private AutoBackupScheduler() {
    }

    public static void scheduleOrCancel(@NonNull Context context) {
        if (Prefs.BackupRestore.isScheduledAutoBackupEnabled()) {
            schedule(context);
        } else {
            cancel(context);
        }
    }

    /**
     * Reconciles the periodic backup job with current preferences and waits until WorkManager
     * has persisted the enqueue or cancel operation.
     */
    @WorkerThread
    public static void scheduleOrCancelSync(@NonNull Context context) {
        WorkManager wm = getWorkManager(context);
        if (wm == null) {
            return;
        }
        if (Prefs.BackupRestore.isScheduledAutoBackupEnabled()) {
            ExistingPeriodicWorkPolicy policy = hasActiveScheduledWork(wm)
                    ? ExistingPeriodicWorkPolicy.UPDATE
                    : ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE;
            awaitOperation(enqueueInternal(context, wm, policy));
        } else {
            for (Operation op : cancelInternal(context, wm)) {
                awaitOperation(op);
            }
        }
    }

    /**
     * Queues the periodic backup job when scheduled backups are enabled in preferences but
     * WorkManager currently holds no active job for it (for example after restoring prefs or
     * if WorkManager's database was reset).
     */
    @WorkerThread
    public static void ensureScheduledIfEnabled(@NonNull Context context) {
        if (!Prefs.BackupRestore.isScheduledAutoBackupEnabled()) {
            return;
        }
        WorkManager wm = getWorkManager(context);
        if (wm == null || hasActiveScheduledWork(wm)) {
            return;
        }
        awaitOperation(enqueueInternal(context, wm, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE));
    }

    /**
     * Returns the next scheduled run time from WorkManager when an active periodic job exists,
     * {@link #NEXT_RUN_NOT_SCHEDULED} when scheduled backups are disabled or no active job is
     * queued, or {@link #NEXT_RUN_UNKNOWN} when WorkManager cannot be queried.
     */
    @WorkerThread
    public static long queryNextScheduledRunTimeMillis(@NonNull Context context) {
        if (!Prefs.BackupRestore.isScheduledAutoBackupEnabled()) {
            return NEXT_RUN_NOT_SCHEDULED;
        }
        WorkManager wm = getWorkManager(context);
        if (wm == null) {
            return NEXT_RUN_UNKNOWN;
        }
        try {
            List<WorkInfo> infos = wm.getWorkInfosForUniqueWork(UNIQUE_WORK_NAME).get();
            WorkInfo active = null;
            for (WorkInfo info : infos) {
                if (!info.getState().isFinished()) {
                    active = info;
                    break;
                }
            }
            if (active == null) {
                return NEXT_RUN_NOT_SCHEDULED;
            }
            long next = active.getNextScheduleTimeMillis();
            if (next > 0 && next != Long.MAX_VALUE) {
                return next;
            }
            return computeNextRunTimeMillis(
                    Prefs.BackupRestore.getScheduledBackupHour(),
                    Prefs.BackupRestore.getScheduledBackupMinute(),
                    System.currentTimeMillis());
        } catch (ExecutionException e) {
            Log.w(TAG, "Couldn't query scheduled backup state", e);
            return NEXT_RUN_UNKNOWN;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return NEXT_RUN_UNKNOWN;
        }
    }

    public static void schedule(@NonNull Context context) {
        enqueue(context, ExistingPeriodicWorkPolicy.UPDATE);
    }

    /**
     * Puts the schedule back, if it's on, after it ended FAILED. A FAILED schedule never runs again, and UPDATE leaves
     * it as it is.
     */
    public static void revive(@NonNull Context context) {
        if (Prefs.BackupRestore.isScheduledAutoBackupEnabled()) {
            enqueue(context, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE);
        }
    }

    private static void enqueue(@NonNull Context context, @NonNull ExistingPeriodicWorkPolicy policy) {
        WorkManager wm = getWorkManager(context);
        if (wm == null) {
            return;
        }
        enqueueInternal(context, wm, policy);
    }

    @NonNull
    private static Operation enqueueInternal(@NonNull Context context,
                                             @NonNull WorkManager wm,
                                             @NonNull ExistingPeriodicWorkPolicy policy) {
        int hour = Prefs.BackupRestore.getScheduledBackupHour();
        int minute = Prefs.BackupRestore.getScheduledBackupMinute();
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                AutoBackupWorker.class, DAILY_INTERVAL_MILLIS, TimeUnit.MILLISECONDS)
                .setInitialDelay(computeInitialDelayMillis(hour, minute, System.currentTimeMillis()),
                        TimeUnit.MILLISECONDS)
                .setConstraints(buildConstraints(
                        Prefs.BackupRestore.isScheduledBackupChargingRequired(),
                        Prefs.BackupRestore.getScheduledBackupNetworkType()))
                .addTag(WORK_TAG)
                .build();
        Operation op = wm.enqueueUniquePeriodicWork(UNIQUE_WORK_NAME, policy, request);
        refreshCatchUpRun(context);
        return op;
    }

    public static void cancel(@NonNull Context context) {
        WorkManager wm = getWorkManager(context);
        if (wm == null) {
            return;
        }
        cancelInternal(context, wm);
    }

    @NonNull
    private static List<Operation> cancelInternal(@NonNull Context context, @NonNull WorkManager wm) {
        // Disabling the schedule should stop ALL scheduled-backup activity, including
        // a pending/queued "Run now" one-shot enqueued under a separate work name —
        // otherwise toggling the feature off leaves an in-flight manual run to back
        // up every due package after the user explicitly disabled it.
        ArrayList<Operation> ops = new ArrayList<>(3);
        ops.add(wm.cancelUniqueWork(UNIQUE_WORK_NAME));
        ops.add(wm.cancelUniqueWork(MANUAL_WORK_NAME));
        ops.add(wm.cancelUniqueWork(CATCH_UP_WORK_NAME));
        if (context.getString(R.string.auto_backup_result_waiting_for_network)
                .equals(Prefs.BackupRestore.getScheduledBackupLastResult())) {
            // Nothing waits any more
            Prefs.BackupRestore.setScheduledBackupLastResult(context.getString(R.string.auto_backup_result_disabled));
        }
        return ops;
    }

    @Nullable
    private static WorkManager getWorkManager(@NonNull Context context) {
        try {
            return WorkManager.getInstance(context.getApplicationContext());
        } catch (IllegalStateException e) {
            Log.w(TAG, "WorkManager is unavailable for scheduled backups.", e);
            return null;
        }
    }

    private static boolean hasActiveScheduledWork(@NonNull WorkManager wm) {
        try {
            List<WorkInfo> infos = wm.getWorkInfosForUniqueWork(UNIQUE_WORK_NAME).get();
            for (WorkInfo info : infos) {
                if (!info.getState().isFinished()) {
                    return true;
                }
            }
        } catch (ExecutionException e) {
            Log.w(TAG, "Couldn't inspect scheduled backup work state", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return false;
    }

    private static void awaitOperation(@NonNull Operation op) {
        try {
            op.getResult().get();
        } catch (ExecutionException e) {
            Log.w(TAG, "Scheduled backup WorkManager operation failed", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Queues a one-time run in place of a scheduled run that couldn't back up, under the
     * schedule's own conditions, so the schedule keeps its time of day. One already waiting stays.
     */
    static void enqueueCatchUpRun(@NonNull Context context) {
        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniqueWork(CATCH_UP_WORK_NAME, ExistingWorkPolicy.KEEP, catchUpRequest(null));
    }

    /**
     * Gives a catch-up run that's still waiting the schedule's current conditions, so a changed
     * network or charging setting doesn't leave it waiting on the old ones.
     */
    static void refreshCatchUpRun(@NonNull Context context) {
        WorkManager wm = WorkManager.getInstance(context.getApplicationContext());
        ListenableFuture<List<WorkInfo>> infos = wm.getWorkInfosForUniqueWork(CATCH_UP_WORK_NAME);
        infos.addListener(() -> {
            try {
                for (WorkInfo info : infos.get()) {
                    if (!info.getState().isFinished()) {
                        wm.updateWork(catchUpRequest(info.getId()));
                    }
                }
            } catch (ExecutionException e) {
                Log.w(TAG, "Couldn't refresh the waiting catch-up backup", e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, Runnable::run);
    }

    /**
     * A catch-up run under the schedule's current conditions. It tries again every 15 minutes or
     * so, a little longer each time, rather than the default doubling that soon waits for hours.
     *
     * @param id the catch-up run to update, or {@code null} for a new one
     */
    @NonNull
    @VisibleForTesting
    static OneTimeWorkRequest catchUpRequest(@Nullable UUID id) {
        OneTimeWorkRequest.Builder builder = new OneTimeWorkRequest.Builder(AutoBackupWorker.class)
                .setInputData(AutoBackupWorker.catchUpInputData())
                .setConstraints(buildConstraints(
                        Prefs.BackupRestore.isScheduledBackupChargingRequired(),
                        Prefs.BackupRestore.getScheduledBackupNetworkType()))
                .setBackoffCriteria(BackoffPolicy.LINEAR, CATCH_UP_BACKOFF_MINUTES, TimeUnit.MINUTES)
                .addTag(WORK_TAG);
        if (id != null) {
            builder.setId(id);
        }
        return builder.build();
    }

    /** Drops a catch-up run once a scheduled run backs up in its place. */
    static void cancelCatchUpRun(@NonNull Context context) {
        WorkManager.getInstance(context.getApplicationContext()).cancelUniqueWork(CATCH_UP_WORK_NAME);
    }

    /**
     * Queues one immediate run. Call it only from a user's tap inside AppManagerNG: an exported
     * component that reached this would let any installed app start or replace backup work.
     *
     * @param origin one of the {@code AutoBackupWorker.ORIGIN_*} values, recorded with the run
     */
    public static void enqueueManualRun(@NonNull Context context, @NonNull String origin) {
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(AutoBackupWorker.class)
                .setInputData(AutoBackupWorker.manualInputData(origin))
                .addTag(WORK_TAG)
                .build();
        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniqueWork(MANUAL_WORK_NAME, ExistingWorkPolicy.REPLACE, request);
    }

    @NonNull
    public static List<UserPackagePair> collectInstalledPackages(@NonNull Context context) {
        List<ApplicationItem> applicationItems = PackageUtils.getInstalledOrBackedUpApplicationsFromDb(
                context.getApplicationContext(), false, true);
        ArrayList<UserPackagePair> pairs = new ArrayList<>();
        for (ApplicationItem item : applicationItems) {
            if (!item.isInstalled || item.userIds == null) {
                continue;
            }
            for (int userId : item.userIds) {
                pairs.add(new UserPackagePair(item.packageName, userId));
            }
        }
        return pairs;
    }

    @NonNull
    public static BackupSelection selectPackagesDueForBackup(@NonNull List<UserPackagePair> pairs,
                                                             @NonNull List<Backup> existingBackups,
                                                             int minimumAgeDays,
                                                             long nowMillis) {
        int sanitizedMinimumAgeDays = sanitizeMinimumAgeDays(minimumAgeDays);
        if (sanitizedMinimumAgeDays <= 0 || pairs.isEmpty() || existingBackups.isEmpty()) {
            return new BackupSelection(new ArrayList<>(pairs), new ArrayList<>());
        }
        long minimumAgeMillis = TimeUnit.DAYS.toMillis(sanitizedMinimumAgeDays);
        Map<String, Backup> latestBackups = new LinkedHashMap<>();
        for (Backup backup : existingBackups) {
            if (backup.backupTime <= 0) {
                continue;
            }
            String key = getPackageUserKey(backup.packageName, backup.userId);
            Backup latestBackup = latestBackups.get(key);
            if (latestBackup == null || backup.backupTime > latestBackup.backupTime) {
                latestBackups.put(key, backup);
            }
        }
        ArrayList<UserPackagePair> duePackages = new ArrayList<>(pairs.size());
        ArrayList<SkippedPackage> skipped = new ArrayList<>();
        for (UserPackagePair pair : pairs) {
            Backup latestBackup = latestBackups.get(getPackageUserKey(pair.getPackageName(), pair.getUserId()));
            if (latestBackup != null && nowMillis - latestBackup.backupTime < minimumAgeMillis) {
                skipped.add(new SkippedPackage(pair.getPackageName(), pair.getUserId(),
                        SkipReason.BACKED_UP_RECENTLY, latestBackup.backupTime));
                continue;
            }
            duePackages.add(pair);
        }
        return new BackupSelection(duePackages, skipped);
    }

    @NonNull
    public static List<Backup> collectExistingBackups(@NonNull List<UserPackagePair> pairs) {
        if (pairs.isEmpty()) {
            return Collections.emptyList();
        }
        ArrayList<Backup> backups = new ArrayList<>();
        Set<String> visitedPackages = new HashSet<>();
        for (UserPackagePair pair : pairs) {
            String packageName = pair.getPackageName();
            if (visitedPackages.add(packageName)) {
                backups.addAll(BackupUtils.getBackupMetadataFromDbNoLockValidate(packageName));
            }
        }
        return backups;
    }

    @NonNull
    public static Constraints buildConstraints(boolean requireCharging, int networkType) {
        return new Constraints.Builder()
                .setRequiresCharging(requireCharging)
                .setRequiredNetworkType(toWorkNetworkType(networkType))
                .build();
    }

    @NonNull
    public static NetworkType toWorkNetworkType(int networkType) {
        switch (sanitizeNetworkType(networkType)) {
            case NETWORK_CONNECTED:
                return NetworkType.CONNECTED;
            case NETWORK_UNMETERED:
                return NetworkType.UNMETERED;
            case NETWORK_NOT_REQUIRED:
            default:
                return NetworkType.NOT_REQUIRED;
        }
    }

    public static int sanitizeHour(int hour) {
        return Math.max(0, Math.min(23, hour));
    }

    public static int sanitizeMinute(int minute) {
        return Math.max(0, Math.min(59, minute));
    }

    public static int sanitizeNetworkType(int networkType) {
        switch (networkType) {
            case NETWORK_CONNECTED:
            case NETWORK_UNMETERED:
                return networkType;
            case NETWORK_NOT_REQUIRED:
            default:
                return NETWORK_NOT_REQUIRED;
        }
    }

    public static int sanitizeMinimumAgeDays(int days) {
        return Math.max(0, Math.min(MAX_MINIMUM_AGE_DAYS, days));
    }

    /**
     * Stamp the start of a run. Deliberately records only the run timestamp and
     * does NOT overwrite the last terminal result: if the worker is killed
     * (OOM, foreground-service timeout, reboot) before {@link #recordRunResult},
     * the previous terminal outcome stays visible rather than the UI being
     * permanently stuck on the transient "running…" string.
     */
    public static void recordRunStarted() {
        Prefs.BackupRestore.setScheduledBackupLastRun(System.currentTimeMillis());
    }

    /** Stamps what started the current run; empty when that isn't known. */
    public static void recordRunOrigin(@NonNull String origin) {
        Prefs.BackupRestore.setScheduledBackupLastOrigin(origin);
    }

    /** The label for a recorded origin, or 0 when the origin is unknown. */
    @StringRes
    public static int getOriginLabel(@NonNull String origin) {
        switch (origin) {
            case AutoBackupWorker.ORIGIN_SCHEDULE:
                return R.string.auto_backup_origin_schedule;
            case AutoBackupWorker.ORIGIN_SETTINGS:
                return R.string.auto_backup_origin_settings;
            case AutoBackupWorker.ORIGIN_HOME_SCREEN_SHORTCUT:
                return R.string.auto_backup_origin_home_screen_shortcut;
            default:
                return 0;
        }
    }

    public static void recordRunResult(@NonNull String result) {
        recordRunResult(result, Collections.emptyList());
    }

    public static void recordRunResult(@NonNull String result,
                                       @NonNull List<SkippedPackage> skippedDetails) {
        Prefs.BackupRestore.setScheduledBackupLastRun(System.currentTimeMillis());
        Prefs.BackupRestore.setScheduledBackupLastResult(result);
        Prefs.BackupRestore.setScheduledBackupLastSkippedPackages(
                serializeSkippedDetails(skippedDetails, MAX_PERSISTED_SKIPPED_PACKAGES));
    }

    @NonNull
    public static String refreshDiagnostics(@NonNull Context context) {
        try {
            String diagnostics = AutoBackupDiagnostics.collect(context);
            Prefs.BackupRestore.setScheduledBackupLastDiagnostics(diagnostics);
            return diagnostics;
        } catch (Exception th) {
            if (th instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            String diagnostics = context.getString(R.string.auto_backup_diagnostics_unavailable);
            Prefs.BackupRestore.setScheduledBackupLastDiagnostics(diagnostics);
            return diagnostics;
        }
    }

    @NonNull
    public static List<SkippedPackage> getLastSkippedDetails() {
        return deserializeSkippedDetails(Prefs.BackupRestore.getScheduledBackupLastSkippedPackages());
    }

    @NonNull
    @VisibleForTesting
    static String serializeSkippedDetails(@NonNull List<SkippedPackage> skippedDetails, int maxEntries) {
        if (skippedDetails.isEmpty() || maxEntries <= 0) {
            return "";
        }
        JSONArray array = new JSONArray();
        int count = Math.min(skippedDetails.size(), maxEntries);
        try {
            for (int i = 0; i < count; ++i) {
                SkippedPackage skipped = skippedDetails.get(i);
                JSONObject object = new JSONObject();
                object.put(JSON_PACKAGE, skipped.packageName);
                object.put(JSON_USER, skipped.userId);
                object.put(JSON_REASON, skipped.reason.name());
                object.put(JSON_LAST_BACKUP, Math.max(0L, skipped.lastBackupMillis));
                array.put(object);
            }
        } catch (JSONException e) {
            return "";
        }
        return array.toString();
    }

    @NonNull
    @VisibleForTesting
    static List<SkippedPackage> deserializeSkippedDetails(@NonNull String serialized) {
        if (serialized.trim().isEmpty()) {
            return Collections.emptyList();
        }
        ArrayList<SkippedPackage> skippedDetails = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(serialized);
            for (int i = 0; i < array.length() && skippedDetails.size() < MAX_PERSISTED_SKIPPED_PACKAGES; ++i) {
                JSONObject object = array.optJSONObject(i);
                if (object == null) {
                    continue;
                }
                String packageName = object.optString(JSON_PACKAGE, "");
                if (!PackageUtils.validateName(packageName)) {
                    continue;
                }
                int userId = object.optInt(JSON_USER, 0);
                if (userId < 0) {
                    continue;
                }
                SkipReason reason;
                try {
                    reason = SkipReason.valueOf(object.optString(JSON_REASON, ""));
                } catch (IllegalArgumentException e) {
                    continue;
                }
                skippedDetails.add(new SkippedPackage(packageName,
                        userId,
                        reason,
                        Math.max(0L, object.optLong(JSON_LAST_BACKUP, 0L))));
            }
        } catch (JSONException e) {
            return Collections.emptyList();
        }
        return Collections.unmodifiableList(skippedDetails);
    }

    @NonNull
    public static String formatScheduleTime(@NonNull Context context) {
        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.HOUR_OF_DAY, Prefs.BackupRestore.getScheduledBackupHour());
        calendar.set(Calendar.MINUTE, Prefs.BackupRestore.getScheduledBackupMinute());
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return DateFormat.getTimeInstance(DateFormat.SHORT).format(calendar.getTime());
    }

    @VisibleForTesting
    public static long computeInitialDelayMillis(int hour, int minute, long nowMillis) {
        return computeInitialDelayMillis(hour, minute, nowMillis, TimeZone.getDefault());
    }

    public static long computeNextRunTimeMillis(int hour, int minute, long nowMillis) {
        return computeNextRunTimeMillis(hour, minute, nowMillis, TimeZone.getDefault());
    }

    @VisibleForTesting
    public static long computeNextRunTimeMillis(int hour, int minute, long nowMillis,
                                                @NonNull TimeZone timeZone) {
        return nowMillis + computeInitialDelayMillis(hour, minute, nowMillis, timeZone);
    }

    @VisibleForTesting
    public static long computeInitialDelayMillis(int hour, int minute, long nowMillis,
                                                 @NonNull TimeZone timeZone) {
        Calendar next = Calendar.getInstance(timeZone);
        next.setTimeInMillis(nowMillis);
        next.set(Calendar.HOUR_OF_DAY, sanitizeHour(hour));
        next.set(Calendar.MINUTE, sanitizeMinute(minute));
        next.set(Calendar.SECOND, 0);
        next.set(Calendar.MILLISECOND, 0);
        if (next.getTimeInMillis() <= nowMillis) {
            next.add(Calendar.DAY_OF_YEAR, 1);
        }
        return next.getTimeInMillis() - nowMillis;
    }

    @NonNull
    private static String getPackageUserKey(@NonNull String packageName, int userId) {
        return packageName + '\u0000' + userId;
    }

    /** Why a package was not backed up on this run (EI-07). */
    public enum SkipReason {
        /** A backup newer than the configured minimum age already exists. */
        BACKED_UP_RECENTLY
    }

    /** A single skipped package with the reason it was held back (EI-07). */
    public static final class SkippedPackage {
        @NonNull
        public final String packageName;
        public final int userId;
        @NonNull
        public final SkipReason reason;
        /** Epoch millis of the most recent existing backup, or {@code 0} if unknown. */
        public final long lastBackupMillis;

        SkippedPackage(@NonNull String packageName, int userId, @NonNull SkipReason reason,
                       long lastBackupMillis) {
            this.packageName = packageName;
            this.userId = userId;
            this.reason = reason;
            this.lastBackupMillis = lastBackupMillis;
        }
    }

    public static final class BackupSelection {
        @NonNull
        private final List<UserPackagePair> mDuePackages;
        @NonNull
        private final List<SkippedPackage> mSkippedDetails;

        private BackupSelection(@NonNull List<UserPackagePair> duePackages,
                               @NonNull List<SkippedPackage> skippedDetails) {
            mDuePackages = Collections.unmodifiableList(duePackages);
            mSkippedDetails = Collections.unmodifiableList(skippedDetails);
        }

        @NonNull
        public List<UserPackagePair> getDuePackages() {
            return mDuePackages;
        }

        public int getSkippedPackages() {
            return mSkippedDetails.size();
        }

        /** Per-package skip details so a UI can answer "why did this skip?" (EI-07). */
        @NonNull
        public List<SkippedPackage> getSkippedDetails() {
            return mSkippedDetails;
        }
    }
}
