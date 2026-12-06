// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.main;

import static org.junit.Assert.assertEquals;

import android.content.BroadcastReceiver;
import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.google.android.material.progressindicator.LinearProgressIndicator;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.batchops.BatchOpsManager;
import io.github.muntashirakon.AppManager.batchops.BatchOpsService;
import io.github.muntashirakon.AppManager.batchops.BatchQueueItem;

/**
 * Sending a batch off (Save APK of 72 apps, on an S22) put "Loading apps" in the main list's status line, and it stayed
 * there with the rows long listed. A batch that changes no app doesn't reload the list, and its end only hid the
 * spinner, or went unheard when it came while the screen was in the background.
 */
@RunWith(RobolectricTestRunner.class)
public class MainBatchStatusTest {
    private MainActivity mActivity;
    private TextView mStatus;

    @Before
    public void setUp() throws Exception {
        mActivity = Robolectric.buildActivity(MainActivity.class).get();
        mActivity.setTheme(R.style.AppTheme_V2);
        mActivity.viewModel = new MainViewModel(mActivity.getApplication());
        ApplicationItem item = new ApplicationItem();
        item.packageName = "com.example.app";
        item.label = "Example";
        item.uid = 10123;
        item.userIds = new int[]{0};
        item.isUser = true;
        applicationItems(mActivity.viewModel).add(item);
        MainRecyclerAdapter adapter = new MainRecyclerAdapter(mActivity);
        adapter.setDefaultList(Collections.singletonList(item));
        set("mAdapter", adapter);
        mStatus = new TextView(mActivity);
        set("mListStatusView", mStatus);
        set("mEmptyState", new View(mActivity));
        set("mProgressIndicator", new LinearProgressIndicator(mActivity));
    }

    @Test
    public void theStatusLineComesBackWhenABatchEnds() throws Exception {
        dispatch();
        assertEquals(loading(), status());

        batchEnded();

        assertEquals(allApps(), status());
    }

    @Test
    public void aBatchThatEndedWhileTheScreenWasAwayIsSettledOnResume() throws Exception {
        // Only a batch sent off from here is settled. The list's own first load ends on its own.
        mActivity.showProgressIndicator(true);
        settleIfFinished();
        assertEquals(loading(), status());

        dispatch();
        AtomicBoolean working = serviceWorking();
        working.set(true);
        try {
            settleIfFinished();
            assertEquals("Still at work: its end is broadcast to the resumed screen", loading(), status());
        } finally {
            working.set(false);
        }

        // It ended while the screen was paused, so the broadcast went unheard
        settleIfFinished();

        assertEquals(allApps(), status());
    }

    @Test
    public void aBatchEndingWhileTheListLoadsLeavesTheLoadingLine() throws Exception {
        dispatch();
        set("mLastApplicationListLoadStatus", MainViewModel.AppListLoadStatus.loading(1));

        batchEnded();

        assertEquals("The load's end puts the status back", loading(), status());
    }

    private void dispatch() throws Exception {
        ArrayList<String> packages = new ArrayList<>(Collections.singletonList("com.example.app"));
        ArrayList<Integer> users = new ArrayList<>(Collections.singletonList(0));
        Method dispatch = MainActivity.class.getDeclaredMethod("dispatchBatchService", BatchQueueItem.class);
        dispatch.setAccessible(true);
        dispatch.invoke(mActivity, BatchQueueItem.getBatchOpQueue(BatchOpsManager.OP_BACKUP_APK, packages, users,
                null));
    }

    private void batchEnded() throws Exception {
        Field field = MainActivity.class.getDeclaredField("mBatchOpsBroadCastReceiver");
        field.setAccessible(true);
        ((BroadcastReceiver) field.get(mActivity)).onReceive(mActivity,
                new Intent(BatchOpsService.ACTION_BATCH_OPS_COMPLETED));
    }

    /** What the screen does on resume. */
    private void settleIfFinished() throws Exception {
        Method method = MainActivity.class.getDeclaredMethod("settleBatchOpsIfFinished");
        method.setAccessible(true);
        method.invoke(mActivity);
    }

    @NonNull
    private static AtomicBoolean serviceWorking() throws Exception {
        Field field = BatchOpsService.class.getDeclaredField("sServiceWorking");
        field.setAccessible(true);
        return (AtomicBoolean) field.get(null);
    }

    @SuppressWarnings("unchecked")
    @NonNull
    private static List<ApplicationItem> applicationItems(@NonNull MainViewModel viewModel) throws Exception {
        Field field = MainViewModel.class.getDeclaredField("mApplicationItems");
        field.setAccessible(true);
        return (List<ApplicationItem>) field.get(viewModel);
    }

    private void set(@NonNull String name, @NonNull Object value) throws Exception {
        Field field = MainActivity.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(mActivity, value);
    }

    @NonNull
    private String status() {
        return mStatus.getText().toString();
    }

    @NonNull
    private String loading() {
        return mActivity.getString(R.string.main_status_loading);
    }

    @NonNull
    private String allApps() {
        return mActivity.getResources().getQuantityString(R.plurals.main_status_all_apps, 1, 1);
    }
}
