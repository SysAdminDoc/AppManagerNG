// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.history.ops;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;

import io.github.muntashirakon.AppManager.batchops.BatchOpsManager;
import io.github.muntashirakon.AppManager.batchops.BatchQueueItem;
import io.github.muntashirakon.AppManager.db.entity.OpHistory;
import io.github.muntashirakon.AppManager.servermanager.LocalServer;
import io.github.muntashirakon.AppManager.settings.Ops;
import io.github.muntashirakon.AppManager.settings.PrivilegeModeDoctor;
import io.github.muntashirakon.AppManager.utils.AppPref;

/**
 * No-root mode runs no privileged server, so a refused connection to it says nothing about an
 * operation and must not show up as its "LocalServer bootstrap signature" (#79).
 */
@RunWith(RobolectricTestRunner.class)
public class NoRootBootstrapSignatureTest {
    private static final String NO_ROOT_FAILURE = "LocalServer bootstrap failed: Acme/raptor/raptor "
            + "(sdk=34, id=UP1A.231005.007, mode=no-root, uid=10244, appUid=10244) "
            + "IOException: Could not create session (caused by ConnectException: failed to connect "
            + "to /127.0.0.1 (port 62001): connect failed: ECONNREFUSED (Connection refused))";
    private static final String ROOT_FAILURE = "LocalServer bootstrap failed: Acme/raptor/raptor "
            + "(sdk=34, id=UP1A.231005.007, mode=root, uid=10244, appUid=10244) "
            + "IOException: Could not create session";

    private String mSavedMode;

    @Before
    public void setUp() {
        mSavedMode = Ops.getMode();
    }

    @After
    public void tearDown() {
        Ops.setMode(mSavedMode);
        AppPref.set(AppPref.PrefKey.PREF_LAST_LOCAL_SERVER_BOOTSTRAP_SIGNATURE_STR, "");
    }

    @Test
    public void noRootOperationDoesNotCarryABootstrapSignature() throws Exception {
        Ops.setMode(Ops.MODE_NO_ROOT);
        LocalServer.rememberBootstrapSignature(NO_ROOT_FAILURE);

        OpHistoryItem history = historyFor(batchMetadata());

        assertNull(history.getBootstrapSignature());
        assertFalse(history.getDetailMessage(RuntimeEnvironment.getApplication()).contains("ECONNREFUSED"));
    }

    @Test
    public void privilegedOperationStillCarriesItsBootstrapSignature() throws Exception {
        Ops.setMode(Ops.MODE_ROOT);
        LocalServer.rememberBootstrapSignature(ROOT_FAILURE);

        OpHistoryItem history = historyFor(batchMetadata());

        assertEquals(ROOT_FAILURE, history.getBootstrapSignature());
        assertTrue(history.getDetailMessage(RuntimeEnvironment.getApplication()).contains("mode=root"));
    }

    @Test
    public void entryRecordedInNoRootModeHidesTheRefusedConnection() throws Exception {
        // Entries saved before the fix carry the no-root failure. Showing it still misleads.
        Ops.setMode(Ops.MODE_ROOT);
        OperationJournalMetadata stored = OperationJournalMetadata.fromJson(new JSONObject()
                .put("schema_version", 1)
                .put("mode_label", "No root")
                .put("bootstrap_signature", NO_ROOT_FAILURE)
                .toString());

        OpHistoryItem history = historyFor(stored);

        assertNull(history.getBootstrapSignature());
        assertFalse(history.getDetailMessage(RuntimeEnvironment.getApplication()).contains("ECONNREFUSED"));
        assertFalse(history.getExportJson(RuntimeEnvironment.getApplication()).toString().contains("ECONNREFUSED"));
    }

    @Test
    public void refusedConnectionInNoRootModeIsNotRememberedAsABootstrapFailure() throws Exception {
        Ops.setMode(Ops.MODE_NO_ROOT);
        LocalServer.rememberBootstrapSignature("");
        Method log = LocalServer.class.getDeclaredMethod("logBootstrapFailureSignature", Exception.class);
        log.setAccessible(true);

        log.invoke(null, new IOException("Could not create session"));

        assertEquals("", LocalServer.getLastBootstrapSignature());
    }

    @Test
    public void refusedConnectionInRootModeIsStillRemembered() throws Exception {
        Ops.setMode(Ops.MODE_ROOT);
        LocalServer.rememberBootstrapSignature("");
        Method log = LocalServer.class.getDeclaredMethod("logBootstrapFailureSignature", Exception.class);
        log.setAccessible(true);

        log.invoke(null, new IOException("Could not create session"));

        assertTrue(LocalServer.getLastBootstrapSignature().contains("mode=root"));
    }

    @Test(timeout = 60_000)
    public void modeDoctorSkipsTheLocalServerProbeInNoRootMode() throws Exception {
        Ops.setMode(Ops.MODE_NO_ROOT);
        Method probe = PrivilegeModeDoctor.class.getDeclaredMethod("probeLocalServer");
        probe.setAccessible(true);

        Object result = probe.invoke(null);

        Field status = result.getClass().getDeclaredField("status");
        status.setAccessible(true);
        assertEquals("SKIP", status.get(result));
        assertEquals("", LocalServer.getLastBootstrapSignature());
    }

    private static OperationJournalMetadata batchMetadata() {
        Context context = RuntimeEnvironment.getApplication();
        ArrayList<String> packages = new ArrayList<>();
        packages.add("com.example.app");
        BatchQueueItem item = BatchQueueItem.getBatchOpQueue(BatchOpsManager.OP_UNINSTALL, packages, null, null);
        return OperationJournalMetadata.forBatchOperation(context, item,
                new BatchOpsManager.Result(Collections.emptyList()));
    }

    private static OpHistoryItem historyFor(OperationJournalMetadata metadata) throws Exception {
        OpHistory row = new OpHistory();
        row.id = 7L;
        row.type = OpHistoryManager.HISTORY_TYPE_BATCH_OPS;
        row.execTime = 1_700_000_000_000L;
        row.status = OpHistoryManager.STATUS_SUCCESS;
        row.serializedData = new JSONObject().put("op", BatchOpsManager.OP_UNINSTALL).toString();
        row.serializedExtra = metadata.serializeToJson().toString();
        return new OpHistoryItem(row);
    }
}
