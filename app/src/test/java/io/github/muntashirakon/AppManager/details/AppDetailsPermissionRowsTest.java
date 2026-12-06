// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.materialswitch.MaterialSwitch;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.muntashirakon.AppManager.R;

/**
 * Issue 61: in No-root the INTERNET switch looked usable though the row took no taps, the Permissions tab's expand
 * button expanded nothing, and nothing on a row showed that it had a menu (watch rules, mode picker, copy).
 */
@RunWith(RobolectricTestRunner.class)
public class AppDetailsPermissionRowsTest {
    @Test
    public void aDefinedPermissionRowHasNoExpandButtonAndShowsItsProtection() {
        ViewGroup row = row(R.layout.item_app_details_primary);
        assertEquals("the layout's own default", View.VISIBLE, row.findViewById(R.id.details_toggle).getVisibility());

        AppDetailsPermissionsFragment.prepareDefinedPermissionRow(row);

        assertEquals(View.GONE, row.findViewById(R.id.details_toggle).getVisibility());
        assertEquals(View.VISIBLE, row.findViewById(R.id.launchMode).getVisibility());
        assertEquals(View.GONE, row.findViewById(R.id.launch).getVisibility());
        assertEquals(View.GONE, row.findViewById(R.id.toggle_button).getVisibility());
    }

    @Test
    public void anInternetSwitchTheModeCantChangeIsOffAndTheRowTakesNoTaps() {
        ViewGroup row = row(R.layout.item_app_details_perm);
        MaterialSwitch toggle = row.findViewById(R.id.perm_toggle_btn);
        AtomicInteger taps = new AtomicInteger();
        // A recycled row that last showed a switch that could be used
        AppDetailsPermissionsFragment.bindInternetSwitch(row, toggle, false, true, v -> taps.incrementAndGet());
        assertTrue(toggle.isEnabled());
        assertTrue(row.performClick());
        assertEquals(1, taps.get());

        AppDetailsPermissionsFragment.bindInternetSwitch(row, toggle, false, false, v -> taps.incrementAndGet());

        assertEquals(View.VISIBLE, toggle.getVisibility());
        assertTrue(toggle.isChecked());
        assertFalse(toggle.isEnabled());
        assertFalse(hasState(toggle.getDrawableState(), android.R.attr.state_enabled));
        assertFalse(row.isClickable());
        assertFalse(row.performClick());
        assertEquals(1, taps.get());
    }

    @Test
    public void aBlockedAppThatCanChangeShowsTheSwitchOffAndUsable() {
        ViewGroup row = row(R.layout.item_app_details_perm);
        MaterialSwitch toggle = row.findViewById(R.id.perm_toggle_btn);
        AtomicInteger taps = new AtomicInteger();

        AppDetailsPermissionsFragment.bindInternetSwitch(row, toggle, true, true, v -> taps.incrementAndGet());

        assertFalse(toggle.isChecked());
        assertTrue(toggle.isEnabled());
        assertTrue(row.performClick());
        assertEquals(1, taps.get());
    }

    @Test
    public void aUsesPermissionRowsMenuOpensFromItsButtonAndALongPress() {
        assertTheMenuOpensFromTheButtonAndALongPress(R.layout.item_app_details_perm);
    }

    @Test
    public void anAppOpRowsMenuOpensFromItsButtonAndALongPress() {
        assertTheMenuOpensFromTheButtonAndALongPress(R.layout.item_app_details_appop);
    }

    private void assertTheMenuOpensFromTheButtonAndALongPress(@LayoutRes int layout) {
        ViewGroup row = row(layout);
        View button = row.findViewById(R.id.action_menu);
        List<View> anchors = new ArrayList<>();

        AppDetailsPermissionsFragment.bindRowMenu(row, button, anchors::add);

        assertEquals(View.VISIBLE, button.getVisibility());
        assertTrue(button.performClick());
        assertEquals(1, anchors.size());
        assertSame(button, anchors.get(0));
        assertTrue(row.performLongClick());
        assertSame(row, anchors.get(1));
        // A long press on the row's text still opens the menu (#15)
        TextView text = firstSelectableText(row);
        text.setText("android.permission.CAMERA");
        assertTrue(text.performLongClick());
        assertEquals(3, anchors.size());
        assertSame(row, anchors.get(2));
    }

    @NonNull
    private static ViewGroup row(@LayoutRes int layout) {
        Activity activity = Robolectric.buildActivity(Activity.class).create().get();
        activity.setTheme(R.style.AppTheme_V2);
        FrameLayout parent = new FrameLayout(activity);
        activity.setContentView(parent);
        ViewGroup row = (ViewGroup) activity.getLayoutInflater().inflate(layout, parent, false);
        parent.addView(row);
        return row;
    }

    @NonNull
    private static TextView firstSelectableText(@NonNull ViewGroup group) {
        TextView found = findSelectableText(group);
        if (found == null) {
            throw new AssertionError("no selectable text in the row");
        }
        return found;
    }

    @Nullable
    private static TextView findSelectableText(@NonNull ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); ++i) {
            View child = group.getChildAt(i);
            if (child instanceof ViewGroup) {
                TextView found = findSelectableText((ViewGroup) child);
                if (found != null) {
                    return found;
                }
            } else if (child instanceof TextView && ((TextView) child).isTextSelectable()) {
                return (TextView) child;
            }
        }
        return null;
    }

    private static boolean hasState(@NonNull int[] states, int state) {
        for (int s : states) {
            if (s == state) {
                return true;
            }
        }
        return false;
    }
}
