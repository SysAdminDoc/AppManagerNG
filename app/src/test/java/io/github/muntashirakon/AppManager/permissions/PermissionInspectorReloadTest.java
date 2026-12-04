// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.permissions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.lifecycle.Observer;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * The Inspector reloads each time it comes back from a category. The reload showed the permission groups alone
 * first, so a user scrolled down into special access lost their place (#62).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PermissionInspectorReloadTest {
    private ExecutorService mExecutor;
    private final List<List<PermissionInspectorViewModel.Row>> mShown = new ArrayList<>();
    private final Observer<List<PermissionInspectorViewModel.Row>> mObserver = mShown::add;

    @Before
    public void setUp() {
        mExecutor = Executors.newSingleThreadExecutor();
    }

    @After
    public void tearDown() {
        mExecutor.shutdownNow();
    }

    @Test(timeout = 60_000)
    public void aReloadNeverShowsAShorterList() throws Exception {
        FakeSource source = new FakeSource();
        Application app = ApplicationProvider.getApplicationContext();
        PermissionInspectorViewModel viewModel = new PermissionInspectorViewModel(app, mExecutor, source);
        viewModel.getRows().observeForever(mObserver);
        try {
            viewModel.load();
            drain();
            List<PermissionInspectorViewModel.Row> full = last();
            assertEquals(5, full.size());

            // Back from a category, with one more app granted overlay. Special access reads slowly.
            source.overlayGranted = 3;
            source.gate = new CountDownLatch(1);
            CountDownLatch reading = source.reading = new CountDownLatch(1);
            mShown.clear();
            viewModel.load();
            assertTrue(reading.await(10, TimeUnit.SECONDS));
            shadowOf(Looper.getMainLooper()).idle();
            List<PermissionInspectorViewModel.Row> meanwhile = last();
            assertEquals("the special access rows stay while they're read again", 5, meanwhile.size());

            source.gate.countDown();
            drain();
            for (List<PermissionInspectorViewModel.Row> rows : mShown) {
                assertEquals(5, rows.size());
            }
            assertEquals(3, overlay(last()).grantedCount);
        } finally {
            viewModel.getRows().removeObserver(mObserver);
        }
    }

    private void drain() throws Exception {
        mExecutor.submit(() -> {
        }).get(10, TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
    }

    @NonNull
    private List<PermissionInspectorViewModel.Row> last() {
        assertTrue(mShown.size() > 0);
        List<PermissionInspectorViewModel.Row> rows = mShown.get(mShown.size() - 1);
        assertNotNull(rows);
        return rows;
    }

    @NonNull
    private static PermissionInspectorViewModel.Row overlay(@NonNull List<PermissionInspectorViewModel.Row> rows) {
        for (PermissionInspectorViewModel.Row row : rows) {
            if (row.special != null && row.special.id.equals("overlay")) {
                return row;
            }
        }
        throw new AssertionError("no overlay row");
    }

    private static final class FakeSource implements PermissionInspectorViewModel.Source {
        volatile int overlayGranted = 2;
        volatile CountDownLatch gate = new CountDownLatch(0);
        volatile CountDownLatch reading = new CountDownLatch(0);

        @NonNull
        @Override
        public List<PermissionInspectorViewModel.Row> runtimeRows() {
            List<PermissionInspectorViewModel.Row> rows = new ArrayList<>();
            rows.add(new PermissionInspectorViewModel.Row(PermissionGroupCatalog.all().get(0), 4, 1));
            rows.add(new PermissionInspectorViewModel.Row(PermissionGroupCatalog.all().get(1), 3, 3));
            return rows;
        }

        @NonNull
        @Override
        public List<PermissionInspectorViewModel.Row> specialRows() {
            reading.countDown();
            try {
                if (!gate.await(10, TimeUnit.SECONDS)) {
                    return Collections.emptyList();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return Collections.emptyList();
            }
            List<PermissionInspectorViewModel.Row> rows = new ArrayList<>();
            rows.add(new PermissionInspectorViewModel.Row(SpecialAccessCatalog.findById("overlay"), 5,
                    overlayGranted, true));
            rows.add(new PermissionInspectorViewModel.Row(SpecialAccessCatalog.findById("write_settings"), 2, 0,
                    true));
            rows.add(new PermissionInspectorViewModel.Row(SpecialAccessCatalog.findById("unrestricted_data"), 9,
                    0, false));
            return rows;
        }
    }
}
