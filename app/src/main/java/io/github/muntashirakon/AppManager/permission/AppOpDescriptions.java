// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.permission;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.util.HashMap;
import java.util.Map;

import io.github.muntashirakon.AppManager.R;

/**
 * Short, translatable explanations of what each app op controls, keyed by the framework op name
 * ({@code AppOpsManager.opToName}). Ops the table doesn't know (vendor additions, ops newer than the table) have none.
 */
public final class AppOpDescriptions {
    private static final Map<String, Integer> DESCRIPTIONS = new HashMap<>();

    static {
        put("COARSE_LOCATION", R.string.app_op_desc_coarse_location);
        put("FINE_LOCATION", R.string.app_op_desc_fine_location);
        put("GPS", R.string.app_op_desc_gps);
        put("VIBRATE", R.string.app_op_desc_vibrate);
        put("READ_CONTACTS", R.string.app_op_desc_read_contacts);
        put("WRITE_CONTACTS", R.string.app_op_desc_write_contacts);
        put("READ_CALL_LOG", R.string.app_op_desc_read_call_log);
        put("WRITE_CALL_LOG", R.string.app_op_desc_write_call_log);
        put("READ_CALENDAR", R.string.app_op_desc_read_calendar);
        put("WRITE_CALENDAR", R.string.app_op_desc_write_calendar);
        put("WIFI_SCAN", R.string.app_op_desc_wifi_scan);
        put("POST_NOTIFICATION", R.string.app_op_desc_post_notification);
        put("NEIGHBORING_CELLS", R.string.app_op_desc_neighboring_cells);
        put("CALL_PHONE", R.string.app_op_desc_call_phone);
        put("READ_SMS", R.string.app_op_desc_read_sms);
        put("WRITE_SMS", R.string.app_op_desc_write_sms);
        put("RECEIVE_SMS", R.string.app_op_desc_receive_sms);
        put("RECEIVE_EMERGENCY_BROADCAST", R.string.app_op_desc_receive_emergency_broadcast);
        put("RECEIVE_MMS", R.string.app_op_desc_receive_mms);
        put("RECEIVE_WAP_PUSH", R.string.app_op_desc_receive_wap_push);
        put("SEND_SMS", R.string.app_op_desc_send_sms);
        put("READ_ICC_SMS", R.string.app_op_desc_read_icc_sms);
        put("WRITE_ICC_SMS", R.string.app_op_desc_write_icc_sms);
        put("WRITE_SETTINGS", R.string.app_op_desc_write_settings);
        put("SYSTEM_ALERT_WINDOW", R.string.app_op_desc_system_alert_window);
        put("ACCESS_NOTIFICATIONS", R.string.app_op_desc_access_notifications);
        put("CAMERA", R.string.app_op_desc_camera);
        put("RECORD_AUDIO", R.string.app_op_desc_record_audio);
        put("PLAY_AUDIO", R.string.app_op_desc_play_audio);
        put("READ_CLIPBOARD", R.string.app_op_desc_read_clipboard);
        put("WRITE_CLIPBOARD", R.string.app_op_desc_write_clipboard);
        put("TAKE_MEDIA_BUTTONS", R.string.app_op_desc_take_media_buttons);
        put("TAKE_AUDIO_FOCUS", R.string.app_op_desc_take_audio_focus);
        put("AUDIO_MASTER_VOLUME", R.string.app_op_desc_audio_master_volume);
        put("AUDIO_VOICE_VOLUME", R.string.app_op_desc_audio_voice_volume);
        put("AUDIO_RING_VOLUME", R.string.app_op_desc_audio_ring_volume);
        put("AUDIO_MEDIA_VOLUME", R.string.app_op_desc_audio_media_volume);
        put("AUDIO_ALARM_VOLUME", R.string.app_op_desc_audio_alarm_volume);
        put("AUDIO_NOTIFICATION_VOLUME", R.string.app_op_desc_audio_notification_volume);
        put("AUDIO_BLUETOOTH_VOLUME", R.string.app_op_desc_audio_bluetooth_volume);
        put("WAKE_LOCK", R.string.app_op_desc_wake_lock);
        put("MONITOR_LOCATION", R.string.app_op_desc_monitor_location);
        put("MONITOR_HIGH_POWER_LOCATION", R.string.app_op_desc_monitor_high_power_location);
        put("GET_USAGE_STATS", R.string.app_op_desc_get_usage_stats);
        put("MUTE_MICROPHONE", R.string.app_op_desc_mute_microphone);
        put("TOAST_WINDOW", R.string.app_op_desc_toast_window);
        put("PROJECT_MEDIA", R.string.app_op_desc_project_media);
        put("ACTIVATE_VPN", R.string.app_op_desc_activate_vpn);
        put("WRITE_WALLPAPER", R.string.app_op_desc_write_wallpaper);
        put("ASSIST_STRUCTURE", R.string.app_op_desc_assist_structure);
        put("ASSIST_SCREENSHOT", R.string.app_op_desc_assist_screenshot);
        put("READ_PHONE_STATE", R.string.app_op_desc_read_phone_state);
        put("ADD_VOICEMAIL", R.string.app_op_desc_add_voicemail);
        put("USE_SIP", R.string.app_op_desc_use_sip);
        put("PROCESS_OUTGOING_CALLS", R.string.app_op_desc_process_outgoing_calls);
        put("USE_FINGERPRINT", R.string.app_op_desc_use_fingerprint);
        put("BODY_SENSORS", R.string.app_op_desc_body_sensors);
        put("READ_CELL_BROADCASTS", R.string.app_op_desc_read_cell_broadcasts);
        put("MOCK_LOCATION", R.string.app_op_desc_mock_location);
        put("READ_EXTERNAL_STORAGE", R.string.app_op_desc_read_external_storage);
        put("WRITE_EXTERNAL_STORAGE", R.string.app_op_desc_write_external_storage);
        put("TURN_SCREEN_ON", R.string.app_op_desc_turn_screen_on);
        put("GET_ACCOUNTS", R.string.app_op_desc_get_accounts);
        put("RUN_IN_BACKGROUND", R.string.app_op_desc_run_in_background);
        put("AUDIO_ACCESSIBILITY_VOLUME", R.string.app_op_desc_audio_accessibility_volume);
        put("READ_PHONE_NUMBERS", R.string.app_op_desc_read_phone_numbers);
        put("REQUEST_INSTALL_PACKAGES", R.string.app_op_desc_request_install_packages);
        put("PICTURE_IN_PICTURE", R.string.app_op_desc_picture_in_picture);
        put("INSTANT_APP_START_FOREGROUND", R.string.app_op_desc_instant_app_start_foreground);
        put("ANSWER_PHONE_CALLS", R.string.app_op_desc_answer_phone_calls);
        put("RUN_ANY_IN_BACKGROUND", R.string.app_op_desc_run_any_in_background);
        put("CHANGE_WIFI_STATE", R.string.app_op_desc_change_wifi_state);
        put("REQUEST_DELETE_PACKAGES", R.string.app_op_desc_request_delete_packages);
        put("BIND_ACCESSIBILITY_SERVICE", R.string.app_op_desc_bind_accessibility_service);
        put("ACCEPT_HANDOVER", R.string.app_op_desc_accept_handover);
        put("MANAGE_IPSEC_TUNNELS", R.string.app_op_desc_manage_ipsec_tunnels);
        put("START_FOREGROUND", R.string.app_op_desc_start_foreground);
        put("BLUETOOTH_SCAN", R.string.app_op_desc_bluetooth_scan);
        put("USE_BIOMETRIC", R.string.app_op_desc_use_biometric);
        put("ACTIVITY_RECOGNITION", R.string.app_op_desc_activity_recognition);
        put("SMS_FINANCIAL_TRANSACTIONS", R.string.app_op_desc_sms_financial_transactions);
        put("READ_MEDIA_AUDIO", R.string.app_op_desc_read_media_audio);
        put("WRITE_MEDIA_AUDIO", R.string.app_op_desc_write_media_audio);
        put("READ_MEDIA_VIDEO", R.string.app_op_desc_read_media_video);
        put("WRITE_MEDIA_VIDEO", R.string.app_op_desc_write_media_video);
        put("READ_MEDIA_IMAGES", R.string.app_op_desc_read_media_images);
        put("WRITE_MEDIA_IMAGES", R.string.app_op_desc_write_media_images);
        put("LEGACY_STORAGE", R.string.app_op_desc_legacy_storage);
        put("ACCESS_ACCESSIBILITY", R.string.app_op_desc_access_accessibility);
        put("READ_DEVICE_IDENTIFIERS", R.string.app_op_desc_read_device_identifiers);
        put("ACCESS_MEDIA_LOCATION", R.string.app_op_desc_access_media_location);
        put("QUERY_ALL_PACKAGES", R.string.app_op_desc_query_all_packages);
        put("MANAGE_EXTERNAL_STORAGE", R.string.app_op_desc_manage_external_storage);
        put("INTERACT_ACROSS_PROFILES", R.string.app_op_desc_interact_across_profiles);
        put("ACTIVATE_PLATFORM_VPN", R.string.app_op_desc_activate_platform_vpn);
        put("LOADER_USAGE_STATS", R.string.app_op_desc_loader_usage_stats);
        put("AUTO_REVOKE_PERMISSIONS_IF_UNUSED", R.string.app_op_desc_auto_revoke_permissions_if_unused);
        put("AUTO_REVOKE_MANAGED_BY_INSTALLER", R.string.app_op_desc_auto_revoke_managed_by_installer);
        put("NO_ISOLATED_STORAGE", R.string.app_op_desc_no_isolated_storage);
        put("PHONE_CALL_MICROPHONE", R.string.app_op_desc_phone_call_microphone);
        put("PHONE_CALL_CAMERA", R.string.app_op_desc_phone_call_camera);
        put("RECORD_AUDIO_HOTWORD", R.string.app_op_desc_record_audio_hotword);
        put("MANAGE_ONGOING_CALLS", R.string.app_op_desc_manage_ongoing_calls);
        put("MANAGE_CREDENTIALS", R.string.app_op_desc_manage_credentials);
        put("USE_ICC_AUTH_WITH_DEVICE_IDENTIFIER", R.string.app_op_desc_use_icc_auth_with_device_identifier);
        put("RECORD_AUDIO_OUTPUT", R.string.app_op_desc_record_audio_output);
        put("SCHEDULE_EXACT_ALARM", R.string.app_op_desc_schedule_exact_alarm);
        put("FINE_LOCATION_SOURCE", R.string.app_op_desc_fine_location_source);
        put("COARSE_LOCATION_SOURCE", R.string.app_op_desc_coarse_location_source);
        put("MANAGE_MEDIA", R.string.app_op_desc_manage_media);
        put("BLUETOOTH_CONNECT", R.string.app_op_desc_bluetooth_connect);
        put("UWB_RANGING", R.string.app_op_desc_uwb_ranging);
        put("ACTIVITY_RECOGNITION_SOURCE", R.string.app_op_desc_activity_recognition_source);
        put("BLUETOOTH_ADVERTISE", R.string.app_op_desc_bluetooth_advertise);
        put("RECORD_INCOMING_PHONE_AUDIO", R.string.app_op_desc_record_incoming_phone_audio);
        put("NEARBY_WIFI_DEVICES", R.string.app_op_desc_nearby_wifi_devices);
        put("ESTABLISH_VPN_SERVICE", R.string.app_op_desc_establish_vpn_service);
        put("ESTABLISH_VPN_MANAGER", R.string.app_op_desc_establish_vpn_manager);
        put("ACCESS_RESTRICTED_SETTINGS", R.string.app_op_desc_access_restricted_settings);
        put("RECEIVE_SOUNDTRIGGER_AUDIO", R.string.app_op_desc_receive_soundtrigger_audio);
        put("RECEIVE_EXPLICIT_USER_INTERACTION_AUDIO", R.string.app_op_desc_receive_explicit_user_interaction_audio);
        put("RUN_USER_INITIATED_JOBS", R.string.app_op_desc_run_user_initiated_jobs);
        put("READ_MEDIA_VISUAL_USER_SELECTED", R.string.app_op_desc_read_media_visual_user_selected);
        put("SYSTEM_EXEMPT_FROM_SUSPENSION", R.string.app_op_desc_system_exempt_from_suspension);
        put("SYSTEM_EXEMPT_FROM_DISMISSIBLE_NOTIFICATIONS", R.string.app_op_desc_system_exempt_from_dismissible_notifications);
        put("READ_WRITE_HEALTH_DATA", R.string.app_op_desc_read_write_health_data);
        put("FOREGROUND_SERVICE_SPECIAL_USE", R.string.app_op_desc_foreground_service_special_use);
        put("SYSTEM_EXEMPT_FROM_POWER_RESTRICTIONS", R.string.app_op_desc_system_exempt_from_power_restrictions);
        put("SYSTEM_EXEMPT_FROM_HIBERNATION", R.string.app_op_desc_system_exempt_from_hibernation);
        put("SYSTEM_EXEMPT_FROM_ACTIVITY_BG_START_RESTRICTION", R.string.app_op_desc_system_exempt_from_activity_bg_start_restriction);
        put("CAPTURE_CONSENTLESS_BUGREPORT_ON_USERDEBUG_BUILD", R.string.app_op_desc_capture_consentless_bugreport_on_userdebug_build);
        put("USE_FULL_SCREEN_INTENT", R.string.app_op_desc_use_full_screen_intent);
        put("CAMERA_SANDBOXED", R.string.app_op_desc_camera_sandboxed);
        put("RECORD_AUDIO_SANDBOXED", R.string.app_op_desc_record_audio_sandboxed);
        put("RECEIVE_SANDBOX_TRIGGER_AUDIO", R.string.app_op_desc_receive_sandbox_trigger_audio);
        put("CREATE_ACCESSIBILITY_OVERLAY", R.string.app_op_desc_create_accessibility_overlay);
        put("MEDIA_ROUTING_CONTROL", R.string.app_op_desc_media_routing_control);
        put("ENABLE_MOBILE_DATA_BY_USER", R.string.app_op_desc_enable_mobile_data_by_user);
        put("RAPID_CLEAR_NOTIFICATIONS_BY_LISTENER", R.string.app_op_desc_rapid_clear_notifications_by_listener);
        put("READ_SYSTEM_GRAMMATICAL_GENDER", R.string.app_op_desc_read_system_grammatical_gender);
        put("ARCHIVE_ICON_OVERLAY", R.string.app_op_desc_archive_icon_overlay);
        put("UNARCHIVAL_CONFIRMATION", R.string.app_op_desc_unarchival_confirmation);
        put("EMERGENCY_LOCATION", R.string.app_op_desc_emergency_location);
        put("RECEIVE_SENSITIVE_NOTIFICATIONS", R.string.app_op_desc_receive_sensitive_notifications);
        put("READ_HEART_RATE", R.string.app_op_desc_read_heart_rate);
        put("READ_SKIN_TEMPERATURE", R.string.app_op_desc_read_skin_temperature);
        put("RANGING", R.string.app_op_desc_ranging);
        put("READ_OXYGEN_SATURATION", R.string.app_op_desc_read_oxygen_saturation);
        put("WRITE_SYSTEM_PREFERENCES", R.string.app_op_desc_write_system_preferences);
        put("CONTROL_AUDIO", R.string.app_op_desc_control_audio);
        put("CONTROL_AUDIO_PARTIAL", R.string.app_op_desc_control_audio_partial);
        put("EYE_TRACKING_COARSE", R.string.app_op_desc_eye_tracking_coarse);
        put("EYE_TRACKING_FINE", R.string.app_op_desc_eye_tracking_fine);
        put("FACE_TRACKING", R.string.app_op_desc_face_tracking);
        put("HAND_TRACKING", R.string.app_op_desc_hand_tracking);
        put("HEAD_TRACKING", R.string.app_op_desc_head_tracking);
        put("SCENE_UNDERSTANDING_COARSE", R.string.app_op_desc_scene_understanding_coarse);
        put("SCENE_UNDERSTANDING_FINE", R.string.app_op_desc_scene_understanding_fine);
        put("ACCESS_HID", R.string.app_op_desc_access_hid);
        put("ACCESS_LOCAL_NETWORK", R.string.app_op_desc_access_local_network);
        put("CONTINUE_ACROSS_DEVICES", R.string.app_op_desc_continue_across_devices);
        put("POST_PROMOTED_NOTIFICATIONS", R.string.app_op_desc_post_promoted_notifications);
        put("READ_BLOOD_PRESSURE", R.string.app_op_desc_read_blood_pressure);
        put("READ_HEART_RATE_VARIABILITY", R.string.app_op_desc_read_heart_rate_variability);
        put("READ_RESPIRATORY_RATE", R.string.app_op_desc_read_respiratory_rate);
        put("READ_VO2_MAX", R.string.app_op_desc_read_vo2_max);
        put("READ_CELL_IDENTITY", R.string.app_op_desc_read_cell_identity);
        put("READ_CELL_INFO", R.string.app_op_desc_read_cell_info);
        put("READ_OTP_SMS", R.string.app_op_desc_read_otp_sms);
        put("SYSTEM_APPLICATION_OVERLAY", R.string.app_op_desc_system_application_overlay);
        put("RECEIVE_EMERGECY_SMS", R.string.app_op_desc_receive_emergency_broadcast);
    }

    private AppOpDescriptions() {
    }

    private static void put(@NonNull String opName, @StringRes int description) {
        DESCRIPTIONS.put(opName, description);
    }

    /** The description's string resource, or 0 when the op has none. */
    @StringRes
    public static int getDescriptionRes(@Nullable String opName) {
        if (opName == null) {
            return 0;
        }
        Integer description = DESCRIPTIONS.get(opName);
        return description != null ? description : 0;
    }

    @Nullable
    public static String getDescription(@NonNull Context context, @Nullable String opName) {
        int description = getDescriptionRes(opName);
        return description != 0 ? context.getString(description) : null;
    }
}
