// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.TextView;

import androidx.annotation.NonNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.GraphicsMode;

/**
 * Issue 104: tracker components didn't stand out in the four component tabs; they're now bold and keep their color.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AppDetailsComponentRowsTest {
    @Test
    public void aTrackerRowIsBoldAndKeepsItsColor() {
        Context context = RuntimeEnvironment.getApplication();
        TextView label = new TextView(context);
        TextView name = new TextView(context);
        label.setTextColor(Color.RED);
        name.setTextColor(Color.BLUE);

        AppDetailsComponentsFragment.bindTrackerEmphasis(label, name, true);

        assertBold(label, true);
        assertBold(name, true);
        assertEquals(Color.RED, label.getCurrentTextColor());
        assertEquals(Color.BLUE, name.getCurrentTextColor());
    }

    @Test
    public void aRecycledRowGoesBackToNormal() {
        Context context = RuntimeEnvironment.getApplication();
        TextView label = new TextView(context);
        TextView name = new TextView(context);
        AppDetailsComponentsFragment.bindTrackerEmphasis(label, name, true);

        AppDetailsComponentsFragment.bindTrackerEmphasis(label, name, false);

        assertBold(label, false);
        assertBold(name, false);
    }

    private static void assertBold(@NonNull TextView view, boolean bold) {
        Typeface typeface = view.getTypeface();
        assertEquals(bold, typeface != null && typeface.isBold());
        if (!bold) {
            assertFalse(typeface != null && (typeface.getStyle() & Typeface.BOLD) != 0);
        }
    }
}
