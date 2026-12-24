// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.profiles.struct;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import io.github.muntashirakon.AppManager.backup.BackupFlags;
import io.github.muntashirakon.AppManager.batchops.BatchOpsManager;
import io.github.muntashirakon.AppManager.progress.ProgressHandler;
import io.github.muntashirakon.AppManager.types.UserPackagePair;

@RunWith(RobolectricTestRunner.class)
public class AppsBaseProfileBackupClearOrderTest {
    private static final AppsBaseProfile.PrivilegeCapabilities ALL_PRIVILEGES =
            new AppsBaseProfile.PrivilegeCapabilities(true, true, true, true, true, true, true);

    @Test
    public void stateOnRunsBackupBeforeClearDataWhenBothAreEnabled() {
        AppsProfile profile = profileWithBackupAndClearData();
        RecordingBatchOpsManager manager = new RecordingBatchOpsManager(
                new BatchOpsManager.Result(Collections.emptyList()));

        ProfileApplierResult result = profile.apply(
                Arrays.asList("com.example.a", "com.example.b"),
                Arrays.asList(0, 0),
                BaseProfile.STATE_ON,
                null,
                null,
                ALL_PRIVILEGES,
                manager);

        assertTrue(result.isSuccessful());
        assertEquals(Arrays.asList(BatchOpsManager.OP_BACKUP, BatchOpsManager.OP_CLEAR_DATA), manager.ops());
        assertEquals(Arrays.asList("com.example.a", "com.example.b"), manager.calls.get(0).packages);
        assertEquals(Arrays.asList("com.example.a", "com.example.b"), manager.calls.get(1).packages);
    }

    @Test
    public void stateOnSkipsClearingOnlyAppsWhoseBackupFailedPerUser() {
        AppsProfile profile = profileWithBackupAndClearData();
        RecordingBatchOpsManager manager = new RecordingBatchOpsManager(
                new BatchOpsManager.Result(Collections.singletonList(new UserPackagePair("com.example.a", 10))));

        ProfileApplierResult result = profile.apply(
                Arrays.asList("com.example.a", "com.example.a", "com.example.b"),
                Arrays.asList(0, 10, 0),
                BaseProfile.STATE_ON,
                null,
                null,
                ALL_PRIVILEGES,
                manager);

        assertFalse(result.isSuccessful());
        assertEquals(Arrays.asList(BatchOpsManager.OP_BACKUP, BatchOpsManager.OP_CLEAR_DATA), manager.ops());
        BatchOpsManager.BatchOpsInfo clearCall = manager.calls.get(1);
        assertEquals(Arrays.asList("com.example.a", "com.example.b"), clearCall.packages);
        assertEquals(Arrays.asList(0, 0), clearCall.users);
    }

    @Test
    public void stateOnSkipsClearDataCompletelyWhenBackupFailsWithoutPerPackageAttribution() {
        AppsProfile profile = profileWithBackupAndClearData();
        RecordingBatchOpsManager manager = new RecordingBatchOpsManager(
                new BatchOpsManager.Result(Collections.emptyList(), false));

        ProfileApplierResult result = profile.apply(
                Arrays.asList("com.example.a", "com.example.b"),
                Arrays.asList(0, 0),
                BaseProfile.STATE_ON,
                null,
                null,
                ALL_PRIVILEGES,
                manager);

        assertFalse(result.isSuccessful());
        assertEquals(Collections.singletonList(BatchOpsManager.OP_BACKUP), manager.ops());
    }

    @Test
    public void stateOnSkipsClearDataWhenEveryAppBackupFails() {
        AppsProfile profile = profileWithBackupAndClearData();
        RecordingBatchOpsManager manager = new RecordingBatchOpsManager(
                new BatchOpsManager.Result(Arrays.asList(
                        new UserPackagePair("com.example.a", 0),
                        new UserPackagePair("com.example.b", 0))));

        ProfileApplierResult result = profile.apply(
                Arrays.asList("com.example.a", "com.example.b"),
                Arrays.asList(0, 0),
                BaseProfile.STATE_ON,
                null,
                null,
                ALL_PRIVILEGES,
                manager);

        assertFalse(result.isSuccessful());
        assertEquals(Collections.singletonList(BatchOpsManager.OP_BACKUP), manager.ops());
    }

    @Test
    public void stateOffStillClearsDataBeforeRestore() {
        AppsProfile profile = profileWithBackupAndClearData();
        RecordingBatchOpsManager manager = new RecordingBatchOpsManager(
                new BatchOpsManager.Result(Collections.emptyList()));

        ProfileApplierResult result = profile.apply(
                Collections.singletonList("com.example.a"),
                Collections.singletonList(0),
                BaseProfile.STATE_OFF,
                null,
                null,
                ALL_PRIVILEGES,
                manager);

        assertTrue(result.isSuccessful());
        assertEquals(Arrays.asList(BatchOpsManager.OP_CLEAR_DATA, BatchOpsManager.OP_RESTORE_BACKUP), manager.ops());
    }

    @NonNull
    private static AppsProfile profileWithBackupAndClearData() {
        AppsProfile profile = new AppsProfile("p1", "Backup and Clear");
        profile.clearData = true;
        AppsBaseProfile.BackupInfo backupInfo = new AppsBaseProfile.BackupInfo();
        backupInfo.flags = BackupFlags.BACKUP_INT_DATA;
        profile.backupData = backupInfo;
        return profile;
    }

    private static final class RecordingBatchOpsManager extends BatchOpsManager {
        final List<BatchOpsInfo> calls = new ArrayList<>();
        private final Result mBackupResult;

        RecordingBatchOpsManager(@NonNull Result backupResult) {
            super(null);
            mBackupResult = backupResult;
        }

        @NonNull
        @Override
        public Result performOp(@NonNull BatchOpsInfo info, @Nullable ProgressHandler progressHandler) {
            calls.add(info);
            if (info.op == OP_BACKUP) {
                return mBackupResult;
            }
            return new Result(Collections.emptyList());
        }

        @Override
        public void conclude() {
            // No-op in test double
        }

        @NonNull
        List<Integer> ops() {
            List<Integer> ops = new ArrayList<>(calls.size());
            for (BatchOpsInfo call : calls) {
                ops.add(call.op);
            }
            return ops;
        }
    }
}
