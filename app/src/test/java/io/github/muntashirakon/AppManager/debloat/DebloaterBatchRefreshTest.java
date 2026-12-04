// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.debloat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.muntashirakon.AppManager.StaticDataset;
import io.github.muntashirakon.AppManager.db.AppsDb;
import io.github.muntashirakon.AppManager.db.entity.App;
import io.github.muntashirakon.AppManager.db.utils.AppDbTest;
import io.github.muntashirakon.AppManager.utils.AppPref;

/**
 * The Debloater reads install and frozen state from the app database, and after its own batch uninstall nothing had
 * updated the database yet, so the reload kept showing the removed app as installed (#93).
 */
@RunWith(RobolectricTestRunner.class)
@Config(shadows = AppDbTest.ThisUserOnly.class)
public class DebloaterBatchRefreshTest {
    // Not installed in the test's package manager, like an app the batch just removed
    private static final String PACKAGE = "com.example.batchremoved";

    private Application mApp;
    private ExecutorService mDb;
    private Executor mLoads;
    private int mFilterFlags;

    @Before
    public void setUp() throws Exception {
        mApp = ApplicationProvider.getApplicationContext();
        // The default filters hide uninstalled apps, and the row has to stay in view
        mFilterFlags = AppPref.getInt(AppPref.PrefKey.PREF_DEBLOATER_FILTER_FLAGS_INT);
        AppPref.set(AppPref.PrefKey.PREF_DEBLOATER_FILTER_FLAGS_INT, DebloaterListOptions.FILTER_NO_FILTER);
        // The database refuses queries on the main thread, where this test runs
        mDb = Executors.newSingleThreadExecutor();
        mLoads = DebloaterViewModel.newLoadExecutor();
        DebloatObject definition = new DebloatObject();
        definition.packageName = PACKAGE;
        definition.type = "aosp";
        StaticDataset.setDebloatObjectsForTesting(Collections.singletonList(definition));
        // What the database still said right after the uninstall
        mDb.submit(() -> AppsDb.getInstance().appDao().insert(installedRow())).get(10, TimeUnit.SECONDS);
    }

    @After
    public void tearDown() throws Exception {
        ((ThreadPoolExecutor) mLoads).shutdownNow();
        mDb.submit(() -> AppsDb.getInstance().appDao().delete(PACKAGE, 0)).get(10, TimeUnit.SECONDS);
        mDb.shutdownNow();
        StaticDataset.clearDebloatObjectsCache();
        AppPref.set(AppPref.PrefKey.PREF_DEBLOATER_FILTER_FLAGS_INT, mFilterFlags);
    }

    @Test(timeout = 60_000)
    public void aBatchUninstallShowsTheAppAsRemoved() throws Exception {
        DebloaterViewModel viewModel = new DebloaterViewModel(mApp,
                () -> StaticDataset.getDebloatObjectsWithInstalledInfo(mApp), mLoads);
        viewModel.loadPackages();
        assertTrue(shownRow(viewModel).isInstalled());

        // What the screen does when its batch operation ends
        viewModel.onPackagesChanged(new String[]{PACKAGE});

        assertFalse(shownRow(viewModel).isInstalled());
    }

    @Test(timeout = 60_000)
    public void theListStillReloadsWhenReadingThePackagesFails() throws Exception {
        AtomicInteger loads = new AtomicInteger();
        DebloaterViewModel viewModel = new DebloaterViewModel(mApp, () -> {
            loads.incrementAndGet();
            return StaticDataset.getDebloatObjectsWithInstalledInfo(mApp);
        }, mLoads, packageNames -> {
            throw new IllegalStateException("package manager died");
        });
        viewModel.loadPackages();
        shownRow(viewModel);

        viewModel.onPackagesChanged(new String[]{PACKAGE});

        assertNotNull(shownRow(viewModel));
        assertEquals(2, loads.get());
    }

    @NonNull
    private DebloatObject shownRow(@NonNull DebloaterViewModel viewModel) throws InterruptedException {
        CountDownLatch drained = new CountDownLatch(1);
        mLoads.execute(drained::countDown);
        assertTrue(drained.await(30, TimeUnit.SECONDS));
        shadowOf(Looper.getMainLooper()).idle();
        List<DebloatObject> rows = viewModel.getDebloatObjectListLiveData().getValue();
        assertNotNull(rows);
        assertEquals(1, rows.size());
        assertEquals(PACKAGE, rows.get(0).packageName);
        return rows.get(0);
    }

    @NonNull
    private static App installedRow() {
        App app = new App();
        app.packageName = PACKAGE;
        app.userId = 0;
        app.packageLabel = "Removed by the batch";
        app.isInstalled = true;
        app.isEnabled = true;
        app.flags = 0;
        return app;
    }
}
