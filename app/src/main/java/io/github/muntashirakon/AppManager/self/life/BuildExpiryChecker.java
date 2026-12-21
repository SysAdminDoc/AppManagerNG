// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.self.life;

import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;

import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.FragmentActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.muntashirakon.AppManager.BuildConfig;
import io.github.muntashirakon.AppManager.R;

public final class BuildExpiryChecker {
    @IntDef({BUILD_TYPE_DEBUG, BUILD_TYPE_ALPHA, BUILD_TYPE_BETA, BUILD_TYPE_RC, BUILD_TYPE_STABLE})
    @Retention(RetentionPolicy.SOURCE)
    private @interface BuildType {}

    @VisibleForTesting
    static final int BUILD_TYPE_DEBUG = 0;
    @VisibleForTesting
    static final int BUILD_TYPE_ALPHA = 1;
    @VisibleForTesting
    static final int BUILD_TYPE_BETA = 2;
    @VisibleForTesting
    static final int BUILD_TYPE_RC = 3;
    @VisibleForTesting
    static final int BUILD_TYPE_STABLE = 4;

    private static final Pattern PRERELEASE_SUFFIX = Pattern.compile(
            "^(alpha|beta|rc)[0-9]+$", Pattern.CASE_INSENSITIVE);

    private static final long[] TIME_SPAN_MILLIS = new long[]{
            2L * 30 * 24 * 60 * 60_000, // 2 months
            6L * 30 * 24 * 60 * 60_000, // 6 months
            6L * 30 * 24 * 60 * 60_000, // 6 months
            6L * 30 * 24 * 60 * 60_000, // 6 months
            18L * 30 * 24 * 60 * 60_000, // 18 months
    };

    private static final long[] WARNING_PERIOD_MILLIS = new long[]{
            14L * 24 * 60 * 60_000, // 2 weeks
            30L * 24 * 60 * 60_000, // 1 month
            30L * 24 * 60 * 60_000, // 1 month
            30L * 24 * 60 * 60_000, // 1 month
            3L * 30 * 24 * 60 * 60_000, // 3 months
    };

    @NonNull
    public static AlertDialog getBuildExpiredDialog(@NonNull FragmentActivity activity,
                                                    @Nullable DialogInterface.OnClickListener continueClickListener) {
        return getBuildExpiredDialog(activity, getBuildType(), continueClickListener);
    }

    @VisibleForTesting
    @NonNull
    static AlertDialog getBuildExpiredDialog(@NonNull FragmentActivity activity,
                                             @BuildType int buildType,
                                             @Nullable DialogInterface.OnClickListener continueClickListener) {
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.app_manager_build_expired)
                .setMessage(R.string.app_manager_build_expired_message)
                .setCancelable(false)
                .setPositiveButton(R.string.update, (dialog, which) -> {
                    Intent intent = new Intent(Intent.ACTION_VIEW);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    intent.setData(getUpdateUri(buildType));
                    activity.startActivity(intent);
                    activity.finishAndRemoveTask();
                })
                .setNeutralButton(R.string.uninstall, (dialog, which) -> {
                    Intent intent = new Intent(Intent.ACTION_DELETE);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    intent.setData(Uri.parse("package:" + BuildConfig.APPLICATION_ID));
                    activity.startActivity(intent);
                    activity.finishAndRemoveTask();
                })
                .setNegativeButton(R.string.action_continue, continueClickListener);
        return builder.create();
    }

    @Nullable
    public static Boolean buildExpired() {
        return buildExpired(getBuildType(), getCurrentTime(), getBuildTime());
    }

    /**
     * Evaluates expiry against {@code currentTimeMillis} and {@code buildTimeMillis}.
     * Returns {@code false} when not expired or when clock/build time is invalid (unknown),
     * {@code null} during the warning window, and {@code true} past the warning window.
     */
    @VisibleForTesting
    @Nullable
    static Boolean buildExpired(@BuildType int buildType, long currentTimeMillis, long buildTimeMillis) {
        if (buildTimeMillis <= 0 || currentTimeMillis < buildTimeMillis) {
            // Device clock is earlier than build time or build time is unset/future: treat as unknown, not expired.
            return false;
        }
        long timeSpan = currentTimeMillis - buildTimeMillis;
        long realTimeSpan = TIME_SPAN_MILLIS[buildType];
        if (timeSpan <= realTimeSpan) {
            // Build hasn't yet expired
            return false;
        }
        // Build has expired
        long warningPeriod = WARNING_PERIOD_MILLIS[buildType];
        if (timeSpan <= realTimeSpan + warningPeriod) {
            // Build has expired but in warning period
            return null;
        }
        // Build has completely expired
        return true;
    }

    private static long getCurrentTime() {
        // Ideally, we should fetch this from an SNTP server such as time.android.com
        return System.currentTimeMillis();
    }

    private static long getBuildTime() {
        return BuildConfig.BUILD_TIME_MILLIS;
    }

    @VisibleForTesting
    @NonNull
    static Uri getUpdateUri(@BuildType int buildType) {
        // All build types (including debug) point at GitHub Releases; this repo does not use GitHub Actions.
        return Uri.parse("https://github.com/SysAdminDoc/AppManagerNG/releases/latest");
    }

    @BuildType
    private static int getBuildType() {
        return getBuildType(BuildConfig.VERSION_NAME, BuildConfig.DEBUG);
    }

    @BuildType
    @VisibleForTesting
    static int getBuildType(@NonNull String versionName, boolean debug) {
        if (debug) {
            return BUILD_TYPE_DEBUG;
        }
        int suffixSeparator = versionName.lastIndexOf('-');
        if (suffixSeparator < 0 || suffixSeparator == versionName.length() - 1) {
            return BUILD_TYPE_STABLE;
        }
        Matcher matcher = PRERELEASE_SUFFIX.matcher(versionName.substring(suffixSeparator + 1));
        if (!matcher.matches()) {
            return BUILD_TYPE_STABLE;
        }
        switch (matcher.group(1).toLowerCase(Locale.ROOT)) {
            case "alpha":
                return BUILD_TYPE_ALPHA;
            case "beta":
                return BUILD_TYPE_BETA;
            case "rc":
                return BUILD_TYPE_RC;
            default:
                return BUILD_TYPE_STABLE;
        }
    }
}
