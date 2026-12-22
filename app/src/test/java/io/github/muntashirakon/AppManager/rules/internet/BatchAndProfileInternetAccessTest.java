// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.rules.internet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.batchops.BatchOpsManager;
import io.github.muntashirakon.AppManager.batchops.BatchQueueItem;
import io.github.muntashirakon.AppManager.history.ops.OperationJournalMetadata;
import io.github.muntashirakon.AppManager.profiles.ProfileQueueItem;
import io.github.muntashirakon.AppManager.profiles.struct.AppsProfile;
import io.github.muntashirakon.AppManager.profiles.struct.BaseProfile;
import io.github.muntashirakon.AppManager.profiles.struct.ProfileApplierResult;
import io.github.muntashirakon.AppManager.rules.RulesStorageManager;
import io.github.muntashirakon.AppManager.rules.struct.InternetRule;
import io.github.muntashirakon.AppManager.utils.ContextUtils;
import io.github.muntashirakon.io.Path;

@RunWith(RobolectricTestRunner.class)
public class BatchAndProfileInternetAccessTest {
    private static final String APP_A = "com.example.batchnet.a";
    private static final String APP_B = "com.example.batchnet.b";
    private static final String APP_MISSING = "com.example.batchnet.missing";
    private static final int UID_A = 10401;
    private static final int UID_B = 10402;

    private Context mContext;
    private FakeFirewall mFirewall;
    private Map<String, Integer> mUids;

    @Before
    public void setUp() {
        mContext = RuntimeEnvironment.getApplication();
        mFirewall = new FakeFirewall();
        mUids = new HashMap<>();
        mUids.put(key(APP_A, 0), UID_A);
        mUids.put(key(APP_B, 0), UID_B);
        InternetAccess.setFirewallForTesting(mFirewall);
        InternetAccess.setUidResolverForTesting((pkg, userId) -> {
            Integer uid = mUids.get(key(pkg, userId));
            return uid != null ? uid : InternetRule.NO_UID;
        });
        InternetAccess.setBootCountProviderForTesting(ctx -> 10);
        clearRules();
    }

    @After
    public void tearDown() {
        clearRules();
        InternetAccess.setFirewallForTesting(null);
        InternetAccess.setUidResolverForTesting(null);
        InternetAccess.setBootCountProviderForTesting(null);
    }

    @Test
    public void batchBlockAndAllowInForceUpdatesFirewallAndSucceeds() {
        BatchOpsManager manager = new BatchOpsManager(null);
        BatchOpsManager.BatchOpsInfo blockInfo = BatchOpsManager.BatchOpsInfo.getInstance(
                BatchOpsManager.OP_BLOCK_INTERNET,
                Arrays.asList(APP_A, APP_B),
                Arrays.asList(0, 0),
                null);

        BatchOpsManager.Result blockResult = manager.performOp(blockInfo, null);
        assertTrue(blockResult.isSuccessful());
        assertTrue(blockResult.getFailedPackages().isEmpty());
        assertTrue(blockResult.getWarnings().isEmpty());
        assertTrue(mFirewall.isDenied(UID_A));
        assertTrue(mFirewall.isDenied(UID_B));

        BatchOpsManager.BatchOpsInfo allowInfo = BatchOpsManager.BatchOpsInfo.getInstance(
                BatchOpsManager.OP_ALLOW_INTERNET,
                Arrays.asList(APP_A, APP_B),
                Arrays.asList(0, 0),
                null);

        BatchOpsManager.Result allowResult = manager.performOp(allowInfo, null);
        assertTrue(allowResult.isSuccessful());
        assertTrue(allowResult.getFailedPackages().isEmpty());
        assertTrue(allowResult.getWarnings().isEmpty());
        assertFalse(mFirewall.isDenied(UID_A));
        assertFalse(mFirewall.isDenied(UID_B));
    }

    @Test
    public void batchBlockReportsSavedButNotInForceAppsWithReason() {
        mFirewall.unavailable = new InternetFirewall.Unavailable(
                InternetFirewall.Unavailable.NO_PRIVILEGED_MODE, null);
        BatchOpsManager manager = new BatchOpsManager(null);
        BatchOpsManager.BatchOpsInfo blockInfo = BatchOpsManager.BatchOpsInfo.getInstance(
                BatchOpsManager.OP_BLOCK_INTERNET,
                Arrays.asList(APP_A, APP_B),
                Arrays.asList(0, 0),
                null);

        BatchOpsManager.Result result = manager.performOp(blockInfo, null);
        assertFalse("Saved-but-not-in-force batch must report non-success", result.isSuccessful());
        assertEquals(Arrays.asList(APP_A, APP_B), result.getFailedPackages());
        assertEquals(2, result.getWarnings().size());
        String expectedReason = mContext.getString(R.string.internet_access_reason_no_privileged_mode);
        assertTrue(result.getWarnings().get(0).contains(APP_A));
        assertTrue(result.getWarnings().get(0).contains(expectedReason));
        assertTrue(result.getWarnings().get(1).contains(APP_B));
        assertTrue(result.getWarnings().get(1).contains(expectedReason));

        // Rules must still be saved on disk so they take effect once privileged mode is active.
        assertTrue(InternetAccess.apply(APP_A, 0).saved);
        assertTrue(InternetAccess.apply(APP_B, 0).saved);

        // Journal metadata must carry the per-app warnings.
        BatchQueueItem queueItem = BatchQueueItem.getBatchOpQueue(
                BatchOpsManager.OP_BLOCK_INTERNET,
                new ArrayList<>(Arrays.asList(APP_A, APP_B)),
                new ArrayList<>(Arrays.asList(0, 0)),
                null);
        OperationJournalMetadata metadata = OperationJournalMetadata.forBatchOperation(mContext, queueItem, result);
        assertEquals(2, metadata.getWarnings().size());
    }

    @Test
    public void batchBlockReportsOnlyUnenforcedAppInMixedBatch() {
        BatchOpsManager manager = new BatchOpsManager(null);
        BatchOpsManager.BatchOpsInfo blockInfo = BatchOpsManager.BatchOpsInfo.getInstance(
                BatchOpsManager.OP_BLOCK_INTERNET,
                Arrays.asList(APP_A, APP_MISSING),
                Arrays.asList(0, 0),
                null);

        BatchOpsManager.Result result = manager.performOp(blockInfo, null);
        assertFalse(result.isSuccessful());
        assertEquals(Collections.singletonList(APP_MISSING), result.getFailedPackages());
        assertEquals(1, result.getWarnings().size());
        assertTrue(result.getWarnings().get(0).contains(APP_MISSING));
        assertTrue(result.getWarnings().get(0).contains(
                mContext.getString(R.string.internet_access_waiting_for_install)));
        assertTrue("Installed app must still be blocked in firewall", mFirewall.isDenied(UID_A));
        assertTrue("Missing app rule must be saved for future install", InternetAccess.apply(APP_MISSING, 0).saved);
    }

    @Test
    public void profileBlocksAndAllowsInternetAndReportsSavedButNotInForce() throws Exception {
        AppsProfile profile = (AppsProfile) BaseProfile.newProfile("Net Profile", BaseProfile.PROFILE_TYPE_APPS, null);
        profile.packages = new String[]{APP_A, APP_B};
        profile.users = new int[]{0};
        profile.blockInternet = true;

        // Round-trip JSON serialization must preserve blockInternet.
        JSONObject json = profile.serializeToJson();
        AppsProfile roundTripped = (AppsProfile) BaseProfile.DESERIALIZER.deserialize(json);
        assertTrue(roundTripped.blockInternet);

        // Enforce ON -> blocks both apps.
        ProfileApplierResult onResult = roundTripped.apply(BaseProfile.STATE_ON, null, null);
        assertTrue(onResult.isSuccessful());
        assertTrue(onResult.getWarnings().isEmpty());
        assertTrue(mFirewall.isDenied(UID_A));
        assertTrue(mFirewall.isDenied(UID_B));

        // Enforce OFF -> allows both apps.
        ProfileApplierResult offResult = roundTripped.apply(BaseProfile.STATE_OFF, null, null);
        assertTrue(offResult.isSuccessful());
        assertTrue(offResult.getWarnings().isEmpty());
        assertFalse(mFirewall.isDenied(UID_A));
        assertFalse(mFirewall.isDenied(UID_B));

        // Unavailable firewall -> rules saved, result reports both apps with reason, journal preserves warnings.
        mFirewall.unavailable = new InternetFirewall.Unavailable(
                InternetFirewall.Unavailable.NO_PERMISSION, null);
        ProfileApplierResult savedOnly = roundTripped.apply(BaseProfile.STATE_ON, null, null);
        assertFalse(savedOnly.isSuccessful());
        assertTrue(savedOnly.getFailedPackages().contains(APP_A));
        assertTrue(savedOnly.getFailedPackages().contains(APP_B));
        assertEquals(2, savedOnly.getWarnings().size());
        String expectedReason = mContext.getString(R.string.internet_access_reason_no_permission);
        assertTrue(savedOnly.getWarnings().get(0).contains(expectedReason));

        ProfileQueueItem pq = ProfileQueueItem.fromProfile(roundTripped, BaseProfile.STATE_ON);
        OperationJournalMetadata profileMeta = OperationJournalMetadata.forProfile(
                mContext, pq, false, false, savedOnly, null);
        assertEquals(2, profileMeta.getWarnings().size());
    }

    private void clearRules() {
        Context ctx = ContextUtils.getContext();
        for (String pkg : Arrays.asList(APP_A, APP_B, APP_MISSING)) {
            Path rulesFile = RulesStorageManager.getConfDir(ctx).findFileOrNull(pkg + ".tsv");
            if (rulesFile != null) {
                rulesFile.delete();
            }
        }
        new File(ctx.getFilesDir(), InternetAccess.RULES_MARKER).delete();
        new File(ctx.getFilesDir(), InternetAccess.PENDING_LIFT_FILE).delete();
    }

    private static String key(@NonNull String pkg, int userId) {
        return pkg + ":" + userId;
    }

    private static final class FakeFirewall implements InternetFirewall {
        final Set<Integer> denied = new HashSet<>();
        @Nullable
        Unavailable unavailable;

        @Nullable
        @Override
        public Unavailable check() {
            return unavailable;
        }

        @Override
        public boolean isDenied(int uid) {
            return denied.contains(uid);
        }

        @Override
        public void setDenied(int uid, boolean deny) {
            if (deny) {
                denied.add(uid);
            } else {
                denied.remove(uid);
            }
        }
    }
}
