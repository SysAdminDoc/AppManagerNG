// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.content.pm.ApplicationInfo;
import android.content.pm.ServiceInfo;
import android.os.Looper;

import androidx.annotation.NonNull;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowToast;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsComponentItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsServiceItem;
import io.github.muntashirakon.AppManager.rules.RuleType;
import io.github.muntashirakon.AppManager.rules.RulesStorageManager;
import io.github.muntashirakon.AppManager.rules.compontents.ComponentsBlocker;
import io.github.muntashirakon.AppManager.rules.struct.ComponentRule;
import io.github.muntashirakon.AppManager.utils.ContextUtils;
import io.github.muntashirakon.io.Path;

/**
 * Issues 98 and 102: Block trackers, the tracker checklist and the tabs' tracker block all said they were done when
 * Android had refused the change. The rules were saved, the tab then said "Rules not applied", and nothing told the
 * user why. Robolectric can't change another app's components, so every apply here is a refusal, which is exactly
 * the case that went unreported.
 */
@RunWith(RobolectricTestRunner.class)
public class AppDetailsRuleResultTest {
    private static final String PACKAGE = "com.example.trackers";
    private static final String SERVICE = PACKAGE + ".ads.AdService";

    private AppDetailsViewModel mModel;

    @Before
    public void setUp() {
        deleteRulesFile();
        Application app = RuntimeEnvironment.getApplication();
        shadowOf(app).denyPermissions(Manifest.permission.CHANGE_COMPONENT_ENABLED_STATE);
        mModel = new AppDetailsViewModel(app);
        mModel.setBlockerForTesting(PACKAGE, ComponentsBlocker.getInstance(PACKAGE, 0));
    }

    @After
    public void tearDown() {
        mModel.onCleared();
        deleteRulesFile();
    }

    private static void deleteRulesFile() {
        Path rulesFile = RulesStorageManager.getConfDir(ContextUtils.getContext()).findFileOrNull(PACKAGE + ".tsv");
        if (rulesFile != null) {
            assertTrue(rulesFile.delete());
        }
    }

    @Test
    public void aBlockAndroidRefusedIsReportedAsFailed() {
        assertFalse(mModel.addRules(trackerRules(), true));
    }

    @Test
    public void anUnblockAndroidRefusedIsReportedAsFailed() {
        assertFalse(mModel.removeRules(trackerRules(), true));
    }

    @Test
    public void aRefusedBlockIsStillSavedSoApplyCanRetryIt() {
        mModel.addRules(trackerRules(), true);

        assertTrue(ComponentsBlocker.getInstance(PACKAGE, 0).hasComponentName(SERVICE));
    }

    @Test
    public void theTabsTrackerBlockTellsItsCallerAndroidRefusedIt() {
        AtomicReference<Boolean> result = new AtomicReference<>();

        mModel.updateRulesForComponents(Collections.singletonList(serviceItem()), RuleType.SERVICE,
                ComponentRule.COMPONENT_TO_BE_BLOCKED_IFW_DISABLE, AppDetailsFragment.SERVICES, result::set);

        waitFor(() -> result.get() != null);
        assertEquals(Boolean.FALSE, result.get());
        assertToast(R.string.rules_apply_failed);
    }

    @Test
    public void aRefusedSwitchIsReported() {
        mModel.updateRulesForComponent(serviceItem(), RuleType.SERVICE,
                ComponentRule.COMPONENT_TO_BE_BLOCKED_IFW_DISABLE);

        waitFor(() -> ShadowToast.getLatestToast() != null);
        assertToast(R.string.rules_apply_failed);
    }

    private static void assertToast(int stringRes) {
        assertNotNull("no toast", ShadowToast.getLatestToast());
        assertEquals(RuntimeEnvironment.getApplication().getString(stringRes), ShadowToast.getTextOfLatestToast());
    }

    /**
     * The view model works on its own thread and posts results to the main one.
     */
    private static void waitFor(@NonNull BooleanSupplier condition) {
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle();
            if (condition.getAsBoolean()) {
                return;
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    @NonNull
    private static List<ComponentRule> trackerRules() {
        return Collections.singletonList(new ComponentRule(PACKAGE, SERVICE, RuleType.SERVICE,
                ComponentRule.COMPONENT_TO_BE_BLOCKED_IFW_DISABLE));
    }

    @NonNull
    private static AppDetailsComponentItem serviceItem() {
        ServiceInfo info = new ServiceInfo();
        info.name = SERVICE;
        info.packageName = PACKAGE;
        info.applicationInfo = new ApplicationInfo();
        return new AppDetailsServiceItem(info);
    }
}
