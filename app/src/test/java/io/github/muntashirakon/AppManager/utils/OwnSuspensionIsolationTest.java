// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.RemoteException;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import io.github.muntashirakon.AppManager.batchops.BatchOpsManager;
import io.github.muntashirakon.AppManager.batchops.PackageStateVerifier;
import io.github.muntashirakon.AppManager.db.AppsDb;
import io.github.muntashirakon.AppManager.db.entity.FreezeType;
import io.github.muntashirakon.AppManager.db.entity.OpHistory;
import io.github.muntashirakon.AppManager.history.ops.OpHistoryManager;
import io.github.muntashirakon.AppManager.history.ops.SingleAppActionHistoryItem;
import io.github.muntashirakon.AppManager.revert.OsRevertMonitor;
import io.github.muntashirakon.AppManager.types.PackageChangeReceiver;
import io.github.muntashirakon.AppManager.types.UserPackagePair;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
public class OwnSuspensionIsolationTest {

    private Application mApp;
    private FakeFreezeBackend mBackend;

    @Before
    public void setUp() {
        mApp = ApplicationProvider.getApplicationContext();
        OwnSuspensionStore.clearForTesting(mApp);
        mBackend = new FakeFreezeBackend();
        FreezeUtils.setTestingBackend(mBackend);
        PackageStateVerifier.setStateReaderForTesting(new PackageStateVerifier.StateReader() {
            @Override
            public boolean isInstalled(@NonNull UserPackagePair pair) {
                return true;
            }

            @Override
            public boolean isFrozen(@NonNull UserPackagePair pair) {
                return mBackend.isHidden(pair.getPackageName(), pair.getUserId())
                        || mBackend.isSuspended(pair.getPackageName(), pair.getUserId())
                        || mBackend.getEnabledSetting(pair.getPackageName(), pair.getUserId())
                        != PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
            }

            @Override
            public boolean isArchived(@NonNull UserPackagePair pair) {
                return false;
            }

            @Override
            public boolean isBackgroundRunDisabled(@NonNull UserPackagePair pair) {
                return false;
            }
        });
    }

    @After
    public void tearDown() {
        PackageStateVerifier.setStateReaderForTesting(null);
        FreezeUtils.setTestingBackend(null);
        OsRevertMonitor.clearWatchesForTesting();
        OwnSuspensionStore.clearForTesting(mApp);
    }

    @Test
    public void outsideSuspensionSurvivesUnfreezeAndUnfreezeAllWhileOwnSuspensionIsLifted() throws RemoteException {
        // App A is suspended by AppManagerNG in user 0
        FreezeUtils.freeze("com.example.own", 0, FreezeUtils.FREEZE_SUSPEND);
        assertTrue(OwnSuspensionStore.isOwnedByAppManager(mApp, "com.example.own", 0));
        assertTrue(mBackend.isSuspended("com.example.own", 0));

        // App B is suspended by another tool (not recorded in OwnSuspensionStore)
        mBackend.suspendExternally("com.example.external", 0);
        assertFalse(OwnSuspensionStore.isOwnedByAppManager(mApp, "com.example.external", 0));
        assertTrue(OwnSuspensionStore.isSuspendedByAnotherApp(mApp, "com.example.external", 0, true));

        // App C is suspended by NG in user 10, but externally suspended in user 0
        FreezeUtils.freeze("com.example.multi", 10, FreezeUtils.FREEZE_SUSPEND);
        mBackend.suspendExternally("com.example.multi", 0);

        // App D is disabled (not suspended) and externally paused as well
        mBackend.disableExternally("com.example.both", 0);
        mBackend.suspendExternally("com.example.both", 0);

        // Run batch unfreeze-all across every package
        BatchOpsManager manager = new BatchOpsManager();
        BatchOpsManager.Result result = manager.performOp(
                BatchOpsManager.BatchOpsInfo.fromUserPackagePair(
                        BatchOpsManager.OP_UNFREEZE,
                        Arrays.asList(
                                new UserPackagePair("com.example.own", 0),
                                new UserPackagePair("com.example.external", 0),
                                new UserPackagePair("com.example.multi", 0),
                                new UserPackagePair("com.example.multi", 10),
                                new UserPackagePair("com.example.both", 0)),
                        null),
                null);

        assertTrue("Batch unfreeze-all should succeed without failing on preserved external pauses",
                result.isSuccessful());
        // NG's own suspensions were lifted and cleared from the store
        assertFalse("Own suspension in user 0 must be lifted", mBackend.isSuspended("com.example.own", 0));
        assertFalse(OwnSuspensionStore.isOwnedByAppManager(mApp, "com.example.own", 0));
        assertFalse("Own suspension in user 10 must be lifted", mBackend.isSuspended("com.example.multi", 10));
        assertFalse(OwnSuspensionStore.isOwnedByAppManager(mApp, "com.example.multi", 10));

        // Outside suspensions survived unfreeze-all untouched
        assertTrue("Outside suspension in user 0 must survive unfreeze-all",
                mBackend.isSuspended("com.example.external", 0));
        assertTrue("Outside suspension in user 0 for multi-user package must survive",
                mBackend.isSuspended("com.example.multi", 0));
        assertTrue("Outside suspension on disabled+paused app must survive while disable is lifted",
                mBackend.isSuspended("com.example.both", 0));
        assertEquals("Disabled component state on disabled+paused app must still be re-enabled",
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                mBackend.getEnabledSetting("com.example.both", 0));
        assertEquals("Expected 3 warnings for the 3 preserved external pauses", 3, result.getWarnings().size());
    }

    @Test
    public void explicitLiftExternalSuspensionLiftsOutsidePause() throws RemoteException {
        mBackend.suspendExternally("com.example.external", 0);
        assertFalse("Plain unfreeze must preserve outside pause",
                FreezeUtils.unfreezeRespectingExternalPause("com.example.external", 0));
        assertTrue(mBackend.isSuspended("com.example.external", 0));

        FreezeUtils.liftExternalSuspension("com.example.external", 0);
        assertFalse("Explicit liftExternalSuspension must lift the outside pause",
                mBackend.isSuspended("com.example.external", 0));
    }

    @Test
    public void ownSuspensionRecordIsScopedPerUser() throws RemoteException {
        FreezeUtils.freeze("com.example.shared", 0, FreezeUtils.FREEZE_SUSPEND);
        assertTrue(OwnSuspensionStore.isOwnedByAppManager(mApp, "com.example.shared", 0));
        assertFalse(OwnSuspensionStore.isOwnedByAppManager(mApp, "com.example.shared", 10));

        mBackend.suspendExternally("com.example.shared", 10);
        assertFalse(FreezeUtils.unfreezeRespectingExternalPause("com.example.shared", 10));
        assertTrue("User 10 outside suspension must not be lifted by user 0 ownership",
                mBackend.isSuspended("com.example.shared", 10));
    }

    @Test
    public void preTrackingSuspensionsMigrateOnUpgradeAndLiftOnUnfreeze() throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            // Simulate upgrading from a version before OwnSuspensionStore existed:
            // com.example.legacy.ft has a saved FREEZE_SUSPEND method;
            // com.example.legacy.hist was frozen in op_history;
            // com.example.outside was paused by Digital Wellbeing (no NG record).
            OwnSuspensionStore.clearForTesting(mApp, false);
            mBackend.suspendExternally("com.example.legacy.ft", 0);
            mBackend.suspendExternally("com.example.legacy.hist", 0);
            mBackend.suspendExternally("com.example.outside", 0);

            worker.submit(() -> {
                AppsDb db = AppsDb.getInstance();
                db.freezeTypeDao().insert(new FreezeType("com.example.legacy.ft", FreezeUtils.FREEZE_SUSPEND));
                OpHistory hist = new OpHistory();
                hist.type = OpHistoryManager.HISTORY_TYPE_SINGLE_APP_ACTION;
                hist.execTime = 1_700_000_000_000L;
                hist.status = OpHistoryManager.STATUS_SUCCESS;
                try {
                    hist.serializedData = new SingleAppActionHistoryItem(
                            SingleAppActionHistoryItem.ACTION_FREEZE, "Freeze",
                            "com.example.legacy.hist", 0, "Legacy Hist", null).serializeToJson().toString();
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
                db.opHistoryDao().insert(hist);
            }).get(10, TimeUnit.SECONDS);

            // Unfreeze runs migration lazily on worker thread and lifts both legacy NG suspensions.
            boolean ftUnfrozen = worker.submit(() ->
                    FreezeUtils.unfreezeRespectingExternalPause("com.example.legacy.ft", 0))
                    .get(10, TimeUnit.SECONDS);
            boolean histUnfrozen = worker.submit(() ->
                    FreezeUtils.unfreezeRespectingExternalPause("com.example.legacy.hist", 0))
                    .get(10, TimeUnit.SECONDS);
            boolean outsideUnfrozen = worker.submit(() ->
                    FreezeUtils.unfreezeRespectingExternalPause("com.example.outside", 0))
                    .get(10, TimeUnit.SECONDS);

            assertTrue("Pre-upgrade freeze_type suspension must lift on Unfreeze", ftUnfrozen);
            assertFalse(mBackend.isSuspended("com.example.legacy.ft", 0));
            assertTrue("Pre-upgrade op_history suspension must lift on Unfreeze", histUnfrozen);
            assertFalse(mBackend.isSuspended("com.example.legacy.hist", 0));
            assertFalse("External suspension without NG record must stay untouched", outsideUnfrozen);
            assertTrue(mBackend.isSuspended("com.example.outside", 0));
        } finally {
            worker.submit(() -> {
                AppsDb.getInstance().freezeTypeDao().delete("com.example.legacy.ft");
                AppsDb.getInstance().opHistoryDao().deleteAll();
            }).get(10, TimeUnit.SECONDS);
            worker.shutdownNow();
        }
    }

    @Test
    public void liftReadBackReportsFailureWhenPackageRemainsSuspended() throws RemoteException {
        FreezeUtils.freeze("com.example.stuck", 0, FreezeUtils.FREEZE_SUSPEND);
        mBackend.refuseUnsuspend("com.example.stuck", 0);

        assertThrows(RemoteException.class, () ->
                FreezeUtils.unfreezeRespectingExternalPause("com.example.stuck", 0));
        assertThrows(RemoteException.class, () ->
                FreezeUtils.liftExternalSuspension("com.example.stuck", 0));

        BatchOpsManager.Result batchResult = new BatchOpsManager().performOp(
                BatchOpsManager.BatchOpsInfo.fromUserPackagePair(
                        BatchOpsManager.OP_UNFREEZE,
                        Arrays.asList(new UserPackagePair("com.example.stuck", 0)),
                        null),
                null);
        assertFalse("Batch unfreeze must report failed when package remains suspended",
                batchResult.isSuccessful());
        assertEquals(1, batchResult.getFailedPackages().size());
    }

    @Test
    public void preservedExternalPauseDoesNotScheduleOsRevertWatch() throws RemoteException {
        OsRevertMonitor.clearWatchesForTesting();
        mBackend.suspendExternally("com.example.kept", 0);

        assertFalse(FreezeUtils.unfreezeRespectingExternalPause("com.example.kept", 0));
        assertFalse("Preserving an external pause on purpose must not arm OsRevertMonitor",
                OsRevertMonitor.hasScheduledFreezeWatch("com.example.kept", 0));

        FreezeUtils.freeze("com.example.normal", 0, FreezeUtils.FREEZE_SUSPEND);
        assertTrue(FreezeUtils.unfreezeRespectingExternalPause("com.example.normal", 0));
        assertTrue("Real unfreeze should still arm OsRevertMonitor",
                OsRevertMonitor.hasScheduledFreezeWatch("com.example.normal", 0));
    }

    @Test
    public void liftExternalSuspensionLeavesHiddenAndDisabledStatesUntouched() throws RemoteException {
        mBackend.suspendExternally("com.example.combo", 0);
        mBackend.disableExternally("com.example.combo", 0);
        mBackend.setHidden("com.example.combo", 0, true);

        FreezeUtils.liftExternalSuspension("com.example.combo", 0);

        assertFalse("Suspension must be lifted", mBackend.isSuspended("com.example.combo", 0));
        assertTrue("Hidden state must stay untouched by liftExternalSuspension",
                mBackend.isHidden("com.example.combo", 0));
        assertEquals("Disabled state must stay untouched by liftExternalSuspension",
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
                mBackend.getEnabledSetting("com.example.combo", 0));
    }

    @Test
    public void externalUnsuspendBroadcastClearsOwnSuspensionRecord() throws Exception {
        FreezeUtils.freeze("com.example.extunsuspend", 0, FreezeUtils.FREEZE_SUSPEND);
        assertTrue(OwnSuspensionStore.isOwnedByAppManager(mApp, "com.example.extunsuspend", 0));

        CountDownLatch delivered = new CountDownLatch(1);
        try (PackageChangeReceiver receiver = new PackageChangeReceiver(mApp) {
            @Override
            protected void onPackageChanged(Intent intent, @Nullable Integer uid, @Nullable String[] packages) {
                delivered.countDown();
            }
        }) {
            Intent intent = new Intent(Intent.ACTION_PACKAGES_UNSUSPENDED)
                    .putExtra(Intent.EXTRA_CHANGED_PACKAGE_LIST, new String[]{"com.example.extunsuspend"});
            receiver.onReceive(mApp, intent);
            assertTrue(delivered.await(5, TimeUnit.SECONDS));
        }

        assertFalse("External ACTION_PACKAGES_UNSUSPENDED must clear NG's ownership record",
                OwnSuspensionStore.isOwnedByAppManager(mApp, "com.example.extunsuspend", 0));
    }

    private static final class FakeFreezeBackend implements FreezeUtils.FreezeBackend {
        private final Set<String> mHidden = new HashSet<>();
        private final Set<String> mSuspended = new HashSet<>();
        private final Set<String> mRefuseUnsuspend = new HashSet<>();
        private final Map<String, Integer> mEnabled = new HashMap<>();

        private static String k(String pkg, int userId) {
            return userId + ":" + pkg;
        }

        void suspendExternally(String pkg, int userId) {
            mSuspended.add(k(pkg, userId));
        }

        void refuseUnsuspend(String pkg, int userId) {
            mRefuseUnsuspend.add(k(pkg, userId));
        }

        void disableExternally(String pkg, int userId) {
            mEnabled.put(k(pkg, userId), PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER);
        }

        @Override
        public boolean isHidden(@NonNull String packageName, int userId) {
            return mHidden.contains(k(packageName, userId));
        }

        @Override
        public void setHidden(@NonNull String packageName, int userId, boolean hide) {
            if (hide) {
                mHidden.add(k(packageName, userId));
            } else {
                mHidden.remove(k(packageName, userId));
            }
        }

        @Override
        public boolean isSuspended(@NonNull String packageName, int userId) {
            return mSuspended.contains(k(packageName, userId));
        }

        @Override
        public void setSuspended(@NonNull String packageName, int userId, boolean suspend) {
            if (suspend) {
                mSuspended.add(k(packageName, userId));
            } else if (!mRefuseUnsuspend.contains(k(packageName, userId))) {
                mSuspended.remove(k(packageName, userId));
            }
        }

        @Override
        public int getEnabledSetting(@NonNull String packageName, int userId) {
            Integer state = mEnabled.get(k(packageName, userId));
            return state != null ? state : PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        }

        @Override
        public void setEnabledSetting(@NonNull String packageName, int userId, int newState) {
            mEnabled.put(k(packageName, userId), newState);
        }
    }
}
