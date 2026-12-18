// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.backup.dialog;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.SimpleDateFormat;
import java.util.Collection;
import java.util.Date;
import java.util.Locale;

/**
 * Resolves custom-name collisions for multiple-backup operations so users explicitly choose
 * between overwriting an existing backup or keeping both under a unique suffixed name.
 */
public final class BackupNameCollisionPolicy {
    private BackupNameCollisionPolicy() {
    }

    public static boolean hasCollision(@Nullable String candidate, @NonNull Collection<String> existingNames) {
        if (candidate == null || candidate.isEmpty()) {
            return false;
        }
        return existingNames.contains(candidate);
    }

    @NonNull
    public static String suggestUniqueName(@NonNull String baseName,
                                           @NonNull Collection<String> existingNames,
                                           long nowMillis) {
        String trimmed = baseName.trim();
        if (!hasCollision(trimmed, existingNames)) {
            return trimmed;
        }
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date(nowMillis));
        String candidate = trimmed + "-" + stamp;
        if (!existingNames.contains(candidate)) {
            return candidate;
        }
        int suffix = 2;
        while (existingNames.contains(candidate + "-" + suffix)) {
            ++suffix;
        }
        return candidate + "-" + suffix;
    }
}
