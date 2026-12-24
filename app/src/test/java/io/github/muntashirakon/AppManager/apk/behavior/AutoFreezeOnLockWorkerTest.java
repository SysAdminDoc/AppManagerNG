// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.behavior;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.RemoteException;
import android.os.UserHandleHidden;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

import io.github.muntashirakon.AppManager.db.AppsDb;
import io.github.muntashirakon.AppManager.db.entity.FreezeType;
import io.github.muntashirakon.AppManager.db.entity.OpHistory;
import io.github.muntashirakon.AppManager.history.ops.OpHistoryManager;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.utils.FreezeUtils;

@RunWith(RobolectricTestRunner.class)
public class AutoFreezeOnLockWorkerTest {

    @Before
    public void setUp() throws Exception {
        runOnBackground(() -> {
            for (FreezeType ft : AppsDb.getInstance().freezeTypeDao().getAll()) {
                AppsDb.getInstance().freezeTypeDao().delete(ft.packageName);
            }
            AppsDb.getInstance().opHistoryDao().deleteAll();
            return null;
        });
    }

    @After
    public void tearDown() throws Exception {
        FreezeUtils.setTestingBackend(null);
        runOnBackground(() -> {
            for (FreezeType ft : AppsDb.getInstance().freezeTypeDao().getAll()) {
                AppsDb.getInstance().freezeTypeDao().delete(ft.packageName);
            }
            AppsDb.getInstance().opHistoryDao().deleteAll();
            return null;
        });
    }

    @Test
    public void freezeDecisionRequiresEnabledAndNonInteractiveDevice() {
        assertTrue(AutoFreezeOnLockWorker.shouldFreeze(true, false));
        assertFalse(AutoFreezeOnLockWorker.shouldFreeze(false, false));
        assertFalse(AutoFreezeOnLockWorker.shouldFreeze(true, true));
    }

    @Test
    public void delayIsBoundedToSettingsRange() {
        assertEquals(0, AutoFreezeOnLockWorker.sanitizeDelaySeconds(-1));
        assertEquals(30, AutoFreezeOnLockWorker.sanitizeDelaySeconds(30));
        assertEquals(Prefs.Blocking.MAX_AUTO_FREEZE_DELAY_SECONDS,
                AutoFreezeOnLockWorker.sanitizeDelaySeconds(Integer.MAX_VALUE));
    }

    @Test
    public void freezesEverySavedFreezeTypeWithItsMethodForCurrentUserAndRecordsHistory() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        int expectedUserId = UserHandleHidden.myUserId();
        runOnBackground(() -> {
            AppsDb.getInstance().freezeTypeDao().insert(new FreezeType("com.example.disableme", FreezeUtils.FREEZE_DISABLE));
            AppsDb.getInstance().freezeTypeDao().insert(new FreezeType("com.example.suspendme", FreezeUtils.FREEZE_SUSPEND));
            AppsDb.getInstance().freezeTypeDao().insert(new FreezeType("com.example.hideme", FreezeUtils.FREEZE_HIDE));
            return null;
        });

        List<String> calls = new ArrayList<>();
        FreezeUtils.setTestingBackend(new FreezeUtils.FreezeBackend() {
            @Override
            public boolean isHidden(@NonNull String packageName, int userId) {
                return false;
            }

            @Override
            public void setHidden(@NonNull String packageName, int userId, boolean hide) {
                calls.add("hide:" + packageName + ":" + userId + ":" + hide);
            }

            @Override
            public boolean isSuspended(@NonNull String packageName, int userId) {
                return false;
            }

            @Override
            public void setSuspended(@NonNull String packageName, int userId, boolean suspend) {
                calls.add("suspend:" + packageName + ":" + userId + ":" + suspend);
            }

            @Override
            public int getEnabledSetting(@NonNull String packageName, int userId) {
                return PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
            }

            @Override
            public void setEnabledSetting(@NonNull String packageName, int userId, int newState) {
                calls.add("enable:" + packageName + ":" + userId + ":" + newState);
            }
        });

        AutoFreezeOnLockWorker.RunOutcome outcome = runOnBackground(() ->
                AutoFreezeOnLockWorker.runForCurrentUser(context, () -> false));

        assertEquals(3, outcome.total);
        assertEquals(3, outcome.frozen);
        assertEquals(0, outcome.failed);
        assertFalse(outcome.cancelled);
        assertTrue("Expected DISABLE for current user, got " + calls,
                calls.contains("enable:com.example.disableme:" + expectedUserId + ":"
                        + PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER));
        assertTrue("Expected SUSPEND for current user, got " + calls,
                calls.contains("suspend:com.example.suspendme:" + expectedUserId + ":true"));
        assertTrue("Expected HIDE for current user, got " + calls,
                calls.contains("hide:com.example.hideme:" + expectedUserId + ":true"));

        String summary = AutoFreezeOnLockWorker.getLastRunSummary(context);
        assertNotNull("Last run summary should be persisted for settings UI", summary);
        assertTrue(summary, summary.contains("3/3"));

        List<OpHistory> history = runOnBackground(() -> AppsDb.getInstance().opHistoryDao().getAll());
        assertEquals(1, history.size());
        assertEquals(OpHistoryManager.STATUS_SUCCESS, history.get(0).status);
        assertTrue(history.get(0).serializedData.contains("com.example.disableme"));
        assertTrue(history.get(0).serializedData.contains("com.example.suspendme"));
        assertTrue(history.get(0).serializedData.contains("com.example.hideme"));
    }

    @Test
    public void recordsFailureInHistoryAndSummaryWhenOneFreezeFails() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        runOnBackground(() -> {
            AppsDb.getInstance().freezeTypeDao().insert(new FreezeType("com.example.good", FreezeUtils.FREEZE_DISABLE));
            AppsDb.getInstance().freezeTypeDao().insert(new FreezeType("com.example.bad", FreezeUtils.FREEZE_SUSPEND));
            return null;
        });

        FreezeUtils.setTestingBackend(new FreezeUtils.FreezeBackend() {
            @Override
            public boolean isHidden(@NonNull String packageName, int userId) {
                return false;
            }

            @Override
            public void setHidden(@NonNull String packageName, int userId, boolean hide) {
            }

            @Override
            public boolean isSuspended(@NonNull String packageName, int userId) {
                return false;
            }

            @Override
            public void setSuspended(@NonNull String packageName, int userId, boolean suspend) throws RemoteException {
                throw new RemoteException("suspend refused");
            }

            @Override
            public int getEnabledSetting(@NonNull String packageName, int userId) {
                return PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
            }

            @Override
            public void setEnabledSetting(@NonNull String packageName, int userId, int newState) {
            }
        });

        AutoFreezeOnLockWorker.RunOutcome outcome = runOnBackground(() ->
                AutoFreezeOnLockWorker.runForCurrentUser(context, () -> false));

        assertEquals(2, outcome.total);
        assertEquals(1, outcome.frozen);
        assertEquals(1, outcome.failed);

        String summary = AutoFreezeOnLockWorker.getLastRunSummary(context);
        assertNotNull(summary);
        assertTrue(summary, summary.contains("1/2"));
        assertTrue(summary, summary.contains("1 failed"));

        List<OpHistory> history = runOnBackground(() -> AppsDb.getInstance().opHistoryDao().getAll());
        assertEquals(1, history.size());
        assertEquals(OpHistoryManager.STATUS_FAILURE, history.get(0).status);
    }

    private static <T> T runOnBackground(@NonNull Callable<T> callable) throws Exception {
        FutureTask<T> task = new FutureTask<>(callable);
        Thread thread = new Thread(task);
        thread.start();
        return task.get();
    }
}
