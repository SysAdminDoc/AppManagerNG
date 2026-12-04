// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.os.Parcel;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Collections;

import io.github.muntashirakon.AppManager.batchops.BatchOpsManager;
import io.github.muntashirakon.AppManager.batchops.BatchOpsService;
import io.github.muntashirakon.AppManager.batchops.BatchQueueItem;
import io.github.muntashirakon.AppManager.batchops.SystemUninstallFallback;
import io.github.muntashirakon.AppManager.batchops.struct.BatchSafetyOptions;
import io.github.muntashirakon.AppManager.batchops.struct.BatchUninstallOptions;
import io.github.muntashirakon.AppManager.batchops.struct.IBatchOpOptions;

/**
 * App Info's trash button called the installer itself while the main list went through the batch operation service,
 * so only the main list's uninstall was checked, privileged the same way and written to Operation History (#81). App
 * Info now queues the same operation, keeping its "keep data" box, and a failure offers Android's uninstaller.
 */
@RunWith(RobolectricTestRunner.class)
public class AppInfoUninstallTest {
    private static final String PKG = "com.example.notes";

    @Test
    public void theTrashButtonQueuesTheMainListsUninstall() {
        BatchQueueItem item = AppInfoFragment.buildUninstallQueueItem(PKG, 10, true);

        assertEquals(BatchOpsManager.OP_UNINSTALL, item.getOp());
        assertEquals(Collections.singletonList(PKG), item.getPackages());
        assertEquals(Collections.singletonList(10), item.getUsers());
        BatchUninstallOptions options = (BatchUninstallOptions) item.getOptions();
        assertTrue("the keep data box", options.isKeepData());
        // Confirmed on the app's own page, as before; the guard is for apps riding along in a selection
        assertTrue(options.isAllowCriticalPackages());
        assertFalse(((BatchUninstallOptions) AppInfoFragment.buildUninstallQueueItem(PKG, 0, false)
                .getOptions()).isKeepData());
    }

    @Test
    public void theOptionsSurviveTheTripToTheServiceAndHistory() throws Exception {
        BatchUninstallOptions options = new BatchUninstallOptions(true, true);

        Parcel parcel = Parcel.obtain();
        try {
            parcel.writeParcelable(options, 0);
            parcel.setDataPosition(0);
            BatchUninstallOptions read = parcel.readParcelable(BatchUninstallOptions.class.getClassLoader());
            assertTrue(read.isKeepData());
            assertTrue(read.isAllowCriticalPackages());
        } finally {
            parcel.recycle();
        }

        JSONObject json = options.serializeToJson();
        IBatchOpOptions restored = IBatchOpOptions.DESERIALIZER.deserialize(new JSONObject(json.toString()));
        assertTrue(restored instanceof BatchUninstallOptions);
        assertTrue(((BatchUninstallOptions) restored).isKeepData());
        // The critical-package guard reads it like any other safety option
        assertTrue(((BatchSafetyOptions) restored).isAllowCriticalPackages());
    }

    @Test
    public void theScreenReadsOnlyItsOwnAppsResult() {
        assertTrue(AppInfoFragment.readUninstallResult(result(BatchOpsManager.OP_UNINSTALL, PKG, false), PKG));
        assertFalse(AppInfoFragment.readUninstallResult(result(BatchOpsManager.OP_UNINSTALL, PKG, true), PKG));
        assertNull(AppInfoFragment.readUninstallResult(result(BatchOpsManager.OP_UNINSTALL, "com.other", true), PKG));
        assertNull(AppInfoFragment.readUninstallResult(result(BatchOpsManager.OP_FREEZE, PKG, true), PKG));
    }

    @Test
    public void aFailedUninstallOffersAndroidsUninstaller() {
        assertTrue(SystemUninstallFallback.isOffered(BatchOpsManager.OP_UNINSTALL, 1));
        assertFalse(SystemUninstallFallback.isOffered(BatchOpsManager.OP_UNINSTALL, 0));
        assertFalse(SystemUninstallFallback.isOffered(BatchOpsManager.OP_FREEZE, 3));

        Intent intent = SystemUninstallFallback.getIntent(PKG);
        assertEquals(Intent.ACTION_DELETE, intent.getAction());
        assertEquals("package:" + PKG, intent.getDataString());
        assertNull("Android picks its own uninstaller", intent.getComponent());
    }

    private static Intent result(int op, String pkg, boolean failed) {
        Intent intent = new Intent(BatchOpsService.ACTION_BATCH_OPS_COMPLETED);
        intent.putExtra(BatchOpsService.EXTRA_OP, op);
        intent.putExtra(BatchOpsService.EXTRA_OP_PKG, new String[]{pkg});
        ArrayList<String> failedPackages = new ArrayList<>();
        if (failed) {
            failedPackages.add(pkg);
        }
        intent.putStringArrayListExtra(BatchOpsService.EXTRA_FAILED_PKG, failedPackages);
        return intent;
    }
}
