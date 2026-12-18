// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.muntashirakon.AppManager.R;

/**
 * Issues 99 and 104: a tap anywhere on the Trackers or Dangerous permissions row blocked or revoked, so reading the
 * row's label was enough to change the app. The label now opens the list and only the button acts. The rail's Hide
 * gives its place to Android's App info page, and Unhide stays for an app that's already hidden.
 */
@RunWith(RobolectricTestRunner.class)
public class AppInfoSummaryRowsTest {
    private final AtomicInteger mOpened = new AtomicInteger();
    private final AtomicInteger mActed = new AtomicInteger();

    @Test
    public void tappingTheRowsLabelOpensTheListWithoutActing() {
        View row = new View(RuntimeEnvironment.getApplication());
        View button = new View(RuntimeEnvironment.getApplication());
        AppInfoCtaCardController.bindRowClicks(row, button, v -> mOpened.incrementAndGet(), v -> mActed.incrementAndGet());

        row.performClick();

        assertEquals(1, mOpened.get());
        assertEquals(0, mActed.get());
    }

    @Test
    public void onlyTheButtonActs() {
        View row = new View(RuntimeEnvironment.getApplication());
        View button = new View(RuntimeEnvironment.getApplication());
        AppInfoCtaCardController.bindRowClicks(row, button, v -> mOpened.incrementAndGet(), v -> mActed.incrementAndGet());

        button.performClick();

        assertEquals(0, mOpened.get());
        assertEquals(1, mActed.get());
    }

    @Test
    public void theRailOffersUnhideButNotHide() {
        assertFalse(AppInfoFragment.railShowsHide(false));
        assertTrue(AppInfoFragment.railShowsHide(true));
    }

    @Test
    public void theSettingsActionIsCalledAppInfoAndSitsWhereHideWas() {
        assertEquals(R.string.app_info,
                AppInfoActionOrderResolver.getLabelRes(AppInfoActionOrderResolver.ACTION_SETTINGS));
        List<String> order = Arrays.asList(AppInfoActionOrderResolver.getCustomizableActionIds());
        assertEquals(order.indexOf(AppInfoActionOrderResolver.ACTION_SCANNER) + 1,
                order.indexOf(AppInfoActionOrderResolver.ACTION_SETTINGS));
    }
}
