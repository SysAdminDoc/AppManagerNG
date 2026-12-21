// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.automation;

import static io.github.muntashirakon.AppManager.automation.AutomationIntents.ACTION_BACKUP;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.ACTION_DISABLE_COMPONENT;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.ACTION_ENABLE_COMPONENT;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.ACTION_INSTALL_FROM_URI;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.ACTION_RESTORE;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.ACTION_RUN_PROFILE;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.ACTION_SCAN_TRACKERS;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.EXTRA_BACKUP_FLAGS;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.EXTRA_BACKUP_NAME;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.EXTRA_COMPONENT;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.EXTRA_DRY_RUN;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.EXTRA_PACKAGES;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.EXTRA_PACKAGE;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.EXTRA_PROFILE_ID;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.EXTRA_PROFILE_OVERRIDES;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.EXTRA_PROFILE_STATE;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.EXTRA_URI;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.EXTRA_USER;
import static io.github.muntashirakon.AppManager.automation.AutomationIntents.EXTRA_USERS;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.UserHandleHidden;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.app.NotificationCompat;
import androidx.core.app.PendingIntentCompat;
import androidx.core.content.ContextCompat;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.apk.installer.PackageInstallerActivity;
import io.github.muntashirakon.AppManager.backup.BackupFlags;
import io.github.muntashirakon.AppManager.batchops.BatchOpsManager;
import io.github.muntashirakon.AppManager.batchops.BatchOpsService;
import io.github.muntashirakon.AppManager.batchops.BatchQueueItem;
import io.github.muntashirakon.AppManager.batchops.struct.BatchBackupOptions;
import io.github.muntashirakon.AppManager.batchops.struct.BatchComponentOptions;
import io.github.muntashirakon.AppManager.batchops.struct.IBatchOpOptions;
import io.github.muntashirakon.AppManager.details.AppDetailsActivity;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.profiles.ProfileApplierReceiver;
import io.github.muntashirakon.AppManager.profiles.ProfileApplierService;
import io.github.muntashirakon.AppManager.profiles.ProfileManager;
import io.github.muntashirakon.AppManager.profiles.ProfileQueueItem;
import io.github.muntashirakon.AppManager.profiles.struct.BaseProfile;
import io.github.muntashirakon.AppManager.utils.NotificationUtils;
import io.github.muntashirakon.AppManager.utils.PackageUtils;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.io.Path;

public class AutomationReceiver extends BroadcastReceiver {
    private static final String TAG = AutomationReceiver.class.getSimpleName();
    private static final AtomicInteger sNotificationRequestCode = new AtomicInteger(1000);

    @VisibleForTesting
    interface ForegroundServiceStarter {
        void start(@NonNull Context context, @NonNull Intent serviceIntent);
    }

    @NonNull
    private static volatile ForegroundServiceStarter sServiceStarter = ContextCompat::startForegroundService;

    @VisibleForTesting
    static void setForegroundServiceStarterForTesting(@Nullable ForegroundServiceStarter starter) {
        sServiceStarter = starter != null ? starter : ContextCompat::startForegroundService;
    }

    @Override
    public void onReceive(@NonNull Context context, @Nullable Intent intent) {
        if (intent == null || !AutomationIntents.isAutomationAction(intent.getAction())) {
            return;
        }
        try {
            dispatch(context, intent);
        } catch (Exception th) {
            Log.w(TAG, "Rejected automation intent " + intent.getAction(), th);
        }
    }

    private void dispatch(@NonNull Context context, @NonNull Intent intent) throws IOException, JSONException {
        String action = Objects.requireNonNull(intent.getAction());
        if (ACTION_RUN_PROFILE.equals(action)) {
            dispatchProfile(context, intent);
            return;
        }
        if (ACTION_INSTALL_FROM_URI.equals(action)) {
            dispatchInstallFromUri(context, intent);
            return;
        }
        if (ACTION_SCAN_TRACKERS.equals(action)) {
            dispatchTrackerScan(context, intent);
            return;
        }
        if (ACTION_BACKUP.equals(action) && !intent.hasExtra(EXTRA_PACKAGE) && !intent.hasExtra(EXTRA_PACKAGES)
                && intent.hasExtra(EXTRA_PROFILE_ID)) {
            dispatchProfile(context, intent);
            return;
        }
        dispatchBatchOperation(context, intent, action);
    }

    private void dispatchBatchOperation(@NonNull Context context, @NonNull Intent intent,
                                        @NonNull String action) {
        Integer op = AutomationIntents.getBatchOpForAction(action);
        if (op == null) {
            throw new IllegalArgumentException("Unsupported batch automation action: " + action);
        }
        ArrayList<String> packages = requirePackages(intent);
        ArrayList<Integer> users = getUsers(intent, packages.size());
        if ((ACTION_DISABLE_COMPONENT.equals(action) || ACTION_ENABLE_COMPONENT.equals(action))
                && packages.size() != 1) {
            throw new IllegalArgumentException("Component automation expects exactly one package");
        }
        IBatchOpOptions options = getOptionsForIntent(intent, action, packages.get(0));
        if (AutomationIntents.readBooleanExtra(intent, EXTRA_DRY_RUN, false)) {
            return;
        }
        BatchQueueItem queueItem = BatchQueueItem.getBatchOpQueue(op, packages, users, options);
        Intent serviceIntent = BatchOpsService.getServiceIntent(context, queueItem);
        String requestLabel = describeBatchRequest(context, op, packages);
        startForegroundService(context, serviceIntent, requestLabel);
    }

    private void dispatchProfile(@NonNull Context context, @NonNull Intent intent) throws IOException, JSONException {
        String profileId = intent.getStringExtra(EXTRA_PROFILE_ID);
        if (profileId == null || profileId.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing " + EXTRA_PROFILE_ID);
        }
        String normalizedProfileId = ProfileManager.getProfileIdCompat(profileId.trim());
        String state = intent.getStringExtra(EXTRA_PROFILE_STATE);
        JSONObject profileOverrides = getProfileOverrides(intent.getStringExtra(EXTRA_PROFILE_OVERRIDES));
        profileOverrides = ProfileApplierReceiver.mergeRuntimePackageOverride(profileOverrides,
                intent.getStringExtra(ProfileApplierReceiver.EXTRA_RUNTIME_PACKAGE));
        final JSONObject mergedProfileOverrides = profileOverrides;
        if (AutomationIntents.readBooleanExtra(intent, EXTRA_DRY_RUN, false)) {
            return;
        }
        PendingResult pendingResult = goAsync();
        try {
            ThreadUtils.postOnBackgroundThread(() -> {
                try {
                    Path profilePath = ProfileManager.findProfilePathById(normalizedProfileId);
                    BaseProfile profile = BaseProfile.fromPath(profilePath);
                    Intent serviceIntent = ProfileApplierService.getIntent(context,
                            ProfileQueueItem.fromProfile(profile, state, mergedProfileOverrides), true);
                    String requestLabel = context.getString(R.string.automation_request_profile, profile.name);
                    startForegroundService(context, serviceIntent, requestLabel);
                } catch (IOException | JSONException e) {
                    Log.w(TAG, "Could not dispatch profile automation for " + normalizedProfileId, e);
                } finally {
                    pendingResult.finish();
                }
            });
        } catch (Exception th) {
            // If the task could never be enqueued (executor rejected/shut down) the
            // Runnable's finally never runs, so finish the PendingResult here to
            // avoid leaking the receiver past its allowed window.
            Log.w(TAG, "Could not post profile automation for " + normalizedProfileId, th);
            pendingResult.finish();
        }
    }

    @Nullable
    private JSONObject getProfileOverrides(@Nullable String value) throws JSONException {
        return AutomationIntents.parseProfileOverrides(value);
    }

    private void dispatchInstallFromUri(@NonNull Context context, @NonNull Intent intent) {
        String uriString = intent.getStringExtra(EXTRA_URI);
        if (uriString == null || uriString.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing " + EXTRA_URI);
        }
        Uri uri = Uri.parse(uriString.trim());
        if (AutomationIntents.readBooleanExtra(intent, EXTRA_DRY_RUN, false)) {
            return;
        }
        Intent installerIntent = new Intent(context, PackageInstallerActivity.class)
                .setAction(Intent.ACTION_VIEW)
                .setData(uri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(installerIntent);
    }

    private void dispatchTrackerScan(@NonNull Context context, @NonNull Intent intent) {
        ArrayList<String> packages = requirePackages(intent);
        ArrayList<Integer> users = getUsers(intent, packages.size());
        if (AutomationIntents.readBooleanExtra(intent, EXTRA_DRY_RUN, false)) {
            return;
        }
        Intent detailsIntent = AppDetailsActivity.getIntentForTrackers(context, packages.get(0), users.get(0))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(detailsIntent);
    }

    @Nullable
    private IBatchOpOptions getOptionsForIntent(@NonNull Intent intent, @NonNull String action,
                                                @NonNull String firstPackageName) {
        if (ACTION_DISABLE_COMPONENT.equals(action) || ACTION_ENABLE_COMPONENT.equals(action)) {
            String componentName = intent.getStringExtra(EXTRA_COMPONENT);
            if (componentName == null || componentName.trim().isEmpty()) {
                throw new IllegalArgumentException("Missing " + EXTRA_COMPONENT);
            }
            return new BatchComponentOptions(new String[]{
                    AutomationIntents.normalizeComponentName(firstPackageName, componentName)
            });
        }
        if (ACTION_BACKUP.equals(action) || ACTION_RESTORE.equals(action)) {
            int flags = intent.hasExtra(EXTRA_BACKUP_FLAGS)
                    ? AutomationIntents.readIntExtra(intent, EXTRA_BACKUP_FLAGS, BackupFlags.BACKUP_NOTHING)
                    : BackupFlags.fromPref().getFlags();
            String backupName = intent.getStringExtra(EXTRA_BACKUP_NAME);
            String[] backupNames = backupName != null && !backupName.trim().isEmpty()
                    ? new String[]{backupName.trim()}
                    : null;
            return new BatchBackupOptions(flags, backupNames, null);
        }
        return null;
    }

    @NonNull
    private ArrayList<String> requirePackages(@NonNull Intent intent) {
        ArrayList<String> packages = intent.getStringArrayListExtra(EXTRA_PACKAGES);
        if (packages == null) {
            String[] packageArray = intent.getStringArrayExtra(EXTRA_PACKAGES);
            if (packageArray != null) {
                packages = new ArrayList<>(Arrays.asList(packageArray));
            } else {
                // Many automation tools can only send string extras, so accept a
                // comma/newline-separated EXTRA_PACKAGES string too (matching the
                // am:// URI path) instead of silently ignoring it.
                packages = new ArrayList<>(AutomationIntents.splitValues(
                        intent.getStringExtra(EXTRA_PACKAGES)));
            }
        }
        String packageName = intent.getStringExtra(EXTRA_PACKAGE);
        if (packageName != null) {
            packages.add(packageName);
        }
        packages.removeAll(Collections.singleton(null));
        for (int i = 0; i < packages.size(); ++i) {
            String normalizedPackageName = packages.get(i).trim();
            if (!PackageUtils.validateName(normalizedPackageName)) {
                throw new IllegalArgumentException("Invalid package name: " + normalizedPackageName);
            }
            packages.set(i, normalizedPackageName);
        }
        if (packages.isEmpty()) {
            throw new IllegalArgumentException("Missing " + EXTRA_PACKAGE);
        }
        return packages;
    }

    @NonNull
    @VisibleForTesting
    ArrayList<Integer> getUsers(@NonNull Intent intent, int packageCount) {
        ArrayList<Integer> users = intent.getIntegerArrayListExtra(EXTRA_USERS);
        if (users == null) {
            int[] userArray = intent.getIntArrayExtra(EXTRA_USERS);
            users = new ArrayList<>();
            if (userArray != null) {
                for (int userId : userArray) {
                    users.add(userId);
                }
            } else {
                // Accept a comma/newline-separated EXTRA_USERS string too.
                for (String token : AutomationIntents.splitValues(intent.getStringExtra(EXTRA_USERS))) {
                    try {
                        users.add(Integer.parseInt(token));
                    } catch (NumberFormatException ignore) {
                    }
                }
            }
        }
        if (users.isEmpty()) {
            int userId = AutomationIntents.readIntExtra(intent, EXTRA_USER, UserHandleHidden.myUserId());
            for (int i = 0; i < packageCount; ++i) {
                users.add(userId);
            }
        } else if (users.size() == 1 && packageCount > 1) {
            Integer userId = users.get(0);
            while (users.size() < packageCount) {
                users.add(userId);
            }
        }
        for (Integer userId : users) {
            if (userId == null || userId < 0) {
                throw new IllegalArgumentException("Invalid " + EXTRA_USER + ": " + userId);
            }
        }
        if (users.size() != packageCount) {
            throw new IllegalArgumentException(EXTRA_USERS + " size must match package count");
        }
        return users;
    }

    @NonNull
    private static String describeBatchRequest(@NonNull Context context,
                                               @BatchOpsManager.OpType int op,
                                               @NonNull ArrayList<String> packages) {
        String opName;
        if (op == BatchOpsManager.OP_BACKUP) {
            opName = context.getString(R.string.backup);
        } else if (op == BatchOpsManager.OP_RESTORE_BACKUP) {
            opName = context.getString(R.string.restore);
        } else {
            opName = BatchOpsService.getDesiredOpTitle(context, op);
        }
        if (packages.size() == 1) {
            return context.getString(R.string.automation_request_single_target, opName, packages.get(0));
        }
        return context.getResources().getQuantityString(R.plurals.automation_request_multi_target,
                packages.size(), opName, packages.size());
    }

    private void startForegroundService(@NonNull Context context, @NonNull Intent serviceIntent,
                                        @NonNull String requestLabel) {
        try {
            sServiceStarter.start(context, serviceIntent);
        } catch (Exception th) {
            Log.w(TAG, "Could not start automation service for " + requestLabel, th);
            postBlockedAutomationNotification(context, serviceIntent, requestLabel);
        }
    }

    private static void postBlockedAutomationNotification(@NonNull Context context,
                                                          @NonNull Intent serviceIntent,
                                                          @NonNull String requestLabel) {
        Context appContext = context.getApplicationContext();
        int requestCode = sNotificationRequestCode.incrementAndGet();
        PendingIntent runPendingIntent = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? PendingIntentCompat.getForegroundService(
                        appContext, requestCode, serviceIntent, PendingIntent.FLAG_UPDATE_CURRENT, false)
                : PendingIntentCompat.getService(
                        appContext, requestCode, serviceIntent, PendingIntent.FLAG_UPDATE_CURRENT, false);
        String title = appContext.getString(R.string.automation_background_blocked_title, requestLabel);
        String body = appContext.getString(R.string.automation_background_blocked_body, requestLabel);
        String tag = "automation_blocked:" + requestCode;
        NotificationUtils.displayHighPriorityNotification(appContext, tag, builder -> builder
                .setSmallIcon(R.drawable.ic_default_notification)
                .setAutoCancel(true)
                .setWhen(System.currentTimeMillis())
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(runPendingIntent)
                .addAction(0, appContext.getString(R.string.automation_run_now), runPendingIntent)
                .build());
    }
}
