// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.batchops;

import static io.github.muntashirakon.AppManager.history.ops.OpHistoryManager.HISTORY_TYPE_BATCH_OPS;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.PendingIntentCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.muntashirakon.AppManager.BuildConfig;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.backup.BackupDestinationGrants;
import io.github.muntashirakon.AppManager.backup.DefaultAppRoleRestoreActivity;
import io.github.muntashirakon.AppManager.batchops.BatchOpsManager.BatchOpsInfo;
import io.github.muntashirakon.AppManager.batchops.struct.BatchBackupImportOptions;
import io.github.muntashirakon.AppManager.history.ops.OperationJournalMetadata;
import io.github.muntashirakon.AppManager.history.ops.OpHistoryManager;
import io.github.muntashirakon.AppManager.intercept.IntentCompat;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.main.MainActivity;
import io.github.muntashirakon.AppManager.progress.NotificationProgressHandler;
import io.github.muntashirakon.AppManager.progress.NotificationProgressHandler.NotificationManagerInfo;
import io.github.muntashirakon.AppManager.progress.ProgressHandler;
import io.github.muntashirakon.AppManager.self.SelfBatteryOptimization;
import io.github.muntashirakon.AppManager.settings.Ops;
import io.github.muntashirakon.AppManager.types.ForegroundService;
import io.github.muntashirakon.AppManager.utils.CpuUtils;
import io.github.muntashirakon.AppManager.utils.NotificationUtils;
import rikka.shizuku.Shizuku;

public class BatchOpsService extends ForegroundService {
    public static final String EXTRA_QUEUE_ITEM = "queue_item";
    private static final AtomicBoolean sServiceWorking = new AtomicBoolean(false);

    /**
     * Name of the batch operation, {@link Integer} value. One of the {@link BatchOpsManager.OpType}.
     */
    public static final String EXTRA_OP = "EXTRA_OP";
    /**
     * An {@link ArrayList} of package names (string value) on which operations will be carried out.
     */
    public static final String EXTRA_OP_PKG = "EXTRA_OP_PKG";
    /**
     * An {@link ArrayList} of package name (string value) which are failed after the batch
     * operation is complete.
     */
    public static final String EXTRA_FAILED_PKG = "EXTRA_FAILED_PKG_ARR";
    /**
     * The failure message.
     */
    public static final String EXTRA_FAILURE_MESSAGE = "EXTRA_FAILURE_MESSAGE";
    /**
     * Optional per-target warning lines (e.g., saved internet rules not yet in force).
     */
    public static final String EXTRA_WARNINGS = "EXTRA_WARNINGS";
    /**
     * Packages whose shell uninstall was refused on Android 17+ so results can offer Freeze instead.
     */
    public static final String EXTRA_FREEZE_FALLBACK_PACKAGES = "EXTRA_FREEZE_FALLBACK_PACKAGES";
    /**
     * Matching user IDs for {@link #EXTRA_FREEZE_FALLBACK_PACKAGES}.
     */
    public static final String EXTRA_FREEZE_FALLBACK_USERS = "EXTRA_FREEZE_FALLBACK_USERS";
    /**
     * Boolean value to describe whether a reboot is required.
     */
    public static final String EXTRA_REQUIRES_RESTART = "requires_restart";

    /**
     * Send to the appropriate broadcast receiver denoting that the batch operation is completed. It
     * includes the following extras:
     * <ul>
     *     <li>
     *         {@link #EXTRA_OP} is the integer value denoting the type of operation.
     *     </li>
     *     <li>
     *         {@link #EXTRA_OP_PKG} is the array of packages on which operations were carried out. Never null.
     *     </li>
     *     <li>
     *         {@link #EXTRA_FAILED_PKG} is the array of failed packages. Never null.
     *     </li>
     * </ul>
     */
    public static final String ACTION_BATCH_OPS_COMPLETED = BuildConfig.APPLICATION_ID + ".action.BATCH_OPS_COMPLETED";
    public static final String ACTION_BATCH_OPS_STARTED = BuildConfig.APPLICATION_ID + ".action.BATCH_OPS_STARTED";

    /**
     * Notification channel ID
     */
    public static final String CHANNEL_ID = BuildConfig.APPLICATION_ID + ".channel.BATCH_OPS";

    /** Set on a start whose import was already counted by {@link #start(Context, Intent)}. */
    private static final String EXTRA_IMPORT_COUNTED = "import_counted";

    @NonNull
    public static Intent getServiceIntent(@NonNull Context context, @NonNull BatchQueueItem queueItem) {
        Intent intent = new Intent(context, BatchOpsService.class);
        IntentCompat.putWrappedParcelableExtra(intent, EXTRA_QUEUE_ITEM, queueItem);
        return intent;
    }

    /**
     * Starts the service with an intent from {@link #getServiceIntent(Context, BatchQueueItem)}. An import is counted
     * here, before the service runs, so a backup folder change in between doesn't let go of the access it needs.
     */
    public static void start(@NonNull Context context, @NonNull Intent intent) {
        Uri importDirectory = importDirectory(getQueueItem(intent));
        if (importDirectory != null) {
            BackupDestinationGrants.importQueued(importDirectory);
            intent.putExtra(EXTRA_IMPORT_COUNTED, true);
        }
        try {
            ContextCompat.startForegroundService(context, intent);
        } catch (RuntimeException e) {
            if (importDirectory != null) {
                BackupDestinationGrants.importDropped(importDirectory);
            }
            throw e;
        }
    }

    /** The folder an import reads from, or null when this isn't an import. */
    @Nullable
    private static Uri importDirectory(@Nullable BatchQueueItem item) {
        if (item != null && item.getOp() == BatchOpsManager.OP_IMPORT_BACKUPS
                && item.getOptions() instanceof BatchBackupImportOptions) {
            return ((BatchBackupImportOptions) item.getOptions()).getDirectory();
        }
        return null;
    }

    public static boolean isServiceWorking() {
        return sServiceWorking.get();
    }

    private NotificationProgressHandler mProgressHandler;
    private NotificationProgressHandler.NotificationInfo mNotificationInfo;
    private PowerManager.WakeLock mWakeLock;
    private volatile boolean mJournalPending;
    private volatile boolean mShizukuBinderDeadListenerRegistered;
    private final Shizuku.OnBinderDeadListener mShizukuBinderDeadListener =
            () -> BatchOpsJournal.markInterrupted(getApplicationContext(),
                    new IllegalStateException("Shizuku binder died while batch operation was running"));

    public BatchOpsService() {
        super("BatchOpsService");
    }

    @Override
    public void onCreate() {
        super.onCreate();
        mWakeLock = CpuUtils.getPartialWakeLock("batch_ops");
        CpuUtils.acquireWakeLock(mWakeLock);
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        BatchQueueItem item = getQueueItem(intent);
        // An import not started through start(), so not counted yet. Counting it now still keeps an earlier import
        // from the same folder that ends first from letting go of the access this one needs
        Uri importDirectory = importDirectory(item);
        if (importDirectory != null && !intent.getBooleanExtra(EXTRA_IMPORT_COUNTED, false)) {
            BackupDestinationGrants.importQueued(importDirectory);
            intent.putExtra(EXTRA_IMPORT_COUNTED, true);
        }
        if (isWorking()) {
            mProgressHandler.onStartedAgain(this);
            return super.onStartCommand(intent, flags, startId);
        }
        sServiceWorking.set(true);
        NotificationManagerInfo notificationManagerInfo = new NotificationManagerInfo(CHANNEL_ID,
                "Batch Ops Progress", NotificationManagerCompat.IMPORTANCE_LOW);
        mProgressHandler = new NotificationProgressHandler(this,
                notificationManagerInfo,
                NotificationUtils.HIGH_PRIORITY_NOTIFICATION_INFO,
                NotificationUtils.HIGH_PRIORITY_NOTIFICATION_INFO);
        mProgressHandler.setProgressTextInterface(ProgressHandler.PROGRESS_REGULAR);
        Intent notificationIntent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntentCompat.getActivity(this, 0, notificationIntent, 0, false);
        mNotificationInfo = new NotificationProgressHandler.NotificationInfo()
                .setOperationName(getHeader(item))
                .setBody(getString(R.string.operation_running))
                .setDefaultAction(pendingIntent);
        mProgressHandler.onAttach(this, mNotificationInfo);
        return super.onStartCommand(intent, flags, startId);
    }

    @Override
    protected void onHandleIntent(@Nullable Intent intent) {
        BatchQueueItem item = getQueueItem(intent);
        if (item == null || item.getOp() == BatchOpsManager.OP_NONE) {
            sendResults(Activity.RESULT_CANCELED, item, null);
            return;
        }
        BatchOpsJournal.recordIntent(this, item);
        mJournalPending = true;
        registerPrivilegedDeathWatch();
        autoFixBatteryOptimizationForLongRunningOps(item);
        sendStarted(item);
        BatchOpsJournal.recordExecuting(this, item);
        // Update progress
        if (mProgressHandler != null) {
            mProgressHandler.postUpdate(item.getPackages().size(), 0);
        }
        BatchOpsManager batchOpsManager = new BatchOpsManager();
        BatchOpsManager.Result result;
        try {
            result = batchOpsManager.performOp(BatchOpsInfo.fromQueue(item), mProgressHandler,
                    (pair, failed) -> BatchOpsJournal.recordTargetFinished(this, pair, failed));
        } catch (Throwable th) {
            BatchOpsManager.Result interruptedResult = new BatchOpsManager.Result(
                    BatchOpsInfo.fromQueue(item).getPairList(), false);
            BatchOpsJournal.markInterrupted(this, th);
            // Mirror the success-path cleanup: the catch previously left
            // mJournalPending=true and the Shizuku binder-death listener registered,
            // leaking the death-watch registration into every subsequent queued op
            // processed by this still-alive service.
            mJournalPending = false;
            unregisterPrivilegedDeathWatch();
            batchOpsManager.conclude();
            sendResults(Activity.RESULT_FIRST_USER, item, interruptedResult);
            return;
        }
        batchOpsManager.conclude();
        BatchOpsJournal.markCompleted(this);
        mJournalPending = false;
        unregisterPrivilegedDeathWatch();
        OpHistoryManager.addHistoryItem(HISTORY_TYPE_BATCH_OPS, item, result.isSuccessful(),
                OperationJournalMetadata.forBatchOperation(this, item, result)
                        .withExecutionId(batchOpsManager.getExecutionId()));
        if (result.isSuccessful()) {
            sendResults(Activity.RESULT_OK, item, result);
        } else {
            sendResults(Activity.RESULT_FIRST_USER, item, result);
        }
    }

    @Override
    protected void onQueued(@Nullable Intent intent) {
        BatchQueueItem item = getQueueItem(intent);
        if (item == null) {
            return;
        }
        String opTitle = getDesiredOpTitle(this, item.getOp());
        Object notificationInfo = new NotificationProgressHandler.NotificationInfo()
                .setAutoCancel(true)
                .setTime(System.currentTimeMillis())
                .setOperationName(getHeader(item))
                .setTitle(opTitle)
                .setBody(getString(R.string.added_to_queue));
        mProgressHandler.onQueue(notificationInfo);
    }

    @Override
    protected void onStartIntent(@Nullable Intent intent) {
        BatchQueueItem item = getQueueItem(intent);
        int op = item != null ? item.getOp() : BatchOpsManager.OP_NONE;
        mNotificationInfo.setTitle(getDesiredOpTitle(this, op)).setOperationName(getHeader(item));
        mProgressHandler.onProgressStart(-1, 0, mNotificationInfo);
    }

    @Override
    protected void onStoppedUnfinished(boolean queueDropped) {
        // The journal is marked interrupted in onDestroy, so the app offers to pick the operation up again
        mProgressHandler.onStoppedUnfinished(mNotificationInfo.getOperationName(), queueDropped);
    }

    @Override
    public void onDestroy() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        if (mJournalPending) {
            BatchOpsJournal.markInterrupted(this, null);
        }
        unregisterPrivilegedDeathWatch();
        sServiceWorking.set(false);
        if (mProgressHandler != null) {
            mProgressHandler.onDetach(this);
        }
        CpuUtils.releaseWakeLock(mWakeLock);
        super.onDestroy();
    }

    private void registerPrivilegedDeathWatch() {
        if (!Ops.isShizuku() || mShizukuBinderDeadListenerRegistered) {
            return;
        }
        try {
            Shizuku.addBinderDeadListener(mShizukuBinderDeadListener);
            mShizukuBinderDeadListenerRegistered = true;
        } catch (Throwable e) {
            Log.w("BatchOpsService", "Could not register the privileged binder death listener.", e);
        }
    }

    private void unregisterPrivilegedDeathWatch() {
        if (!mShizukuBinderDeadListenerRegistered) {
            return;
        }
        try {
            Shizuku.removeBinderDeadListener(mShizukuBinderDeadListener);
        } catch (Throwable e) {
            Log.w("BatchOpsService", "Could not unregister the privileged binder death listener.", e);
        }
        mShizukuBinderDeadListenerRegistered = false;
    }

    @Override
    protected void onDropped(@Nullable Intent intent) {
        // A queued import that will never run gives back its count, so the folder doesn't stay held for it
        Uri importDirectory = importDirectory(getQueueItem(intent));
        if (importDirectory != null) {
            BackupDestinationGrants.importDropped(importDirectory);
        }
    }

    @Nullable
    private static BatchQueueItem getQueueItem(@Nullable Intent intent) {
        if (intent == null) {
            return null;
        }
        return IntentCompat.getUnwrappedParcelableExtra(intent, EXTRA_QUEUE_ITEM, BatchQueueItem.class);
    }

    private void autoFixBatteryOptimizationForLongRunningOps(@NonNull BatchQueueItem item) {
        switch (item.getOp()) {
            case BatchOpsManager.OP_BACKUP:
            case BatchOpsManager.OP_BACKUP_APK:
            case BatchOpsManager.OP_RESTORE_BACKUP:
            case BatchOpsManager.OP_IMPORT_BACKUPS:
                SelfBatteryOptimization.autoFixIfPossible(this);
                break;
        }
    }

    private void sendStarted(@NonNull BatchQueueItem queueItem) {
        Intent broadcastIntent = new Intent(ACTION_BATCH_OPS_STARTED);
        broadcastIntent.setPackage(getPackageName());
        broadcastIntent.putExtra(EXTRA_OP, queueItem.getOp());
        broadcastIntent.putExtra(EXTRA_OP_PKG, queueItem.getPackages().toArray(new String[0]));
        sendBroadcast(broadcastIntent);
    }

    private void sendResults(int result, @Nullable BatchQueueItem queueItem, @Nullable BatchOpsManager.Result opResult) {
        Intent broadcastIntent = new Intent(ACTION_BATCH_OPS_COMPLETED);
        broadcastIntent.setPackage(getPackageName());
        broadcastIntent.putExtra(EXTRA_OP, queueItem != null ? queueItem.getOp() : BatchOpsManager.OP_NONE);
        broadcastIntent.putExtra(EXTRA_OP_PKG, queueItem != null ? queueItem.getPackages().toArray(new String[0]) : new String[0]);
        broadcastIntent.putStringArrayListExtra(EXTRA_FAILED_PKG, opResult != null ? opResult.getFailedPackages() : null);
        sendBroadcast(broadcastIntent);
        sendNotification(result, queueItem, opResult);
    }

    private void sendNotification(int result, @Nullable BatchQueueItem queueItem, @Nullable BatchOpsManager.Result opResult) {
        String contentTitle = getDesiredOpTitle(this, queueItem != null ? queueItem.getOp() : BatchOpsManager.OP_NONE);
        NotificationProgressHandler.NotificationInfo notificationInfo = new NotificationProgressHandler.NotificationInfo()
                .setAutoCancel(true)
                .setTime(System.currentTimeMillis())
                .setOperationName(getHeader(queueItem))
                .setTitle(contentTitle);
        switch (result) {
            case Activity.RESULT_CANCELED:  // Cancelled
                break;
            case Activity.RESULT_OK:  // Successful
                // Per-op success message — counts the packages the operation
                // was applied to. Reference: SD Maid SE v1.7.x scheduler result
                // notifications, which prefer "what was actually done" over a
                // generic "successful" string ([S112]).
                int successCount = queueItem != null ? queueItem.getPackages().size() : 0;
                int successOp = queueItem != null ? queueItem.getOp() : BatchOpsManager.OP_NONE;
                String successMessage = getDesiredSuccessString(this, successOp, successCount);
                String body = successMessage != null
                        ? successMessage
                        : getString(R.string.the_operation_was_successful);
                if (opResult != null && !opResult.getWarnings().isEmpty() && queueItem != null) {
                    ArrayList<String> successWarnings = opResult.getWarnings();
                    queueItem.setTargets(Collections.emptyList(), Collections.emptyList());
                    Intent warnIntent = new Intent(this, BatchOpsResultsActivity.class);
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        warnIntent.setIdentifier(String.valueOf(System.currentTimeMillis()));
                    }
                    warnIntent.putExtra(EXTRA_FAILURE_MESSAGE, body);
                    warnIntent.putStringArrayListExtra(EXTRA_WARNINGS, successWarnings);
                    IntentCompat.putWrappedParcelableExtra(warnIntent, EXTRA_QUEUE_ITEM, queueItem);
                    PendingIntent warnPendingIntent = PendingIntentCompat.getActivity(this, 0, warnIntent,
                            PendingIntent.FLAG_ONE_SHOT, false);
                    notificationInfo.setDefaultAction(warnPendingIntent);
                    notificationInfo.setBody(body + getString(R.string.full_stop_tap_to_see_details));
                } else {
                    notificationInfo.setBody(body);
                }
                break;
            case Activity.RESULT_FIRST_USER:  // Failed
                Objects.requireNonNull(opResult);
                Objects.requireNonNull(queueItem);
                queueItem.setTargets(opResult.getFailedPackages(), opResult.getAssociatedUsers());
                String detailsMessage = getString(R.string.full_stop_tap_to_see_details);
                String message = getDesiredErrorString(this, queueItem.getOp(), opResult.getFailedPackages().size());
                Intent intent = new Intent(this, BatchOpsResultsActivity.class);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    intent.setIdentifier(String.valueOf(System.currentTimeMillis()));
                }
                intent.putExtra(EXTRA_FAILURE_MESSAGE, message);
                ArrayList<String> warnings = opResult.getWarnings();
                if (!warnings.isEmpty()) {
                    intent.putStringArrayListExtra(EXTRA_WARNINGS, warnings);
                }
                if (opResult.hasFreezeFallbackTargets()) {
                    intent.putStringArrayListExtra(EXTRA_FREEZE_FALLBACK_PACKAGES,
                            opResult.getFreezeFallbackPackages());
                    intent.putIntegerArrayListExtra(EXTRA_FREEZE_FALLBACK_USERS,
                            opResult.getFreezeFallbackUsers());
                }
                IntentCompat.putWrappedParcelableExtra(intent, EXTRA_QUEUE_ITEM, queueItem);
                PendingIntent pendingIntent = PendingIntentCompat.getActivity(this, 0, intent,
                        PendingIntent.FLAG_ONE_SHOT, false);
                notificationInfo.setDefaultAction(pendingIntent);
                notificationInfo.setBody(message + detailsMessage);
        }
        if (opResult != null && opResult.requiresRestart()) {
            Intent intent = new Intent(this, BatchOpsResultsActivity.class);
            intent.putExtra(EXTRA_REQUIRES_RESTART, true);
            PendingIntent pendingIntent = PendingIntentCompat.getActivity(this, 0, intent,
                    PendingIntent.FLAG_ONE_SHOT, false);
            notificationInfo.addAction(0, getString(R.string.restart_device), pendingIntent);
        }
        if (opResult != null && opResult.hasPendingDefaultRoleRebindRequests()) {
            Intent intent = DefaultAppRoleRestoreActivity.getIntent(this, opResult.getPendingDefaultRoleRebindRequests());
            PendingIntent pendingIntent = PendingIntentCompat.getActivity(this, 2, intent,
                    PendingIntent.FLAG_ONE_SHOT, false);
            notificationInfo.addAction(0, getString(R.string.restore_default_apps_review), pendingIntent);
        }
        PendingIntent historyPendingIntent = PendingIntentCompat.getActivity(this, 1,
                OpHistoryManager.getHistoryActivityIntent(this, OpHistoryManager.HISTORY_TYPE_BATCH_OPS,
                        result == Activity.RESULT_OK
                                ? OpHistoryManager.STATUS_SUCCESS
                                : OpHistoryManager.STATUS_FAILURE),
                PendingIntent.FLAG_UPDATE_CURRENT, false);
        notificationInfo.addAction(0, getString(R.string.op_history), historyPendingIntent);
        mProgressHandler.onResult(notificationInfo);
    }

    @NonNull
    public String getHeader(@Nullable BatchQueueItem item) {
        if (item != null) {
            String title = item.getTitle();
            if (title != null) {
                return title;
            }
        }
        return getString(R.string.batch_ops);
    }

    @NonNull
    public static String getDesiredOpTitle(@NonNull Context context,
                                           @BatchOpsManager.OpType int op) {
        switch (op) {
            case BatchOpsManager.OP_ARCHIVE:
                return context.getString(R.string.archive_app);
            case BatchOpsManager.OP_UNARCHIVE:
                return context.getString(R.string.unarchive_app);
            case BatchOpsManager.OP_BACKUP:
            case BatchOpsManager.OP_DELETE_BACKUP:
            case BatchOpsManager.OP_RESTORE_BACKUP:
                return context.getString(R.string.backup_restore);
            case BatchOpsManager.OP_BACKUP_APK:
                return context.getString(R.string.save_apk);
            case BatchOpsManager.OP_BLOCK_TRACKERS:
                return context.getString(R.string.block_trackers);
            case BatchOpsManager.OP_CLEAR_DATA:
                return context.getString(R.string.clear_data);
            case BatchOpsManager.OP_CLEAR_CACHE:
                return context.getString(R.string.clear_cache);
            case BatchOpsManager.OP_FREEZE:
            case BatchOpsManager.OP_ADVANCED_FREEZE:
                return context.getString(R.string.freeze);
            case BatchOpsManager.OP_DISABLE_BACKGROUND:
                return context.getString(R.string.disable_background);
            case BatchOpsManager.OP_UNFREEZE:
                return context.getString(R.string.unfreeze);
            case BatchOpsManager.OP_EXPORT_RULES:
                return context.getString(R.string.export_blocking_rules);
            case BatchOpsManager.OP_FORCE_STOP:
                return context.getString(R.string.force_stop);
            case BatchOpsManager.OP_NET_POLICY:
                return context.getString(R.string.net_policy);
            case BatchOpsManager.OP_BLOCK_INTERNET:
                return context.getString(R.string.block_internet_access);
            case BatchOpsManager.OP_ALLOW_INTERNET:
                return context.getString(R.string.allow_internet_access);
            case BatchOpsManager.OP_UNINSTALL:
                return context.getString(R.string.uninstall);
            case BatchOpsManager.OP_UNBLOCK_TRACKERS:
                return context.getString(R.string.unblock_trackers);
            case BatchOpsManager.OP_BLOCK_COMPONENTS:
                return context.getString(R.string.block_components_dots);
            case BatchOpsManager.OP_UNBLOCK_COMPONENTS:
                return context.getString(R.string.unblock_components_dots);
            case BatchOpsManager.OP_SET_APP_OPS:
                return context.getString(R.string.set_mode_for_app_ops_dots);
            case BatchOpsManager.OP_IMPORT_BACKUPS:
                return context.getString(R.string.pref_import_backups);
            case BatchOpsManager.OP_INSTALL_EXISTING:
                return context.getString(R.string.system_app_put_back);
            case BatchOpsManager.OP_DEXOPT:
                return context.getString(R.string.batch_ops_runtime_optimization);
            case BatchOpsManager.OP_NONE:
                break;
        }
        return context.getString(R.string.batch_ops);
    }

    static String getDesiredErrorString(@NonNull Context context, int op, int failedCount) {
        switch (op) {
            case BatchOpsManager.OP_BACKUP:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_backup, failedCount, failedCount);
            case BatchOpsManager.OP_DELETE_BACKUP:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_delete_backup, failedCount, failedCount);
            case BatchOpsManager.OP_RESTORE_BACKUP:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_restore, failedCount, failedCount);
            case BatchOpsManager.OP_EXPORT_RULES:
            case BatchOpsManager.OP_NONE:
                break;
            case BatchOpsManager.OP_ARCHIVE:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_archive, failedCount, failedCount);
            case BatchOpsManager.OP_UNARCHIVE:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_unarchive, failedCount, failedCount);
            case BatchOpsManager.OP_BACKUP_APK:
                return context.getResources().getQuantityString(R.plurals.failed_to_backup_some_apk_files, failedCount, failedCount);
            case BatchOpsManager.OP_BLOCK_TRACKERS:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_disable_trackers, failedCount, failedCount);
            case BatchOpsManager.OP_CLEAR_DATA:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_clear_data, failedCount, failedCount);
            case BatchOpsManager.OP_FREEZE:
            case BatchOpsManager.OP_ADVANCED_FREEZE:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_freeze, failedCount, failedCount);
            case BatchOpsManager.OP_UNFREEZE:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_unfreeze, failedCount, failedCount);
            case BatchOpsManager.OP_DISABLE_BACKGROUND:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_disable_background, failedCount, failedCount);
            case BatchOpsManager.OP_FORCE_STOP:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_force_stop, failedCount, failedCount);
            case BatchOpsManager.OP_UNINSTALL:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_uninstall, failedCount, failedCount);
            case BatchOpsManager.OP_UNBLOCK_TRACKERS:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_unblock_trackers, failedCount, failedCount);
            case BatchOpsManager.OP_BLOCK_COMPONENTS:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_block_components, failedCount, failedCount);
            case BatchOpsManager.OP_UNBLOCK_COMPONENTS:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_unblock_components, failedCount, failedCount);
            case BatchOpsManager.OP_SET_APP_OPS:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_set_app_ops, failedCount, failedCount);
            case BatchOpsManager.OP_IMPORT_BACKUPS:
                if (failedCount == 0) {
                    // The folder couldn't be read, so no backup in it was tried
                    return context.getString(R.string.import_backups_folder_unreadable);
                }
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_import_backups, failedCount, failedCount);
            case BatchOpsManager.OP_INSTALL_EXISTING:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_install_existing, failedCount, failedCount);
            case BatchOpsManager.OP_DEXOPT:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_optimize_apps, failedCount, failedCount);
            case BatchOpsManager.OP_BLOCK_INTERNET:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_block_internet, failedCount, failedCount);
            case BatchOpsManager.OP_ALLOW_INTERNET:
                return context.getResources().getQuantityString(R.plurals.alert_failed_to_allow_internet, failedCount, failedCount);
        }
        return context.getString(R.string.error);
    }

    /**
     * Per-op success message — counts the packages the operation was applied
     * to so the completion notification surfaces "what was actually done"
     * (e.g. "Backed up 47 apps") instead of a generic "successful". Returns
     * {@code null} for ops without a tailored success format; callers fall
     * back to the generic success string.
     *
     * <p>Reference: SD Maid SE v1.7.x scheduler result notifications model
     * ([S112]).
     */
    @Nullable
    static String getDesiredSuccessString(@NonNull Context context, int op, int successCount) {
        if (successCount <= 0) return null;
        switch (op) {
            case BatchOpsManager.OP_ARCHIVE:
                return context.getResources().getQuantityString(R.plurals.alert_succeeded_archive_request, successCount, successCount);
            case BatchOpsManager.OP_UNARCHIVE:
                return context.getResources().getQuantityString(R.plurals.alert_succeeded_unarchive_request, successCount, successCount);
            case BatchOpsManager.OP_BACKUP:
                return context.getResources().getQuantityString(R.plurals.alert_succeeded_backup, successCount, successCount);
            case BatchOpsManager.OP_BACKUP_APK:
                return context.getResources().getQuantityString(R.plurals.alert_succeeded_backup_apk, successCount, successCount);
            case BatchOpsManager.OP_RESTORE_BACKUP:
                return context.getResources().getQuantityString(R.plurals.alert_succeeded_restore, successCount, successCount);
            case BatchOpsManager.OP_DELETE_BACKUP:
                return context.getResources().getQuantityString(R.plurals.alert_succeeded_delete_backup, successCount, successCount);
            case BatchOpsManager.OP_IMPORT_BACKUPS:
                return context.getResources().getQuantityString(R.plurals.alert_succeeded_import_backups, successCount, successCount);
            case BatchOpsManager.OP_INSTALL_EXISTING:
                return context.getResources().getQuantityString(R.plurals.alert_succeeded_install_existing, successCount, successCount);
            case BatchOpsManager.OP_FREEZE:
            case BatchOpsManager.OP_ADVANCED_FREEZE:
                return context.getResources().getQuantityString(R.plurals.alert_succeeded_freeze, successCount, successCount);
            case BatchOpsManager.OP_UNFREEZE:
                return context.getResources().getQuantityString(R.plurals.alert_succeeded_unfreeze, successCount, successCount);
            case BatchOpsManager.OP_FORCE_STOP:
                return context.getResources().getQuantityString(R.plurals.alert_succeeded_force_stop, successCount, successCount);
            case BatchOpsManager.OP_CLEAR_DATA:
                return context.getResources().getQuantityString(R.plurals.alert_succeeded_clear_data, successCount, successCount);
            case BatchOpsManager.OP_CLEAR_CACHE:
                return context.getResources().getQuantityString(R.plurals.alert_succeeded_clear_cache, successCount, successCount);
            case BatchOpsManager.OP_BLOCK_TRACKERS:
                return context.getResources().getQuantityString(R.plurals.alert_succeeded_block_trackers, successCount, successCount);
            case BatchOpsManager.OP_UNBLOCK_TRACKERS:
                return context.getResources().getQuantityString(R.plurals.alert_succeeded_unblock_trackers, successCount, successCount);
            case BatchOpsManager.OP_UNINSTALL:
                return context.getResources().getQuantityString(R.plurals.alert_succeeded_uninstall, successCount, successCount);
            case BatchOpsManager.OP_DEXOPT:
                return context.getResources().getQuantityString(R.plurals.alert_succeeded_dexopt, successCount, successCount);
            case BatchOpsManager.OP_BLOCK_INTERNET:
                return context.getResources().getQuantityString(R.plurals.alert_succeeded_block_internet, successCount, successCount);
            case BatchOpsManager.OP_ALLOW_INTERNET:
                return context.getResources().getQuantityString(R.plurals.alert_succeeded_allow_internet, successCount, successCount);
            default:
                return null;
        }
    }
}
