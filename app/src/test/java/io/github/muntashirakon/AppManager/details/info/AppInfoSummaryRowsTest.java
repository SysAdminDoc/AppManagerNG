// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static org.junit.Assert.assertEquals;

import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Issue 99: a tap anywhere on the Trackers or Dangerous permissions row blocked or revoked, so reading the row's
 * label was enough to change the app. The label now opens the list and only the button acts.
 */
@RunWith(RobolectricTestRunner.class)
public class AppInfoSummaryRowsTest {
    private final AtomicInteger mOpened = new AtomicInteger();
    private final AtomicInteger mActed = new AtomicInteger();

    @Test
    public void tappingTheRowsLabelOpensTheListWithoutActing() {
        View row = new View(RuntimeEnvironment.getApplication());
        View button = new View(RuntimeEnvironment.getApplication());
        AppInfoFragment.bindRowClicks(row, button, v -> mOpened.incrementAndGet(), v -> mActed.incrementAndGet());

        row.performClick();

        assertEquals(1, mOpened.get());
        assertEquals(0, mActed.get());
    }

    @Test
    public void onlyTheButtonActs() {
        View row = new View(RuntimeEnvironment.getApplication());
        View button = new View(RuntimeEnvironment.getApplication());
        AppInfoFragment.bindRowClicks(row, button, v -> mOpened.incrementAndGet(), v -> mActed.incrementAndGet());

        button.performClick();

        assertEquals(0, mOpened.get());
        assertEquals(1, mActed.get());
    }
}
