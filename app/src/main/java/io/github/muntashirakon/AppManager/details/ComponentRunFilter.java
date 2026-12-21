// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import android.content.pm.ComponentInfo;

import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.ArrayList;
import java.util.List;

import io.github.muntashirakon.AppManager.details.struct.AppDetailsActivityItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsComponentItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsItem;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.settings.Ops;

/**
 * The component tabs' filter by what the current mode can do with a row: launch an activity, start a service, send
 * a broadcast or query a provider. The rows' buttons follow the same rule with the same answer about privilege, so a
 * row the filter lists as needing root, Shizuku or ADB never has a button that's on.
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
     * Whether the mode in use has root, Shizuku or ADB, and its server answers as root, system or shell. A server
     * that another mode left running doesn't count: in No-root mode nothing is privileged (#92).
     */
    @WorkerThread
    public static boolean privilegedNow() {
        return Ops.isPrivileged() && SelfPermissions.isSystemOrRootOrShell();
    }

    /**
     * The rows the filter keeps, with privilege as the mode has it now. The list itself is left alone.
     */
    @NonNull
    public static List<AppDetailsItem<ComponentInfo>> apply(@NonNull List<AppDetailsItem<ComponentInfo>> items,
                                                            @Mode int mode) {
        return apply(items, mode, mode != ALL && privilegedNow());
    }

    /**
     * The rows the filter keeps. The list itself is left alone.
     *
     * @param privilegedNow The answer the rows' buttons are drawn with, from {@link #privilegedNow()}
     */
    @NonNull
    public static List<AppDetailsItem<ComponentInfo>> apply(@NonNull List<AppDetailsItem<ComponentInfo>> items,
                                                            @Mode int mode, boolean privilegedNow) {
        if (mode == ALL) {
            return new ArrayList<>(items);
        }
        List<AppDetailsItem<ComponentInfo>> kept = new ArrayList<>();
        for (AppDetailsItem<ComponentInfo> item : items) {
            if (!(item instanceof AppDetailsComponentItem)) {
                continue;
            }
            AppDetailsComponentItem component = (AppDetailsComponentItem) item;
            boolean runnable = canRunNow(component, privilegedNow);
            if (mode == CAN_RUN ? runnable
                    : !privilegedNow && !runnable && component.needsPrivilege
                            && !component.isDisabled() && !component.isBlocked()) {
                kept.add(item);
            }
        }
        return kept;
    }

    /**
     * Whether a row's Start, Send, Query or Launch button works right now. A row loaded while root, Shizuku or ADB was
     * there keeps {@code canLaunch} from that moment, so a row that needs the privilege is checked again.
     *
     * @param privilegedNow Whether the current mode has root, Shizuku or ADB, from {@link #privilegedNow()}
     */
    public static boolean canRunNow(@NonNull AppDetailsComponentItem item, boolean privilegedNow) {
        if (canRunDirectly(item, privilegedNow)) {
            return true;
        }
        // The assistant opens an activity without root, Shizuku or ADB
        return item instanceof AppDetailsActivityItem && ((AppDetailsActivityItem) item).canLaunchAssist;
    }

    /**
     * Whether the row's own route works right now: starting the service, sending the broadcast, querying the provider
     * or opening the activity without the assistant.
     */
    public static boolean canRunDirectly(@NonNull AppDetailsComponentItem item, boolean privilegedNow) {
        return item.canLaunch && (!item.needsPrivilege || privilegedNow);
    }
}
