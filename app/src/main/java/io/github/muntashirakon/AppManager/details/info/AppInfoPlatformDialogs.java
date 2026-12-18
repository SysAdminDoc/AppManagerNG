// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static io.github.muntashirakon.AppManager.utils.UIUtils.displayShortToast;

import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.verify.domain.DomainVerificationUserState;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;
import java.util.Locale;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.debloat.DebloatObject;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.utils.ClipboardUtils;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.AppManager.utils.appearance.ColorCodes;
import io.github.muntashirakon.dialog.ScrollableDialogBuilder;

/**
 * Platform-capability, manifest-signal, certificate, and telemetry tag/dialog presenters
 * extracted from {@link AppInfoFragment}.
 */
final class AppInfoPlatformDialogs {
    private static final String TAG = AppInfoFragment.TAG;
    private static final String ACTION_MANAGE_HEALTH_PERMISSIONS =
            "android.health.connect.action.MANAGE_HEALTH_PERMISSIONS";
    private static final String ACTION_CREDENTIAL_PROVIDER_SETTINGS =
            "android.settings.CREDENTIAL_PROVIDER";

    private AppInfoPlatformDialogs() {
    }

    @NonNull
    static String normalizeDomainHost(@NonNull String host) {
        String normalized = host.trim().toLowerCase(Locale.ROOT);
        while (normalized.endsWith(".")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    @NonNull
    static String getDomainStateLabel(@NonNull Context context, int state) {
        switch (state) {
            case DomainVerificationUserState.DOMAIN_STATE_VERIFIED:
                return context.getString(R.string.domain_verification_state_verified);
            case DomainVerificationUserState.DOMAIN_STATE_SELECTED:
                return context.getString(R.string.domain_verification_state_selected);
            case DomainVerificationUserState.DOMAIN_STATE_NONE:
                return context.getString(R.string.domain_verification_state_unverified);
            default:
                return context.getString(R.string.domain_verification_state_unknown, state);
        }
    }

    @NonNull
    static String summarizeDomainConflicts(@NonNull List<DomainLinkConflictDetector.Conflict> conflicts) {
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(conflicts.size(), 3);
        for (int i = 0; i < limit; ++i) {
            DomainLinkConflictDetector.Conflict conflict = conflicts.get(i);
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(conflict.label).append(" (").append(conflict.packageName).append(")");
        }
        if (conflicts.size() > limit) {
            sb.append(", +").append(conflicts.size() - limit);
        }
        return sb.toString();
    }

    @NonNull
    static String getBloatwareSafetyLabel(@NonNull Context context, @DebloatObject.Removal int removalType) {
        @StringRes int suffixRes;
        switch (removalType) {
            case DebloatObject.REMOVAL_SAFE:
                suffixRes = R.string.debloat_removal_safe;
                break;
            case DebloatObject.REMOVAL_REPLACE:
                suffixRes = R.string.debloat_removal_replace;
                break;
            case DebloatObject.REMOVAL_CAUTION:
                suffixRes = R.string.debloat_removal_caution;
                break;
            case DebloatObject.REMOVAL_UNSAFE:
                suffixRes = R.string.debloat_removal_unsafe;
                break;
            default:
                return "Bloatware";
        }
        return "Bloatware · " + context.getString(suffixRes);
    }

    @NonNull
    static String shortFingerprint(@NonNull String fingerprint) {
        if (fingerprint.length() <= 11) return fingerprint;
        return fingerprint.substring(0, 5) + "…" + fingerprint.substring(fingerprint.length() - 5);
    }

    @StringRes
    static int getMemoryTaggingChipTextRes(@NonNull MemoryTaggingInfo info) {
        switch (info.status) {
            case MemoryTaggingInfo.STATUS_SYNC:
                return R.string.memory_tagging_chip_sync;
            case MemoryTaggingInfo.STATUS_ASYNC:
                return R.string.memory_tagging_chip_async;
            case MemoryTaggingInfo.STATUS_OFF:
                return R.string.memory_tagging_chip_off;
            case MemoryTaggingInfo.STATUS_DEFAULT:
                return R.string.memory_tagging_chip_default;
            case MemoryTaggingInfo.STATUS_UNSUPPORTED:
            default:
                return R.string.memory_tagging_chip_unsupported;
        }
    }

    @StringRes
    static int getMemoryTaggingStatusTextRes(@NonNull MemoryTaggingInfo info) {
        switch (info.status) {
            case MemoryTaggingInfo.STATUS_SYNC:
                return R.string.memory_tagging_status_sync;
            case MemoryTaggingInfo.STATUS_ASYNC:
                return R.string.memory_tagging_status_async;
            case MemoryTaggingInfo.STATUS_OFF:
                return R.string.memory_tagging_status_off;
            case MemoryTaggingInfo.STATUS_DEFAULT:
                return R.string.memory_tagging_status_default;
            case MemoryTaggingInfo.STATUS_UNSUPPORTED:
            default:
                return R.string.memory_tagging_status_unsupported;
        }
    }

    static int getMemoryTaggingChipColor(@NonNull Context context, @NonNull MemoryTaggingInfo info) {
        switch (info.status) {
            case MemoryTaggingInfo.STATUS_SYNC:
            case MemoryTaggingInfo.STATUS_ASYNC:
                return ColorCodes.getSuccessColor(context);
            case MemoryTaggingInfo.STATUS_OFF:
                return ColorCodes.getFailureColor(context);
            case MemoryTaggingInfo.STATUS_DEFAULT:
            case MemoryTaggingInfo.STATUS_UNSUPPORTED:
            default:
                return ColorCodes.getRemovalCautionIndicatorColor(context);
        }
    }

    static void showMemoryTaggingDialog(@NonNull Context context, @NonNull MemoryTaggingInfo info) {
        String body = context.getString(R.string.memory_tagging_dialog_body,
                context.getString(getMemoryTaggingStatusTextRes(info)),
                context.getString(info.allowsNativeHeapPointerTagging
                        ? R.string.memory_tagging_pointer_tagging_allowed
                        : R.string.memory_tagging_pointer_tagging_disabled),
                info.sdkInt);
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.memory_tagging_dialog_title)
                .setMessage(body)
                .setPositiveButton(R.string.close, null)
                .show();
    }

    static void showSdkSandboxDialog(@NonNull Context context, @NonNull SdkSandboxInfo info) {
        new ScrollableDialogBuilder(context)
                .setTitle(R.string.sdk_sandbox_dialog_title)
                .setMessage(buildSdkSandboxMessage(context, info))
                .setPositiveButton(R.string.close, null)
                .show();
    }

    @NonNull
    static String buildSdkSandboxMessage(@NonNull Context context, @NonNull SdkSandboxInfo info) {
        StringBuilder builder = new StringBuilder(context.getString(R.string.sdk_sandbox_info)).append("\n\n");
        if (!info.isSupported()) {
            builder.append(context.getString(R.string.sdk_sandbox_dialog_unsupported, info.sdkInt));
        } else if (!info.hasDeclaredSdkLibraries()) {
            builder.append(context.getString(R.string.sdk_sandbox_dialog_none));
        } else {
            builder.append(context.getString(R.string.sdk_sandbox_dialog_header));
            for (SdkSandboxInfo.SdkLibrary sdkLibrary : info.declaredSdkLibraries) {
                builder.append("\n  - ").append(sdkLibrary.toDisplayString());
            }
            builder.append("\n\n").append(context.getString(R.string.sdk_sandbox_dialog_scope_note));
        }
        return builder.toString();
    }

    static int getHealthConnectChipColor(@NonNull Context context, @NonNull HealthConnectInfo info) {
        if (!info.isSupported()) {
            return ColorCodes.getRemovalCautionIndicatorColor(context);
        }
        return info.hasRequestedHealthPermissions()
                ? ColorCodes.getRemovalCautionIndicatorColor(context)
                : ColorCodes.getSuccessColor(context);
    }

    static void showHealthConnectDialog(@NonNull Context context, @NonNull HealthConnectInfo info,
                                        @NonNull String packageName) {
        ScrollableDialogBuilder builder = new ScrollableDialogBuilder(context)
                .setTitle(R.string.health_connect_dialog_title)
                .setMessage(buildHealthConnectMessage(context, info))
                .setPositiveButton(R.string.close, null);
        Intent permissionsPage = healthConnectPermissionsIntent(context, info, packageName);
        if (permissionsPage != null) {
            builder.setNeutralButton(R.string.health_connect_open_permissions,
                    (dialog, which, isChecked) -> openHealthConnectPermissions(context, permissionsPage));
        }
        builder.show();
    }

    @NonNull
    static String buildHealthConnectMessage(@NonNull Context context, @NonNull HealthConnectInfo info) {
        StringBuilder builder = new StringBuilder(context.getString(R.string.health_connect_info)).append("\n\n");
        if (!info.isSupported()) {
            builder.append(context.getString(R.string.health_connect_dialog_unsupported, info.sdkInt));
        } else if (!info.hasRequestedHealthPermissions()) {
            builder.append(context.getString(R.string.health_connect_dialog_none));
        } else {
            builder.append(context.getString(R.string.health_connect_dialog_header,
                    info.readPermissionCount, info.writePermissionCount));
            for (HealthConnectInfo.HealthPermission permission : info.requestedPermissions) {
                builder.append("\n  - ").append(permission.toDisplayString());
            }
            builder.append("\n\n").append(context.getString(R.string.health_connect_dialog_scope_note));
        }
        return builder.toString();
    }

    @SuppressLint("InlinedApi") // Intent.EXTRA_PACKAGE_NAME is a String constant used only when info.isSupported() (API 34+)
    @Nullable
    static Intent healthConnectPermissionsIntent(@NonNull Context context, @NonNull HealthConnectInfo info,
                                                 @NonNull String packageName) {
        if (!info.isSupported() || !info.hasRequestedHealthPermissions()) {
            return null;
        }
        Intent intent = new Intent(ACTION_MANAGE_HEALTH_PERMISSIONS)
                .putExtra(Intent.EXTRA_PACKAGE_NAME, packageName);
        return intent.resolveActivity(context.getPackageManager()) != null ? intent : null;
    }

    private static void openHealthConnectPermissions(@NonNull Context context, @NonNull Intent intent) {
        try {
            context.startActivity(intent);
        } catch (Exception th) {
            Log.w(TAG, "Could not open Health Connect permissions", th);
            displayShortToast(R.string.health_connect_permissions_unavailable);
        }
    }

    static int getCredentialProviderChipColor(@NonNull Context context,
                                              @NonNull CredentialProviderManifestInfo info) {
        if (!info.isSupported()) {
            return ColorCodes.getRemovalCautionIndicatorColor(context);
        }
        if (!info.hasProviderServices()) {
            return ColorCodes.getSuccessColor(context);
        }
        for (CredentialProviderManifestInfo.ServiceDeclaration service : info.providerServices) {
            if (!service.hasRequiredBindPermission) {
                return ColorCodes.getFailureColor(context);
            }
        }
        return ColorCodes.getRemovalCautionIndicatorColor(context);
    }

    static void showCredentialProviderDialog(@NonNull Context context,
                                             @NonNull CredentialProviderManifestInfo info) {
        String body;
        if (!info.isSupported()) {
            body = context.getString(R.string.credential_provider_dialog_unsupported, info.sdkInt);
        } else if (!info.hasProviderServices()) {
            body = context.getString(R.string.credential_provider_dialog_none);
        } else {
            int providerCount = info.providerServices.size();
            int systemActionCount = info.getSystemProviderServiceCount();
            String providerCountLabel = context.getResources().getQuantityString(
                    R.plurals.credential_provider_service_count, providerCount, providerCount);
            String systemActionCountLabel = context.getResources().getQuantityString(
                    R.plurals.credential_provider_system_action_count, systemActionCount, systemActionCount);
            StringBuilder builder = new StringBuilder(context.getString(R.string.credential_provider_dialog_header,
                    providerCountLabel, systemActionCountLabel));
            for (CredentialProviderManifestInfo.ServiceDeclaration service : info.providerServices) {
                builder.append("\n  - ").append(service.toDisplayString());
            }
            builder.append("\n\n").append(context.getString(R.string.credential_provider_dialog_scope_note));
            body = builder.toString();
        }
        ScrollableDialogBuilder builder = new ScrollableDialogBuilder(context)
                .setTitle(R.string.credential_provider_dialog_title)
                .setMessage(body)
                .setPositiveButton(R.string.close, null);
        Intent settingsPage = credentialProviderSettingsIntent(context, info);
        if (settingsPage != null) {
            builder.setNeutralButton(R.string.credential_provider_open_settings,
                    (dialog, which, isChecked) -> openCredentialProviderSettings(context, settingsPage));
        }
        builder.show();
    }

    @Nullable
    static Intent credentialProviderSettingsIntent(@NonNull Context context,
                                                   @NonNull CredentialProviderManifestInfo info) {
        if (!info.isSupported() || !info.hasProviderServices()) {
            return null;
        }
        Intent intent = new Intent(ACTION_CREDENTIAL_PROVIDER_SETTINGS);
        return intent.resolveActivity(context.getPackageManager()) != null ? intent : null;
    }

    static void showManifestMetadataDialog(@NonNull Context context, @NonNull ManifestMetadataInfo info) {
        String body;
        if (!info.hasMetadata()) {
            body = context.getString(R.string.manifest_metadata_dialog_none);
        } else {
            body = info.toDisplayString() + "\n\n" + context.getString(R.string.manifest_metadata_dialog_scope_note);
        }
        new ScrollableDialogBuilder(context)
                .setTitle(R.string.manifest_metadata_dialog_title)
                .setMessage(body)
                .setNeutralButton(R.string.copy, (dialog, which, isChecked) ->
                        ClipboardUtils.copyToClipboard(context,
                                context.getString(R.string.manifest_metadata_dialog_title), info.toCopyText()))
                .setPositiveButton(R.string.close, null)
                .show();
    }

    private static void openCredentialProviderSettings(@NonNull Context context, @NonNull Intent intent) {
        try {
            context.startActivity(intent);
        } catch (Exception th) {
            Log.w(TAG, "Could not open credential provider settings", th);
            displayShortToast(R.string.credential_provider_settings_unavailable);
        }
    }

    static void showCertFingerprintDialog(@NonNull Context context, @NonNull String packageName,
                                          @NonNull String fingerprint, @Nullable String subject,
                                          @Nullable String issuer) {
        StringBuilder body = new StringBuilder();
        body.append(context.getString(R.string.cert_fingerprint_dialog_sha256_header))
                .append('\n').append(fingerprint);
        if (subject != null) {
            body.append("\n\n").append(context.getString(R.string.cert_fingerprint_dialog_subject_header))
                    .append('\n').append(subject);
        }
        if (issuer != null) {
            body.append("\n\n").append(context.getString(R.string.cert_fingerprint_dialog_issuer_header))
                    .append('\n').append(issuer);
        }
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.cert_fingerprint_dialog_title)
                .setMessage(body.toString())
                .setPositiveButton(R.string.copy, (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("SHA-256", fingerprint));
                        displayShortToast(R.string.copied_to_clipboard);
                    }
                })
                .setNeutralButton(R.string.share, (d, w) -> shareAppVerifierInfo(context, packageName, fingerprint))
                .setNegativeButton(R.string.close, null)
                .show();
    }

    private static void shareAppVerifierInfo(@NonNull Context context, @NonNull String packageName,
                                             @NonNull String fingerprint) {
        Intent shareIntent = buildAppVerifierShareIntent(packageName, fingerprint)
                .putExtra(Intent.EXTRA_SUBJECT,
                        context.getString(R.string.cert_fingerprint_share_subject, packageName));
        try {
            context.startActivity(Intent.createChooser(shareIntent,
                    context.getString(R.string.cert_fingerprint_share_chooser_title)));
        } catch (ActivityNotFoundException e) {
            Log.e(TAG, e);
            displayShortToast(R.string.share_failed);
        }
    }

    @NonNull
    static Intent buildAppVerifierShareIntent(@NonNull String packageName, @NonNull String fingerprint) {
        return new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, AppVerifierShareFormatter.format(packageName, fingerprint));
    }

    static void showPackageVisibilityDialog(@NonNull Fragment fragment, @NonNull Context activityContext,
                                            @NonNull String packageName, @NonNull PackageVisibilityInfo visibility) {
        StringBuilder body = new StringBuilder();
        if (visibility.holdsQueryAllPackages) {
            body.append(activityContext.getString(R.string.package_visibility_section_query_all)).append('\n');
        }
        if (!visibility.queriesPackages.isEmpty()) {
            if (body.length() > 0) body.append('\n');
            body.append(activityContext.getString(R.string.package_visibility_section_queries_packages,
                    visibility.queriesPackages.size()));
            for (String pkg : visibility.queriesPackages) {
                body.append("\n  • ").append(pkg);
            }
            body.append('\n');
        }
        if (!visibility.queriesIntentActions.isEmpty()) {
            if (body.length() > 0) body.append('\n');
            body.append(activityContext.getString(R.string.package_visibility_section_queries_actions,
                    visibility.queriesIntentActions.size()));
            for (String action : visibility.queriesIntentActions) {
                body.append("\n  • ").append(action);
            }
            body.append('\n');
        }
        if (body.length() == 0) {
            body.append(activityContext.getString(R.string.package_visibility_no_signal));
        }
        new MaterialAlertDialogBuilder(activityContext)
                .setTitle(R.string.package_visibility_dialog_title)
                .setMessage(body.toString())
                .setNeutralButton(R.string.package_visibility_find_callers, (dialog, which) ->
                        findAndShowVisibilityCallers(fragment, activityContext, packageName))
                .setPositiveButton(R.string.close, null)
                .show();
    }

    static void showRuntimeTelemetryDialog(@NonNull Fragment fragment, @NonNull Context activityContext,
                                           @Nullable String packageName, int userId) {
        if (packageName == null) return;
        final Context appContext = activityContext.getApplicationContext();
        ThreadUtils.postOnBackgroundThread(() -> {
            RuntimeTelemetryHelper.Snapshot snapshot;
            try {
                snapshot = RuntimeTelemetryHelper.collectLast24h(packageName, userId);
            } catch (Exception t) {
                ThreadUtils.postOnMainThread(() -> {
                    if (fragment.isAdded()) UIUtils.displayShortToast(R.string.runtime_telemetry_unavailable);
                });
                return;
            }
            String body = RuntimeTelemetryHelper.renderSummary(appContext, snapshot);
            ThreadUtils.postOnMainThread(() -> {
                if (!fragment.isAdded()) return;
                new MaterialAlertDialogBuilder(activityContext)
                        .setTitle(R.string.runtime_telemetry_dialog_title)
                        .setMessage(body)
                        .setPositiveButton(R.string.close, null)
                        .show();
            });
        });
    }

    private static void findAndShowVisibilityCallers(@NonNull Fragment fragment, @NonNull Context activityContext,
                                                     @NonNull String targetPackageName) {
        Context appContext = activityContext.getApplicationContext();
        displayShortToast(R.string.package_visibility_searching_callers);
        ThreadUtils.postOnBackgroundThread(() -> {
            List<String> callers = PackageVisibilityInfo.findAppsQueryingPackage(
                    appContext.getPackageManager(), targetPackageName);
            ThreadUtils.postOnMainThread(() -> {
                if (!fragment.isAdded()) return;
                StringBuilder body = new StringBuilder();
                if (callers.isEmpty()) {
                    body.append(activityContext.getString(R.string.package_visibility_no_callers));
                } else {
                    body.append(activityContext.getResources().getQuantityString(
                            R.plurals.package_visibility_callers_header, callers.size(), callers.size()));
                    for (String pkg : callers) {
                        body.append("\n  • ").append(pkg);
                    }
                }
                new MaterialAlertDialogBuilder(activityContext)
                        .setTitle(R.string.package_visibility_callers_title)
                        .setMessage(body.toString())
                        .setPositiveButton(R.string.close, null)
                        .show();
            });
        });
    }
}
