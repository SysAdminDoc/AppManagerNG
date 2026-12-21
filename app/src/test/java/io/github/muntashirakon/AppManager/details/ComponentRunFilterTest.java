// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ComponentInfo;
import android.content.pm.ServiceInfo;

import androidx.annotation.NonNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import io.github.muntashirakon.AppManager.details.struct.AppDetailsActivityItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsComponentItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsServiceItem;
import io.github.muntashirakon.AppManager.rules.RuleType;
import io.github.muntashirakon.AppManager.rules.struct.ComponentRule;

/**
 * Issue 92: in no-root mode most Start buttons can't work, and nothing sorted the rows that can from the rows that
 * need root, Shizuku or ADB. The component tabs now filter by that. The filter then went by what the rows were loaded
 * with while the buttons asked again, so a row listed as runnable could have its button off; both now use one rule
 * and one answer about privilege.
 */
@RunWith(RobolectricTestRunner.class)
public class ComponentRunFilterTest {
    private final List<AppDetailsItem<ComponentInfo>> mItems = new ArrayList<>(Arrays.asList(
            service("s.Exported", true, false),
            service("s.Private", false, true),
            service("s.Blocked", false, false),
            activity("a.Assist", false, true, false),
            activity("a.Internal", false, false, true)));

    @Test
    public void allKeepsEveryRow() {
        assertEquals(names(mItems), names(ComponentRunFilter.apply(mItems, ComponentRunFilter.ALL)));
    }

    @Test
    public void canRunKeepsTheRowsWhoseActionWorksNow() {
        assertEquals(Arrays.asList("s.Exported", "a.Assist"),
                names(ComponentRunFilter.apply(mItems, ComponentRunFilter.CAN_RUN)));
    }

    @Test
    public void needsPrivilegeKeepsTheRowsAPrivilegedModeWouldOpen() {
        assertEquals(Arrays.asList("s.Private", "a.Internal"),
                names(ComponentRunFilter.apply(mItems, ComponentRunFilter.NEEDS_PRIVILEGE)));
    }

    @Test
    public void aStartButtonLoadedWithRootTurnsOffWhenTheModeLosesIt() {
        // The list was loaded while root, Shizuku or ADB answered, and drawn after the mode lost it
        AppDetailsComponentItem loadedPrivileged = service("s.Private", true, true);

        assertFalse(ComponentRunFilter.canRunNow(loadedPrivileged, false));
        assertTrue(ComponentRunFilter.canRunNow(loadedPrivileged, true));
    }

    @Test
    public void anExportedServiceStartsInEveryMode() {
        AppDetailsComponentItem exported = service("s.Exported", true, false);

        assertTrue(ComponentRunFilter.canRunNow(exported, false));
        assertFalse(ComponentRunFilter.canRunNow(service("s.Blocked", false, false), true));
    }

    @Test
    public void aRowLoadedWithAServerTheModeDoesNotUseIsListedAsNeedingIt() {
        // Loaded while a privileged server answered (No-root mode can find one an ADB session left running), with no
        // root, Shizuku or ADB mode in use. Can run listed both while their buttons stayed off.
        List<AppDetailsItem<ComponentInfo>> items = new ArrayList<>(Arrays.asList(
                service("s.Stale", true, true),
                activity("a.Stale", true, false, true)));

        assertEquals(Collections.emptyList(), names(ComponentRunFilter.apply(items, ComponentRunFilter.CAN_RUN)));
        assertEquals(Arrays.asList("s.Stale", "a.Stale"),
                names(ComponentRunFilter.apply(items, ComponentRunFilter.NEEDS_PRIVILEGE)));
    }

    @Test
    public void theFilterAndTheButtonsAgreeOnEveryRow() {
        List<AppDetailsItem<ComponentInfo>> items = everyKindOfRow();

        assertAgree(items, ComponentRunFilter.apply(items, ComponentRunFilter.CAN_RUN),
                ComponentRunFilter.apply(items, ComponentRunFilter.NEEDS_PRIVILEGE), false);
    }

    @Test
    public void withRootTheFilterAndTheButtonsStillAgree() throws Exception {
        Method apply = ComponentRunFilter.class.getMethod("apply", List.class, int.class, boolean.class);
        List<AppDetailsItem<ComponentInfo>> items = everyKindOfRow();

        assertAgree(items, invoke(apply, items, ComponentRunFilter.CAN_RUN),
                invoke(apply, items, ComponentRunFilter.NEEDS_PRIVILEGE), true);
    }

    @Test
    public void aTabTheFilterEmptiesSaysSoInsteadOfClaimingThereAreNone() throws Exception {
        AppDetailsViewModel model = new AppDetailsViewModel(RuntimeEnvironment.getApplication());
        try {
            Field mode = AppDetailsViewModel.class.getDeclaredField("mComponentRunFilter");
            mode.setAccessible(true);
            Method runFilter = AppDetailsViewModel.class.getDeclaredMethod("runFilter", int.class, List.class);
            runFilter.setAccessible(true);
            Method hidingAll = AppDetailsViewModel.class.getMethod("isRunFilterHidingAll", int.class);
            Method privileged = AppDetailsViewModel.class.getMethod("isComponentsPrivileged", int.class);
            List<AppDetailsItem<ComponentInfo>> exportedOnly = new ArrayList<>(Collections.singletonList(
                    service("s.Exported", true, false)));

            mode.setInt(model, ComponentRunFilter.NEEDS_PRIVILEGE);
            assertEquals(Collections.emptyList(), runFilter.invoke(model, AppDetailsFragment.SERVICES, exportedOnly));
            assertTrue((Boolean) hidingAll.invoke(model, AppDetailsFragment.SERVICES));
            assertFalse("The buttons are drawn with the answer the rows were filtered with",
                    (Boolean) privileged.invoke(model, AppDetailsFragment.SERVICES));
            // An app that declares none keeps its own empty state
            runFilter.invoke(model, AppDetailsFragment.SERVICES, new ArrayList<>());
            assertFalse((Boolean) hidingAll.invoke(model, AppDetailsFragment.SERVICES));

            mode.setInt(model, ComponentRunFilter.ALL);
            runFilter.invoke(model, AppDetailsFragment.SERVICES, exportedOnly);
            assertFalse((Boolean) hidingAll.invoke(model, AppDetailsFragment.SERVICES));
        } finally {
            model.onCleared();
        }

        Method title = AppDetailsComponentsFragment.class.getDeclaredMethod("getRunFilterEmptyString", int.class);
        title.setAccessible(true);
        assertEquals("No services match this filter", RuntimeEnvironment.getApplication().getString(
                (Integer) title.invoke(null, AppDetailsFragment.SERVICES)));
    }

    @Test
    public void theTabsOwnListIsLeftAlone() {
        ComponentRunFilter.apply(mItems, ComponentRunFilter.CAN_RUN);

        assertEquals(5, mItems.size());
    }

    @Test
    public void disabledOrBlockedServicesNeverAppearUnderNeedsPrivilegeInRootOrNoRoot() {
        AppDetailsComponentItem disabledPrivate = service("s.DisabledPrivate", false, true);
        disabledPrivate.setDisabled(true);
        AppDetailsComponentItem blockedPrivate = service("s.BlockedPrivate", false, true);
        blockedPrivate.setRule(new ComponentRule("com.example", "s.BlockedPrivate",
                RuleType.SERVICE, ComponentRule.COMPONENT_BLOCKED_IFW));
        AppDetailsComponentItem activePrivate = service("s.ActivePrivate", false, true);
        List<AppDetailsItem<ComponentInfo>> items = Arrays.asList(disabledPrivate, blockedPrivate, activePrivate);

        assertEquals(Collections.singletonList("s.ActivePrivate"),
                names(ComponentRunFilter.apply(items, ComponentRunFilter.NEEDS_PRIVILEGE, false)));
        assertEquals(Collections.emptyList(),
                names(ComponentRunFilter.apply(items, ComponentRunFilter.NEEDS_PRIVILEGE, true)));
    }

    @Test
    public void providersTabTreatsNeedsPrivilegeFilterAsAllInsteadOfEmpty() throws Exception {
        AppDetailsViewModel model = new AppDetailsViewModel(RuntimeEnvironment.getApplication());
        try {
            Field mode = AppDetailsViewModel.class.getDeclaredField("mComponentRunFilter");
            mode.setAccessible(true);
            Method runFilter = AppDetailsViewModel.class.getDeclaredMethod("runFilter", int.class, List.class);
            runFilter.setAccessible(true);
            Method hidingAll = AppDetailsViewModel.class.getMethod("isRunFilterHidingAll", int.class);

            List<AppDetailsItem<ComponentInfo>> providers = new ArrayList<>(Arrays.asList(
                    service("p.Exported", true, false),
                    service("p.Private", false, false)));
            mode.setInt(model, ComponentRunFilter.NEEDS_PRIVILEGE);

            @SuppressWarnings("unchecked")
            List<AppDetailsItem<ComponentInfo>> shown = (List<AppDetailsItem<ComponentInfo>>)
                    runFilter.invoke(model, AppDetailsFragment.PROVIDERS, providers);
            assertEquals(Arrays.asList("p.Exported", "p.Private"), names(shown));
            assertFalse((Boolean) hidingAll.invoke(model, AppDetailsFragment.PROVIDERS));
        } finally {
            model.onCleared();
        }
    }

    @NonNull
    private static AppDetailsComponentItem service(@NonNull String name, boolean canLaunch, boolean needsPrivilege) {
        ServiceInfo info = new ServiceInfo();
        info.name = name;
        info.applicationInfo = new ApplicationInfo();
        AppDetailsServiceItem item = new AppDetailsServiceItem(info);
        item.canLaunch = canLaunch;
        item.needsPrivilege = needsPrivilege;
        return item;
    }

    @NonNull
    private static AppDetailsComponentItem activity(@NonNull String name, boolean canLaunch, boolean canLaunchAssist,
                                                    boolean needsPrivilege) {
        ActivityInfo info = new ActivityInfo();
        info.name = name;
        info.applicationInfo = new ApplicationInfo();
        AppDetailsActivityItem item = new AppDetailsActivityItem(info);
        item.canLaunch = canLaunch;
        item.canLaunchAssist = canLaunchAssist;
        item.needsPrivilege = needsPrivilege;
        return item;
    }

    @NonNull
    private static List<AppDetailsItem<ComponentInfo>> everyKindOfRow() {
        return new ArrayList<>(Arrays.asList(
                service("s.Exported", true, false),
                service("s.Private", false, true),
                service("s.Stale", true, true),
                service("s.Blocked", false, false),
                activity("a.Exported", true, false, false),
                activity("a.Assist", false, true, false),
                activity("a.AssistPrivate", false, true, true),
                activity("a.Stale", true, false, true),
                activity("a.Internal", false, false, true)));
    }

    /**
     * A row is under Can run exactly when its button is on, and a row under Needs root never has its button on.
     */
    private static void assertAgree(@NonNull List<AppDetailsItem<ComponentInfo>> items,
                                    @NonNull List<AppDetailsItem<ComponentInfo>> canRun,
                                    @NonNull List<AppDetailsItem<ComponentInfo>> needsPrivilege,
                                    boolean privilegedNow) {
        for (AppDetailsItem<ComponentInfo> item : items) {
            boolean buttonOn = ComponentRunFilter.canRunNow((AppDetailsComponentItem) item, privilegedNow);
            assertEquals(item.name + " under Can run", buttonOn, canRun.contains(item));
            if (needsPrivilege.contains(item)) {
                assertFalse(item.name + " under Needs root has its button on", buttonOn);
            }
        }
    }

    @SuppressWarnings("unchecked")
    @NonNull
    private static List<AppDetailsItem<ComponentInfo>> invoke(@NonNull Method apply,
                                                              @NonNull List<AppDetailsItem<ComponentInfo>> items,
                                                              int mode) throws Exception {
        return (List<AppDetailsItem<ComponentInfo>>) apply.invoke(null, items, mode, true);
    }

    @NonNull
    private static List<String> names(@NonNull List<AppDetailsItem<ComponentInfo>> items) {
        List<String> names = new ArrayList<>(items.size());
        for (AppDetailsItem<ComponentInfo> item : items) {
            names.add(item.name);
        }
        return names;
    }
}
