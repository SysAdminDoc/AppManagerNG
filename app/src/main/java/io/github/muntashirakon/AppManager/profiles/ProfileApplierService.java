// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.profiles;

import static io.github.muntashirakon.AppManager.history.ops.OpHistoryManager.HISTORY_TYPE_PROFILE;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.PendingIntentCompat;
import androidx.core.app.ServiceCompat;

import java.io.IOException;

import io.github.muntashirakon.AppManager.BuildConfig;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.batchops.BatchOpsResultsActivity;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.batchops.BatchOpsService;
import io.github.muntashirakon.AppManager.history.ops.OperationJournalMetadata;
import io.github.muntashirakon.AppManager.history.ops.OpHistoryManager;
import io.github.muntashirakon.AppManager.intercept.IntentCompat;
import io.github.muntashirakon.AppManager.progress.NotificationProgressHandler;
import io.github.muntashirakon.AppManager.progress.NotificationProgressHandler.NotificationManagerInfo;
import io.github.muntashirakon.AppManager.progress.ProgressHandler;
import io.github.muntashirakon.AppManager.profiles.struct.ProfileApplierResult;
import io.github.muntashirakon.AppManager.profiles.trigger.RoutineScheduler;
import io.github.muntashirakon.AppManager.self.SelfBatteryOptimization;
import io.github.muntashirakon.AppManager.types.ForegroundService;
import io.github.muntashirakon.AppManager.utils.CpuUtils;
import io.github.muntashirakon.AppManager.utils.NotificationUtils;
import io.github.muntashirakon.io.Path;

public class ProfileApplierService extends ForegroundService {
    private static final String TAG = ProfileApplierService.class.getSimpleName();
    private static final String EXTRA_QUEUE_ITEM = "queue_item";
    private static final String EXTRA_NOTIFY = "notify";
    /**
     * Notification channel ID
     */
    private static final String CHANNEL_ID = BuildConfig.APPLICATION_ID + ".channel.PROFILE_APPLIER";

    @NonNull
    public static Intent getIntent(@NonNull Context context, @NonNull ProfileQueueItem queueItem, boolean notify) {
        Intent intent = new Intent(context, ProfileApplierService.class);
        IntentCompat.putWrappedParcelableExtra(intent, EXTRA_QUEUE_ITEM, queueItem);
        intent.putExtra(EXTRA_NOTIFY, notify);
        return intent;
    }

    private NotificationProgressHandler mProgressHandler;
    private NotificationProgressHandler.NotificationInfo mNotificationInfo;
    private PowerManager.WakeLock mWakeLock;

    public ProfileApplierService() {
        super("ProfileApplierService");
    }

    @Override
    public void onCreate() {
        super.onCreate();
        mWakeLock = CpuUtils.getPartialWakeLock("profile_applier");
        CpuUtils.acquireWakeLock(mWakeLock);
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        if (isWorking()) {
            mProgressHandler.onStartedAgain(this);
            return super.onStartCommand(intent, flags, startId);
        }
        NotificationManagerInfo notificationManagerInfo = new NotificationManagerInfo(CHANNEL_ID,
                "Profile Applier", NotificationManagerCompat.IMPORTANCE_LOW);
        mProgressHandler = new NotificationProgressHandler(this,
                notificationManagerInfo,
                NotificationUtils.HIGH_PRIORITY_NOTIFICATION_INFO,
                NotificationUtils.HIGH_PRIORITY_NOTIFICATION_INFO);
        mProgressHandler.setProgressTextInterface(ProgressHandler.PROGRESS_REGULAR);
        mNotificationInfo = new NotificationProgressHandler.NotificationInfo()
                .setBody(getString(R.string.operation_running))
                .setOperationName(getText(R.string.profiles));
        mProgressHandler.onAttach(this, mNotificationInfo);
        return super.onStartCommand(intent, flags, startId);
    }

    @Override
    protected void onHandleIntent(@Nullable Intent intent) {
        ProfileQueueItem item = getQueueItem(intent);
        if (item == null) {
            return;
        }
        SelfBatteryOptimization.autoFixIfPossible(this);
        boolean notify = intent.getBooleanExtra(EXTRA_NOTIFY, true);
        Path tempProfilePath = item.getTempProfilePath();
        ProfileManager profileManager = null;
        try {
            profileManager = new ProfileManager(item.getProfileId(), tempProfilePath);
            ProfileApplierResult result = profileManager.applyProfile(item.getState(), mProgressHandler);
            boolean requiresRestart = profileManager.requiresRestart();
            // A profile that completed without throwing can still have failed for some/all packages
            // (batch ops report failures as data, they don't throw). Reflect that in history + the
            // notification instead of always claiming success.
            boolean success = result.isSuccessful();
            String failureMessage = success ? null : getProfileFailureMessage(result);
            OpHistoryManager.addHistoryItem(HISTORY_TYPE_PROFILE, item, success,
                    OperationJournalMetadata.forProfile(this, item, success, requiresRestart, result, failureMessage));
            recordRoutineFilterResult(item, result, failureMessage);
            sendNotification(item.getProfileName(), success ? Activity.RESULT_OK : Activity.RESULT_CANCELED,
                    notify, requiresRestart, failureMessage);
        } catch (Exception e) {
            // Catch Throwable, not just IOException: applyProfile -> BatchOpsManager can throw
            // RuntimeException (e.g. a profile op whose options failed to deserialize). Letting
            // it propagate kills the service with no history row and no failure notification.
            Log.w(TAG, "Failed to apply profile " + item.getProfileId(), e);
            String failureMessage = e.getMessage();
            OpHistoryManager.addHistoryItem(HISTORY_TYPE_PROFILE, item, false,
                    OperationJournalMetadata.forProfile(this, item, false, false, null, failureMessage));
            if (item.getRoutineFilter() != null && item.getRoutineTriggerId() != null) {
                RoutineScheduler.recordRunResult(this, item.getRoutineTriggerId(),
                        getString(R.string.profile_trigger_result_filter_failed,
                                failureMessage != null ? failureMessage : getString(R.string.operation_result_review_history)));
            }
            sendNotification(item.getProfileName(), Activity.RESULT_CANCELED, notify, false, failureMessage);
        } finally {
            if (profileManager != null) {
                // Always close the profile log writer.
                profileManager.conclude();
            }
            if (tempProfilePath != null) {
                tempProfilePath.delete();
            }
        }
    }

    private void recordRoutineFilterResult(@NonNull ProfileQueueItem item,
                                           @NonNull ProfileApplierResult result,
                                           @Nullable String failureMessage) {
        if (item.getRoutineFilter() == null || item.getRoutineTriggerId() == null) {
            return;
        }
        String routineResult;
        if (!result.isSuccessful()) {
            routineResult = getString(R.string.profile_trigger_result_filter_failed,
                    failureMessage != null ? failureMessage : getString(R.string.operation_result_review_history));
        } else if (result.getTargetCount() == 0) {
            routineResult = getString(R.string.profile_trigger_result_filter_empty);
        } else {
            routineResult = getString(R.string.profile_trigger_result_started, item.getProfileName());
        }
        RoutineScheduler.recordRunResult(this, item.getRoutineTriggerId(), routineResult);
    }

    @Override
    protected void onQueued(@Nullable Intent intent) {
        ProfileQueueItem item = getQueueItem(intent);
        if (item == null) {
            return;
        }
        Object notificationInfo = new NotificationProgressHandler.NotificationInfo()
                .setAutoCancel(true)
                .setTime(System.currentTimeMillis())
                .setOperationName(getText(R.string.profiles))
                .setTitle(item.getProfileName())
                .setBody(getString(R.string.added_to_queue));
        mProgressHandler.onQueue(notificationInfo);
    }

    @Override
    protected void onStartIntent(@Nullable Intent intent) {
        ProfileQueueItem item = getQueueItem(intent);
        if (item != null) {
            Intent notificationIntent = ProfileManager.getProfileIntent(this, item.getProfileType(), item.getProfileId());
            PendingIntent pendingIntent = PendingIntentCompat.getActivity(this, 0, notificationIntent,
                    0, false);
            mNotificationInfo.setDefaultAction(pendingIntent);
        }
        // Set profile name in the ongoing notification
        mNotificationInfo.setTitle(item != null ? item.getProfileName() : null);
        mProgressHandler.onProgressStart(-1, 0, mNotificationInfo);
    }

    @Override
    protected void onStoppedUnfinished(boolean queueDropped) {
        mProgressHandler.onStoppedUnfinished(getText(R.string.profiles), queueDropped);
    }

    @Override
    public void onDestroy() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        if (mProgressHandler != null) {
            mProgressHandler.onDetach(this);
        }
        CpuUtils.releaseWakeLock(mWakeLock);
        super.onDestroy();
    }

    @Nullable
    private ProfileQueueItem getQueueItem(@Nullable Intent intent) {
        if (intent == null) {
            return null;
        }
        return IntentCompat.getUnwrappedParcelableExtra(intent, EXTRA_QUEUE_ITEM, ProfileQueueItem.class);
    }

    private void sendNotification(@NonNull String profileName, int result, boolean notify,
                                  boolean requiresRestart,
                                  @Nullable String failureMessage) {
        NotificationProgressHandler.NotificationInfo notificationInfo = new NotificationProgressHandler
                .NotificationInfo()
                .setAutoCancel(true)
                .setTime(System.currentTimeMillis())
                .setOperationName(getText(R.string.profiles))
                .setTitle(profileName);
        switch (result) {
            case Activity.RESULT_CANCELED:  // Failure
                notificationInfo.setBody(failureMessage != null && !failureMessage.isEmpty()
                        ? failureMessage
                        : getString(R.string.operation_result_review_history));
                break;
            case Activity.RESULT_OK:  // Successful
                notificationInfo.setBody(getString(R.string.the_operation_was_successful));
        }
        if (requiresRestart) {
            Intent intent = new Intent(this, BatchOpsResultsActivity.class);
            intent.putExtra(BatchOpsService.EXTRA_REQUIRES_RESTART, true);
            PendingIntent pendingIntent = PendingIntentCompat.getActivity(this, 0, intent,
                    PendingIntent.FLAG_ONE_SHOT, false);
            notificationInfo.addAction(0, getString(R.string.restart_device), pendingIntent);
        }
        PendingIntent historyPendingIntent = PendingIntentCompat.getActivity(this, 1,
                OpHistoryManager.getHistoryActivityIntent(this, OpHistoryManager.HISTORY_TYPE_PROFILE,
                        result == Activity.RESULT_OK
                                ? OpHistoryManager.STATUS_SUCCESS
                                : OpHistoryManager.STATUS_FAILURE),
                PendingIntent.FLAG_UPDATE_CURRENT, false);
        notificationInfo.addAction(0, getString(R.string.op_history), historyPendingIntent);
        mProgressHandler.onResult(notify ? notificationInfo : null);
    }

    @NonNull
    private String getProfileFailureMessage(@NonNull ProfileApplierResult profileApplierResult) {
        String failedTargets = getFailedTargetsSummary(profileApplierResult);
        String skippedOperations = getSkippedOperationsSummary(profileApplierResult);
        String base;
        if (failedTargets != null && skippedOperations != null) {
            base = getString(R.string.profile_apply_result_failed_targets_and_skips,
                    failedTargets, skippedOperations);
        } else if (failedTargets != null) {
            base = getString(R.string.profile_apply_result_failed_targets, failedTargets);
        } else if (skippedOperations != null) {
            base = getString(R.string.profile_apply_result_skipped_ops, skippedOperations);
        } else {
            base = getString(R.string.operation_result_review_history);
        }
        if (profileApplierResult.hasWarnings()) {
            return base + "\n" + android.text.TextUtils.join("\n", profileApplierResult.getWarnings());
        }
        return base;
    }

    @Nullable
    private String getFailedTargetsSummary(@NonNull ProfileApplierResult profileApplierResult) {
        int failedCount = profileApplierResult.getFailedPackageCount();
        if (failedCount <= 0) {
            return null;
        }
        return getResources().getQuantityString(R.plurals.profile_apply_failed_app_count,
                failedCount, failedCount);
    }

    @Nullable
    private String getSkippedOperationsSummary(@NonNull ProfileApplierResult profileApplierResult) {
        if (!profileApplierResult.hasSkippedOperations()) {
            return null;
        }
        return getString(R.string.profile_apply_skipped_privileged_ops,
                ProfileApplierActivity.formatProfileOperations(this,
                        profileApplierResult.getSkippedOperations()));
    }
}
