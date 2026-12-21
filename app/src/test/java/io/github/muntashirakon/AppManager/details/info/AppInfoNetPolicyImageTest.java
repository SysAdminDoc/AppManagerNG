// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import io.github.muntashirakon.AppManager.db.entity.MutationImage;
import io.github.muntashirakon.AppManager.db.entity.OpHistory;
import io.github.muntashirakon.AppManager.history.ops.MutationJournal;
import io.github.muntashirakon.AppManager.history.ops.MutationRecorder;
import io.github.muntashirakon.AppManager.history.ops.MutationState;
import io.github.muntashirakon.AppManager.history.ops.OpHistoryItem;
import io.github.muntashirakon.AppManager.history.ops.OpHistoryManager;
import io.github.muntashirakon.AppManager.history.ops.SingleAppActionHistoryItem;

/** Saving a network policy in App Info stores the policy before and after, so it can be put back. */
@RunWith(RobolectricTestRunner.class)
public class AppInfoNetPolicyImageTest {
    private static final String PKG = "com.example.app";

    @Before
    @After
    public void clearHistory() throws Exception {
        runOnWorker(() -> {
            OpHistoryManager.clearAllHistory();
            return null;
        });
    }

    @Test
    public void aSavedPolicyAndARefusedOneBothLeaveAnImage() {
        Map<String, String> state = new HashMap<>();
        state.put(MutationState.KIND_NET_POLICY, "0");
        List<MutationImage> stored = new ArrayList<>();
        MutationRecorder recorder = new MutationRecorder("exec-1", "single:net_policy", "root",
                (kind, target, pkg, user) -> state.get(kind), stored::add);

        AppInfoFragment.setNetPolicyWithImage(recorder, PKG, 10, 1,
                () -> state.put(MutationState.KIND_NET_POLICY, "1"));
        assertThrows(SecurityException.class, () -> AppInfoFragment.setNetPolicyWithImage(recorder, PKG, 10, 4,
                () -> {
                    throw new SecurityException("refused");
                }));

        assertEquals(2, stored.size());
        MutationImage saved = stored.get(0);
        assertEquals(MutationState.KIND_NET_POLICY, saved.kind);
        assertEquals("", saved.target);
        assertEquals(PKG, saved.packageName);
        assertEquals(10, saved.userId);
        assertEquals("0", saved.beforeValue);
        assertEquals("1", saved.requestedValue);
        assertEquals("1", saved.postValue);
        assertEquals(MutationJournal.RESULT_APPLIED, saved.result);
        MutationImage refused = stored.get(1);
        assertEquals("1", refused.beforeValue);
        assertEquals("4", refused.requestedValue);
        assertEquals("1", refused.postValue);
        assertEquals(MutationJournal.RESULT_FAILED, refused.result);
    }

    @Test
    public void savingNetPolicyRecordsOperationHistoryForSuccessAndFailure() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        Map<String, String> state = new HashMap<>();
        state.put(MutationState.KIND_NET_POLICY, "0");
        List<MutationImage> stored = new ArrayList<>();
        MutationRecorder successRecorder = new MutationRecorder("exec-ok", "single:net_policy", "root",
                (kind, target, pkg, user) -> state.get(kind), stored::add);
        MutationRecorder failRecorder = new MutationRecorder("exec-fail", "single:net_policy", "root",
                (kind, target, pkg, user) -> state.get(kind), stored::add);

        List<OpHistory> rows = runOnWorker(() -> {
            AppInfoFragment.saveNetPolicyWithHistory(context, successRecorder, PKG, 10, 1,
                    () -> state.put(MutationState.KIND_NET_POLICY, "1"));
            assertThrows(SecurityException.class, () -> AppInfoFragment.saveNetPolicyWithHistory(
                    context, failRecorder, PKG, 10, 4, () -> {
                        throw new SecurityException("refused");
                    }));
            return OpHistoryManager.getAllHistoryItems();
        });
        assertEquals(2, rows.size());

        boolean sawSuccess = false;
        boolean sawFailure = false;
        for (OpHistory row : rows) {
            OpHistoryItem item = new OpHistoryItem(row);
            assertEquals(OpHistoryManager.HISTORY_TYPE_SINGLE_APP_ACTION, item.getType());
            JSONObject data = item.jsonData;
            assertEquals(SingleAppActionHistoryItem.ACTION_NET_POLICY, data.getString("action"));
            assertEquals(PKG, data.getString("package_name"));
            assertEquals(10, data.getInt("user_id"));
            if ("exec-ok".equals(item.getExecutionId())) {
                assertTrue(item.getStatus());
                assertEquals("1", data.getString("detail"));
                sawSuccess = true;
            } else if ("exec-fail".equals(item.getExecutionId())) {
                assertEquals(OpHistoryManager.STATUS_FAILURE, item.getStatusName());
                assertEquals("4", data.getString("detail"));
                sawFailure = true;
            }
        }
        assertTrue(sawSuccess);
        assertTrue(sawFailure);
    }

    private static <T> T runOnWorker(Callable<T> task) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<T> future = executor.submit(task);
            return future.get(30, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
    }
}
