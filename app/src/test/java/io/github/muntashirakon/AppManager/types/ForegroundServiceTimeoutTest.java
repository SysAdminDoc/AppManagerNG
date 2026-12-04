// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Looper;
import android.os.Process;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.shadows.ShadowProcess;
import org.robolectric.shadows.ShadowToast;

import java.util.concurrent.TimeUnit;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.adb.AdbPairingService;
import io.github.muntashirakon.AppManager.apk.behavior.FreezeUnfreezeService;
import io.github.muntashirakon.AppManager.session.SessionMonitoringService;
import io.github.muntashirakon.AppManager.utils.AppPref;
import io.github.muntashirakon.test.shadows.ShadowCpuUtils;

/**
 * Android 15 gives dataSync services six hours a day. When that runs out it calls
 * {@code Service.onTimeout(int, int)}, and a service still running a few seconds later takes the app
 * down with {@code ForegroundServiceDidNotStopInTimeException} (#85, the session monitor). The
 * timeout itself is a platform callback, so these tests call it the way Android does and check what
 * each service does with it, and that the services meant to run for hours aren't dataSync at all.
 */
@RunWith(RobolectricTestRunner.class)
@Config(shadows = ShadowCpuUtils.class)
public class ForegroundServiceTimeoutTest {
    private Application mApp;
    private boolean mScreenLock;
    private boolean mAutoLock;

    @Before
    public void setUp() {
        mApp = ApplicationProvider.getApplicationContext();
        shadowOf(mApp).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        mScreenLock = AppPref.getBoolean(AppPref.PrefKey.PREF_ENABLE_SCREEN_LOCK_BOOL);
        mAutoLock = AppPref.getBoolean(AppPref.PrefKey.PREF_ENABLE_AUTO_LOCK_BOOL);
        ShadowToast.reset();
        ShadowProcess.clearKilledProcesses();
    }

    @After
    public void tearDown() {
        AppPref.set(AppPref.PrefKey.PREF_ENABLE_SCREEN_LOCK_BOOL, mScreenLock);
        AppPref.set(AppPref.PrefKey.PREF_ENABLE_AUTO_LOCK_BOOL, mAutoLock);
        ShadowProcess.clearKilledProcesses();
    }

    @Test
    public void sessionMonitorRunsAsSpecialUseSoTheDailyLimitNeverApplies() throws Exception {
        AppPref.set(AppPref.PrefKey.PREF_ENABLE_SCREEN_LOCK_BOOL, false);
        ServiceController<SessionMonitoringService> controller = Robolectric.buildService(
                SessionMonitoringService.class, new Intent()).create().startCommand(0, 1);
        try {
            assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                    controller.get().getForegroundServiceType());
            assertManifestTypeIsSpecialUse(SessionMonitoringService.class);
        } finally {
            controller.destroy();
        }
    }

    @Test
    public void sessionMonitorStopsWhenItsTimeRunsOut() {
        AppPref.set(AppPref.PrefKey.PREF_ENABLE_SCREEN_LOCK_BOOL, false);
        ServiceController<SessionMonitoringService> controller = Robolectric.buildService(
                SessionMonitoringService.class, new Intent()).create().startCommand(0, 1);
        SessionMonitoringService service = controller.get();
        try {
            service.onTimeout(1, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            shadowOf(Looper.getMainLooper()).idle();

            assertTrue(shadowOf(service).isStoppedBySelf());
            assertTrue(shadowOf(service).isForegroundStopped());
            assertFalse("only the app lock ends the process", ShadowProcess.wasKilled(Process.myPid()));
            assertEquals(mApp.getString(R.string.persistent_session_refused), ShadowToast.getTextOfLatestToast());
        } finally {
            controller.destroy();
        }
    }

    @Test
    public void sessionMonitorLocksTheAppWhenItsTimeRunsOutWithTheLockOn() {
        AppPref.set(AppPref.PrefKey.PREF_ENABLE_SCREEN_LOCK_BOOL, true);
        AppPref.set(AppPref.PrefKey.PREF_ENABLE_AUTO_LOCK_BOOL, false);
        ServiceController<SessionMonitoringService> controller = Robolectric.buildService(
                SessionMonitoringService.class, new Intent()).create().startCommand(0, 1);
        SessionMonitoringService service = controller.get();
        try {
            service.onTimeout(1, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);

            // Without the service the unlocked session has nothing holding it, so it locks, as the
            // notification's Lock app button would
            assertTrue(shadowOf(service).isStoppedBySelf());
            assertTrue(ShadowProcess.wasKilled(Process.myPid()));
        } finally {
            controller.destroy();
        }
    }

    @Test
    public void freezeOnLockRunsAsSpecialUseAndStopsWhenItsTimeRunsOut() throws Exception {
        ServiceController<FreezeUnfreezeService> controller = Robolectric.buildService(
                FreezeUnfreezeService.class, new Intent()).create().startCommand(0, 1);
        FreezeUnfreezeService service = controller.get();
        try {
            assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE, service.getForegroundServiceType());
            assertManifestTypeIsSpecialUse(FreezeUnfreezeService.class);

            service.onTimeout(1, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            shadowOf(Looper.getMainLooper()).idle();

            assertTrue(shadowOf(service).isStoppedBySelf());
            assertEquals(mApp.getString(R.string.freeze_on_lock_refused), ShadowToast.getTextOfLatestToast());
        } finally {
            controller.destroy();
        }
    }

    @Test
    public void pairingSearchStopsWhenItsTimeRunsOut() {
        ServiceController<AdbPairingService> controller = Robolectric.buildService(AdbPairingService.class).create();
        AdbPairingService service = controller.get();
        try {
            service.onStartCommand(AdbPairingService.getStartSearchingIntent(mApp), 0, 1);
            // A start still on its way must not keep a timed-out service up
            service.onTimeout(2, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            shadowOf(Looper.getMainLooper()).idle();

            assertTrue(shadowOf(service).isForegroundStopped());
            assertTrue(shadowOf(service).isStoppedBySelf());
            assertEquals(mApp.getString(R.string.adb_pairing_refused), ShadowToast.getTextOfLatestToast());
        } finally {
            controller.destroy();
        }
    }

    @Test(timeout = 30_000)
    public void queuedWorkStopsWhenItsTimeRunsOutAndSaysWhatWasDropped() throws Exception {
        ServiceController<ForegroundServiceQueueTest.QueueService> controller = Robolectric.buildService(
                ForegroundServiceQueueTest.QueueService.class).create();
        ForegroundServiceQueueTest.QueueService service = controller.get();
        try {
            service.onStartCommand(new Intent("first"), 0, 1);
            service.onStartCommand(new Intent("second"), 0, 2);
            assertTrue(service.firstStarted.await(10, TimeUnit.SECONDS));

            service.onTimeout(2, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);

            assertTrue(shadowOf(service).isStoppedBySelf());
            controller.destroy();
            assertEquals(Boolean.TRUE, service.queueDropped);
        } finally {
            service.finishFirst.countDown();
        }
    }

    private void assertManifestTypeIsSpecialUse(Class<?> serviceClass) throws PackageManager.NameNotFoundException {
        ServiceInfo info = mApp.getPackageManager().getServiceInfo(new ComponentName(mApp, serviceClass),
                PackageManager.GET_META_DATA);
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE, info.getForegroundServiceType());
    }
}
