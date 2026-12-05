// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.settingseditor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import io.github.muntashirakon.AppManager.R;

/** #48 and #31: what the known keys do, and a category for every key. */
@RunWith(RobolectricTestRunner.class)
public class SettingDescriptionsTest {
    @Test
    public void theCommonAospKeysAreDescribed() {
        Context context = ApplicationProvider.getApplicationContext();
        Set<String> keys = SettingDescriptions.describedKeys();
        assertTrue("a few dozen keys at least, found " + keys.size(), keys.size() >= 60);
        for (String key : Arrays.asList("accelerometer_rotation", "screen_off_timeout", "font_scale", "adb_enabled",
                "location_mode", "window_animation_scale", "private_dns_mode", "stay_on_while_plugged_in",
                "zen_mode", "hidden_api_policy", "ringtone_set", "system_locales")) {
            assertTrue(key, keys.contains(key));
        }
        for (String key : keys) {
            int description = SettingDescriptions.getDescription(key);
            assertTrue(key, description != 0);
            assertFalse(key, context.getString(description).trim().isEmpty());
        }
    }

    @Test
    public void everyVolumeKeySharesOneDescriptionAndUnknownKeysHaveNone() {
        assertEquals(R.string.settings_key_volume, SettingDescriptions.getDescription("volume_ring"));
        assertEquals(R.string.settings_key_volume, SettingDescriptions.getDescription("volume_music_speaker"));
        assertEquals(0, SettingDescriptions.getDescription("lock_screen_owner_info"));
        assertEquals(0, SettingDescriptions.getDescription("some_vendor_flag"));
    }

    @Test
    public void everyKeyGetsACategoryFromItsOwnEntryOrTheWordsOfItsName() {
        // Known keys
        assertEquals(SettingDescriptions.Category.DEVELOPER, SettingDescriptions.getCategory("adb_enabled"));
        assertEquals(SettingDescriptions.Category.ANIMATIONS,
                SettingDescriptions.getCategory("transition_animation_scale"));
        assertEquals(SettingDescriptions.Category.POWER, SettingDescriptions.getCategory("low_power"));
        // Unknown keys, by the words in their names
        assertEquals(SettingDescriptions.Category.SECURITY,
                SettingDescriptions.getCategory("lock_screen_owner_info"));
        assertEquals(SettingDescriptions.Category.CONNECTIVITY,
                SettingDescriptions.getCategory("wifi_sleep_policy"));
        assertEquals(SettingDescriptions.Category.SOUND, SettingDescriptions.getCategory("volume_ring_speaker"));
        assertEquals(SettingDescriptions.Category.DISPLAY,
                SettingDescriptions.getCategory("screen_brightness_float"));
        assertEquals(SettingDescriptions.Category.ACCESSIBILITY,
                SettingDescriptions.getCategory("accessibility_button_targets"));
        assertEquals(SettingDescriptions.Category.OTHER, SettingDescriptions.getCategory("some_vendor_flag"));
        // A word, never a piece of one: "data" isn't in "metadata"
        assertEquals(SettingDescriptions.Category.OTHER, SettingDescriptions.getCategory("app_metadata_cache"));
    }

    @Test
    public void everyCategoryHasALabel() {
        Context context = ApplicationProvider.getApplicationContext();
        Set<String> labels = new HashSet<>();
        for (SettingDescriptions.Category category : SettingDescriptions.Category.values()) {
            labels.add(context.getString(category.label));
        }
        assertEquals("one label each", SettingDescriptions.Category.values().length, labels.size());
    }

    @Test
    public void theChangedCountTakesEachKeyOfTheTableOnce() {
        SettingsChange first = new SettingsChange(1L, SettingsTable.SECURE, "adb_enabled", "1", "0");
        SettingsChange back = new SettingsChange(2L, SettingsTable.SECURE, "adb_enabled", "0", "1");
        SettingsChange other = new SettingsChange(3L, SettingsTable.GLOBAL, "wifi_on", "1", "0");
        SettingsChange noOp = new SettingsChange(4L, SettingsTable.SECURE, "doze_enabled", "1", "1");
        assertEquals(Collections.singleton("adb_enabled"), SettingsEditorViewModel.changedKeys(
                Arrays.asList(back, first, other, noOp), SettingsTable.SECURE));
        assertEquals(Collections.emptySet(), SettingsEditorViewModel.changedKeys(
                Arrays.asList(back, first, other), SettingsTable.SYSTEM));
    }
}
