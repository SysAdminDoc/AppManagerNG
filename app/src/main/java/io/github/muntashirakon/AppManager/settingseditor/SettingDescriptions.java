// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.settingseditor;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import io.github.muntashirakon.AppManager.R;

/**
 * What the commonly changed AOSP keys of the System, Secure and Global tables do and which values they take, as
 * translatable strings, and a category for every key so the editor can filter a long table (#48, #31).
 */
public final class SettingDescriptions {
    private SettingDescriptions() {
    }

    /** The filter chips of the editor, in the order they're shown. */
    public enum Category {
        DISPLAY(R.string.settings_editor_category_display),
        SOUND(R.string.settings_editor_category_sound),
        CONNECTIVITY(R.string.settings_editor_category_connectivity),
        POWER(R.string.battery),
        ANIMATIONS(R.string.settings_editor_category_animations),
        DEVELOPER(R.string.settings_editor_category_developer),
        SECURITY(R.string.security),
        LOCATION(R.string.perm_group_location),
        ACCESSIBILITY(R.string.settings_editor_category_accessibility),
        INPUT(R.string.settings_editor_category_input),
        OTHER(R.string.other);

        @StringRes
        public final int label;

        Category(@StringRes int label) {
            this.label = label;
        }
    }

    private static final Map<String, Integer> sDescriptions = new HashMap<>();
    private static final Map<String, Category> sCategories = new HashMap<>();

    static {
        // System
        add("accelerometer_rotation", R.string.settings_key_accelerometer_rotation, Category.DISPLAY);
        add("user_rotation", R.string.settings_key_user_rotation, Category.DISPLAY);
        add("screen_brightness", R.string.settings_key_screen_brightness, Category.DISPLAY);
        add("screen_brightness_mode", R.string.settings_key_screen_brightness_mode, Category.DISPLAY);
        add("screen_brightness_for_vr", R.string.settings_key_screen_brightness_for_vr, Category.DISPLAY);
        add("screen_auto_brightness_adj", R.string.settings_key_screen_auto_brightness_adj, Category.DISPLAY);
        add("screen_off_timeout", R.string.settings_key_screen_off_timeout, Category.DISPLAY);
        add("font_scale", R.string.settings_key_font_scale, Category.DISPLAY);
        add("peak_refresh_rate", R.string.settings_key_peak_refresh_rate, Category.DISPLAY);
        add("min_refresh_rate", R.string.settings_key_min_refresh_rate, Category.DISPLAY);
        add("time_12_24", R.string.settings_key_time_12_24, Category.OTHER);
        add("system_locales", R.string.settings_key_system_locales, Category.OTHER);
        add("haptic_feedback_enabled", R.string.settings_key_haptic_feedback_enabled, Category.SOUND);
        add("sound_effects_enabled", R.string.settings_key_sound_effects_enabled, Category.SOUND);
        add("dtmf_tone", R.string.settings_key_dtmf_tone, Category.SOUND);
        add("dtmf_tone_type", R.string.settings_key_dtmf_tone_type, Category.SOUND);
        add("lockscreen_sounds_enabled", R.string.settings_key_lockscreen_sounds_enabled, Category.SOUND);
        add("vibrate_when_ringing", R.string.settings_key_vibrate_when_ringing, Category.SOUND);
        add("ringtone", R.string.settings_key_ringtone, Category.SOUND);
        add("notification_sound", R.string.settings_key_notification_sound, Category.SOUND);
        add("alarm_alert", R.string.settings_key_alarm_alert, Category.SOUND);
        add("ringtone_set", R.string.settings_key_sound_set, Category.SOUND);
        add("notification_sound_set", R.string.settings_key_sound_set, Category.SOUND);
        add("alarm_alert_set", R.string.settings_key_sound_set, Category.SOUND);
        add("notification_light_pulse", R.string.settings_key_notification_light_pulse, Category.DISPLAY);
        add("hearing_aid", R.string.settings_key_hearing_aid, Category.ACCESSIBILITY);
        add("hide_rotation_lock_toggle_for_accessibility",
                R.string.settings_key_hide_rotation_lock_toggle_for_accessibility, Category.ACCESSIBILITY);
        add("pointer_location", R.string.settings_key_pointer_location, Category.DEVELOPER);
        add("show_touches", R.string.settings_key_show_touches, Category.DEVELOPER);
        add("pointer_speed", R.string.settings_key_pointer_speed, Category.INPUT);
        add("show_password", R.string.settings_key_show_password, Category.SECURITY);
        add("status_bar_show_battery_percent", R.string.settings_key_status_bar_show_battery_percent,
                Category.POWER);
        add("dim_screen", R.string.settings_key_dim_screen, Category.DISPLAY);
        // Secure
        add("android_id", R.string.settings_key_android_id, Category.SECURITY);
        add("default_input_method", R.string.settings_key_default_input_method, Category.INPUT);
        add("enabled_input_methods", R.string.settings_key_enabled_input_methods, Category.INPUT);
        add("show_ime_with_hard_keyboard", R.string.settings_key_show_ime_with_hard_keyboard, Category.INPUT);
        add("long_press_timeout", R.string.settings_key_long_press_timeout, Category.ACCESSIBILITY);
        add("accessibility_enabled", R.string.settings_key_accessibility_enabled, Category.ACCESSIBILITY);
        add("enabled_accessibility_services", R.string.settings_key_enabled_accessibility_services,
                Category.ACCESSIBILITY);
        add("accessibility_display_magnification_enabled",
                R.string.settings_key_accessibility_display_magnification_enabled, Category.ACCESSIBILITY);
        add("accessibility_display_inversion_enabled", R.string.settings_key_accessibility_display_inversion_enabled,
                Category.ACCESSIBILITY);
        add("accessibility_display_daltonizer_enabled",
                R.string.settings_key_accessibility_display_daltonizer_enabled, Category.ACCESSIBILITY);
        add("accessibility_display_daltonizer", R.string.settings_key_accessibility_display_daltonizer,
                Category.ACCESSIBILITY);
        add("high_text_contrast_enabled", R.string.settings_key_high_text_contrast_enabled, Category.ACCESSIBILITY);
        add("tts_default_rate", R.string.settings_key_tts_default_rate, Category.ACCESSIBILITY);
        add("tts_default_pitch", R.string.settings_key_tts_default_pitch, Category.ACCESSIBILITY);
        add("enabled_notification_listeners", R.string.settings_key_enabled_notification_listeners,
                Category.SECURITY);
        add("location_mode", R.string.settings_key_location_mode, Category.LOCATION);
        add("mock_location", R.string.settings_key_mock_location, Category.LOCATION);
        add("install_non_market_apps", R.string.settings_key_install_non_market_apps, Category.SECURITY);
        add("lock_screen_show_notifications", R.string.settings_key_lock_screen_show_notifications,
                Category.SECURITY);
        add("lock_screen_allow_private_notifications", R.string.settings_key_lock_screen_allow_private_notifications,
                Category.SECURITY);
        add("user_setup_complete", R.string.settings_key_user_setup_complete, Category.OTHER);
        add("doze_enabled", R.string.settings_key_doze_enabled, Category.DISPLAY);
        add("doze_always_on", R.string.settings_key_doze_always_on, Category.DISPLAY);
        add("screensaver_enabled", R.string.settings_key_screensaver_enabled, Category.DISPLAY);
        add("night_display_activated", R.string.settings_key_night_display_activated, Category.DISPLAY);
        add("night_display_auto_mode", R.string.settings_key_night_display_auto_mode, Category.DISPLAY);
        add("night_display_color_temperature", R.string.settings_key_night_display_color_temperature,
                Category.DISPLAY);
        add("ui_night_mode", R.string.settings_key_ui_night_mode, Category.DISPLAY);
        add("display_density_forced", R.string.settings_key_display_density_forced, Category.DISPLAY);
        add("navigation_mode", R.string.settings_key_navigation_mode, Category.INPUT);
        add("sysui_qs_tiles", R.string.settings_key_sysui_qs_tiles, Category.OTHER);
        add("immersive_mode_confirmations", R.string.settings_key_immersive_mode_confirmations, Category.DISPLAY);
        add("notification_badging", R.string.settings_key_notification_badging, Category.OTHER);
        add("camera_double_tap_power_gesture_disabled",
                R.string.settings_key_camera_double_tap_power_gesture_disabled, Category.INPUT);
        add("skip_first_use_hints", R.string.settings_key_skip_first_use_hints, Category.OTHER);
        add("backup_enabled", R.string.settings_key_backup_enabled, Category.OTHER);
        add("bluetooth_name", R.string.settings_key_bluetooth_name, Category.CONNECTIVITY);
        add("assistant", R.string.settings_key_assistant, Category.OTHER);
        // Global
        add("adb_enabled", R.string.settings_key_adb_enabled, Category.DEVELOPER);
        add("adb_wifi_enabled", R.string.settings_key_adb_wifi_enabled, Category.DEVELOPER);
        add("development_settings_enabled", R.string.settings_key_development_settings_enabled,
                Category.DEVELOPER);
        add("always_finish_activities", R.string.settings_key_always_finish_activities, Category.DEVELOPER);
        add("debug_app", R.string.settings_key_debug_app, Category.DEVELOPER);
        add("wait_for_debugger", R.string.settings_key_wait_for_debugger, Category.DEVELOPER);
        add("enable_freeform_support", R.string.settings_key_enable_freeform_support, Category.DEVELOPER);
        add("hidden_api_policy", R.string.settings_key_hidden_api_policy, Category.DEVELOPER);
        add("settings_enable_monitor_phantom_procs", R.string.settings_key_settings_enable_monitor_phantom_procs,
                Category.DEVELOPER);
        add("window_animation_scale", R.string.settings_key_window_animation_scale, Category.ANIMATIONS);
        add("transition_animation_scale", R.string.settings_key_transition_animation_scale, Category.ANIMATIONS);
        add("animator_duration_scale", R.string.settings_key_animator_duration_scale, Category.ANIMATIONS);
        add("airplane_mode_on", R.string.settings_key_airplane_mode_on, Category.CONNECTIVITY);
        add("wifi_on", R.string.settings_key_wifi_on, Category.CONNECTIVITY);
        add("bluetooth_on", R.string.settings_key_bluetooth_on, Category.CONNECTIVITY);
        add("mobile_data", R.string.settings_key_mobile_data, Category.CONNECTIVITY);
        add("mobile_data_always_on", R.string.settings_key_mobile_data_always_on, Category.CONNECTIVITY);
        add("data_roaming", R.string.settings_key_data_roaming, Category.CONNECTIVITY);
        add("wifi_scan_always_enabled", R.string.settings_key_wifi_scan_always_enabled, Category.LOCATION);
        add("ble_scan_always_enabled", R.string.settings_key_ble_scan_always_enabled, Category.LOCATION);
        add("private_dns_mode", R.string.settings_key_private_dns_mode, Category.CONNECTIVITY);
        add("private_dns_specifier", R.string.settings_key_private_dns_specifier, Category.CONNECTIVITY);
        add("captive_portal_mode", R.string.settings_key_captive_portal_mode, Category.CONNECTIVITY);
        add("captive_portal_http_url", R.string.settings_key_captive_portal_http_url, Category.CONNECTIVITY);
        add("captive_portal_https_url", R.string.settings_key_captive_portal_https_url, Category.CONNECTIVITY);
        add("preferred_network_mode", R.string.settings_key_preferred_network_mode, Category.CONNECTIVITY);
        add("device_name", R.string.settings_key_device_name, Category.OTHER);
        add("stay_on_while_plugged_in", R.string.settings_key_stay_on_while_plugged_in, Category.POWER);
        add("low_power", R.string.settings_key_low_power, Category.POWER);
        add("low_power_trigger_level", R.string.settings_key_low_power_trigger_level, Category.POWER);
        add("adaptive_battery_management_enabled", R.string.settings_key_adaptive_battery_management_enabled,
                Category.POWER);
        add("app_standby_enabled", R.string.settings_key_app_standby_enabled, Category.POWER);
        add("charging_sounds_enabled", R.string.settings_key_charging_sounds_enabled, Category.SOUND);
        add("auto_time", R.string.settings_key_auto_time, Category.OTHER);
        add("auto_time_zone", R.string.settings_key_auto_time_zone, Category.OTHER);
        add("zen_mode", R.string.settings_key_zen_mode, Category.SOUND);
        add("heads_up_notifications_enabled", R.string.settings_key_heads_up_notifications_enabled,
                Category.OTHER);
        add("package_verifier_enable", R.string.settings_key_package_verifier_enable, Category.SECURITY);
        add("verifier_verify_adb_installs", R.string.settings_key_verifier_verify_adb_installs, Category.SECURITY);
        add("policy_control", R.string.settings_key_policy_control, Category.DISPLAY);
        add("ota_disable_automatic_update", R.string.settings_key_ota_disable_automatic_update, Category.OTHER);
        add("device_provisioned", R.string.settings_key_device_provisioned, Category.OTHER);
        add("boot_count", R.string.settings_key_boot_count, Category.OTHER);
    }

    private static void add(@NonNull String key, @StringRes int description, @NonNull Category category) {
        sDescriptions.put(key, description);
        sCategories.put(key, category);
    }

    /** The description of a known key, or 0. */
    @StringRes
    public static int getDescription(@NonNull String key) {
        Integer description = sDescriptions.get(key);
        if (description != null) {
            return description;
        }
        if (key.startsWith("volume_")) {
            // volume_ring, volume_music, volume_alarm and the rest, with _speaker and other device suffixes
            return R.string.settings_key_volume;
        }
        return 0;
    }

    /** The keys with a description of their own. */
    @NonNull
    public static Set<String> describedKeys() {
        return Collections.unmodifiableSet(sDescriptions.keySet());
    }

    private static final String[][] CATEGORY_WORDS = new String[Category.values().length][];

    static {
        // Checked in this order, so "lock_screen" is Security before Display and "volume_ring" Sound.
        words(Category.ACCESSIBILITY, "accessibility", "magnification", "daltonizer", "inversion", "contrast",
                "captioning", "tts", "talkback", "hearing");
        words(Category.ANIMATIONS, "animation", "animations", "animator", "anim");
        words(Category.DEVELOPER, "adb", "debug", "debuggable", "development", "developer", "strict", "gpu", "hwui",
                "profiler");
        words(Category.LOCATION, "location", "gps", "geo", "mock");
        words(Category.SECURITY, "lock", "lockscreen", "keyguard", "password", "verifier", "verify", "unknown",
                "trust", "fingerprint", "face", "biometric", "biometrics", "encryption", "credential",
                "credentials", "sensitive");
        words(Category.CONNECTIVITY, "wifi", "wlan", "bluetooth", "bt", "ble", "nfc", "network", "networks",
                "airplane", "roaming", "tether", "tethering", "hotspot", "vpn", "dns", "captive", "ethernet", "mobile",
                "cellular", "lte", "volte", "ims", "wfc", "sim", "radio", "usb", "cdma", "gsm", "telephony", "sms",
                "mms", "data");
        words(Category.POWER, "battery", "power", "charging", "standby", "idle", "sleep", "stay", "plugged",
                "doze");
        words(Category.SOUND, "volume", "sound", "sounds", "ringtone", "ring", "ringer", "vibrate", "vibration",
                "haptic", "dtmf", "audio", "alarm", "mute", "zen", "tone");
        words(Category.DISPLAY, "brightness", "screen", "display", "density", "font", "rotation", "rotate",
                "refresh", "night", "dark", "color", "colour", "theme", "wallpaper", "screensaver", "dream", "aod");
        words(Category.INPUT, "input", "keyboard", "ime", "spell", "autofill", "typing", "pointer", "gesture",
                "navigation");
    }

    private static final Category[] CATEGORY_ORDER = {Category.ACCESSIBILITY, Category.ANIMATIONS,
            Category.DEVELOPER, Category.LOCATION, Category.SECURITY, Category.CONNECTIVITY, Category.POWER,
            Category.SOUND, Category.DISPLAY, Category.INPUT};

    private static void words(@NonNull Category category, @NonNull String... words) {
        CATEGORY_WORDS[category.ordinal()] = words;
    }

    /** The category of any key: a known key's own, otherwise what the words of its name point to. */
    @NonNull
    public static Category getCategory(@NonNull String key) {
        Category known = sCategories.get(key);
        if (known != null) {
            return known;
        }
        Set<String> words = new HashSet<>(Arrays.asList(key.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")));
        for (Category category : CATEGORY_ORDER) {
            for (String word : CATEGORY_WORDS[category.ordinal()]) {
                if (words.contains(word)) {
                    return category;
                }
            }
        }
        return Category.OTHER;
    }
}
