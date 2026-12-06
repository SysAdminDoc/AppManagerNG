// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;

import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.TwoStatePreference;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.utils.AppPref;

/**
 * #31: settings switches without code of their own (Appearance's cross-script search and "App rows
 * follow the sort order", Backup's "Pause apps") showed OFF while the saved setting was ON, because
 * the page read them before it was pointed at the app's settings.
 */
@RunWith(RobolectricTestRunner.class)
public class SettingsSwitchStateTest {
    private static final String CROSS_SCRIPT = "main_window_cross_script_search";
    private static final String FOLLOWS_SORT = "main_window_metadata_follows_sort";
    private static final String PAUSE_APPS = "backup_pause_apps";

    private ActivityController<SettingsActivity> mController;
    private Object mCrossScriptBefore;
    private Object mFollowsSortBefore;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        Ops.setAuthenticated(context, true);
        mCrossScriptBefore = AppPref.getInstance().get(CROSS_SCRIPT);
        mFollowsSortBefore = AppPref.getInstance().get(FOLLOWS_SORT);
    }

    @After
    public void tearDown() {
        if (mController != null) {
            mController.pause().stop().destroy();
        }
        AppPref.getInstance().setPref(CROSS_SCRIPT, mCrossScriptBefore);
        AppPref.getInstance().setPref(FOLLOWS_SORT, mFollowsSortBefore);
        Ops.setAuthenticated(ApplicationProvider.getApplicationContext(), false);
    }

    @Test
    public void switchesSavedOnShowOn() {
        AppPref.getInstance().setPref(CROSS_SCRIPT, true);
        AppPref.getInstance().setPref(FOLLOWS_SORT, true);

        AppearancePreferences page = openAppearance();

        assertTrue("cross-script search", switchIn(page, CROSS_SCRIPT).isChecked());
        assertTrue("rows follow the sort order", switchIn(page, FOLLOWS_SORT).isChecked());
    }

    @Test
    public void switchesSavedOffShowOff() {
        AppPref.getInstance().setPref(CROSS_SCRIPT, false);
        AppPref.getInstance().setPref(FOLLOWS_SORT, false);

        AppearancePreferences page = openAppearance();

        assertEquals("cross-script search", false, switchIn(page, CROSS_SCRIPT).isChecked());
        assertEquals("rows follow the sort order", false, switchIn(page, FOLLOWS_SORT).isChecked());
    }

    @Test
    public void flippingASwitchSavesIt() {
        AppPref.getInstance().setPref(CROSS_SCRIPT, false);
        AppearancePreferences page = openAppearance();

        switchIn(page, CROSS_SCRIPT).performClick();

        assertEquals(true, AppPref.getInstance().get(CROSS_SCRIPT));
    }

    @Test
    public void backupPauseAppsSavedOnShowsOn() {
        Object before = AppPref.getInstance().get(PAUSE_APPS);
        try {
            AppPref.getInstance().setPref(PAUSE_APPS, true);

            PreferenceFragmentCompat page = openPage("backup_restore_prefs", BackupRestorePreferences.class);

            assertTrue(switchIn(page, PAUSE_APPS).isChecked());
        } finally {
            AppPref.getInstance().setPref(PAUSE_APPS, before);
        }
    }

    private AppearancePreferences openAppearance() {
        return (AppearancePreferences) openPage("appearance_prefs", AppearancePreferences.class);
    }

    private PreferenceFragmentCompat openPage(String key, Class<? extends PreferenceFragmentCompat> type) {
        mController = Robolectric.buildActivity(SettingsActivity.class, SettingsActivity.getSettingsIntent(
                ApplicationProvider.getApplicationContext(), key));
        mController.setup();
        shadowOf(Looper.getMainLooper()).idle();
        Fragment page = mController.get().getSupportFragmentManager().findFragmentById(R.id.main_layout);
        assertTrue("showed " + page, type.isInstance(page));
        return (PreferenceFragmentCompat) page;
    }

    private static TwoStatePreference switchIn(PreferenceFragmentCompat page, String key) {
        TwoStatePreference preference = page.findPreference(key);
        assertNotNull(key, preference);
        return preference;
    }
}
