// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.installer;

import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_ABORTED;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_BLOCKED;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_CONFLICT;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_INCOMPATIBLE;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_INCOMPATIBLE_ROM;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_INVALID;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_SECURITY;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_SESSION_ABANDON;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_SESSION_COMMIT;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_SESSION_CREATE;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_SESSION_WRITE;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_SIGNER_PIN;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_STORAGE;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_SUCCESS;
import static io.github.muntashirakon.AppManager.history.ops.OpHistoryManager.HISTORY_TYPE_INSTALLER;

import android.Manifest;
import android.app.KeyguardManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.os.PowerManager;
import android.os.UserHandleHidden;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.annotation.UiThread;
import androidx.annotation.VisibleForTesting;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.PendingIntentCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

import io.github.muntashirakon.AppManager.BuildConfig;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.apk.ApkFile;
import io.github.muntashirakon.AppManager.apk.ApkSource;
import io.github.muntashirakon.AppManager.apk.CachedApkSource;
import io.github.muntashirakon.AppManager.apk.dexopt.DexOptimizer;
import io.github.muntashirakon.AppManager.apk.installer.sandbox.InstallSandboxes;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.history.ops.OperationJournalMetadata;
import io.github.muntashirakon.AppManager.history.ops.OpHistoryManager;
import io.github.muntashirakon.AppManager.intercept.IntentCompat;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.main.MainActivity;
import io.github.muntashirakon.AppManager.progress.NotificationProgressHandler;
import io.github.muntashirakon.AppManager.progress.NotificationProgressHandler.NotificationInfo;
import io.github.muntashirakon.AppManager.progress.ProgressHandler;
import io.github.muntashirakon.AppManager.rules.compontents.ComponentUtils;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.sync.lan.LanSyncInstallTracker;
import io.github.muntashirakon.AppManager.types.ForegroundService;
import io.github.muntashirakon.AppManager.types.UserPackagePair;
import io.github.muntashirakon.AppManager.utils.CpuUtils;
import io.github.muntashirakon.AppManager.utils.NotificationUtils;
import io.github.muntashirakon.AppManager.utils.PackageUtils;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;

public class PackageInstallerService extends ForegroundService {
    public static final String TAG = PackageInstallerService.class.getSimpleName();

    public static final String EXTRA_QUEUE_ITEM = "queue_item";
    private static final String EXTRA_QUEUE_TOKEN = "queue_token";
    public static final String CHANNEL_ID = BuildConfig.APPLICATION_ID + ".channel.INSTALL";
    private static final long STALE_INSTALL_SESSION_TIMEOUT_MILLIS = TimeUnit.MINUTES.toMillis(30);

    public interface OnInstallFinished {
        @UiThread
        void onFinished(String packageName, int status, @Nullable String blockingPackage,
                        @Nullable String statusMessage);
    }

    public PackageInstallerService() {
        super(TAG);
    }

    public static final class FinishedResult {
        public final String packageName;
        public final int status;
        @Nullable
        public final String blockingPackage;
        @Nullable
        public final String statusMessage;

        FinishedResult(String packageName, int status, @Nullable String blockingPackage,
                       @Nullable String statusMessage) {
            this.packageName = packageName;
            this.status = status;
            this.blockingPackage = blockingPackage;
            this.statusMessage = statusMessage;
        }
    }

    private final Object mResultLock = new Object();
    @Nullable
    private volatile OnInstallFinished mOnInstallFinished;
    private boolean mInstallActive;
    private int mPendingStartCount;
    @Nullable
    private FinishedResult mLastUnobservedResult;
    private NotificationProgressHandler mProgressHandler;
    private NotificationInfo mNotificationInfo;
    private PowerManager.WakeLock mWakeLock;
    // "Added to queue" notifications still showing, by the token put on their intent (main thread only)
    private final Map<String, Object> mQueuedNotifications = new HashMap<>();
    private int mNextQueueToken;

    @Override
    public void onCreate() {
        super.onCreate();
        mWakeLock = CpuUtils.getPartialWakeLock("installer");
        CpuUtils.acquireWakeLock(mWakeLock);
    }

    public static int cleanupStaleInstallSessions(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return 0;
        }
        PackageInstaller packageInstaller = context.getPackageManager().getPackageInstaller();
        int cleaned = 0;
        List<PackageInstaller.SessionInfo> sessions;
        try {
            sessions = packageInstaller.getMySessions();
        } catch (Exception e) {
            Log.w(TAG, "Could not enumerate stale installer sessions.", e);
            return 0;
        }
        long nowMillis = System.currentTimeMillis();
        for (PackageInstaller.SessionInfo sessionInfo : sessions) {
            if (!shouldAbandonInstallSession(sessionInfo, nowMillis, STALE_INSTALL_SESSION_TIMEOUT_MILLIS)) {
                continue;
            }
            try {
                packageInstaller.abandonSession(sessionInfo.getSessionId());
                ++cleaned;
            } catch (Exception e) {
                Log.w(TAG, "Could not abandon stale installer session " + sessionInfo.getSessionId(), e);
            }
        }
        if (cleaned > 0) {
            Log.i(TAG, "Cleaned %d stale installer session(s).", cleaned);
        }
        return cleaned;
    }

    @VisibleForTesting
    static boolean shouldAbandonInstallSession(@NonNull PackageInstaller.SessionInfo sessionInfo,
                                               long nowMillis,
                                               long staleAfterMillis) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || sessionInfo.isActive() || isCommitted(sessionInfo)) {
            return false;
        }
        return isStaleInstallSession(getUpdatedMillis(sessionInfo), nowMillis, staleAfterMillis);
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private static boolean isCommitted(@NonNull PackageInstaller.SessionInfo sessionInfo) {
        return sessionInfo.isCommitted();
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private static long getUpdatedMillis(@NonNull PackageInstaller.SessionInfo sessionInfo) {
        return sessionInfo.getUpdatedMillis();
    }

    @VisibleForTesting
    static boolean isStaleInstallSession(long updatedMillis, long nowMillis, long staleAfterMillis) {
        return updatedMillis > 0 && nowMillis >= updatedMillis && nowMillis - updatedMillis >= staleAfterMillis;
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        if (getQueueItem(intent) != null) {
            synchronized (mResultLock) {
                ++mPendingStartCount;
            }
        }
        if (isWorking()) {
            mProgressHandler.onStartedAgain(this);
            return super.onStartCommand(intent, flags, startId);
        }
        mProgressHandler = new NotificationProgressHandler(
                this,
                new NotificationProgressHandler.NotificationManagerInfo(CHANNEL_ID, "Install Progress", NotificationManagerCompat.IMPORTANCE_LOW),
                NotificationUtils.HIGH_PRIORITY_NOTIFICATION_INFO,
                NotificationUtils.HIGH_PRIORITY_NOTIFICATION_INFO
        );
        mProgressHandler.setProgressTextInterface(ProgressHandler.PROGRESS_PERCENT);
        Intent notificationIntent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntentCompat.getActivity(this, 0, notificationIntent, 0, false);
        mNotificationInfo = new NotificationInfo()
                .setBody(getString(R.string.install_in_progress))
                .setOperationName(getText(R.string.package_installer))
                .setDefaultAction(pendingIntent);
        mProgressHandler.onAttach(this, mNotificationInfo);
        return super.onStartCommand(intent, flags, startId);
    }

    @Override
    protected void onHandleIntent(@Nullable Intent intent) {
        ApkQueueItem apkQueueItem = getQueueItem(intent);
        if (apkQueueItem == null) {
            return;
        }
        synchronized (mResultLock) {
            mInstallActive = true;
            mLastUnobservedResult = null;
        }
        try {
            handleInstallIntent(apkQueueItem);
        } finally {
            synchronized (mResultLock) {
                mInstallActive = false;
                if (mPendingStartCount > 0) {
                    --mPendingStartCount;
                }
            }
        }
    }

    private void handleInstallIntent(@NonNull ApkQueueItem apkQueueItem) {
        InstallerOptions options = apkQueueItem.getInstallerOptions() != null
                ? apkQueueItem.getInstallerOptions()
                : InstallerOptions.getDefault();
        List<String> selectedSplitIds = Objects.requireNonNull(apkQueueItem.getSelectedSplits());
        try (InstallerPrivilegeCascade.Activation ignored = options.isForceAdbInstall()
                ? InstallerPrivilegeCascade.activateAdbForDeveloperVerification(this, mProgressHandler)
                : InstallerPrivilegeCascade.activateBestAvailable(this, mProgressHandler);
             // Closed first, while the privileges are still up: removes a sandbox the install didn't keep
             InstallSandboxes.PendingSandbox pendingSandbox = new InstallSandboxes.PendingSandbox(this)) {
            if (options.getUserId() == InstallSandboxes.NEW_SANDBOX_USER) {
                // A new isolated sandbox is a new Android user, made now through the privileged shell (#124)
                try {
                    options.setUserId(pendingSandbox.create(apkQueueItem.getAppLabel() != null
                            ? apkQueueItem.getAppLabel() : String.valueOf(apkQueueItem.getPackageName())));
                } catch (InstallSandboxes.SandboxException e) {
                    Log.w(TAG, "Could not create a sandbox user", e);
                    String packageName = apkQueueItem.getPackageName();
                    finishInstallation(packageName != null ? packageName : "Unknown Package",
                            STATUS_FAILURE_SESSION_CREATE, apkQueueItem.getAppLabel(), null, e.getMessage());
                    return;
                }
            }
            // Install package
            PackageInstallerCompat installer = PackageInstallerCompat.getNewInstance();
            installer.setAppLabel(apkQueueItem.getAppLabel());
            installer.setApkName(InstallSessionDetails.apkNameOf(apkQueueItem.getApkSource()));
            installer.setOnInstallListener(new PackageInstallerCompat.OnInstallListener() {
                @Override
                public void onStartInstall(int sessionId, String packageName) {
                }

                @Override
                public void onFinishedInstall(int sessionId, String packageName, int result,
                                              @Nullable String blockingPackage, @Nullable String statusMessage) {
                    boolean success = result == STATUS_SUCCESS;
                    OpHistoryManager.addHistoryItem(HISTORY_TYPE_INSTALLER, apkQueueItem, success,
                            OperationJournalMetadata.forInstaller(PackageInstallerService.this, apkQueueItem,
                                    result, blockingPackage, statusMessage));
                    if (success) {
                        // Block trackers if requested, honoring the configured intensity
                        if (options.isBlockTrackers()) {
                            ComponentUtils.blockTrackingComponents(
                                    new UserPackagePair(packageName, options.getUserId()),
                                    io.github.muntashirakon.AppManager.settings.Prefs.Privacy.getTrackerBlockingIntensity());
                        }
                        // Perform force dex optimization if requested
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && options.isForceDexOpt()) {
                            // Ignore the result because it's irrelevant
                            new DexOptimizer(PackageManagerCompat.getPackageManager(), packageName).forceDexOpt();
                        }
                        // Keeps a sandbox for Promote and Purge and starts its user so the app can run
                        pendingSandbox.keep(packageName, apkQueueItem.getAppLabel());
                    }
                    finishInstallation(packageName, result, apkQueueItem.getAppLabel(), blockingPackage, statusMessage);
                }
            });
            // Two possibilities: 1. Install-existing, 2. ApkFile/Uri
            if (apkQueueItem.isInstallExisting()) {
                // Install existing (need no progress)
                String packageName = apkQueueItem.getPackageName();
                if (packageName == null) {
                    // No package name supplied, abort
                    return;
                }
                installer.installExisting(packageName, options.getUserId());
            } else {
                // ApkFile/Uri
                ApkSource apkSource = apkQueueItem.getApkSource();
                if (apkSource == null) {
                    // No apk file, abort
                    return;
                }
                ApkFile apkFile = null;
                try {
                    try {
                        apkFile = apkSource.resolve();
                    } catch (Throwable th) { // Throwable: a broken APK can throw Errors too (out of memory, stack overflow)
                        Log.w(TAG, "Could not get ApkFile", th);
                        OpHistoryManager.addHistoryItem(HISTORY_TYPE_INSTALLER, apkQueueItem, false,
                                OperationJournalMetadata.forInstaller(this, apkQueueItem,
                                        STATUS_FAILURE_INVALID, null, th.getMessage()));
                        String packageName = apkQueueItem.getPackageName();
                        String reason = th.getMessage() != null ? th.getMessage() : th.getClass().getSimpleName();
                        finishInstallation(packageName != null ? packageName : "Unknown Package", STATUS_FAILURE_INVALID,
                                apkQueueItem.getAppLabel(), null, "STATUS_FAILURE_INVALID: " + reason);
                        return;
                    }
                    String mismatch = describePayloadMismatch(apkQueueItem.getReviewedSha256(),
                            apkQueueItem.getReviewedSize(), apkFile.getPayloadSha256(), apkFile.getPayloadSize());
                    if (mismatch != null) {
                        Log.w(TAG, "Refusing an install that differs from the review: %s", mismatch);
                        apkFile.close();
                        OpHistoryManager.addHistoryItem(HISTORY_TYPE_INSTALLER, apkQueueItem, false,
                                OperationJournalMetadata.forInstaller(this, apkQueueItem,
                                        STATUS_FAILURE_INVALID, null, mismatch));
                        String packageName = apkQueueItem.getPackageName();
                        finishInstallation(packageName != null ? packageName : "Unknown Package", STATUS_FAILURE_INVALID,
                                apkQueueItem.getAppLabel(), null, "STATUS_FAILURE_INVALID: " + mismatch);
                        return;
                    }
                    installer.install(apkFile, selectedSplitIds, options, mProgressHandler);
                } finally {
                    if (apkFile != null && apkQueueItem.holdsReviewedFile()) {
                        // The reference the review screen took for this item (ApkFile#acquire)
                        apkFile.close();
                    }
                    // Delete the cached file
                    if (apkSource instanceof CachedApkSource) {
                        ((CachedApkSource) apkSource).cleanup();
                    }
                }
            }
        }
    }

    @Override
    protected void onQueued(@Nullable Intent intent) {
        ApkQueueItem apkQueueItem = getQueueItem(intent);
        String appLabel = apkQueueItem != null ? apkQueueItem.getAppLabel() : null;
        Object notificationInfo = new NotificationInfo()
                .setAutoCancel(true)
                .setOperationName(getString(R.string.package_installer))
                .setTitle(appLabel)
                .setBody(getString(R.string.added_to_queue))
                .setTime(System.currentTimeMillis());
        if (intent != null) {
            // The intent queued here is the one handed back to onStartIntent
            String token = String.valueOf(++mNextQueueToken);
            intent.putExtra(EXTRA_QUEUE_TOKEN, token);
            mQueuedNotifications.put(token, notificationInfo);
        }
        mProgressHandler.onQueue(notificationInfo);
    }

    @Override
    protected void onStartIntent(@Nullable Intent intent) {
        // The item is no longer waiting: its queue notification goes and the ongoing one takes over
        String token = intent != null ? intent.getStringExtra(EXTRA_QUEUE_TOKEN) : null;
        if (token != null) {
            mProgressHandler.onDequeue(mQueuedNotifications.remove(token));
        }
        // Set app name in the ongoing notification
        ApkQueueItem apkQueueItem = getQueueItem(intent);
        String appName;
        if (apkQueueItem != null) {
            String appLabel = apkQueueItem.getAppLabel();
            appName = appLabel != null ? appLabel : apkQueueItem.getPackageName();
        } else appName = null;
        CharSequence title;
        if (appName != null) {
            title = getString(R.string.installing_package, appName);
        } else {
            title = getString(R.string.install_in_progress);
        }
        mNotificationInfo.setTitle(title);
        mProgressHandler.onProgressStart(-1, 0, mNotificationInfo);
    }

    @Override
    protected void onDropped(@Nullable Intent intent) {
        // What onHandleIntent() would have let go of once the install was done
        ApkQueueItem apkQueueItem = getQueueItem(intent);
        if (apkQueueItem != null) {
            synchronized (mResultLock) {
                if (mPendingStartCount > 0) {
                    --mPendingStartCount;
                }
            }
        }
        ApkSource apkSource = apkQueueItem != null ? apkQueueItem.getApkSource() : null;
        if (apkSource == null) {
            return;
        }
        if (apkQueueItem.holdsReviewedFile()) {
            ApkFile apkFile = apkSource.resolveIfOpen();
            if (apkFile != null) {
                // The reference resolveIfOpen() took, then the one the review screen took (ApkFile#acquire)
                apkFile.close();
                apkFile.close();
            }
        }
        if (apkSource instanceof CachedApkSource) {
            ((CachedApkSource) apkSource).cleanup();
        }
    }

    @Override
    protected void onStoppedUnfinished(boolean queueDropped) {
        mProgressHandler.onStoppedUnfinished(getText(R.string.package_installer), queueDropped);
    }

    @Override
    public void onDestroy() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        if (mProgressHandler != null) {
            for (Object queued : mQueuedNotifications.values()) {
                mProgressHandler.onDequeue(queued);
            }
            mProgressHandler.onDetach(this);
        }
        mQueuedNotifications.clear();
        CpuUtils.releaseWakeLock(mWakeLock);
        super.onDestroy();
    }

    public boolean isInstallActive() {
        synchronized (mResultLock) {
            return mInstallActive || mPendingStartCount > 0;
        }
    }

    @Nullable
    public FinishedResult consumeLastUnobservedResult(@Nullable String expectedPackageName) {
        synchronized (mResultLock) {
            FinishedResult result = mLastUnobservedResult;
            if (result == null) {
                return null;
            }
            if (expectedPackageName == null || expectedPackageName.equals(result.packageName)) {
                mLastUnobservedResult = null;
                return result;
            }
            return null;
        }
    }

    public void setOnInstallFinished(@Nullable OnInstallFinished onInstallFinished) {
        this.mOnInstallFinished = onInstallFinished;
    }

    @Nullable
    private ApkQueueItem getQueueItem(@Nullable Intent intent) {
        if (intent == null) {
            return null;
        }
        return IntentCompat.getUnwrappedParcelableExtra(intent, EXTRA_QUEUE_ITEM, ApkQueueItem.class);
    }

    /**
     * Why the package about to be installed is not the one the user reviewed, or {@code null} when it
     * is, or when nothing was reviewed (install-existing, an op-history entry from before the check).
     */
    @VisibleForTesting
    @Nullable
    static String describePayloadMismatch(@Nullable String reviewedSha256, long reviewedSize,
                                          @Nullable String actualSha256, long actualSize) {
        if (reviewedSha256 == null) {
            return null;
        }
        if (reviewedSha256.equalsIgnoreCase(actualSha256) && reviewedSize == actualSize) {
            return null;
        }
        return "The package changed after it was reviewed. Open it again to review it. Reviewed "
                + reviewedSize + " bytes, SHA-256 " + reviewedSha256 + "; found " + actualSize
                + " bytes, SHA-256 " + actualSha256 + ".";
    }

    private void finishInstallation(@NonNull String packageName, int status,
                                    @Nullable String appLabel, @Nullable String blockingPackage,
                                    @Nullable String statusMessage) {
        // Local sync offers its own ways out (Android's installer, Downloads) for apps it sent here
        LanSyncInstallTracker.onInstallFinished(this, packageName, status,
                getStringFromStatus(this, status, appLabel != null ? appLabel : packageName, blockingPackage),
                InstallerStatusMessages.describe(this, statusMessage));
        FinishedResult finishedResult = new FinishedResult(packageName, status, blockingPackage, statusMessage);
        OnInstallFinished listener = mOnInstallFinished;
        synchronized (mResultLock) {
            mLastUnobservedResult = finishedResult;
        }
        if (listener != null) {
            ThreadUtils.postOnMainThread(() -> {
                OnInstallFinished activeListener;
                synchronized (mResultLock) {
                    if (mLastUnobservedResult != finishedResult) {
                        // Already consumed by a recreated activity via consumeLastUnobservedResult().
                        return;
                    }
                    activeListener = mOnInstallFinished;
                    if (activeListener != null) {
                        mLastUnobservedResult = null;
                    }
                }
                if (activeListener != null) {
                    activeListener.onFinished(packageName, status, blockingPackage, statusMessage);
                } else {
                    sendNotification(packageName, status, appLabel, blockingPackage, statusMessage);
                }
            });
        } else {
            sendNotification(packageName, status, appLabel, blockingPackage, statusMessage);
        }
    }

    private void sendNotification(@NonNull String packageName,
                                  @PackageInstallerCompat.Status int status,
                                  @Nullable String appLabel,
                                  @Nullable String blockingPackage,
                                  @Nullable String statusMessage) {
        Intent intent = PackageManagerCompat.getLaunchIntentForPackage(packageName, UserHandleHidden.myUserId());
        PendingIntent defaultAction = intent != null ? PendingIntentCompat.getActivity(this, 0, intent,
                PendingIntent.FLAG_ONE_SHOT, false) : null;
        String subject = getStringFromStatus(this, status, appLabel, blockingPackage);
        String recoveryHint = status != STATUS_SUCCESS ? getRecoveryHintFromStatus(this, status) : null;
        String screenLockTip = getScreenLockTip(this, status);
        if (screenLockTip != null) {
            recoveryHint = recoveryHint + "\n\n" + screenLockTip;
        }
        CharSequence title = appLabel != null ? appLabel : packageName;
        NotificationCompat.Style finalStyle = createFinalNotificationStyle(subject,
                InstallerStatusMessages.describe(this, statusMessage), recoveryHint);
        NotificationInfo notificationInfo = new NotificationInfo()
                .setAutoCancel(true)
                .setTime(System.currentTimeMillis())
                .setOperationName(getText(R.string.package_installer))
                .setTitle(title)
                .setBody(subject)
                .setStyle(finalStyle)
                .setDefaultAction(defaultAction);
        PendingIntent historyPendingIntent = PendingIntentCompat.getActivity(this, 1,
                OpHistoryManager.getHistoryActivityIntent(this, OpHistoryManager.HISTORY_TYPE_INSTALLER,
                        status == STATUS_SUCCESS
                                ? OpHistoryManager.STATUS_SUCCESS
                                : OpHistoryManager.STATUS_FAILURE),
                PendingIntent.FLAG_UPDATE_CURRENT, false);
        notificationInfo.addAction(0, getString(R.string.op_history), historyPendingIntent);
        prepareFinalProgressNotification(mProgressHandler, title, subject, finalStyle);
        ThreadUtils.postOnMainThread(() -> mProgressHandler.onResult(notificationInfo));
    }

    @VisibleForTesting
    static void prepareFinalProgressNotification(@NonNull ProgressHandler progressHandler,
                                                 @Nullable CharSequence title,
                                                 @NonNull CharSequence body,
                                                 @Nullable NotificationCompat.Style style) {
        Object lastMessage = progressHandler.getLastMessage();
        if (lastMessage instanceof NotificationInfo) {
            NotificationInfo progressNotificationInfo = (NotificationInfo) lastMessage;
            progressNotificationInfo.setTitle(title);
            progressNotificationInfo.setBody(body);
            progressNotificationInfo.setStyle(style);
        }
        progressHandler.setProgressTextInterface(null);
    }

    @Nullable
    private static NotificationCompat.Style createFinalNotificationStyle(@NonNull CharSequence subject,
                                                                         @Nullable String statusMessage,
                                                                         @Nullable String recoveryHint) {
        if (statusMessage == null && recoveryHint == null) {
            return null;
        }
        StringBuilder details = new StringBuilder(subject);
        if (recoveryHint != null) {
            details.append("\n\n").append(recoveryHint);
        }
        if (statusMessage != null) {
            details.append("\n\n").append(statusMessage);
        }
        return new NotificationCompat.BigTextStyle().bigText(details);
    }

    @NonNull
    public static String getStringFromStatus(@NonNull Context context,
                                             @PackageInstallerCompat.Status int status,
                                             @Nullable CharSequence appLabel,
                                             @Nullable String blockingPackage) {
        switch (status) {
            case STATUS_SUCCESS:
                return context.getString(R.string.package_name_is_installed_successfully, appLabel);
            case STATUS_FAILURE_ABORTED:
                return context.getString(R.string.installer_error_aborted);
            case STATUS_FAILURE_BLOCKED:
                String blocker = context.getString(R.string.installer_error_blocked_device);
                if (blockingPackage != null) {
                    blocker = PackageUtils.getPackageLabel(context.getPackageManager(), blockingPackage);
                }
                return context.getString(R.string.installer_error_blocked, blocker);
            case STATUS_FAILURE_CONFLICT:
                return context.getString(R.string.installer_error_conflict);
            case STATUS_FAILURE_INCOMPATIBLE:
                return context.getString(R.string.installer_error_incompatible);
            case STATUS_FAILURE_INVALID:
                return context.getString(R.string.installer_error_bad_apks);
            case STATUS_FAILURE_STORAGE:
                return context.getString(R.string.installer_error_storage);
            case STATUS_FAILURE_SECURITY:
                return context.getString(R.string.installer_error_security);
            case STATUS_FAILURE_SESSION_CREATE:
                return context.getString(R.string.installer_error_session_create);
            case STATUS_FAILURE_SESSION_WRITE:
                return context.getString(R.string.installer_error_session_write);
            case STATUS_FAILURE_SESSION_COMMIT:
                return context.getString(R.string.installer_error_session_commit);
            case STATUS_FAILURE_SESSION_ABANDON:
                return context.getString(R.string.installer_error_session_abandon);
            case STATUS_FAILURE_INCOMPATIBLE_ROM:
                return context.getString(R.string.installer_error_lidl_rom);
            case STATUS_FAILURE_SIGNER_PIN:
                return context.getString(R.string.installer_error_signer_pin);
        }
        return context.getString(R.string.installer_error_generic);
    }

    @NonNull
    public static String getRecoveryHintFromStatus(@NonNull Context context,
                                                   @PackageInstallerCompat.Status int status) {
        switch (status) {
            case STATUS_FAILURE_ABORTED:
                return context.getString(R.string.installer_recovery_aborted);
            case STATUS_FAILURE_BLOCKED:
                return context.getString(R.string.installer_recovery_blocked);
            case STATUS_FAILURE_CONFLICT:
                return context.getString(R.string.installer_recovery_conflict);
            case STATUS_FAILURE_INCOMPATIBLE:
                return context.getString(R.string.installer_recovery_incompatible);
            case STATUS_FAILURE_INVALID:
                return context.getString(R.string.installer_recovery_invalid);
            case STATUS_FAILURE_STORAGE:
                return context.getString(R.string.installer_recovery_storage);
            case STATUS_FAILURE_SECURITY:
                return context.getString(R.string.installer_recovery_security);
            case STATUS_FAILURE_SESSION_CREATE:
                return context.getString(R.string.installer_recovery_session_create);
            case STATUS_FAILURE_SESSION_WRITE:
                return context.getString(R.string.installer_recovery_session_write);
            case STATUS_FAILURE_SESSION_COMMIT:
                return context.getString(R.string.installer_recovery_session_commit);
            case STATUS_FAILURE_SESSION_ABANDON:
                return context.getString(R.string.installer_recovery_session_abandon);
            case STATUS_FAILURE_INCOMPATIBLE_ROM:
                return context.getString(R.string.installer_recovery_incompatible_rom);
            case STATUS_FAILURE_SIGNER_PIN:
                return context.getString(R.string.installer_recovery_signer_pin);
            default:
                return context.getString(R.string.installer_recovery_generic);
        }
    }

    /**
     * Some system installers, Huawei's and Honor's above all, ask for a cloud account password instead of checking
     * locally when the device has no screen lock, so a no-root install fails or gets cancelled there. Returns a tip
     * for that case, or {@code null}.
     */
    @Nullable
    public static String getScreenLockTip(@NonNull Context context, @PackageInstallerCompat.Status int status) {
        if (status == STATUS_SUCCESS) {
            return null;
        }
        boolean privileged = SelfPermissions.checkSelfOrRemotePermission(Manifest.permission.INSTALL_PACKAGES);
        if (!shouldShowScreenLockTip(status, privileged, isDeviceSecure(context))) {
            return null;
        }
        return context.getString(R.string.installer_tip_screen_lock);
    }

    @VisibleForTesting
    static boolean shouldShowScreenLockTip(@PackageInstallerCompat.Status int status, boolean privileged,
                                           boolean deviceSecure) {
        if (privileged || deviceSecure) {
            return false;
        }
        return status == STATUS_FAILURE_ABORTED || status == STATUS_FAILURE_BLOCKED
                || status == PackageInstaller.STATUS_FAILURE;
    }

    @VisibleForTesting
    static boolean isDeviceSecure(@NonNull Context context) {
        KeyguardManager keyguardManager = ContextCompat.getSystemService(context, KeyguardManager.class);
        if (keyguardManager == null) {
            // Unknown, so stay quiet
            return true;
        }
        return keyguardManager.isDeviceSecure();
    }
}
