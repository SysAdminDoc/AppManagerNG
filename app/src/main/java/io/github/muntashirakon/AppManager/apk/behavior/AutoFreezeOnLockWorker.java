// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.behavior;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.PowerManager;
import android.os.UserHandleHidden;
import android.text.format.DateUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.db.AppsDb;
import io.github.muntashirakon.AppManager.db.entity.FreezeType;
import io.github.muntashirakon.AppManager.history.IJsonSerializer;
import io.github.muntashirakon.AppManager.history.ops.OpHistoryManager;
import io.github.muntashirakon.AppManager.history.ops.OperationJournalMetadata;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.rules.RulesStorageManager;
import io.github.muntashirakon.AppManager.rules.struct.FreezeRule;
import io.github.muntashirakon.AppManager.settings.Ops;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.utils.FreezeUtils;

public class AutoFreezeOnLockWorker extends Worker {
    private static final String TAG = AutoFreezeOnLockWorker.class.getSimpleName();
    private static final String PREFS_NAME = "auto_freeze_on_lock_status";
    private static final String KEY_LAST_RUN_TIME = "last_run_time";
    private static final String KEY_LAST_RUN_RESULT = "last_run_result";
    private static final int MAX_PREVIEW_TARGETS = 10;

    public AutoFreezeOnLockWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        PowerManager powerManager = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        boolean interactive = powerManager == null || powerManager.isInteractive();
        if (!shouldFreeze(Prefs.Blocking.isAutoFreezeOnLockEnabled(), interactive)) {
            return Result.success();
        }
        int status = Ops.init(context, false);
        if (status != Ops.STATUS_SUCCESS) {
            Log.w(TAG, "Auto-freeze skipped because privileged mode initialization returned %d.", status);
            recordLastRunSummary(context, context.getString(R.string.auto_freeze_result_privileged_unavailable));
            return Result.failure();
        }
        try {
            runForCurrentUser(context, () -> isStopped() || powerManager == null || powerManager.isInteractive());
            return Result.success();
        } catch (Exception e) {
            Log.e(TAG, "Auto-freeze on lock failed.", e);
            return Result.failure();
        }
    }

    @VisibleForTesting
    @NonNull
    static RunOutcome runForCurrentUser(@NonNull Context context, @NonNull BooleanSupplier shouldAbort) {
        Map<String, Integer> targets = collectFreezeTargets();
        int userId = UserHandleHidden.myUserId();
        RunOutcome outcome = executeAutoFreeze(userId, targets, shouldAbort, FreezeUtils::freeze);
        recordOutcome(context, outcome);
        return outcome;
    }

    /**
     * Collects every package with a saved freeze method from the {@code freeze_type} Room table,
     * merged with any legacy file-backed freeze rules (with {@code freeze_type} taking precedence).
     */
    @VisibleForTesting
    @NonNull
    static Map<String, Integer> collectFreezeTargets() {
        LinkedHashMap<String, Integer> targets = new LinkedHashMap<>();
        try {
            List<FreezeType> savedTypes = AppsDb.getInstance().freezeTypeDao().getAll();
            for (FreezeType entry : savedTypes) {
                if (entry != null && entry.packageName != null && !entry.packageName.isEmpty()) {
                    targets.put(entry.packageName, entry.type);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not read freeze_type table for auto-freeze.", e);
        }
        try {
            List<FreezeRule> legacyRules = RulesStorageManager.getAllFreezeRules();
            for (FreezeRule rule : legacyRules) {
                if (rule != null && rule.packageName != null && !rule.packageName.isEmpty()
                        && !targets.containsKey(rule.packageName)) {
                    targets.put(rule.packageName, rule.getFreezeType());
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not read legacy freeze rules for auto-freeze.", e);
        }
        return targets;
    }

    @VisibleForTesting
    @NonNull
    static RunOutcome executeAutoFreeze(int userId,
                                        @NonNull Map<String, Integer> targets,
                                        @NonNull BooleanSupplier shouldAbort,
                                        @NonNull FreezeExecutor executor) {
        int frozen = 0;
        int failed = 0;
        boolean cancelled = false;
        List<String> processedPackages = new ArrayList<>(targets.size());
        List<String> failedPackages = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : targets.entrySet()) {
            if (shouldAbort.getAsBoolean()) {
                cancelled = true;
                Log.i(TAG, "Auto-freeze cancelled after %d/%d packages.", frozen, targets.size());
                break;
            }
            String packageName = entry.getKey();
            int freezeType = entry.getValue();
            processedPackages.add(packageName);
            try {
                executor.freeze(packageName, userId, freezeType);
                ++frozen;
            } catch (Exception e) {
                ++failed;
                failedPackages.add(packageName);
                Log.w(TAG, "Failed to auto-freeze %s.", e, packageName);
            }
        }
        Log.i(TAG, "Auto-freeze on lock finished: %d frozen, %d failed, %d total.",
                frozen, failed, targets.size());
        return new RunOutcome(targets.size(), frozen, failed, cancelled, processedPackages, failedPackages);
    }

    private static void recordOutcome(@NonNull Context context, @NonNull RunOutcome outcome) {
        String summary;
        if (outcome.total == 0) {
            summary = context.getString(R.string.auto_freeze_result_no_targets);
        } else if (outcome.cancelled) {
            summary = context.getString(R.string.auto_freeze_result_cancelled, outcome.frozen, outcome.total);
        } else if (outcome.failed > 0) {
            summary = context.getString(R.string.auto_freeze_result_with_failures,
                    outcome.frozen, outcome.total, outcome.failed);
        } else {
            summary = context.getString(R.string.auto_freeze_result_frozen_only, outcome.frozen, outcome.total);
        }
        recordLastRunSummary(context, summary);
        if (outcome.processedPackages.isEmpty()) {
            return;
        }
        try {
            String operationLabel = context.getString(R.string.pref_auto_freeze_on_lock);
            List<String> preview = new ArrayList<>(Math.min(MAX_PREVIEW_TARGETS, outcome.processedPackages.size()));
            for (int i = 0; i < outcome.processedPackages.size() && i < MAX_PREVIEW_TARGETS; ++i) {
                preview.add(outcome.processedPackages.get(i));
            }
            IJsonSerializer historyPayload = () -> {
                JSONObject json = new JSONObject();
                json.put("label", operationLabel);
                json.put("frozen", outcome.frozen);
                json.put("failed", outcome.failed);
                json.put("total", outcome.total);
                json.put("cancelled", outcome.cancelled);
                JSONArray packages = new JSONArray();
                for (String pkg : outcome.processedPackages) {
                    packages.put(pkg);
                }
                json.put("packages", packages);
                return json;
            };
            OpHistoryManager.addHistoryItem(
                    OpHistoryManager.HISTORY_TYPE_CLEANUP,
                    historyPayload,
                    outcome.failed == 0,
                    OperationJournalMetadata.forOneClickCleanup(
                            context,
                            operationLabel,
                            outcome.processedPackages.size(),
                            outcome.failed,
                            preview));
        } catch (Exception e) {
            Log.w(TAG, "Could not record auto-freeze operation history.", e);
        }
    }

    private static void recordLastRunSummary(@NonNull Context context, @NonNull String summary) {
        getStatusPrefs(context).edit()
                .putLong(KEY_LAST_RUN_TIME, System.currentTimeMillis())
                .putString(KEY_LAST_RUN_RESULT, summary)
                .apply();
    }

    @Nullable
    public static String getLastRunSummary(@NonNull Context context) {
        SharedPreferences prefs = getStatusPrefs(context);
        long lastRunTime = prefs.getLong(KEY_LAST_RUN_TIME, 0L);
        String result = prefs.getString(KEY_LAST_RUN_RESULT, null);
        if (lastRunTime <= 0L || result == null || result.isEmpty()) {
            return null;
        }
        String formattedTime = DateUtils.formatDateTime(context, lastRunTime,
                DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_MONTH);
        return context.getString(R.string.pref_auto_freeze_on_lock_last_run, formattedTime, result);
    }

    @NonNull
    private static SharedPreferences getStatusPrefs(@NonNull Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    @VisibleForTesting
    static boolean shouldFreeze(boolean enabled, boolean interactive) {
        return enabled && !interactive;
    }

    static int sanitizeDelaySeconds(int delaySeconds) {
        return Math.max(0, Math.min(Prefs.Blocking.MAX_AUTO_FREEZE_DELAY_SECONDS, delaySeconds));
    }

    @VisibleForTesting
    interface FreezeExecutor {
        void freeze(@NonNull String packageName, int userId, @FreezeUtils.FreezeMethod int freezeType) throws Exception;
    }

    @VisibleForTesting
    static final class RunOutcome {
        final int total;
        final int frozen;
        final int failed;
        final boolean cancelled;
        @NonNull
        final List<String> processedPackages;
        @NonNull
        final List<String> failedPackages;

        RunOutcome(int total, int frozen, int failed, boolean cancelled,
                   @NonNull List<String> processedPackages,
                   @NonNull List<String> failedPackages) {
            this.total = total;
            this.frozen = frozen;
            this.failed = failed;
            this.cancelled = cancelled;
            this.processedPackages = processedPackages;
            this.failedPackages = failedPackages;
        }
    }
}
