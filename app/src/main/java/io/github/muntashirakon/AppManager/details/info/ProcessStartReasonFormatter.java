// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import android.app.ApplicationStartInfo;
import android.content.Context;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import io.github.muntashirakon.AppManager.R;

/**
 * Formats Android 15+ {@link ApplicationStartInfo} records ("why did this app start?")
 * into concise diagnostic labels and subtitles for App Info.
 *
 * <p>No time is shown: the record's startup timestamps are monotonic nanoseconds since boot
 * (activity launches use the uptime clock, which stops in deep sleep), and records survive a
 * reboot, so none of them converts to a wall-clock time. The list is already newest first.
 */
public final class ProcessStartReasonFormatter {
    static final String SEPARATOR = " · ";

    private ProcessStartReasonFormatter() {
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @NonNull
    public static String reasonLabel(@NonNull Context context, int reason) {
        switch (reason) {
            case ApplicationStartInfo.START_REASON_ALARM:
                return context.getString(R.string.start_reason_alarm);
            case ApplicationStartInfo.START_REASON_BACKUP:
                return context.getString(R.string.backup);
            case ApplicationStartInfo.START_REASON_BOOT_COMPLETE:
                return context.getString(R.string.start_reason_boot_complete);
            case ApplicationStartInfo.START_REASON_BROADCAST:
                return context.getString(R.string.start_reason_broadcast);
            case ApplicationStartInfo.START_REASON_CONTENT_PROVIDER:
                return context.getString(R.string.start_reason_content_provider);
            case ApplicationStartInfo.START_REASON_JOB:
                return context.getString(R.string.start_reason_job);
            case ApplicationStartInfo.START_REASON_LAUNCHER:
                return context.getString(R.string.start_reason_launcher);
            case ApplicationStartInfo.START_REASON_LAUNCHER_RECENTS:
                return context.getString(R.string.start_reason_recents);
            case ApplicationStartInfo.START_REASON_PUSH:
                return context.getString(R.string.start_reason_push);
            case ApplicationStartInfo.START_REASON_SERVICE:
                return context.getString(R.string.start_reason_service);
            case ApplicationStartInfo.START_REASON_START_ACTIVITY:
                return context.getString(R.string.start_reason_start_activity);
            case ApplicationStartInfo.START_REASON_OTHER:
            default:
                return context.getString(R.string.start_reason_other, reason);
        }
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @NonNull
    public static String startTypeLabel(@NonNull Context context, int startType) {
        switch (startType) {
            case ApplicationStartInfo.START_TYPE_COLD:
                return context.getString(R.string.start_type_cold);
            case ApplicationStartInfo.START_TYPE_WARM:
                return context.getString(R.string.start_type_warm);
            case ApplicationStartInfo.START_TYPE_HOT:
                return context.getString(R.string.start_type_hot);
            case ApplicationStartInfo.START_TYPE_UNSET:
            default:
                return "";
        }
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @NonNull
    public static String formatDetail(@NonNull Context context, @NonNull ApplicationStartInfo info) {
        return formatDetail(context, info.getStartType(), info.wasForceStopped(), info.getProcessName());
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @NonNull
    static String formatDetail(@NonNull Context context, int startType, boolean wasForceStopped,
                               @Nullable String processName) {
        StringBuilder sb = new StringBuilder();
        String type = startTypeLabel(context, startType);
        if (!type.isEmpty()) {
            sb.append(type);
        }
        if (wasForceStopped) {
            if (sb.length() > 0) sb.append(SEPARATOR);
            sb.append(context.getString(R.string.start_after_force_stop));
        }
        if (processName != null && !processName.isEmpty()) {
            if (sb.length() > 0) sb.append(SEPARATOR);
            sb.append(processName);
        }
        return sb.toString();
    }
}
