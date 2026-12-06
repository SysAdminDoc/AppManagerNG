// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import android.content.Context;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.rules.struct.ComponentRule;

/**
 * The tracker checklist on App Info. A checked row is a blocked tracker component, so the list opens showing the
 * state each one is in, and Apply blocks what was checked and unblocks what was unchecked.
 */
public final class TrackerChecklist {
    private TrackerChecklist() {
    }

    /**
     * What Apply changes.
     */
    public static final class Changes {
        @NonNull
        public final List<ComponentRule> toBlock;
        @NonNull
        public final List<ComponentRule> toUnblock;

        Changes(@NonNull List<ComponentRule> toBlock, @NonNull List<ComponentRule> toUnblock) {
            this.toBlock = Collections.unmodifiableList(toBlock);
            this.toUnblock = Collections.unmodifiableList(toUnblock);
        }

        public boolean isEmpty() {
            return toBlock.isEmpty() && toUnblock.isEmpty();
        }
    }

    /**
     * The tracker components still running, that is, not blocked.
     */
    public static int countActive(@NonNull List<ComponentRule> trackers) {
        int active = 0;
        for (ComponentRule rule : trackers) {
            if (!rule.isBlocked()) {
                ++active;
            }
        }
        return active;
    }

    /**
     * The checklist's title: how many of the tracker components are still active.
     */
    @NonNull
    public static String title(@NonNull Context context, @NonNull List<ComponentRule> trackers) {
        int active = countActive(trackers);
        return context.getResources().getQuantityString(R.plurals.tracker_checklist_title, active, active,
                trackers.size());
    }

    /**
     * The rows checked when the checklist opens: the blocked ones, so the list shows the state each one is in.
     */
    @NonNull
    public static List<ComponentRule> checkedAtStart(@NonNull List<ComponentRule> trackers) {
        List<ComponentRule> blocked = new ArrayList<>();
        for (ComponentRule rule : trackers) {
            if (rule.isBlocked()) {
                blocked.add(rule);
            }
        }
        return blocked;
    }

    /**
     * What Apply does with the rows checked when it's tapped: block the checked rows that aren't blocked yet and
     * unblock the blocked rows that were unchecked, in the checklist's order. Rows left as they were aren't touched.
     */
    @NonNull
    public static Changes changes(@NonNull List<ComponentRule> trackers, @NonNull Collection<ComponentRule> checked) {
        List<ComponentRule> toBlock = new ArrayList<>();
        List<ComponentRule> toUnblock = new ArrayList<>();
        for (ComponentRule rule : trackers) {
            boolean isChecked = checked.contains(rule);
            if (isChecked && !rule.isBlocked()) {
                toBlock.add(rule);
            } else if (!isChecked && rule.isBlocked()) {
                toUnblock.add(rule);
            }
        }
        return new Changes(toBlock, toUnblock);
    }
}
