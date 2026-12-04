// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.history.ops;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.view.MenuItem;
import android.view.SubMenu;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.view.menu.MenuBuilder;
import androidx.appcompat.view.menu.MenuItemImpl;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;

import io.github.muntashirakon.AppManager.R;

/**
 * History's Sort menu drew square checkboxes for a choice of one (#95): each item set android:checkable, which wins
 * over its group's checkableBehavior="single", so none of them was exclusive. They're radio buttons now.
 */
@RunWith(RobolectricTestRunner.class)
public class OpHistorySortMenuTest {
    private ActivityController<AppCompatActivity> mController;

    @Before
    public void setUp() {
        mController = Robolectric.buildActivity(AppCompatActivity.class);
        mController.get().setTheme(R.style.AppTheme_V2);
        mController.setup();
    }

    @After
    public void tearDown() {
        mController.pause().stop().destroy();
    }

    @Test
    public void theSortOrdersAreOneChoice() {
        SubMenu sort = sortMenu();
        assertEquals(5, sort.size());
        for (int i = 0; i < sort.size(); ++i) {
            MenuItem item = sort.getItem(i);
            assertTrue(item.getTitle() + " is checkable", item.isCheckable());
            // Exclusive items are the ones a menu draws as radio buttons
            assertTrue(item.getTitle() + " is a radio button", ((MenuItemImpl) item).isExclusiveCheckable());
        }
    }

    @Test
    public void choosingAnotherOrderClearsTheLastOne() {
        SubMenu sort = sortMenu();
        MenuItem newest = sort.findItem(R.id.action_sort_history_newest);
        MenuItem risk = sort.findItem(R.id.action_sort_history_risk);

        newest.setChecked(true);
        risk.setChecked(true);

        assertTrue(risk.isChecked());
        assertFalse(newest.isChecked());
    }

    private SubMenu sortMenu() {
        MenuBuilder menu = new MenuBuilder(mController.get());
        mController.get().getMenuInflater().inflate(R.menu.activity_op_history_actions, menu);
        MenuItem sort = menu.findItem(R.id.action_sort_history);
        assertNotNull(sort);
        assertNotNull(sort.getSubMenu());
        return sort.getSubMenu();
    }
}
