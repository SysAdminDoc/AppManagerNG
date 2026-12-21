// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.muntashirakon.AppManager.R;

/** Small, host-testable classifiers for recent process exit diagnostics. */
public final class ExitHistoryDiagnostics {
    /** {@code ApplicationExitInfo.REASON_MEMORY_LIMITER} introduced in Android 17 QPR2 (API 37.2). */
    static final int REASON_MEMORY_LIMITER = 17;
    private static final String MEMORY_LIMITER_MARKER = "MemoryLimiter";
    /** Android writes the exit's detail as {@code [TAG] text}, for example {@code [REMOVE TASK] remove task}. */
    private static final Pattern SUBREASON_PREFIX = Pattern.compile("^\\[([A-Za-z0-9 _]+)\\]\\s*(.*)$",
            Pattern.DOTALL);
    private static final Map<String, Integer> SUBREASONS = new HashMap<>();

    static {
        SUBREASONS.put("UNKNOWN", R.string.exit_subreason_unknown);
        SUBREASONS.put("KILL ALL FG", R.string.exit_subreason_kill_all_fg);
        SUBREASONS.put("KILL ALL BG EXCEPT", R.string.exit_subreason_kill_all_bg_except);
        SUBREASONS.put("KILL UID", R.string.exit_subreason_kill_uid);
        SUBREASONS.put("KILL PID", R.string.exit_subreason_kill_pid);
        SUBREASONS.put("INVALID START", R.string.exit_subreason_invalid_start);
        SUBREASONS.put("INVALID STATE", R.string.exit_subreason_invalid_state);
        SUBREASONS.put("IMPERCEPTIBLE", R.string.exit_subreason_imperceptible);
        SUBREASONS.put("REMOVE LRU", R.string.exit_subreason_remove_lru);
        SUBREASONS.put("ISOLATED NOT NEEDED", R.string.exit_subreason_isolated_not_needed);
        SUBREASONS.put("FREEZER BINDER IOCTL", R.string.exit_subreason_freezer_binder_ioctl);
        SUBREASONS.put("FREEZER BINDER TRANSACTION", R.string.exit_subreason_freezer_binder_transaction);
        SUBREASONS.put("FREEZER BINDER ASYNC FULL", R.string.exit_subreason_freezer_binder_async_full);
        SUBREASONS.put("FORCE STOP", R.string.exit_subreason_force_stop);
        SUBREASONS.put("REMOVE TASK", R.string.exit_subreason_remove_task);
        SUBREASONS.put("STOP APP", R.string.exit_subreason_stop_app);
        SUBREASONS.put("KILL BACKGROUND", R.string.exit_subreason_kill_background);
        SUBREASONS.put("PACKAGE UPDATE", R.string.exit_subreason_package_update);
        SUBREASONS.put("UNDELIVERED BROADCAST", R.string.exit_subreason_undelivered_broadcast);
        SUBREASONS.put("SDK SANDBOX DIED", R.string.exit_subreason_sdk_sandbox_died);
        SUBREASONS.put("SDK SANDBOX NOT NEEDED", R.string.exit_subreason_sdk_sandbox_not_needed);
        SUBREASONS.put("EXCESSIVE BINDER OBJECTS", R.string.exit_subreason_excessive_binder_objects);
        SUBREASONS.put("OOM KILL", R.string.exit_subreason_oom_kill);
        SUBREASONS.put("WAIT FOR DEBUGGER", R.string.exit_subreason_wait_for_debugger);
        SUBREASONS.put("TOO MANY CACHED PROCS", R.string.exit_subreason_too_many_cached_procs);
        SUBREASONS.put("TOO MANY EMPTY PROCS", R.string.exit_subreason_too_many_empty_procs);
        SUBREASONS.put("TRIM EMPTY", R.string.exit_subreason_trim_empty);
        SUBREASONS.put("LARGE CACHED", R.string.exit_subreason_large_cached);
        SUBREASONS.put("MEMORY PRESSURE", R.string.exit_subreason_memory_pressure);
        SUBREASONS.put("EXCESSIVE CPU USAGE", R.string.exit_subreason_excessive_cpu_usage);
        SUBREASONS.put("SYSTEM UPDATE DONE", R.string.exit_subreason_system_update_done);
    }

    private ExitHistoryDiagnostics() {
    }

    static boolean isMemoryLimiterDescription(@Nullable String description) {
        return description != null && description.contains(MEMORY_LIMITER_MARKER);
    }

    static boolean isMemoryLimiterExit(int reason, @Nullable String description) {
        return reason == REASON_MEMORY_LIMITER || isMemoryLimiterDescription(description);
    }

    /**
     * The exit description with its bracketed tag translated. The text after the tag comes from the system and is
     * kept as is, unless it only repeats the tag. Descriptions without a known tag are returned unchanged.
     */
    @Nullable
    static String localizeDescription(@NonNull Context context, @Nullable String description) {
        if (description == null) {
            return null;
        }
        Matcher matcher = SUBREASON_PREFIX.matcher(description.trim());
        if (!matcher.matches()) {
            return description;
        }
        String tag = normalizeTag(matcher.group(1));
        Integer label = SUBREASONS.get(tag);
        if (label == null) {
            return description;
        }
        String translated = context.getString(label);
        String rest = matcher.group(2).trim();
        if (rest.isEmpty() || normalizeTag(rest).equals(tag)) {
            return translated;
        }
        return context.getString(R.string.exit_subreason_with_details, translated, rest);
    }

    /** Upper case, with underscores and runs of spaces read as one space. */
    @NonNull
    private static String normalizeTag(@NonNull String tag) {
        return tag.trim().replace('_', ' ').replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }

    @StringRes
    static int getSubreasonLabel(@NonNull String tag) {
        Integer label = SUBREASONS.get(normalizeTag(tag));
        return label != null ? label : 0;
    }
}
