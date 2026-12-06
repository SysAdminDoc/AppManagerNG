// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.DialogInterface;
import android.os.Looper;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.settings.Prefs;

/**
 * Issue 62: "Customize action bar" opened a dialog with a title and a sentence but no actions to pick, since an
 * AlertDialog with a message never shows its choice list.
 */
@RunWith(RobolectricTestRunner.class)
public class AppInfoActionRailDialogTest {
    private ActivityController<AppCompatActivity> mController;

    @Before
    public void setUp() {
        Prefs.AppDetailsPage.setActionRailPriorityIds(Collections.emptyList());
        mController = Robolectric.buildActivity(AppCompatActivity.class);
        mController.get().setTheme(R.style.AppTheme_V2);
        mController.setup();
    }

    @After
    public void tearDown() {
        mController.pause().stop().destroy();
        Prefs.AppDetailsPage.setActionRailPriorityIds(Collections.emptyList());
    }

    @Test
    public void everyActionIsListedAndCanBeChecked() {
        AtomicInteger changes = new AtomicInteger();
        AlertDialog dialog = AppInfoFragment.newActionRailDialog(mController.get(), changes::incrementAndGet);
        dialog.show();
        idle();

        ListView list = dialog.getListView();
        assertNotNull(list);
        assertNotNull("the choices were never added to the dialog", list.getParent());
        assertTrue(list.isShown());
        String[] ids = AppInfoActionOrderResolver.getCustomizableActionIds();
        assertEquals(ids.length, list.getAdapter().getCount());
        // The explanation is still there, under the title
        TextView subtitle = dialog.findViewById(io.github.muntashirakon.ui.R.id.subtitle);
        assertNotNull(subtitle);
        assertEquals(mController.get().getString(R.string.app_info_action_rail_customize_message),
                subtitle.getText().toString());

        list.performItemClick(list.getChildAt(1), 1, list.getItemIdAtPosition(1));
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        idle();

        assertArrayEquals(new String[]{ids[1]}, Prefs.AppDetailsPage.getActionRailPriorityIds().toArray(new String[0]));
        assertEquals(1, changes.get());
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }
}
