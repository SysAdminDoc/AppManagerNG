// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import android.content.pm.ComponentInfo;

import androidx.annotation.IntDef;
import androidx.annotation.NonNull;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.ArrayList;
import java.util.List;

import io.github.muntashirakon.AppManager.details.struct.AppDetailsActivityItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsComponentItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsItem;

/**
 * The component tabs' filter by what the current mode can do with a row: launch an activity, start a service, send
 * a broadcast or query a provider.
 */
public final class ComponentRunFilter {
    @IntDef({ALL, CAN_RUN, NEEDS_PRIVILEGE})
    @Retention(RetentionPolicy.SOURCE)
    public @interface Mode {
    }

    public static final int ALL = 0;
    /** Rows whose action works in the current mode. */
    public static final int CAN_RUN = 1;
    /** Rows whose action needs root, Shizuku or ADB, which the current mode doesn't have. */
    public static final int NEEDS_PRIVILEGE = 2;

    private ComponentRunFilter() {
    }

    /**
     * The rows the filter keeps. The list itself is left alone.
     */
    @NonNull
    public static List<AppDetailsItem<ComponentInfo>> apply(@NonNull List<AppDetailsItem<ComponentInfo>> items,
                                                            @Mode int mode) {
        if (mode == ALL) {
            return new ArrayList<>(items);
        }
        List<AppDetailsItem<ComponentInfo>> kept = new ArrayList<>();
        for (AppDetailsItem<ComponentInfo> item : items) {
            if (!(item instanceof AppDetailsComponentItem)) {
                continue;
            }
            AppDetailsComponentItem component = (AppDetailsComponentItem) item;
            boolean runnable = canRun(component);
            if (mode == CAN_RUN ? runnable : !runnable && component.needsPrivilege) {
                kept.add(item);
            }
        }
        return kept;
    }

    /**
     * Whether a row's Start, Send or Query button works right now. A row loaded while root, Shizuku or ADB was there
     * keeps {@code canLaunch} from that moment, so a row that needs the privilege is checked again when it's drawn.
     *
     * @param privilegedNow Whether the current mode has root, Shizuku or ADB at the time the row is drawn
     */
    public static boolean canRunNow(@NonNull AppDetailsComponentItem item, boolean privilegedNow) {
        return item.canLaunch && (!item.needsPrivilege || privilegedNow);
    }

    private static boolean canRun(@NonNull AppDetailsComponentItem item) {
        if (item instanceof AppDetailsActivityItem) {
            return ((AppDetailsActivityItem) item).isLaunchable();
        }
        return item.canLaunch;
    }
}
