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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.github.muntashirakon.AppManager.details.struct.AppDetailsActivityItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsComponentItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsServiceItem;

/**
 * Issue 92: in no-root mode most Start buttons can't work, and nothing sorted the rows that can from the rows that
 * need root, Shizuku or ADB. The component tabs now filter by that.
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
    public void theTabsOwnListIsLeftAlone() {
        ComponentRunFilter.apply(mItems, ComponentRunFilter.CAN_RUN);

        assertEquals(5, mItems.size());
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
    private static List<String> names(@NonNull List<AppDetailsItem<ComponentInfo>> items) {
        List<String> names = new ArrayList<>(items.size());
        for (AppDetailsItem<ComponentInfo> item : items) {
            names.add(item.name);
        }
        return names;
    }
}
