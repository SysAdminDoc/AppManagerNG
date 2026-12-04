// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.db.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.LooperMode;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import io.github.muntashirakon.AppManager.StaticDataset;
import io.github.muntashirakon.AppManager.db.AppsDb;
import io.github.muntashirakon.AppManager.db.entity.App;
import io.github.muntashirakon.AppManager.debloat.DebloatObject;

/**
 * A full refresh of the app database holds AppDb's lock while it reads every package over IPC, which
 * takes minutes with root on a phone with many apps, and the main list queued one per load. Reads
 * waited on the same lock, so the Debloater sat on "Loading recommendations" for minutes and the main
 * list timed out into "Failed to load apps" (#93). Room reads are safe on their own and the writes
 * land in one transaction, so reads no longer wait.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.INSTRUMENTATION_TEST)
public class AppDbReadWhileUpdatingTest {
    private static final String PACKAGE = "com.example.readwhileupdating";

    private ExecutorService mUpdater;
    private ExecutorService mReader;
    private CountDownLatch mRelease;

    @Before
    public void setUp() {
        mUpdater = Executors.newSingleThreadExecutor();
        mReader = Executors.newSingleThreadExecutor();
        mRelease = new CountDownLatch(1);
    }

    @After
    public void tearDown() {
        mRelease.countDown();
        mUpdater.shutdownNow();
        mReader.shutdownNow();
        AppsDb.getInstance().appDao().delete(PACKAGE, 0);
        StaticDataset.clearDebloatObjectsCache();
    }

    @Test(timeout = 60_000)
    public void readsDoNotWaitForARefreshInProgress() throws Exception {
        AppsDb.getInstance().appDao().insert(app());
        holdTheUpdateLock();

        List<App> apps = read(() -> new AppDb().getAllApplications(PACKAGE));
        assertEquals(1, apps.size());
        assertNotNull(read(() -> new AppDb().getAllApplications()));
        assertNotNull(read(() -> new AppDb().getAllInstalledApplications()));
        assertNotNull(read(() -> new AppDb().getAllBackups()));
        assertNotNull(read(() -> new AppDb().getAllBackups(PACKAGE)));
    }

    @Test(timeout = 60_000)
    public void debloaterLoadsWhileARefreshIsInProgress() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        DebloatObject egg = new DebloatObject();
        egg.packageName = PACKAGE;
        egg.type = "aosp";
        StaticDataset.setDebloatObjectsForTesting(Arrays.asList(egg));
        AppsDb.getInstance().appDao().insert(app());
        holdTheUpdateLock();

        List<DebloatObject> rows = read(() -> StaticDataset.getDebloatObjectsWithInstalledInfo(context));

        assertEquals(1, rows.size());
        assertTrue(rows.get(0).isInstalled());
    }

    private void holdTheUpdateLock() throws Exception {
        Field field = AppDb.class.getDeclaredField("sLock");
        field.setAccessible(true);
        Object lock = field.get(null);
        CountDownLatch held = new CountDownLatch(1);
        mUpdater.execute(() -> {
            synchronized (lock) {
                held.countDown();
                try {
                    mRelease.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        assertTrue(held.await(10, TimeUnit.SECONDS));
    }

    private <T> T read(Callable<T> read) throws Exception {
        // Fails with a TimeoutException when the read waits for the lock
        return mReader.submit(read).get(10, TimeUnit.SECONDS);
    }

    private static App app() {
        App app = new App();
        app.packageName = PACKAGE;
        app.userId = 0;
        app.packageLabel = "Easter egg";
        app.isInstalled = true;
        app.isEnabled = true;
        app.flags = 0;
        return app;
    }
}
