// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static org.junit.Assert.assertEquals;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Arrays;
import java.util.Collections;

import io.github.muntashirakon.AppManager.rules.RuleType;
import io.github.muntashirakon.AppManager.rules.struct.ComponentRule;

/**
 * The tracker checklist's title counts the active tracker components out of all of them, through a plural keyed on
 * the active count.
 */
@RunWith(RobolectricTestRunner.class)
public class TrackerChecklistTitleTest {
    private static final String PACKAGE = "com.example";

    @Test
    public void countsTheActiveOnesOutOfAll() {
        assertEquals("Tracker components: 2 of 3 active", TrackerChecklist.title(context(), Arrays.asList(
                rule("com.example.ads.AdService", ComponentRule.COMPONENT_BLOCKED_IFW_DISABLE),
                rule("com.example.analytics.Collector", ComponentRule.COMPONENT_TO_BE_BLOCKED_IFW_DISABLE),
                rule("com.example.crash.Reporter", ComponentRule.COMPONENT_TO_BE_DISABLED))));
    }

    @Test
    public void oneActive() {
        assertEquals("Tracker components: 1 of 1 active", TrackerChecklist.title(context(), Collections.singletonList(
                rule("com.example.crash.Reporter", ComponentRule.COMPONENT_TO_BE_DISABLED))));
    }

    @Test
    public void noneActive() {
        assertEquals("Tracker components: 0 of 1 active", TrackerChecklist.title(context(), Collections.singletonList(
                rule("com.example.ads.AdService", ComponentRule.COMPONENT_BLOCKED_IFW_DISABLE))));
    }

    private static Context context() {
        return ApplicationProvider.getApplicationContext();
    }

    @NonNull
    private static ComponentRule rule(@NonNull String name, @NonNull String status) {
        return new ComponentRule(PACKAGE, name, RuleType.SERVICE, status);
    }
}
