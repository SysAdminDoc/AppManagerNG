// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.history.ops;

import static org.junit.Assert.assertEquals;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * The operation history's Filters button counts the filter chips that are on, through a plural so languages that
 * change the words with the number can.
 */
@RunWith(RobolectricTestRunner.class)
public class OpHistoryFiltersLabelTest {
    @Test
    public void noChipOnSaysFilters() {
        assertEquals("Filters", OpHistoryActivity.getFiltersButtonLabel(context(), 0));
    }

    @Test
    public void countsTheChipsThatAreOn() {
        assertEquals("Filters · 1 active", OpHistoryActivity.getFiltersButtonLabel(context(), 1));
        assertEquals("Filters · 3 active", OpHistoryActivity.getFiltersButtonLabel(context(), 3));
    }

    @Test
    @Config(qualifiers = "ru")
    public void russianKeepsItsText() {
        assertEquals("Фильтры · активных: 1", OpHistoryActivity.getFiltersButtonLabel(context(), 1));
        assertEquals("Фильтры · активных: 3", OpHistoryActivity.getFiltersButtonLabel(context(), 3));
        assertEquals("Фильтры · активных: 5", OpHistoryActivity.getFiltersButtonLabel(context(), 5));
    }

    private static Context context() {
        return ApplicationProvider.getApplicationContext();
    }
}
