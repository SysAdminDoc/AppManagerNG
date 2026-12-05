// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.github.muntashirakon.AppManager.rules.RuleType;
import io.github.muntashirakon.AppManager.rules.struct.ComponentRule;

/**
 * Issues 102 and 104: the tracker checklist opened with every tracker checked, blocked or not, so it never showed
 * which ones were already blocked, and its Block button blocked whatever was checked. It now opens with the blocked
 * ones checked, and Apply blocks what was checked and unblocks what was unchecked.
 */
public class TrackerChecklistTest {
    private static final String PACKAGE = "com.example";
    private final ComponentRule mBlocked = rule("com.example.ads.AdService", ComponentRule.COMPONENT_BLOCKED_IFW_DISABLE);
    private final ComponentRule mActive = rule("com.example.analytics.Collector", ComponentRule.COMPONENT_TO_BE_BLOCKED_IFW_DISABLE);
    private final ComponentRule mActiveToo = rule("com.example.crash.Reporter", ComponentRule.COMPONENT_TO_BE_DISABLED);
    private final List<ComponentRule> mTrackers = Arrays.asList(mBlocked, mActive, mActiveToo);

    @Test
    public void theChecklistOpensWithTheBlockedTrackersChecked() {
        assertEquals(Collections.singletonList(mBlocked), TrackerChecklist.checkedAtStart(mTrackers));
    }

    @Test
    public void applyBlocksWhatWasCheckedAndUnblocksWhatWasUnchecked() {
        Set<ComponentRule> checked = new HashSet<>(Collections.singletonList(mActive));

        TrackerChecklist.Changes changes = TrackerChecklist.changes(mTrackers, checked);

        assertEquals(Collections.singletonList(mActive), changes.toBlock);
        assertEquals(Collections.singletonList(mBlocked), changes.toUnblock);
    }

    @Test
    public void applyWithNothingChangedDoesNothing() {
        TrackerChecklist.Changes changes = TrackerChecklist.changes(mTrackers,
                TrackerChecklist.checkedAtStart(mTrackers));

        assertTrue(changes.isEmpty());
    }

    @Test
    public void theActiveCountLeavesOutBlockedTrackers() {
        assertEquals(2, TrackerChecklist.countActive(mTrackers));
    }

    @NonNull
    private static ComponentRule rule(@NonNull String name, @NonNull String status) {
        return new ComponentRule(PACKAGE, name, RuleType.SERVICE, status);
    }
}
