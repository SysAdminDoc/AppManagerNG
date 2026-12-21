// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.behavior;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import androidx.work.Configuration;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;
import androidx.work.impl.Processor;
import androidx.work.impl.Scheduler;
import androidx.work.impl.WorkDatabase;
import androidx.work.impl.WorkManagerImpl;
import androidx.work.impl.WorkManagerImplExtKt;
import androidx.work.impl.constraints.trackers.Trackers;
import androidx.work.impl.model.WorkSpec;
import androidx.work.impl.utils.SerialExecutorImpl;
import androidx.work.impl.utils.taskexecutor.SerialExecutor;
import androidx.work.impl.utils.taskexecutor.TaskExecutor;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.muntashirakon.AppManager.AppManager;
import io.github.muntashirakon.AppManager.utils.AppPref;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AutoFreezeOnLockReceiverTest {
    private Context mContext;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        AppPref.set(AppPref.PrefKey.PREF_AUTO_FREEZE_ON_LOCK_BOOL, false);
    }

    @After
    public void tearDown() {
        AppPref.set(AppPref.PrefKey.PREF_AUTO_FREEZE_ON_LOCK_BOOL, false);
        WorkManagerImpl.setDelegate(null);
    }

    @Test
    public void screenEventsWithoutWorkManagerDoNotCrash() {
        // Simulate a secondary process (such as :audio_player) where WorkManagerInitializer did not run.
        WorkManagerImpl.setDelegate(null);
        try {
            WorkManager.getInstance(mContext);
            fail("Expected WorkManager.getInstance to throw when uninitialized");
        } catch (IllegalStateException expected) {
            // Confirmed uninitialized precondition.
        }

        AutoFreezeOnLockReceiver receiver = new AutoFreezeOnLockReceiver();
        receiver.onReceive(mContext, null);
        receiver.onReceive(mContext, new Intent(Intent.ACTION_SCREEN_ON));
        receiver.onReceive(mContext, new Intent(Intent.ACTION_USER_PRESENT));
        AppPref.set(AppPref.PrefKey.PREF_AUTO_FREEZE_ON_LOCK_BOOL, true);
        receiver.onReceive(mContext, new Intent(Intent.ACTION_SCREEN_OFF));
    }

    @Test
    public void secondaryProcessSkipsMainProcessReceiverAndWorkManagerRegistration() {
        AtomicBoolean ranInSecondary = new AtomicBoolean(false);
        Context secondaryProcessContext = new ContextWrapper(mContext) {
            @Override
            public String getPackageName() {
                return mContext.getPackageName() + ".other";
            }
        };
        assertFalse(AppManager.runIfMainProcess(secondaryProcessContext, () -> ranInSecondary.set(true)));
        assertFalse(ranInSecondary.get());

        AtomicBoolean ranInMain = new AtomicBoolean(false);
        assertTrue(AppManager.runIfMainProcess(mContext, () -> ranInMain.set(true)));
        assertTrue(ranInMain.get());
    }

    @Test
    public void screenOffSchedulesAndScreenOnCancelsWhenInitialized() throws Exception {
        Executor direct = Runnable::run;
        SerialExecutorImpl serial = new SerialExecutorImpl(direct);
        TaskExecutor taskExecutor = new TaskExecutor() {
            @NonNull
            @Override
            public Executor getMainThreadExecutor() {
                return direct;
            }

            @NonNull
            @Override
            public SerialExecutor getSerialTaskExecutor() {
                return serial;
            }
        };
        Configuration configuration = new Configuration.Builder()
                .setExecutor(direct)
                .setTaskExecutor(direct)
                .build();
        WorkDatabase db = Room.inMemoryDatabaseBuilder(mContext, WorkDatabase.class)
                .allowMainThreadQueries()
                .build();
        Scheduler noopScheduler = new Scheduler() {
            @Override
            public void schedule(@NonNull WorkSpec... workSpecs) {
            }

            @Override
            public void cancel(@NonNull String workSpecId) {
            }

            @Override
            public boolean hasLimitedSchedulingSlots() {
                return false;
            }
        };
        Trackers trackers = new Trackers(mContext, taskExecutor);
        Processor processor = new Processor(mContext, configuration, taskExecutor, db);
        WorkManagerImpl wm = WorkManagerImplExtKt.createWorkManager(mContext, configuration,
                taskExecutor, db, trackers, processor, WorkManagerImplExtKt.schedulers(noopScheduler));
        WorkManagerImpl.setDelegate(wm);
        try {
            AppPref.set(AppPref.PrefKey.PREF_AUTO_FREEZE_ON_LOCK_BOOL, true);
            AppPref.set(AppPref.PrefKey.PREF_AUTO_FREEZE_DELAY_SECONDS_INT, 30);
            AutoFreezeOnLockReceiver receiver = new AutoFreezeOnLockReceiver();

            receiver.onReceive(mContext, new Intent(Intent.ACTION_SCREEN_OFF));
            List<WorkInfo> scheduled = WorkManager.getInstance(mContext)
                    .getWorkInfosForUniqueWork(AutoFreezeOnLockReceiver.UNIQUE_WORK_NAME)
                    .get(5, TimeUnit.SECONDS);
            assertFalse(scheduled.isEmpty());
            assertTrue(scheduled.stream().anyMatch(w -> w.getState() == WorkInfo.State.ENQUEUED));

            receiver.onReceive(mContext, new Intent(Intent.ACTION_SCREEN_ON));
            List<WorkInfo> cancelled = WorkManager.getInstance(mContext)
                    .getWorkInfosForUniqueWork(AutoFreezeOnLockReceiver.UNIQUE_WORK_NAME)
                    .get(5, TimeUnit.SECONDS);
            assertTrue(cancelled.stream().allMatch(w -> w.getState() == WorkInfo.State.CANCELLED));
        } finally {
            WorkManagerImpl.setDelegate(null);
            db.close();
        }
    }
}
