// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.debloat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Intent;
import android.os.RemoteException;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.batchops.BatchOpsManager;
import io.github.muntashirakon.AppManager.batchops.BatchOpsResultsActivity;
import io.github.muntashirakon.AppManager.batchops.BatchOpsService;
import io.github.muntashirakon.AppManager.batchops.BatchQueueItem;
import io.github.muntashirakon.AppManager.batchops.struct.BatchFreezeOptions;
import io.github.muntashirakon.AppManager.intercept.IntentCompat;
import io.github.muntashirakon.AppManager.runner.Runner;
import io.github.muntashirakon.AppManager.settings.Ops;
import io.github.muntashirakon.AppManager.types.UserPackagePair;
import io.github.muntashirakon.AppManager.utils.FreezeUtils;

@RunWith(RobolectricTestRunner.class)
public class RootlessDebloatFallbackTest {

    private Application mApp;

    @Before
    public void setUp() {
        mApp = ApplicationProvider.getApplicationContext();
        Ops.setAuthenticated(mApp, true);
        RootlessDebloat.resetTestingHooks();
    }

    @After
    public void tearDown() {
        RootlessDebloat.resetTestingHooks();
        Ops.setAuthenticated(mApp, false);
    }

    @Test
    public void api37ShellRefusalOfSystemAppUninstallRecordsFailureAndOffersFreezeFallback() {
        UserPackagePair systemApp = new UserPackagePair("com.android.bloatware", 0);
        RootlessDebloat.setTestingHooks(
                command -> new Runner.Result(
                        Collections.singletonList("Failure [DELETE_FAILED_INTERNAL_ERROR]"),
                        Collections.emptyList(),
                        1),
                (pkg, userId) -> "com.android.bloatware".equals(pkg),
                37,
                true);

        BatchOpsManager manager = new BatchOpsManager();
        BatchOpsManager.Result result = manager.performOp(
                BatchOpsManager.BatchOpsInfo.fromUserPackagePair(
                        BatchOpsManager.OP_UNINSTALL,
                        Collections.singletonList(systemApp),
                        null),
                null);

        assertFalse("Refused uninstall must never count as a successful removal", result.isSuccessful());
        assertEquals(Collections.singletonList("com.android.bloatware"), result.getFailedPackages());
        assertTrue("Refused system app on API 37 shell must offer freeze fallback",
                result.hasFreezeFallbackTargets());
        assertEquals(Collections.singletonList("com.android.bloatware"), result.getFreezeFallbackPackages());
        assertEquals(Collections.singletonList(0), result.getFreezeFallbackUsers());
        assertFalse("Refusal warning must be recorded", result.getWarnings().isEmpty());
    }

    @Test
    public void api37StderrSecurityExceptionRefusalAlsoTriggersFreezeFallback() {
        UserPackagePair systemApp = new UserPackagePair("com.oem.preinstalled", 0);
        RootlessDebloat.UninstallOutcome outcome = RootlessDebloat.uninstallForUserDetailed(
                systemApp, false, 37, true,
                command -> new Runner.Result(
                        Collections.emptyList(),
                        Collections.singletonList(
                                "Exception occurred while executing 'uninstall': java.lang.SecurityException: Shell cannot uninstall system package"),
                        255),
                (pkg, userId) -> true);

        assertFalse(outcome.success);
        assertTrue("Stderr SecurityException on API 37 shell must classify as platform refusal",
                outcome.refusedByPlatform);
    }

    @Test
    public void api36AndBelowBehaveAsTodayWithoutFreezeFallback() {
        UserPackagePair systemApp = new UserPackagePair("com.android.bloatware", 0);
        RootlessDebloat.setTestingHooks(
                command -> new Runner.Result(
                        Collections.singletonList("Failure [DELETE_FAILED_INTERNAL_ERROR]"),
                        Collections.emptyList(),
                        1),
                (pkg, userId) -> true,
                36,
                true);

        BatchOpsManager manager = new BatchOpsManager();
        BatchOpsManager.Result result = manager.performOp(
                BatchOpsManager.BatchOpsInfo.fromUserPackagePair(
                        BatchOpsManager.OP_UNINSTALL,
                        Collections.singletonList(systemApp),
                        null),
                null);

        assertFalse(result.isSuccessful());
        assertEquals(Collections.singletonList("com.android.bloatware"), result.getFailedPackages());
        assertFalse("API 36 and below must not trigger API 37 freeze fallback",
                result.hasFreezeFallbackTargets());
    }

    @Test
    public void notInstalledAndNonSystemAndRootModeDoNotTriggerPlatformRefusal() {
        assertFalse("not installed for user is not a platform refusal",
                RootlessDebloat.isSystemUninstallRefusedByPlatform(
                        37, true, true, "Failure [not installed for 0]"));
        assertFalse("Non-system app failure is not a system-app refusal",
                RootlessDebloat.isSystemUninstallRefusedByPlatform(
                        37, false, true, "Failure [DELETE_FAILED_INTERNAL_ERROR]"));
        assertFalse("Root mode must not classify as shell refusal",
                RootlessDebloat.isSystemUninstallRefusedByPlatform(
                        37, true, false, "Failure [DELETE_FAILED_INTERNAL_ERROR]"));
    }

    @Test
    public void api37DisableRefusalFallsBackToSuspendAndReportsActualAction() throws RemoteException {
        List<Integer> attemptedMethods = new ArrayList<>();
        int actualMethod = RootlessDebloat.freezeWithDisableToSuspendFallback(
                "com.oem.protected", 0, FreezeUtils.FREEZE_DISABLE, 37, true,
                (pkg, userId, method) -> {
                    attemptedMethods.add(method);
                    if (method == FreezeUtils.FREEZE_DISABLE) {
                        throw new SecurityException("Shell cannot disable protected system app on Android 17");
                    }
                });

        assertEquals(Arrays.asList(FreezeUtils.FREEZE_DISABLE, FreezeUtils.FREEZE_SUSPEND), attemptedMethods);
        assertEquals("Actual action must report FREEZE_SUSPEND when Disable was refused",
                FreezeUtils.FREEZE_SUSPEND, actualMethod);
    }

    @Test
    public void resultsActivityOffersFreezeActionForRefusedAppsAndDispatchesFreezeBatch() {
        ArrayList<String> failedPkgs = new ArrayList<>(Collections.singletonList("com.android.bloatware"));
        ArrayList<Integer> failedUsers = new ArrayList<>(Collections.singletonList(0));
        BatchQueueItem failedItem = BatchQueueItem.getBatchOpQueue(
                BatchOpsManager.OP_UNINSTALL, failedPkgs, failedUsers, null);
        Intent intent = new Intent(mApp, BatchOpsResultsActivity.class);
        intent.putExtra(BatchOpsService.EXTRA_FAILURE_MESSAGE, "Failed to uninstall 1 app");
        intent.putStringArrayListExtra(BatchOpsService.EXTRA_FREEZE_FALLBACK_PACKAGES, failedPkgs);
        intent.putIntegerArrayListExtra(BatchOpsService.EXTRA_FREEZE_FALLBACK_USERS, failedUsers);
        IntentCompat.putWrappedParcelableExtra(intent, BatchOpsService.EXTRA_QUEUE_ITEM, failedItem);

        ActivityController<BatchOpsResultsActivity> controller =
                Robolectric.buildActivity(BatchOpsResultsActivity.class, intent).setup();
        try {
            BatchOpsResultsActivity activity = controller.get();
            View freezeBtn = activity.findViewById(R.id.action_freeze_fallback);
            assertNotNull(freezeBtn);
            assertEquals("Freeze fallback button must be visible when API 37 refused system apps",
                    View.VISIBLE, freezeBtn.getVisibility());

            freezeBtn.performClick();
            Intent startedService = Shadows.shadowOf(mApp).getNextStartedService();
            assertNotNull("Tapping Freeze instead must launch BatchOpsService", startedService);
            BatchQueueItem dispatched = IntentCompat.getUnwrappedParcelableExtra(
                    startedService, BatchOpsService.EXTRA_QUEUE_ITEM, BatchQueueItem.class);
            assertNotNull(dispatched);
            assertEquals(BatchOpsManager.OP_ADVANCED_FREEZE, dispatched.getOp());
            assertEquals(failedPkgs, dispatched.getPackages());
            assertEquals(failedUsers, dispatched.getUsers());
            assertTrue(dispatched.getOptions() instanceof BatchFreezeOptions);
            assertEquals(FreezeUtils.FREEZE_DISABLE, ((BatchFreezeOptions) dispatched.getOptions()).getType());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void resultsActivityHidesFreezeFallbackButtonWhenNoAppsWereRefused() {
        ArrayList<String> failedPkgs = new ArrayList<>(Collections.singletonList("com.example.userapp"));
        ArrayList<Integer> failedUsers = new ArrayList<>(Collections.singletonList(0));
        BatchQueueItem failedItem = BatchQueueItem.getBatchOpQueue(
                BatchOpsManager.OP_UNINSTALL, failedPkgs, failedUsers, null);
        Intent intent = new Intent(mApp, BatchOpsResultsActivity.class);
        intent.putExtra(BatchOpsService.EXTRA_FAILURE_MESSAGE, "Failed to uninstall 1 app");
        IntentCompat.putWrappedParcelableExtra(intent, BatchOpsService.EXTRA_QUEUE_ITEM, failedItem);

        ActivityController<BatchOpsResultsActivity> controller =
                Robolectric.buildActivity(BatchOpsResultsActivity.class, intent).setup();
        try {
            View freezeBtn = controller.get().findViewById(R.id.action_freeze_fallback);
            assertNotNull(freezeBtn);
            assertEquals(View.GONE, freezeBtn.getVisibility());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void batchUninstallPreservesFreezeFallbackTargetsWhenBatchAlsoContainsCriticalPackage() {
        RootlessDebloat.setTestingHooks(
                command -> new Runner.Result(
                        Collections.singletonList("Failure [DELETE_FAILED_INTERNAL_ERROR]"),
                        Collections.emptyList(),
                        1),
                (pkg, userId) -> true,
                37,
                true);

        BatchOpsManager manager = new BatchOpsManager();
        BatchOpsManager.Result result = manager.performOp(
                BatchOpsManager.BatchOpsInfo.fromUserPackagePair(
                        BatchOpsManager.OP_UNINSTALL,
                        Arrays.asList(
                                new UserPackagePair("com.android.systemui", 0),
                                new UserPackagePair("com.oem.bloat", 0)),
                        null),
                null);

        assertFalse(result.isSuccessful());
        assertTrue(result.hasFreezeFallbackTargets());
        assertEquals(Collections.singletonList("com.oem.bloat"), result.getFreezeFallbackPackages());
        assertEquals(Collections.singletonList(0), result.getFreezeFallbackUsers());
    }
}
