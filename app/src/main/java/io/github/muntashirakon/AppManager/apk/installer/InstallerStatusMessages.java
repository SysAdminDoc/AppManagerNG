// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.installer;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.muntashirakon.AppManager.R;

/**
 * Translates the detail Android attaches to a failed install ({@code PackageInstaller.EXTRA_STATUS_MESSAGE}), such
 * as {@code INSTALL_FAILED_DEPRECATED_SDK_VERSION: App package must target at least SDK version 23, but found 22}.
 * The leading status code stays as it is so people can still search for it, and text no template knows is kept
 * unchanged. The copyable install transcript keeps the raw English text.
 */
public final class InstallerStatusMessages {
    private static final String DEPRECATED_SDK_CODE = "INSTALL_FAILED_DEPRECATED_SDK_VERSION";

    private static final class Template {
        @NonNull
        final Pattern pattern;
        @StringRes
        final int text;

        Template(@NonNull String regex, @StringRes int text) {
            this.pattern = Pattern.compile(regex);
            this.text = text;
        }
    }

    // Wording as the framework writes it (Android 5 to 17). Every capture group is one format argument.
    private static final Template DEPRECATED_SDK = new Template(
            "App package must target at least SDK version (\\d+), but found (\\d+)",
            R.string.installer_status_deprecated_sdk);
    private static final Template[] TEMPLATES = new Template[]{
            DEPRECATED_SDK,
            new Template("Requires newer sdk version #(\\d+) \\(current version is #(\\d+)\\)",
                    R.string.installer_status_older_sdk),
            new Template("Missing split for (\\S+)", R.string.installer_status_missing_split),
            new Template("Missing existing base package(?: for \\S+)?", R.string.installer_status_missing_base),
            new Template("Full install must include a base package",
                    R.string.installer_status_full_install_needs_base),
            new Template("Update version code (\\d+) is older than current (\\d+)",
                    R.string.installer_status_version_downgrade),
            new Template("(?:Existing p|P)ackage (\\S+) signatures do not match (?:the )?"
                    + "(?:newer|previously installed) version; ignoring!", R.string.installer_status_signatures_mismatch),
            new Template("Failed to install test-only apk\\. Did you forget to add -t\\?",
                    R.string.installer_status_test_only),
            new Template("Package (\\S+) attempting to redeclare permission (\\S+) already owned by (\\S+)",
                    R.string.installer_status_duplicate_permission),
            new Template("Can't install because provider name (\\S+) \\(in package (\\S+)\\) is already used by (\\S+)",
                    R.string.installer_status_conflicting_provider),
            new Template("Failed to extract native libraries, res=-113\\b", R.string.installer_status_no_matching_abis),
    };

    private InstallerStatusMessages() {
    }

    /**
     * The status message with its known part in the app language, followed by a hint when the failure can be worked
     * around. {@code null} stays {@code null}.
     */
    @Nullable
    public static String describe(@NonNull Context context, @Nullable String statusMessage) {
        String localized = localize(context, statusMessage);
        String hint = getWorkaroundHint(context, statusMessage);
        if (hint == null) {
            return localized;
        }
        return localized + "\n\n" + hint;
    }

    @VisibleForTesting
    @Nullable
    static String localize(@NonNull Context context, @Nullable String statusMessage) {
        if (statusMessage == null) {
            return null;
        }
        for (Template template : TEMPLATES) {
            Matcher matcher = template.pattern.matcher(statusMessage);
            if (!matcher.find()) {
                continue;
            }
            Object[] args = new Object[matcher.groupCount()];
            for (int i = 0; i < args.length; ++i) {
                args[i] = matcher.group(i + 1);
            }
            return statusMessage.substring(0, matcher.start()) + context.getString(template.text, args)
                    + statusMessage.substring(matcher.end());
        }
        return statusMessage;
    }

    /**
     * Android 14 and later refuse apps that target an old SDK unless the installer passes
     * {@code --bypass-low-target-sdk-block}, which only privileged modes can do.
     */
    @VisibleForTesting
    @Nullable
    static String getWorkaroundHint(@NonNull Context context, @Nullable String statusMessage) {
        if (statusMessage == null) {
            return null;
        }
        if (statusMessage.contains(DEPRECATED_SDK_CODE) || DEPRECATED_SDK.pattern.matcher(statusMessage).find()) {
            return context.getString(R.string.installer_hint_low_target_sdk);
        }
        return null;
    }
}
