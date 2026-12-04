// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.session;

import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.IBinder;
import android.os.Process;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.PendingIntentCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import java.util.concurrent.Future;

import io.github.muntashirakon.AppManager.BuildConfig;
import io.github.muntashirakon.AppManager.DummyActivity;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.crypto.ks.KeyStoreManager;
import io.github.muntashirakon.AppManager.i18n.LanguagePackCompat;
import io.github.muntashirakon.AppManager.misc.ScreenLockChecker;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.types.ForegroundService;
import io.github.muntashirakon.AppManager.utils.NotificationUtils;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.logs.Log;

public class SessionMonitoringService extends Service {
    public static final String TAG = SessionMonitoringService.class.getSimpleName();

    public static final String CHANNEL_ID = BuildConfig.APPLICATION_ID + ".channel.SESSION_MONITOR";

    public static final String STOP_ACTION = BuildConfig.APPLICATION_ID + ".action.STOP_SESSION_MONITOR";

    private boolean mIsWorking;
    @Nullable
    private Future<?> mCheckLockResult;
    @Nullable
    private ScreenLockChecker mScreenLockChecker;
    private boolean mDestroyed;
    private boolean mScreenLockedReceiverRegistered = false;

    private final BroadcastReceiver mScreenLockedReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            try {
                if (mCheckLockResult != null) {
                    mCheckLockResult.cancel(true);
                }
                mCheckLockResult = ThreadUtils.postOnBackgroundThread(() -> {
                    ScreenLockChecker checker = getScreenLockChecker();
                    if (checker != null) {
                        checker.checkLock();
                    }
                });
            } catch (Exception th) {
                Log.w(TAG, th);
            }
        }
    };

    public SessionMonitoringService() {
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP_ACTION.equals(intent.getAction())) {
            lockScreen();
            return START_NOT_STICKY;
        }
        if (mIsWorking) {
            return START_NOT_STICKY;
        }
        mIsWorking = true;
        boolean screenLockEnabled = Prefs.Privacy.isScreenLockEnabled();
        NotificationUtils.getNewNotificationManager(this, CHANNEL_ID, "Session Monitor",
                NotificationManagerCompat.IMPORTANCE_LOW);
        Intent notificationSettingIntent = NotificationUtils.getNotificationSettingIntent(CHANNEL_ID);
        PendingIntent defaultIntent = PendingIntentCompat.getActivity(this, 0, notificationSettingIntent, PendingIntent.FLAG_UPDATE_CURRENT, false);
        Intent stopIntent = new Intent(this, SessionMonitoringService.class).setAction(STOP_ACTION);
        PendingIntent pendingIntent = PendingIntentCompat.getService(this, 0, stopIntent, PendingIntent.FLAG_ONE_SHOT, false);
        NotificationCompat.Action stopServiceAction = new NotificationCompat.Action.Builder(null,
                getString(screenLockEnabled ? R.string.action_lock_app : R.string.action_stop_service), pendingIntent)
                .setAuthenticationRequired(true)
                .build();
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setLocalOnly(true)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentTitle(getString(screenLockEnabled ? R.string.app_manager_is_unlocked : R.string.app_manager_is_running))
                .setContentText(getString(R.string.tap_to_open_notification_settings))
                .setSmallIcon(R.drawable.ic_default_notification)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(defaultIntent)
                .addAction(stopServiceAction);
        boolean autoLock = screenLockEnabled && Prefs.Privacy.isAutoLockEnabled();
        // Special use, not dataSync: the session runs for as long as the user keeps it, and Android 15 stops a
        // dataSync service after six hours a day (#85)
        if (!ForegroundService.start(this, NotificationUtils.nextNotificationId(null), builder.build(),
                ForegroundService.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)) {
            // With the app lock on, its notification holds the Lock app button, and auto-lock needs the service too.
            // Without it, the service is only the "Run AppManagerNG in the background" setting.
            if (autoLock) {
                ForegroundService.tellRefused(R.string.auto_lock_refused);
            } else if (screenLockEnabled) {
                ForegroundService.tellRefused(R.string.session_lock_refused);
            } else {
                ForegroundService.tellRefused(R.string.persistent_session_refused);
            }
            mIsWorking = false;
            stopSelfResult(startId);
            return START_NOT_STICKY;
        }
        if (autoLock) {
            IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            ContextCompat.registerReceiver(this, mScreenLockedReceiver, filter, ContextCompat.RECEIVER_EXPORTED);
            mScreenLockedReceiverRegistered = true;
        }
        return START_NOT_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    /**
     * Android ran out the time it allows this service. A special use service has no daily limit, so this only comes
     * from a platform that limits it anyway. Stopping within a few seconds is required, or Android ends the app with
     * {@code ForegroundServiceDidNotStopInTimeException}.
     */
    @Override
    public void onTimeout(int startId, int fgsType) {
        Log.w(TAG, "Android's time limit for the session monitor ran out (type %d).", fgsType);
        if (Prefs.Privacy.isScreenLockEnabled()) {
            // Nothing would hold the unlocked session any more, so lock it, as the Lock app button does
            lockScreen();
            return;
        }
        mIsWorking = false;
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        stopSelf();
        ForegroundService.tellRefused(R.string.persistent_session_refused);
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // https://issuetracker.google.com/issues/36967794
        Intent intent = new Intent(this, DummyActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
    }

    @Override
    public void onDestroy() {
        if (mScreenLockedReceiverRegistered) {
            unregisterReceiver(mScreenLockedReceiver);
            mScreenLockedReceiverRegistered = false;
        }
        if (mCheckLockResult != null) {
            mCheckLockResult.cancel(true);
        }
        synchronized (this) {
            mDestroyed = true;
            if (mScreenLockChecker != null) {
                mScreenLockChecker.close();
            }
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    /**
     * The service's lock checker, or {@code null} once the service is destroyed, so a screen event
     * that arrives during teardown cannot start a new timer.
     */
    @VisibleForTesting
    @Nullable
    synchronized ScreenLockChecker getScreenLockChecker() {
        if (mDestroyed) {
            return null;
        }
        if (mScreenLockChecker == null) {
            mScreenLockChecker = new ScreenLockChecker(this, () -> lockScreen());
        }
        return mScreenLockChecker;
    }

    public void lockScreen() {
        KeyStoreManager.clearCachedKeyStore();
        stopSelf();
        Process.killProcess(Process.myPid());
    }

    @Override
    protected void attachBaseContext(Context base) {
        // Notifications and tiles show a language file on Android 10 and older this way
        super.attachBaseContext(LanguagePackCompat.wrap(base));
    }
}
