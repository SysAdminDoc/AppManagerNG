// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.sysconfig;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.util.HashMap;
import java.util.Map;

import io.github.muntashirakon.AppManager.R;

/**
 * What each kind of entry in Labs > System config means and how much it hands to the apps on it, as translatable
 * strings (#70). The lists come from the system image's XML files; nothing here changes them.
 */
public final class SysConfigDescriptions {
    private SysConfigDescriptions() {
    }

    /** How much an entry of this kind grants the apps or IDs on it. */
    public enum Risk {
        LOW(R.string.sys_config_risk_low),
        MEDIUM(R.string.sys_config_risk_medium),
        HIGH(R.string.sys_config_risk_high);

        @StringRes
        public final int label;

        Risk(@StringRes int label) {
            this.label = label;
        }
    }

    private static final class Info {
        @StringRes
        final int description;
        @NonNull
        final Risk risk;

        Info(@StringRes int description, @NonNull Risk risk) {
            this.description = description;
            this.risk = risk;
        }
    }

    private static final Map<String, Info> sInfo = new HashMap<>();

    static {
        add(SysConfigType.TYPE_GROUP, R.string.sys_config_desc_group, Risk.LOW);
        add(SysConfigType.TYPE_PERMISSION, R.string.sys_config_desc_permission, Risk.MEDIUM);
        add(SysConfigType.TYPE_ASSIGN_PERMISSION, R.string.sys_config_desc_assign_permission, Risk.MEDIUM);
        add(SysConfigType.TYPE_SPLIT_PERMISSION, R.string.sys_config_desc_split_permission, Risk.LOW);
        add(SysConfigType.TYPE_LIBRARY, R.string.sys_config_desc_library, Risk.LOW);
        add(SysConfigType.TYPE_FEATURE, R.string.sys_config_desc_feature, Risk.LOW);
        add(SysConfigType.TYPE_UNAVAILABLE_FEATURE, R.string.sys_config_desc_unavailable_feature, Risk.LOW);
        add(SysConfigType.TYPE_UNKNOWN_FEATURE, R.string.sys_config_desc_unknown_feature, Risk.LOW);
        add(SysConfigType.TYPE_ALLOW_IN_POWER_SAVE_EXCEPT_IDLE,
                R.string.sys_config_desc_allow_in_power_save_except_idle, Risk.MEDIUM);
        add(SysConfigType.TYPE_ALLOW_IN_POWER_SAVE, R.string.sys_config_desc_allow_in_power_save, Risk.MEDIUM);
        add(SysConfigType.TYPE_ALLOW_IN_DATA_USAGE_SAVE, R.string.sys_config_desc_allow_in_data_usage_save,
                Risk.LOW);
        add(SysConfigType.TYPE_ALLOW_UNTHROTTLED_LOCATION, R.string.sys_config_desc_allow_unthrottled_location,
                Risk.MEDIUM);
        add(SysConfigType.TYPE_ALLOW_IGNORE_LOCATION_SETTINGS,
                R.string.sys_config_desc_allow_ignore_location_settings, Risk.HIGH);
        add(SysConfigType.TYPE_ALLOW_IMPLICIT_BROADCAST, R.string.sys_config_desc_allow_implicit_broadcast,
                Risk.LOW);
        add(SysConfigType.TYPE_APP_LINK, R.string.sys_config_desc_app_link, Risk.LOW);
        add(SysConfigType.TYPE_SYSTEM_USER_WHITELISTED_APP, R.string.sys_config_desc_system_user_whitelisted_app,
                Risk.LOW);
        add(SysConfigType.TYPE_SYSTEM_USER_BLACKLISTED_APP, R.string.sys_config_desc_system_user_blacklisted_app,
                Risk.LOW);
        add(SysConfigType.TYPE_DEFAULT_ENABLED_VR_APP, R.string.sys_config_desc_default_enabled_vr_app, Risk.LOW);
        add(SysConfigType.TYPE_COMPONENT_OVERRIDE, R.string.sys_config_desc_component_override, Risk.MEDIUM);
        add(SysConfigType.TYPE_BACKUP_TRANSPORT_WHITELISTED_SERVICE,
                R.string.sys_config_desc_backup_transport_whitelisted_service, Risk.HIGH);
        add(SysConfigType.TYPE_DISABLED_UNTIL_USED_PREINSTALLED_CARRIER_ASSOCIATED_APP,
                R.string.sys_config_desc_disabled_until_used_preinstalled_carrier_associated_app, Risk.LOW);
        add(SysConfigType.TYPE_DISABLED_UNTIL_USED_PREINSTALLED_CARRIER_APP,
                R.string.sys_config_desc_disabled_until_used_preinstalled_carrier_app, Risk.LOW);
        add(SysConfigType.TYPE_PRIVAPP_PERMISSIONS, R.string.sys_config_desc_privapp_permissions, Risk.HIGH);
        add(SysConfigType.TYPE_OEM_PERMISSIONS, R.string.sys_config_desc_oem_permissions, Risk.HIGH);
        add(SysConfigType.TYPE_HIDDEN_API_WHITELISTED_APP, R.string.sys_config_desc_hidden_api_whitelisted_app,
                Risk.MEDIUM);
        add(SysConfigType.TYPE_ALLOW_ASSOCIATION, R.string.sys_config_desc_allow_association, Risk.LOW);
        add(SysConfigType.TYPE_APP_DATA_ISOLATION_WHITELISTED_APP,
                R.string.sys_config_desc_app_data_isolation_whitelisted_app, Risk.HIGH);
        add(SysConfigType.TYPE_BUGREPORT_WHITELISTED, R.string.sys_config_desc_bugreport_whitelisted, Risk.HIGH);
        add(SysConfigType.TYPE_INSTALL_IN_USER_TYPE, R.string.sys_config_desc_install_in_user_type, Risk.LOW);
        add(SysConfigType.TYPE_NAMED_ACTOR, R.string.sys_config_desc_named_actor, Risk.MEDIUM);
        add(SysConfigType.TYPE_ROLLBACK_WHITELISTED_APP, R.string.sys_config_desc_rollback_whitelisted_app,
                Risk.MEDIUM);
        add(SysConfigType.TYPE_WHITELISTED_STAGED_INSTALLER, R.string.sys_config_desc_whitelisted_staged_installer,
                Risk.HIGH);
    }

    private static void add(@NonNull @SysConfigType String type, @StringRes int description, @NonNull Risk risk) {
        sInfo.put(type, new Info(description, risk));
    }

    /** What entries of this kind are, or 0 for a kind this version doesn't know. */
    @StringRes
    public static int getDescription(@NonNull String type) {
        Info info = sInfo.get(type);
        return info != null ? info.description : 0;
    }

    @Nullable
    public static Risk getRisk(@NonNull String type) {
        Info info = sInfo.get(type);
        return info != null ? info.risk : null;
    }
}
