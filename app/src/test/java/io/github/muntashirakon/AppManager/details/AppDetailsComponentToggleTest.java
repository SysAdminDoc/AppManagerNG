// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.content.pm.ApplicationInfo;
import android.content.pm.ServiceInfo;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import io.github.muntashirakon.AppManager.details.struct.AppDetailsComponentItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsServiceItem;
import io.github.muntashirakon.AppManager.rules.RuleType;
import io.github.muntashirakon.AppManager.rules.RulesStorageManager;
import io.github.muntashirakon.AppManager.rules.compontents.ComponentsBlocker;
import io.github.muntashirakon.AppManager.rules.struct.ComponentRule;
import io.github.muntashirakon.AppManager.utils.ContextUtils;
import io.github.muntashirakon.io.Path;

/**
 * A row's block switch saved and applied its rule but the tab never reloaded, so the row kept the item it was bound
 * with. The switch flipped itself, and the next tap read the stale item and asked for the same change again (block
 * twice instead of unblock). The tab now reloads after a single switch, and the tap follows the switch it flipped.
 */
@RunWith(RobolectricTestRunner.class)
public class AppDetailsComponentToggleTest {
    private static final String PACKAGE = "com.example.toggle";
    private static final String SERVICE = PACKAGE + ".SyncService";

    private AppDetailsViewModel mModel;

    @Before
    public void setUp() {
        deleteRulesFile();
        Application app = RuntimeEnvironment.getApplication();
        shadowOf(app).denyPermissions(Manifest.permission.CHANGE_COMPONENT_ENABLED_STATE);
        mModel = new AppDetailsViewModel(app);
        mModel.setBlockerForTesting(PACKAGE, ComponentsBlocker.getInstance(PACKAGE, 0));
        // No package info: a reload posts an empty list instead of waiting for setPackage()
        mModel.setPackageInfoForTesting(null);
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
    public void aSwitchTapReloadsItsTab() {
        AtomicInteger posts = new AtomicInteger();
        LiveData<List<AppDetailsItem<?>>> services = mModel.get(AppDetailsFragment.SERVICES);
        Observer<List<AppDetailsItem<?>>> observer = list -> posts.incrementAndGet();
        services.observeForever(observer);
        try {
            mModel.updateRulesForComponent(serviceItem(null), RuleType.SERVICE,
                    ComponentRule.COMPONENT_TO_BE_BLOCKED_IFW_DISABLE);

            waitFor(() -> posts.get() > 0);
            assertTrue("the Services tab must reload after a switch so the row rebinds", posts.get() > 0);
        } finally {
            services.removeObserver(observer);
        }
    }

    @Test
    public void aSecondTapOnAStaleAllowedRowUnblocks() {
        // Bound while allowed, blocked by the first tap, never rebound: the second tap turns the switch back on
        AppDetailsComponentItem stale = serviceItem(null);

        assertEquals(ComponentRule.COMPONENT_TO_BE_DEFAULTED, AppDetailsComponentsFragment.statusForSwitch(stale, true,
                ComponentRule.COMPONENT_TO_BE_BLOCKED_IFW_DISABLE));
    }

    @Test
    public void aSecondTapOnAStaleBlockedRowBlocksAgain() {
        AppDetailsComponentItem stale = serviceItem(new ComponentRule(PACKAGE, SERVICE, RuleType.SERVICE,
                ComponentRule.COMPONENT_BLOCKED_IFW));
        assertTrue(stale.isBlocked());

        assertEquals(ComponentRule.COMPONENT_TO_BE_BLOCKED_IFW, AppDetailsComponentsFragment.statusForSwitch(stale,
                false, ComponentRule.COMPONENT_TO_BE_BLOCKED_IFW));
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
    private static AppDetailsComponentItem serviceItem(ComponentRule rule) {
        ServiceInfo info = new ServiceInfo();
        info.name = SERVICE;
        info.packageName = PACKAGE;
        info.applicationInfo = new ApplicationInfo();
        AppDetailsServiceItem item = new AppDetailsServiceItem(info);
        item.setRule(rule);
        return item;
    }
}
