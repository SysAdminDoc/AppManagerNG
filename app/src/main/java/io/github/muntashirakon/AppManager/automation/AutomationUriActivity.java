// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.automation;

import static io.github.muntashirakon.AppManager.automation.AutomationIntents.ACTION_BACKUP;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.ACTION_CLEAR_DATA;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.ACTION_DISABLE_COMPONENT;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.ACTION_ENABLE_COMPONENT;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.ACTION_INSTALL_FROM_URI;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.ACTION_RESTORE;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.ACTION_RUN_PROFILE;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.ACTION_SCAN_TRACKERS;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.ACTION_UNINSTALL;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import io.github.muntashirakon.AppManager.BaseActivity;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.apk.installer.PackageInstallerActivity;
import io.github.muntashirakon.AppManager.backup.BackupFlags;
import io.github.muntashirakon.AppManager.batchops.BatchOpsService;
import io.github.muntashirakon.AppManager.batchops.BatchQueueItem;
import io.github.muntashirakon.AppManager.batchops.struct.BatchBackupOptions;
import io.github.muntashirakon.AppManager.batchops.struct.BatchComponentOptions;
import io.github.muntashirakon.AppManager.batchops.struct.IBatchOpOptions;
import io.github.muntashirakon.AppManager.details.AppDetailsActivity;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.profiles.ProfileApplierService;
import io.github.muntashirakon.AppManager.profiles.ProfileManager;
import io.github.muntashirakon.AppManager.profiles.ProfileQueueItem;
import io.github.muntashirakon.AppManager.profiles.struct.BaseProfile;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.io.Path;

public class AutomationUriActivity extends BaseActivity {
    private static final String TAG = AutomationUriActivity.class.getSimpleName();

    @Override
    protected void onAuthenticated(@Nullable Bundle savedInstanceState) {
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (isAuthenticationPending()) {
            return;
        }
        handleIntent(intent);
    }

    @Override
    public boolean getTransparentBackground() {
        return true;
    }

    private void handleIntent(@Nullable Intent intent) {
        if (intent == null) {
            finish();
            return;
        }
        AutomationRequest request;
        try {
            request = AutomationRequest.fromIntent(intent);
        } catch (Exception th) {
            Log.w(TAG, "Rejected public automation request", th);
            UIUtils.displayShortToast(R.string.automation_request_invalid);
            finish();
            return;
        }
        if (request == null) {
            UIUtils.displayShortToast(R.string.automation_request_invalid);
            finish();
            return;
        }
        if (request.dryRun) {
            UIUtils.displayShortToast(R.string.automation_request_dry_run_valid);
            finish();
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.automation_request_confirm_title)
                .setMessage(getConfirmationMessage(request))
                .setPositiveButton(R.string.apply_now, (dialog, which) -> dispatch(request))
                .setNegativeButton(R.string.cancel, null)
                .setOnDismissListener(dialog -> finish())
                .show();
    }

    @VisibleForTesting
    @NonNull
    String getConfirmationMessage(@NonNull AutomationRequest request) {
        StringBuilder sb = new StringBuilder(getString(R.string.automation_request_confirm_message,
                getActionTitle(request),
                getTargetLabel(request),
                getUserLabel(request)));
        if (ACTION_RUN_PROFILE.equals(request.action) && request.profileState != null) {
            sb.append('\n').append(getString(R.string.automation_request_profile_state, request.profileState));
        }
        if (ACTION_BACKUP.equals(request.action) || ACTION_RESTORE.equals(request.action)) {
            int effectiveFlags = getEffectiveBackupFlags(request);
            String backupName = request.backupName != null
                    ? request.backupName
                    : getString(R.string.automation_request_backup_name_default);
            sb.append('\n').append(getString(R.string.automation_request_backup_name, backupName));
            sb.append('\n').append(getString(R.string.automation_request_backup_options,
                    formatBackupOptions(effectiveFlags)));
            if (ACTION_RESTORE.equals(request.action)) {
                BackupFlags flagsObj = new BackupFlags(effectiveFlags);
                boolean replacesData = flagsObj.backupData() || flagsObj.backupRules() || flagsObj.backupExtras();
                sb.append("\n\n").append(getString(replacesData
                        ? R.string.automation_request_warning_restore_replaces_data
                        : R.string.automation_request_warning_restore_reinstalls_apk));
            }
        } else if (ACTION_CLEAR_DATA.equals(request.action)) {
            sb.append("\n\n").append(getString(R.string.automation_request_warning_clear_data_erases));
        } else if (ACTION_UNINSTALL.equals(request.action)) {
            sb.append("\n\n").append(getString(R.string.automation_request_warning_uninstall_erases));
        }
        if (request.profileOverrides != null) {
            appendProfileOverrideDetails(sb, request);
        }
        return sb.toString();
    }

    private void appendProfileOverrideDetails(@NonNull StringBuilder sb, @NonNull AutomationRequest request) {
        JSONObject overrides = Objects.requireNonNull(request.profileOverrides);
        boolean detailed = false;
        JSONArray replacementPackages = overrides.optJSONArray("packages");
        if (replacementPackages != null && replacementPackages.length() > 0) {
            detailed = true;
            sb.append('\n').append(getString(R.string.automation_request_profile_replacement_packages));
            for (int i = 0; i < replacementPackages.length(); ++i) {
                String pkg = replacementPackages.optString(i, "").trim();
                if (!pkg.isEmpty()) {
                    sb.append("\n• ").append(formatPackageWithLabel(pkg));
                }
            }
        }
        JSONObject backupData = overrides.optJSONObject("backup_data");
        if (backupData != null) {
            String overrideBackupName = backupData.optString("name", "").trim();
            if (!overrideBackupName.isEmpty()) {
                detailed = true;
                sb.append('\n').append(getString(R.string.automation_request_backup_name, overrideBackupName));
            }
            if (backupData.has("flags")) {
                detailed = true;
                int flags = AutomationRequest.sanitizeBackupFlags(backupData.optInt("flags", 0));
                sb.append('\n').append(getString(R.string.automation_request_backup_options,
                        formatBackupOptions(flags)));
            }
        }
        boolean clearDataOverride = overrides.optBoolean("clear_data", false);
        JSONArray miscOverrides = overrides.optJSONArray("misc");
        if (miscOverrides != null) {
            for (int i = 0; i < miscOverrides.length(); ++i) {
                if ("clear_data".equals(miscOverrides.optString(i, ""))) {
                    clearDataOverride = true;
                    break;
                }
            }
        }
        String effectiveState = request.profileState;
        if (effectiveState == null && overrides.has("state")) {
            String overrideState = overrides.optString("state", "").trim();
            if (!overrideState.isEmpty()) {
                effectiveState = overrideState;
            }
        }
        if (!detailed) {
            sb.append('\n').append(getString(R.string.automation_request_profile_overrides_present));
        }
        if (clearDataOverride) {
            sb.append("\n\n").append(getString(R.string.automation_request_warning_clear_data_erases));
        } else if (overrides.optBoolean("uninstall", false)) {
            sb.append("\n\n").append(getString(R.string.automation_request_warning_uninstall_erases));
        } else if (backupData != null && BaseProfile.STATE_OFF.equals(effectiveState)) {
            sb.append("\n\n").append(getString(R.string.automation_request_warning_profile_may_replace_data));
        }
    }

    @NonNull
    private String formatBackupOptions(int flags) {
        List<String> names = BackupFlags.getFlagTitleList(this, flags);
        if (names.isEmpty()) {
            return getString(R.string.none);
        }
        return TextUtils.join(", ", names);
    }

    private int getEffectiveBackupFlags(@NonNull AutomationRequest request) {
        int raw = request.hasBackupFlags ? request.backupFlags : BackupFlags.fromPref().getFlags();
        return AutomationRequest.sanitizeBackupFlags(raw);
    }

    @NonNull
    private String formatPackageWithLabel(@NonNull String packageName) {
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(packageName, 0);
            CharSequence label = pm.getApplicationLabel(ai);
            String labelStr = label != null ? label.toString().trim() : "";
            if (!labelStr.isEmpty() && !labelStr.equals(packageName)) {
                return getString(R.string.automation_request_single_target, labelStr, packageName);
            }
        } catch (PackageManager.NameNotFoundException | RuntimeException ignore) {
        }
        return packageName;
    }

    @NonNull
    private String getActionTitle(@NonNull AutomationRequest request) {
        if (ACTION_BACKUP.equals(request.action)) {
            return getString(R.string.backup);
        }
        if (ACTION_RESTORE.equals(request.action)) {
            return getString(R.string.restore);
        }
        if (ACTION_RUN_PROFILE.equals(request.action)) {
            return getString(R.string.automation_action_run_profile);
        }
        if (ACTION_INSTALL_FROM_URI.equals(request.action)) {
            return getString(R.string.install);
        }
        if (ACTION_SCAN_TRACKERS.equals(request.action)) {
            return getString(R.string.trackers);
        }
        if (ACTION_DISABLE_COMPONENT.equals(request.action)) {
            return getString(R.string.automation_action_disable_component);
        }
        if (ACTION_ENABLE_COMPONENT.equals(request.action)) {
            return getString(R.string.automation_action_enable_component);
        }
        Integer op = AutomationIntents.getBatchOpForAction(request.action);
        return op != null ? BatchOpsService.getDesiredOpTitle(this, op) : getString(R.string.batch_ops);
    }

    @NonNull
    private String getTargetLabel(@NonNull AutomationRequest request) {
        if (ACTION_RUN_PROFILE.equals(request.action)) {
            return getString(R.string.automation_request_profile_target, request.profileId);
        }
        if (ACTION_INSTALL_FROM_URI.equals(request.action)) {
            return getString(R.string.automation_request_install_target, request.uri);
        }
        if ((ACTION_DISABLE_COMPONENT.equals(request.action) || ACTION_ENABLE_COMPONENT.equals(request.action))
                && request.component != null && !request.packages.isEmpty()) {
            return getString(R.string.automation_request_component_target,
                    formatPackageWithLabel(request.packages.get(0)), request.component);
        }
        if (request.packages.size() == 1) {
            return formatPackageWithLabel(request.packages.get(0));
        }
        Set<Integer> distinctUsers = new LinkedHashSet<>(request.users);
        boolean showPerTargetUser = distinctUsers.size() > 1 && request.users.size() == request.packages.size();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < request.packages.size(); ++i) {
            String target = formatPackageWithLabel(request.packages.get(i));
            if (showPerTargetUser) {
                target = getString(R.string.automation_request_target_with_user, target, request.users.get(i));
            }
            sb.append("\n• ").append(target);
        }
        return sb.toString();
    }

    @NonNull
    private String getUserLabel(@NonNull AutomationRequest request) {
        if (request.users.isEmpty()) {
            return getString(R.string.automation_request_user_current);
        }
        Set<Integer> distinct = new LinkedHashSet<>(request.users);
        List<String> formatted = new ArrayList<>(distinct.size());
        for (Integer u : distinct) {
            formatted.add(String.valueOf(u));
        }
        return TextUtils.join(", ", formatted);
    }

    private void dispatch(@NonNull AutomationRequest request) {
        try {
            if (ACTION_RUN_PROFILE.equals(request.action)) {
                dispatchProfile(request);
            } else if (ACTION_INSTALL_FROM_URI.equals(request.action)) {
                dispatchInstall(request);
            } else if (ACTION_SCAN_TRACKERS.equals(request.action)) {
                dispatchTrackerScan(request);
            } else {
                dispatchBatchOperation(request);
            }
        } catch (Exception th) {
            Log.w(TAG, "Could not dispatch public automation request", th);
            UIUtils.displayShortToast(R.string.failed);
        }
    }

    private void dispatchBatchOperation(@NonNull AutomationRequest request) {
        Integer op = AutomationIntents.getBatchOpForAction(request.action);
        if (op == null) {
            throw new IllegalArgumentException("Unsupported batch automation action: " + request.action);
        }
        IBatchOpOptions options = getOptionsForRequest(request);
        BatchQueueItem queueItem = BatchQueueItem.getBatchOpQueue(op, request.packages, request.users, options);
        Intent serviceIntent = BatchOpsService.getServiceIntent(this, queueItem);
        ContextCompat.startForegroundService(this, serviceIntent);
        UIUtils.displayShortToast(R.string.automation_request_queued);
    }

    private void dispatchProfile(@NonNull AutomationRequest request) {
        Context appContext = getApplicationContext();
        String profileId = ProfileManager.getProfileIdCompat(Objects.requireNonNull(request.profileId));
        ThreadUtils.postOnBackgroundThread(() -> {
            try {
                Path profilePath = ProfileManager.findProfilePathById(profileId);
                BaseProfile profile = BaseProfile.fromPath(profilePath);
                ProfileQueueItem queueItem = ProfileQueueItem.fromProfile(profile,
                        request.profileState, request.profileOverrides);
                Intent serviceIntent = ProfileApplierService.getIntent(appContext, queueItem, true);
                ThreadUtils.postOnMainThread(() -> {
                    ContextCompat.startForegroundService(appContext, serviceIntent);
                    UIUtils.displayShortToast(R.string.automation_request_queued);
                });
            } catch (IOException | JSONException | RuntimeException e) {
                Log.w(TAG, "Could not dispatch public profile automation request", e);
                ThreadUtils.postOnMainThread(() -> UIUtils.displayShortToast(R.string.failed));
            }
        });
    }

    private void dispatchInstall(@NonNull AutomationRequest request) {
        Intent installerIntent = new Intent(this, PackageInstallerActivity.class)
                .setAction(Intent.ACTION_VIEW)
                .setData(Uri.parse(Objects.requireNonNull(request.uri)))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(installerIntent);
    }

    private void dispatchTrackerScan(@NonNull AutomationRequest request) {
        Intent detailsIntent = AppDetailsActivity.getIntentForTrackers(this,
                request.packages.get(0), request.users.get(0))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(detailsIntent);
    }

    @VisibleForTesting
    @Nullable
    IBatchOpOptions getOptionsForRequest(@NonNull AutomationRequest request) {
        if (ACTION_DISABLE_COMPONENT.equals(request.action) || ACTION_ENABLE_COMPONENT.equals(request.action)) {
            return new BatchComponentOptions(new String[]{
                    AutomationIntents.normalizeComponentName(request.packages.get(0),
                            Objects.requireNonNull(request.component))
            });
        }
        if (ACTION_BACKUP.equals(request.action) || ACTION_RESTORE.equals(request.action)) {
            int flags = getEffectiveBackupFlags(request);
            String[] backupNames = request.backupName != null ? new String[]{request.backupName} : null;
            return new BatchBackupOptions(flags, backupNames, null);
        }
        return null;
    }
}
