// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.google.android.material.button.MaterialButton;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.StaticDataset;
import io.github.muntashirakon.AppManager.rules.compontents.ComponentUtils;
import io.github.muntashirakon.test.shadows.ShadowAhoCorasick;

/**
 * Issue 104: tracker components didn't stand out in the four component tabs; they're now bold and keep their color.
 * Issue 107: the tracker badge opens the tracker's details, which needs the signature that matched, and a row's
 * text can be copied from its long-press menu.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(shadows = ShadowAhoCorasick.class)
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

    @Test
    public void aTrackerComponentNamesTheSignatureThatMatchedIt() {
        String signature = StaticDataset.getTrackerCodeSignatures()[0];
        String componentName = signature + "SomeReceiver";

        String matched = ComponentUtils.getTrackerSignature(componentName);

        assertNotNull(matched);
        assertTrue(componentName.contains(matched));
    }

    @Test
    public void aPlainComponentHasNoSignature() {
        assertEquals(null, ComponentUtils.getTrackerSignature("org.example.notes.EditorActivity"));
    }

    @Test
    public void copyTakesEveryLineTheRowShows() {
        Context context = RuntimeEnvironment.getApplication();
        context.setTheme(R.style.AppTheme_V2);
        LinearLayout row = new LinearLayout(context);
        row.addView(line(context, "26 - CAMERA"));
        LinearLayout nested = new LinearLayout(context);
        nested.addView(line(context, "Permission name: android.permission.CAMERA"));
        row.addView(nested);
        TextView hidden = line(context, "Hidden line");
        hidden.setVisibility(View.GONE);
        row.addView(hidden);
        row.addView(line(context, ""));
        MaterialButton button = new MaterialButton(context);
        button.setText("Restore");
        row.addView(button);

        assertEquals("26 - CAMERA\nPermission name: android.permission.CAMERA", AppDetailsAdapterUtils.rowText(row));
    }

    @NonNull
    private static TextView line(@NonNull Context context, @NonNull CharSequence text) {
        TextView view = new TextView(context);
        view.setTextIsSelectable(true);
        view.setText(text);
        return view;
    }

    private static void assertBold(@NonNull TextView view, boolean bold) {
        Typeface typeface = view.getTypeface();
        assertEquals(bold, typeface != null && typeface.isBold());
        if (!bold) {
            assertFalse(typeface != null && (typeface.getStyle() & Typeface.BOLD) != 0);
        }
    }
}
