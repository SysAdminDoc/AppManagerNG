// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.behavior;

import static io.github.muntashirakon.AppManager.compat.PackageManagerCompat.MATCH_DISABLED_COMPONENTS;
import static io.github.muntashirakon.AppManager.compat.PackageManagerCompat.MATCH_UNINSTALLED_PACKAGES;
import static io.github.muntashirakon.AppManager.utils.UIUtils.getBitmapFromDrawable;
import static io.github.muntashirakon.AppManager.utils.UIUtils.getDimmedBitmap;

import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.RemoteException;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.PendingIntentCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;

import java.util.Collections;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Future;

import io.github.muntashirakon.AppManager.BuildConfig;
import io.github.muntashirakon.AppManager.DummyActivity;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.debloat.RootlessDebloat;
import io.github.muntashirakon.AppManager.i18n.LanguagePackCompat;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.misc.ScreenLockChecker;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.types.ForegroundService;
import io.github.muntashirakon.AppManager.utils.CpuUtils;
import io.github.muntashirakon.AppManager.utils.FreezeUtils;
import io.github.muntashirakon.AppManager.utils.NotificationUtils;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;

public class FreezeUnfreezeService extends Service {
    public static final String TAG = FreezeUnfreezeService.class.getSimpleName();

    public static final String CHANNEL_ID = BuildConfig.APPLICATION_ID + ".channel.FREEZE_UNFREEZE_MONITOR";

    private static final String STOP_ACTION = BuildConfig.APPLICATION_ID + ".action.STOP_FREEZE_UNFREEZE_MONITOR";

    // Mutated on the main thread (onHandleIntent) but iterated on a background thread
    // (freezeAllPackages via the screen-lock receiver); use concurrent maps to avoid CME.
    private final Map<String, FreezeUnfreezeShortcutInfo> mPackagesToShortcut = new ConcurrentHashMap<>();
    private final Map<String, String> mPackagesToNotificationTag = new ConcurrentHashMap<>();
    @Nullable
    private ScreenLockChecker mScreenLockChecker;
    private boolean mDestroyed;
    private boolean mScreenLockedReceiverRegistered;
    // Set first thing in onDestroy. A freeze pass checks it between packages, because onDestroy waits
    // for a running pass when it closes the checker and must not wait for all of them.
    private volatile boolean mStopping;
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
            } catch (Throwable th) {
                Log.e(TAG, "Could not schedule freeze/unfreeze lock check.", th);
            }
        }
    };

    private boolean mIsWorking;
    @Nullable
    private Future<?> mCheckLockResult;
    private PowerManager.WakeLock mWakeLock;

    @Override
    public void onCreate() {
        super.onCreate();
        mWakeLock = CpuUtils.getPartialWakeLock("freeze_unfreeze");
        // Acquire immediately: the freeze pass runs right after ACTION_SCREEN_OFF, exactly when the
        // CPU is about to suspend. Without holding the lock the pass can be suspended mid-run and
        // packages stay unfrozen. The helper carries a 2 h safety timeout.
        CpuUtils.acquireWakeLock(mWakeLock);
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        if (intent != null && STOP_ACTION.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        onHandleIntent(intent);
        if (mIsWorking) {
            return START_NOT_STICKY;
        }
        mIsWorking = true;
        NotificationUtils.getNewNotificationManager(this, CHANNEL_ID, "Freeze/unfreeze Monitor",
                NotificationManagerCompat.IMPORTANCE_LOW);
        Intent stopIntent = new Intent(this, FreezeUnfreezeService.class).setAction(STOP_ACTION);
        PendingIntent pendingIntent = PendingIntentCompat.getService(this, 0, stopIntent, PendingIntent.FLAG_ONE_SHOT, false);
        NotificationCompat.Action stopServiceAction = new NotificationCompat.Action.Builder(null,
                getString(R.string.action_stop_service), pendingIntent)
                .setAuthenticationRequired(true)
                .build();
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setLocalOnly(true)
                .setOngoing(true)
                .setContentTitle(null)
                .setContentText(getString(R.string.waiting_for_the_phone_to_be_locked))
                .setSmallIcon(R.drawable.ic_default_notification)
                .setSubText(getText(R.string.freeze_unfreeze))
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .addAction(stopServiceAction);
        // Special use, not dataSync: it waits for the phone to lock for as long as that takes, and Android 15 stops a
        // dataSync service after six hours a day (#85)
        if (!ForegroundService.start(this, NotificationUtils.nextNotificationId(null), builder.build(),
                ForegroundService.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)) {
            // Each app's "Tap to freeze" notification stays, so freezing it by hand still works
            ForegroundService.tellRefused(R.string.freeze_on_lock_refused);
            // A start already on its way tries again rather than landing in a service that's stopping
            mIsWorking = false;
            stopSelfResult(startId);
            return START_NOT_STICKY;
        }
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        ContextCompat.registerReceiver(this, mScreenLockedReceiver, filter, ContextCompat.RECEIVER_EXPORTED);
        mScreenLockedReceiverRegistered = true;
        return START_NOT_STICKY;
    }

    /**
     * Android ran out the time it allows this service, and it has to stop within a few seconds or Android ends the
     * app. Each app's "Tap to freeze" notification stays, so the user can still freeze them by hand.
     */
    @Override
    public void onTimeout(int startId, int fgsType) {
        Log.w(TAG, "Android's time limit for freeze on lock ran out (type %d).", fgsType);
        mIsWorking = false;
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        stopSelf();
        ForegroundService.tellRefused(R.string.freeze_on_lock_refused);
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
        mStopping = true;
        if (mScreenLockedReceiverRegistered) {
            unregisterReceiver(mScreenLockedReceiver);
            mScreenLockedReceiverRegistered = false;
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        if (mCheckLockResult != null) {
            mCheckLockResult.cancel(true);
        }
        synchronized (this) {
            mDestroyed = true;
            if (mScreenLockChecker != null) {
                mScreenLockChecker.close();
            }
        }
        CpuUtils.releaseWakeLock(mWakeLock);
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
            mScreenLockChecker = new ScreenLockChecker(this, () -> freezeAllPackages());
        }
        return mScreenLockChecker;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void onHandleIntent(@Nullable Intent intent) {
        if (intent == null) return;
        FreezeUnfreezeShortcutInfo shortcutInfo = FreezeUnfreeze.getShortcutInfo(intent);
        if (shortcutInfo == null) return;
        mPackagesToShortcut.put(shortcutInfo.packageName, shortcutInfo);
        String notificationTag = String.valueOf(shortcutInfo.hashCode());
        mPackagesToNotificationTag.put(shortcutInfo.packageName, notificationTag);
    }

    @WorkerThread
    private void freezeAllPackages() {
        for (String packageName : mPackagesToShortcut.keySet()) {
            if (mStopping) {
                Log.i(TAG, "The service is stopping; the rest wait for the next lock.");
                break;
            }
            FreezeUnfreezeShortcutInfo shortcutInfo = mPackagesToShortcut.get(packageName);
            String notificationTag = mPackagesToNotificationTag.get(packageName);
            if (shortcutInfo != null) {
                try {
                    ApplicationInfo applicationInfo = PackageManagerCompat.getApplicationInfo(shortcutInfo.packageName,
                            MATCH_UNINSTALLED_PACKAGES | MATCH_DISABLED_COMPONENTS
                                    | PackageManagerCompat.MATCH_STATIC_SHARED_AND_SDK_LIBRARIES, shortcutInfo.userId);
                    Bitmap icon = getBitmapFromDrawable(applicationInfo.loadIcon(getApplication().getPackageManager()));
                    shortcutInfo.setName(applicationInfo.loadLabel(getApplication().getPackageManager()));
                    int freezeType = Optional.ofNullable(FreezeUtils.loadFreezeMethod(shortcutInfo.packageName))
                            .orElse(Prefs.Blocking.getDefaultFreezingMethod());
                    RootlessDebloat.freezeWithDisableToSuspendFallback(
                            shortcutInfo.packageName, shortcutInfo.userId, freezeType);
                    shortcutInfo.setIcon(getDimmedBitmap(icon));
                    updateShortcuts(shortcutInfo);
                } catch (RemoteException | PackageManager.NameNotFoundException e) {
                    Log.e(TAG, "Could not freeze %s after lock.", e, shortcutInfo.packageName);
                }
            }
            if (notificationTag != null) {
                NotificationUtils.getFreezeUnfreezeNotificationManager(this).cancel(notificationTag, 1);
            }
        }
        stopSelf();
    }

    private void updateShortcuts(@NonNull FreezeUnfreezeShortcutInfo shortcutInfo) {
        Intent intent = FreezeUnfreeze.getShortcutIntent(this, shortcutInfo);
        // Set action for shortcut
        intent.setAction(Intent.ACTION_CREATE_SHORTCUT);
        ShortcutInfoCompat shortcutInfoCompat = new ShortcutInfoCompat.Builder(this, shortcutInfo.getId())
                .setShortLabel(shortcutInfo.getName())
                .setLongLabel(shortcutInfo.getName())
                .setIcon(IconCompat.createWithBitmap(shortcutInfo.getIcon()))
                .setIntent(intent)
                .build();
        ShortcutManagerCompat.updateShortcuts(this, Collections.singletonList(shortcutInfoCompat));
    }

    @Override
    protected void attachBaseContext(Context base) {
        // Notifications and tiles show a language file on Android 10 and older this way
        super.attachBaseContext(LanguagePackCompat.wrap(base));
    }
}
