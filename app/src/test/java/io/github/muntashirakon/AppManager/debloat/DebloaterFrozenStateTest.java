// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.debloat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.StaticDataset;
import io.github.muntashirakon.AppManager.db.AppsDb;
import io.github.muntashirakon.AppManager.db.entity.App;

/**
 * The Debloater list didn't say which apps were frozen, and its Freeze/unfreeze action offered both buttons whatever
 * the picked apps' state (#95). Rows now carry a Frozen badge, and the action offers only what fits, as App Info does.
 * The state comes from the app database the way the list fills it.
 */
@RunWith(RobolectricTestRunner.class)
public class DebloaterFrozenStateTest {
    private static final String FROZEN = "com.example.frozen";
    private static final String RUNNING = "com.example.running";
    private static final String ABSENT = "com.example.absent";

    private Context mContext;
    // Room refuses database work on the main thread, where Robolectric runs the test.
    private ExecutorService mWorker;
    private DebloatObject mFrozen;
    private DebloatObject mRunning;
    private DebloatObject mAbsent;

    @Before
    public void setUp() throws Exception {
        mContext = ApplicationProvider.getApplicationContext();
        mWorker = Executors.newSingleThreadExecutor();
        StaticDataset.setDebloatObjectsForTesting(Arrays.asList(definition(FROZEN), definition(RUNNING),
                definition(ABSENT)));
        onWorker(() -> {
            AppsDb.getInstance().appDao().insert(app(FROZEN, false));
            AppsDb.getInstance().appDao().insert(app(RUNNING, true));
            return null;
        });
        List<DebloatObject> rows = onWorker(() -> StaticDataset.getDebloatObjectsWithInstalledInfo(mContext));
        mFrozen = find(rows, FROZEN);
        mRunning = find(rows, RUNNING);
        mAbsent = find(rows, ABSENT);
        assertTrue(mFrozen.isInstalled() && mFrozen.isFrozen());
        assertTrue(mRunning.isInstalled() && !mRunning.isFrozen());
        assertTrue(!mAbsent.isInstalled());
    }

    @After
    public void tearDown() throws Exception {
        onWorker(() -> {
            AppsDb.getInstance().appDao().deleteAll();
            return null;
        });
        mWorker.shutdownNow();
        StaticDataset.clearDebloatObjectsCache();
    }

    @Test
    public void aFrozenAppSaysSoOnItsRow() {
        Context themed = new ContextThemeWrapper(mContext, R.style.AppTheme_V2);
        View row = LayoutInflater.from(themed).inflate(R.layout.item_debloater, null, false);
        DebloaterRecyclerViewAdapter.ViewHolder holder = new DebloaterRecyclerViewAdapter.ViewHolder(row);
        String frozen = mContext.getString(R.string.frozen);

        assertEquals(View.GONE, holder.stateView.getVisibility());
        assertEquals(frozen, DebloaterRecyclerViewAdapter.showState(holder.stateView, mFrozen));
        assertEquals(View.VISIBLE, holder.stateView.getVisibility());
        assertEquals(frozen, holder.stateView.getText().toString());

        // A recycled row hides it again for an app that runs, or isn't installed
        assertNull(DebloaterRecyclerViewAdapter.showState(holder.stateView, mRunning));
        assertEquals(View.GONE, holder.stateView.getVisibility());
        DebloaterRecyclerViewAdapter.showState(holder.stateView, mFrozen);
        assertNull(DebloaterRecyclerViewAdapter.showState(holder.stateView, mAbsent));
        assertEquals(View.GONE, holder.stateView.getVisibility());
    }

    @Test
    public void theFreezeActionOffersOnlyWhatFits() {
        assertEquals(DebloaterActivity.FREEZE_CHOICE_UNFREEZE,
                DebloaterActivity.freezeChoice(Collections.singletonList(mFrozen)));
        assertEquals(DebloaterActivity.FREEZE_CHOICE_FREEZE,
                DebloaterActivity.freezeChoice(Collections.singletonList(mRunning)));
        assertEquals(DebloaterActivity.FREEZE_CHOICE_BOTH,
                DebloaterActivity.freezeChoice(Arrays.asList(mFrozen, mRunning)));
        // An app that isn't installed can be neither, so it doesn't change the choice
        assertEquals(DebloaterActivity.FREEZE_CHOICE_UNFREEZE,
                DebloaterActivity.freezeChoice(Arrays.asList(mFrozen, mAbsent)));
        assertEquals(DebloaterActivity.FREEZE_CHOICE_BOTH,
                DebloaterActivity.freezeChoice(Collections.singletonList(mAbsent)));

        assertEquals(R.string.unfreeze, DebloaterActivity.freezeActionTitle(DebloaterActivity.FREEZE_CHOICE_UNFREEZE));
        assertEquals(R.string.freeze, DebloaterActivity.freezeActionTitle(DebloaterActivity.FREEZE_CHOICE_FREEZE));
        assertEquals(R.string.freeze_unfreeze,
                DebloaterActivity.freezeActionTitle(DebloaterActivity.FREEZE_CHOICE_BOTH));
    }

    private <T> T onWorker(@NonNull Callable<T> work) throws Exception {
        return mWorker.submit(work).get();
    }

    @NonNull
    private static DebloatObject definition(@NonNull String packageName) {
        DebloatObject object = new DebloatObject();
        object.packageName = packageName;
        object.type = "oem";
        return object;
    }

    @NonNull
    private static App app(@NonNull String packageName, boolean enabled) {
        App app = new App();
        app.packageName = packageName;
        app.userId = 0;
        app.packageLabel = packageName;
        app.isInstalled = true;
        app.isEnabled = enabled;
        return app;
    }

    @NonNull
    private static DebloatObject find(@NonNull List<DebloatObject> rows, @NonNull String packageName) {
        for (DebloatObject row : rows) {
            if (packageName.equals(row.packageName)) {
                return row;
            }
        }
        throw new AssertionError(packageName + " isn't on the list");
    }
}
