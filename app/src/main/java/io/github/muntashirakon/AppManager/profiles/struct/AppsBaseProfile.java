// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.profiles.struct;

import android.app.AppOpsManager;
import android.content.Context;
import android.os.UserHandleHidden;
import android.text.TextUtils;

import androidx.annotation.CallSuper;
import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.backup.BackupFlags;
import io.github.muntashirakon.AppManager.backup.BackupPathExclusionPatterns;
import io.github.muntashirakon.AppManager.batchops.BatchOpsManager;
import io.github.muntashirakon.AppManager.batchops.struct.BatchAppOpsOptions;
import io.github.muntashirakon.AppManager.batchops.struct.BatchBackupOptions;
import io.github.muntashirakon.AppManager.batchops.struct.BatchComponentOptions;
import io.github.muntashirakon.AppManager.batchops.struct.BatchPermissionOptions;
import io.github.muntashirakon.AppManager.compat.ManifestCompat;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.profiles.ProfileLogger;
import io.github.muntashirakon.AppManager.progress.ProgressHandler;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.types.UserPackagePair;
import io.github.muntashirakon.AppManager.utils.JSONUtils;


public abstract class AppsBaseProfile extends BaseProfile {
    public static final String TAG = AppsBaseProfile.class.getSimpleName();
    public static final int PROFILE_OP_COMPONENTS = 1;
    public static final int PROFILE_OP_APP_OPS = 2;
    public static final int PROFILE_OP_PERMISSIONS = 3;
    public static final int PROFILE_OP_FREEZE = 4;
    public static final int PROFILE_OP_FORCE_STOP = 5;
    public static final int PROFILE_OP_CLEAR_CACHE = 6;
    public static final int PROFILE_OP_CLEAR_DATA = 7;
    public static final int PROFILE_OP_TRACKERS = 8;

    @IntDef({
            PROFILE_OP_COMPONENTS,
            PROFILE_OP_APP_OPS,
            PROFILE_OP_PERMISSIONS,
            PROFILE_OP_FREEZE,
            PROFILE_OP_FORCE_STOP,
            PROFILE_OP_CLEAR_CACHE,
            PROFILE_OP_CLEAR_DATA,
            PROFILE_OP_TRACKERS,
    })
    public @interface ProfileOperation {
    }

    public static class PrivilegeCapabilities {
        public final boolean canModifyComponents;
        public final boolean canModifyAppOps;
        public final boolean canModifyPermissions;
        public final boolean canFreezePackages;
        public final boolean canForceStopPackages;
        public final boolean canClearCache;
        public final boolean canClearData;

        public PrivilegeCapabilities(boolean canModifyComponents,
                                     boolean canModifyAppOps,
                                     boolean canModifyPermissions,
                                     boolean canFreezePackages,
                                     boolean canForceStopPackages,
                                     boolean canClearCache,
                                     boolean canClearData) {
            this.canModifyComponents = canModifyComponents;
            this.canModifyAppOps = canModifyAppOps;
            this.canModifyPermissions = canModifyPermissions;
            this.canFreezePackages = canFreezePackages;
            this.canForceStopPackages = canForceStopPackages;
            this.canClearCache = canClearCache;
            this.canClearData = canClearData;
        }

        @NonNull
        public static PrivilegeCapabilities fromCurrentMode() {
            return new PrivilegeCapabilities(
                    SelfPermissions.canModifyAppComponentStates(UserHandleHidden.myUserId(), null, true),
                    SelfPermissions.canModifyAppOpMode(),
                    SelfPermissions.canModifyRuntimePermissions(),
                    SelfPermissions.canFreezeUnfreezePackages(),
                    SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.FORCE_STOP_PACKAGES),
                    SelfPermissions.canClearAppCache(),
                    SelfPermissions.canClearAppUserData()
            );
        }
    }

    public static class BackupInfo {
        @Nullable
        public String name;
        @BackupFlags.BackupFlag
        public int flags = Prefs.BackupRestore.getBackupFlags();
        @Nullable
        public String[] exclusionGlobs;

        public BackupInfo() {
        }

        public BackupInfo(@NonNull BackupInfo backupInfo) {
            name = sanitizeBackupName(backupInfo.name);
            flags = requireBackupFlags(backupInfo.flags);
            exclusionGlobs = sanitizeExclusionGlobs(backupInfo.exclusionGlobs);
        }
    }

    public int version = 1;  // version
    public boolean allowRoutine = true;  // allow_routine
    @Nullable
    public int[] users;  // users
    @Nullable
    public String comment;  // comment
    @Nullable
    public String[] components;  // components
    @Nullable
    public int[] appOps;  // app_ops
    @Nullable
    public String[] permissions;  // permissions
    @Nullable
    public BackupInfo backupData;  // backup_data
    /**
     * Whether to freeze or unfreeze the selected packages. This only functions when the value is
     * set to {@code true} and {@link #state} {@code on} means freeze and
     * {@code off} means unfreeze. If it is set to {@code false}, it will be removed from
     * the profile.
     */
    public boolean freeze = false;  // misc.disable or misc.freeze (false = remove)
    public boolean forceStop = false;  // misc.force_stop (false = remove)
    public boolean clearCache = false;  // misc.clear_cache (false = remove)
    public boolean clearData = false;  // misc.clear_data (false = remove)
    public boolean blockTrackers = false;  // misc.block_trackers (false = remove)
    public boolean blockInternet = false;  // misc.block_internet (false = remove)
    public boolean saveApk = false;  // misc.save_apk (false = remove)

    protected AppsBaseProfile(@NonNull String profileId, @NonNull String profileName, int profileType) {
        super(profileId, profileName, profileType);
    }

    protected AppsBaseProfile(@NonNull String profileId, @NonNull String profileName, @NonNull AppsBaseProfile profile) {
        super(profileId, profileName, profile.type);
        version = profile.version;
        allowRoutine = profile.allowRoutine;
        state = profile.state;
        users = profile.users != null ? profile.users.clone() : null;
        comment = profile.comment;
        components = profile.components != null ? profile.components.clone() : null;
        appOps = profile.appOps != null ? profile.appOps.clone() : null;
        permissions = profile.permissions != null ? profile.permissions.clone() : null;
        backupData = profile.backupData != null ? new AppsBaseProfile.BackupInfo(profile.backupData) : null;
        freeze = profile.freeze;
        forceStop = profile.forceStop;
        clearCache = profile.clearCache;
        clearData = profile.clearData;
        blockTrackers = profile.blockTrackers;
        blockInternet = profile.blockInternet;
        saveApk = profile.saveApk;
    }

    protected ProfileApplierResult apply(@NonNull List<String> packageList, List<Integer> assocUsers, @NonNull String state, @Nullable ProfileLogger logger, @Nullable ProgressHandler progressHandler) {
        return apply(packageList, assocUsers, state, logger, progressHandler,
                PrivilegeCapabilities.fromCurrentMode(), new BatchOpsManager(logger));
    }

    @VisibleForTesting
    ProfileApplierResult apply(@NonNull List<String> packageList, List<Integer> assocUsers, @NonNull String state,
                               @Nullable ProfileLogger logger, @Nullable ProgressHandler progressHandler,
                               @NonNull PrivilegeCapabilities capabilities, @NonNull BatchOpsManager batchOpsManager) {
        List<Integer> unsupportedOperations = getUnsupportedOperations(capabilities);
        // Send progress
        if (progressHandler != null) {
            progressHandler.postUpdate(calculateMaxProgress(packageList, unsupportedOperations), 0);
        }
        ProfileApplierResult profileApplierResult = new ProfileApplierResult();
        profileApplierResult.setTargetCount(packageList.size());
        profileApplierResult.recordSkippedOperations(unsupportedOperations);
        for (@ProfileOperation int operation : unsupportedOperations) {
            log(logger, "====> Skipped unsupported profile operation: " + operation);
        }
        BatchOpsManager.Result result;
        // Apply component blocking
        String[] components = this.components;
        if (components != null && !unsupportedOperations.contains(PROFILE_OP_COMPONENTS)) {
            log(logger, "====> Started block/unblock components. State: " + state);
            BatchComponentOptions options = new BatchComponentOptions(components);
            int op;
            switch (state) {
                case BaseProfile.STATE_ON:
                    op = BatchOpsManager.OP_BLOCK_COMPONENTS;
                    break;
                case BaseProfile.STATE_OFF:
                    op = BatchOpsManager.OP_UNBLOCK_COMPONENTS;
                    break;
                default:
                    op = BatchOpsManager.OP_NONE;
            }
            BatchOpsManager.BatchOpsInfo info = BatchOpsManager.BatchOpsInfo.getInstance(op, packageList, assocUsers, options);
            result = batchOpsManager.performOp(info, progressHandler);
            recordResult(profileApplierResult, result);
        } else Log.d(TAG, "Skipped components.");
        // Apply app ops blocking
        int[] appOps = this.appOps;
        if (appOps != null && !unsupportedOperations.contains(PROFILE_OP_APP_OPS)) {
            log(logger, "====> Started ignore/default components. State: " + state);
            int mode;
            switch (state) {
                case BaseProfile.STATE_ON:
                    mode = AppOpsManager.MODE_IGNORED;
                    break;
                case BaseProfile.STATE_OFF:
                default:
                    mode = AppOpsManager.MODE_DEFAULT;
            }
            BatchAppOpsOptions options = new BatchAppOpsOptions(appOps, mode);
            BatchOpsManager.BatchOpsInfo info = BatchOpsManager.BatchOpsInfo.getInstance(BatchOpsManager.OP_SET_APP_OPS, packageList,
                    assocUsers, options);
            result = batchOpsManager.performOp(info, progressHandler);
            recordResult(profileApplierResult, result);
        } else Log.d(TAG, "Skipped app ops.");
        // Apply permissions
        String[] permissions = this.permissions;
        if (permissions != null && !unsupportedOperations.contains(PROFILE_OP_PERMISSIONS)) {
            log(logger, "====> Started grant/revoke permissions.");
            int op;
            switch (state) {
                case BaseProfile.STATE_ON:
                    op = BatchOpsManager.OP_REVOKE_PERMISSIONS;
                    break;
                case BaseProfile.STATE_OFF:
                    op = BatchOpsManager.OP_GRANT_PERMISSIONS;
                    break;
                default:
                    op = BatchOpsManager.OP_NONE;
            }
            BatchPermissionOptions options = new BatchPermissionOptions(permissions);
            BatchOpsManager.BatchOpsInfo info = BatchOpsManager.BatchOpsInfo.getInstance(op, packageList, assocUsers, options);
            result = batchOpsManager.performOp(info, progressHandler);
            recordResult(profileApplierResult, result);
        } else Log.d(TAG, "Skipped permissions.");
        // Disable/enable
        if (this.freeze && !unsupportedOperations.contains(PROFILE_OP_FREEZE)) {
            log(logger, "====> Started freeze/unfreeze. State: " + state);
            int op;
            switch (state) {
                case BaseProfile.STATE_ON:
                    op = BatchOpsManager.OP_FREEZE;
                    break;
                case BaseProfile.STATE_OFF:
                    op = BatchOpsManager.OP_UNFREEZE;
                    break;
                default:
                    op = BatchOpsManager.OP_NONE;
            }
            BatchOpsManager.BatchOpsInfo info = BatchOpsManager.BatchOpsInfo.getInstance(op, packageList, assocUsers, null);
            result = batchOpsManager.performOp(info, progressHandler);
            recordResult(profileApplierResult, result);
        } else Log.d(TAG, "Skipped disable/enable.");
        // Force-stop
        if (this.forceStop && !unsupportedOperations.contains(PROFILE_OP_FORCE_STOP)) {
            log(logger, "====> Started force-stop.");
            BatchOpsManager.BatchOpsInfo info = BatchOpsManager.BatchOpsInfo.getInstance(BatchOpsManager.OP_FORCE_STOP, packageList, assocUsers, null);
            result = batchOpsManager.performOp(info, progressHandler);
            recordResult(profileApplierResult, result);
        } else Log.d(TAG, "Skipped force stop.");
        // Clear cache
        if (this.clearCache && !unsupportedOperations.contains(PROFILE_OP_CLEAR_CACHE)) {
            log(logger, "====> Started clear cache.");
            BatchOpsManager.BatchOpsInfo info = BatchOpsManager.BatchOpsInfo.getInstance(BatchOpsManager.OP_CLEAR_CACHE, packageList, assocUsers, null);
            result = batchOpsManager.performOp(info, progressHandler);
            recordResult(profileApplierResult, result);
        } else Log.d(TAG, "Skipped clear cache.");
        boolean deferClearDataUntilAfterBackup = this.clearData
                && !unsupportedOperations.contains(PROFILE_OP_CLEAR_DATA)
                && this.backupData != null
                && BaseProfile.STATE_ON.equals(state);
        // Clear data (deferred after backup when STATE_ON also backs up the same apps)
        if (this.clearData && !unsupportedOperations.contains(PROFILE_OP_CLEAR_DATA) && !deferClearDataUntilAfterBackup) {
            log(logger, "====> Started clear data.");
            BatchOpsManager.BatchOpsInfo info = BatchOpsManager.BatchOpsInfo.getInstance(BatchOpsManager.OP_CLEAR_DATA, packageList, assocUsers, null);
            result = batchOpsManager.performOp(info, progressHandler);
            recordResult(profileApplierResult, result);
        } else if (!deferClearDataUntilAfterBackup) {
            Log.d(TAG, "Skipped clear data.");
        }
        // Block trackers
        if (this.blockTrackers && !unsupportedOperations.contains(PROFILE_OP_TRACKERS)) {
            log(logger, "====> Started block trackers. State: " + state);
            int op;
            switch (state) {
                case BaseProfile.STATE_ON:
                    op = BatchOpsManager.OP_BLOCK_TRACKERS;
                    break;
                case BaseProfile.STATE_OFF:
                    op = BatchOpsManager.OP_UNBLOCK_TRACKERS;
                    break;
                default:
                    op = BatchOpsManager.OP_NONE;
            }
            BatchOpsManager.BatchOpsInfo info = BatchOpsManager.BatchOpsInfo.getInstance(op, packageList, assocUsers, null);
            result = batchOpsManager.performOp(info, progressHandler);
            recordResult(profileApplierResult, result);
        } else Log.d(TAG, "Skipped block trackers.");
        // Block/allow internet access
        if (this.blockInternet) {
            log(logger, "====> Started block/allow internet access. State: " + state);
            int op;
            switch (state) {
                case BaseProfile.STATE_ON:
                    op = BatchOpsManager.OP_BLOCK_INTERNET;
                    break;
                case BaseProfile.STATE_OFF:
                    op = BatchOpsManager.OP_ALLOW_INTERNET;
                    break;
                default:
                    op = BatchOpsManager.OP_NONE;
            }
            BatchOpsManager.BatchOpsInfo info = BatchOpsManager.BatchOpsInfo.getInstance(op, packageList, assocUsers, null);
            result = batchOpsManager.performOp(info, progressHandler);
            recordResult(profileApplierResult, result);
        } else Log.d(TAG, "Skipped internet access.");
        // Backup apk
        if (this.saveApk) {
            log(logger, "====> Started backup apk.");
            BatchOpsManager.BatchOpsInfo info = BatchOpsManager.BatchOpsInfo.getInstance(BatchOpsManager.OP_BACKUP_APK, packageList, assocUsers, null);
            result = batchOpsManager.performOp(info, progressHandler);
            recordResult(profileApplierResult, result);
        } else Log.d(TAG, "Skipped backup apk.");
        // Backup/restore data
        BatchOpsManager.Result backupResult = null;
        AppsBaseProfile.BackupInfo backupInfo = this.backupData;
        if (backupInfo != null) {
            log(logger, "====> Started backup/restore.");
            BackupFlags backupFlags = new BackupFlags(backupInfo.flags);
            String[] backupNames;
            if (backupFlags.backupMultiple() && backupInfo.name != null) {
                backupNames = new String[]{backupInfo.name};
            } else backupNames = null;
            // Always add backup custom users
            backupFlags.addFlag(BackupFlags.BACKUP_CUSTOM_USERS);
            BatchBackupOptions options = new BatchBackupOptions(backupFlags.getFlags(), backupNames, null,
                    backupInfo.exclusionGlobs);
            int op;
            switch (state) {
                case BaseProfile.STATE_ON:  // Take backup
                    op = BatchOpsManager.OP_BACKUP;
                    break;
                case BaseProfile.STATE_OFF:  // Restore backup
                    op = BatchOpsManager.OP_RESTORE_BACKUP;
                    break;
                default:
                    op = BatchOpsManager.OP_NONE;
            }
            BatchOpsManager.BatchOpsInfo info = BatchOpsManager.BatchOpsInfo.getInstance(op, packageList, assocUsers, options);
            result = batchOpsManager.performOp(info, progressHandler);
            backupResult = result;
            profileApplierResult.setRequiresRestart(profileApplierResult.requiresRestart() | result.requiresRestart());
            recordResult(profileApplierResult, result);
        } else Log.d(TAG, "Skipped backup/restore.");
        if (deferClearDataUntilAfterBackup) {
            performClearDataAfterBackup(packageList, assocUsers, backupResult, batchOpsManager,
                    profileApplierResult, logger, progressHandler);
        }
        batchOpsManager.conclude();
        return profileApplierResult;
    }

    private void performClearDataAfterBackup(@NonNull List<String> packageList,
                                             @NonNull List<Integer> assocUsers,
                                             @Nullable BatchOpsManager.Result backupResult,
                                             @NonNull BatchOpsManager batchOpsManager,
                                             @NonNull ProfileApplierResult profileApplierResult,
                                             @Nullable ProfileLogger logger,
                                             @Nullable ProgressHandler progressHandler) {
        if (backupResult == null) {
            log(logger, "====> Skipped clear data because backup did not run.");
            return;
        }
        List<String> clearPackages;
        List<Integer> clearUsers;
        if (backupResult.isSuccessful()) {
            clearPackages = packageList;
            clearUsers = assocUsers;
        } else {
            List<UserPackagePair> failedBackups = backupResult.getFailedUserPackagePairs();
            if (failedBackups.isEmpty()) {
                log(logger, "====> Skipped clear data because backup failed.");
                return;
            }
            Set<UserPackagePair> failedSet = new HashSet<>(failedBackups);
            clearPackages = new ArrayList<>(packageList.size());
            clearUsers = new ArrayList<>(assocUsers.size());
            for (int i = 0; i < packageList.size(); ++i) {
                String pkg = packageList.get(i);
                int userId = assocUsers.get(i);
                if (!failedSet.contains(new UserPackagePair(pkg, userId))) {
                    clearPackages.add(pkg);
                    clearUsers.add(userId);
                } else {
                    log(logger, "====> Skipped clear data for " + pkg + " (user " + userId + ") because backup failed.");
                }
            }
            if (clearPackages.isEmpty()) {
                log(logger, "====> Skipped clear data because backup failed for all target apps.");
                return;
            }
        }
        log(logger, "====> Started clear data.");
        BatchOpsManager.BatchOpsInfo info = BatchOpsManager.BatchOpsInfo.getInstance(
                BatchOpsManager.OP_CLEAR_DATA, clearPackages, clearUsers, null);
        BatchOpsManager.Result result = batchOpsManager.performOp(info, progressHandler);
        recordResult(profileApplierResult, result);
    }

    private static void recordResult(@NonNull ProfileApplierResult aggregate,
                                     @NonNull BatchOpsManager.Result result) {
        if (!result.isSuccessful()) {
            Log.d(TAG, "Failed packages: %s", result);
            // Mark failed independently of the failed-package list: a sub-result can be
            // unsuccessful with an empty failed-package list (e.g. a whole-op failure with no
            // per-package attribution), which recordFailedPackages alone would not flag.
            aggregate.markFailed();
            aggregate.recordFailedPackages(result.getFailedPackages());
        }
        List<String> warnings = result.getWarnings();
        if (!warnings.isEmpty()) {
            aggregate.addWarnings(warnings);
        }
    }

    @NonNull
    public List<Integer> getUnsupportedOperations(@NonNull PrivilegeCapabilities capabilities) {
        List<Integer> unsupportedOperations = new ArrayList<>();
        if (components != null && !capabilities.canModifyComponents) {
            unsupportedOperations.add(PROFILE_OP_COMPONENTS);
        }
        if (appOps != null && !capabilities.canModifyAppOps) {
            unsupportedOperations.add(PROFILE_OP_APP_OPS);
        }
        if (permissions != null && !capabilities.canModifyPermissions) {
            unsupportedOperations.add(PROFILE_OP_PERMISSIONS);
        }
        if (freeze && !capabilities.canFreezePackages) {
            unsupportedOperations.add(PROFILE_OP_FREEZE);
        }
        if (forceStop && !capabilities.canForceStopPackages) {
            unsupportedOperations.add(PROFILE_OP_FORCE_STOP);
        }
        if (clearCache && !capabilities.canClearCache) {
            unsupportedOperations.add(PROFILE_OP_CLEAR_CACHE);
        }
        if (clearData && !capabilities.canClearData) {
            unsupportedOperations.add(PROFILE_OP_CLEAR_DATA);
        }
        if (blockTrackers && !capabilities.canModifyComponents) {
            unsupportedOperations.add(PROFILE_OP_TRACKERS);
        }
        return unsupportedOperations;
    }

    private int calculateMaxProgress(@NonNull List<String> userPackagePairs,
                                     @NonNull List<Integer> unsupportedOperations) {
        int packageCount = userPackagePairs.size();
        int opCount = 0;
        if (components != null && !unsupportedOperations.contains(PROFILE_OP_COMPONENTS)) ++opCount;
        if (appOps != null && !unsupportedOperations.contains(PROFILE_OP_APP_OPS)) ++opCount;
        if (permissions != null && !unsupportedOperations.contains(PROFILE_OP_PERMISSIONS)) ++opCount;
        if (freeze && !unsupportedOperations.contains(PROFILE_OP_FREEZE)) ++opCount;
        if (forceStop && !unsupportedOperations.contains(PROFILE_OP_FORCE_STOP)) ++opCount;
        if (clearCache && !unsupportedOperations.contains(PROFILE_OP_CLEAR_CACHE)) ++opCount;
        if (clearData && !unsupportedOperations.contains(PROFILE_OP_CLEAR_DATA)) ++opCount;
        if (blockTrackers && !unsupportedOperations.contains(PROFILE_OP_TRACKERS)) ++opCount;
        if (blockInternet) ++opCount;
        if (saveApk) ++opCount;
        if (backupData != null) ++opCount;
        return opCount * packageCount;
    }

    private void log(@Nullable ProfileLogger logger, @Nullable String message) {
        if (logger != null) {
            logger.println(message);
        }
    }

    @NonNull
    private List<String> getLocalisedSummaryOrComment(Context context) {
        if (comment != null) {
            return Collections.singletonList(comment);
        }

        List<String> arrayList = new ArrayList<>();
        if (components != null) arrayList.add(context.getString(R.string.components));
        if (appOps != null) arrayList.add(context.getString(R.string.app_ops));
        if (permissions != null) arrayList.add(context.getString(R.string.permissions));
        if (backupData != null) arrayList.add(context.getString(R.string.backup_restore));
        if (freeze) arrayList.add(context.getString(R.string.freeze));
        if (forceStop) arrayList.add(context.getString(R.string.force_stop));
        if (clearCache) arrayList.add(context.getString(R.string.clear_cache));
        if (clearData) arrayList.add(context.getString(R.string.clear_data));
        if (blockTrackers) arrayList.add(context.getString(R.string.trackers));
        if (blockInternet) arrayList.add(context.getString(R.string.internet_access));
        if (saveApk) arrayList.add(context.getString(R.string.save_apk));
        return arrayList;
    }

    @NonNull
    @Override
    public CharSequence toLocalizedString(@NonNull Context context) {
        List<String> summaries = getLocalisedSummaryOrComment(context);
        if (summaries.isEmpty()) {
            return context.getString(R.string.no_configurations);
        }
        return TextUtils.join(", ", summaries);
    }

    @CallSuper
    @NonNull
    @Override
    public JSONObject serializeToJson() throws JSONException {
        JSONObject profileObj = super.serializeToJson();
        profileObj.put("version", version);
        if (!allowRoutine) {
            // Only save allow_routine if it's set to false
            profileObj.put("allow_routine", false);
        }
        profileObj.put("comment", comment);
        profileObj.put("users", JSONUtils.getJSONArray(users));
        profileObj.put("components", JSONUtils.getJSONArray(components));
        profileObj.put("app_ops", JSONUtils.getJSONArray(appOps));
        profileObj.put("permissions", JSONUtils.getJSONArray(permissions));
        // Backup info
        if (backupData != null) {
            JSONObject backupInfo = new JSONObject();
            backupInfo.put("name", sanitizeBackupName(backupData.name));
            backupInfo.put("flags", requireBackupFlags(backupData.flags));
            backupInfo.put("exclusion_globs", JSONUtils.getJSONArray(sanitizeExclusionGlobs(backupData.exclusionGlobs)));
            profileObj.put("backup_data", backupInfo);
        }
        // Misc
        JSONArray jsonArray = new JSONArray();
        if (freeze) jsonArray.put("freeze");
        if (forceStop) jsonArray.put("force_stop");
        if (clearCache) jsonArray.put("clear_cache");
        if (clearData) jsonArray.put("clear_data");
        if (blockTrackers) jsonArray.put("block_trackers");
        if (blockInternet) jsonArray.put("block_internet");
        if (saveApk) jsonArray.put("save_apk");
        if (jsonArray.length() > 0) profileObj.put("misc", jsonArray);
        return profileObj;
    }

    protected AppsBaseProfile(@NonNull JSONObject profileObj) throws JSONException {
        super(profileObj);
        comment = JSONUtils.getString(profileObj, "comment", null);
        version = profileObj.getInt("version");
        allowRoutine = profileObj.optBoolean("allow_routine", true);
        try {
            users = JSONUtils.getIntArray(profileObj.getJSONArray("users"));
        } catch (JSONException ignore) {
        }
        try {
            components = JSONUtils.getArray(String.class, profileObj.getJSONArray("components"));
        } catch (JSONException ignore) {
        }
        try {
            appOps = JSONUtils.getIntArray(profileObj.getJSONArray("app_ops"));
        } catch (JSONException ignore) {
        }
        try {
            permissions = JSONUtils.getArray(String.class, profileObj.getJSONArray("permissions"));
        } catch (JSONException ignore) {
        }
        // Backup info
        try {
            JSONObject backupInfo = profileObj.getJSONObject("backup_data");
            backupData = new AppsBaseProfile.BackupInfo();
            backupData.name = sanitizeBackupName(JSONUtils.getString(backupInfo, "name", null));
            backupData.flags = requireBackupFlags(backupInfo.getInt("flags"));
            backupData.exclusionGlobs = sanitizeExclusionGlobs(readOptionalStringArray(backupInfo, "exclusion_globs"));
        } catch (JSONException | IllegalArgumentException ignore) {
            backupData = null;
        }
        // Misc
        try {
            List<String> miscConfig = JSONUtils.getArray(profileObj.getJSONArray("misc"));
            freeze = miscConfig.contains("disable") || miscConfig.contains("freeze");
            forceStop = miscConfig.contains("force_stop");
            clearCache = miscConfig.contains("clear_cache");
            clearData = miscConfig.contains("clear_data");
            blockTrackers = miscConfig.contains("block_trackers");
            blockInternet = miscConfig.contains("block_internet");
            saveApk = miscConfig.contains("save_apk");
        } catch (Exception ignore) {
        }
    }

    @Nullable
    private static String sanitizeBackupName(@Nullable String backupName) {
        if (backupName == null) {
            return null;
        }
        backupName = backupName.trim();
        return backupName.isEmpty() ? null : backupName;
    }

    @BackupFlags.BackupFlag
    private static int requireBackupFlags(int flags) {
        if (flags < 0) {
            throw new IllegalArgumentException("Profile backup flags must not be negative: " + flags);
        }
        return flags;
    }

    @Nullable
    private static String[] sanitizeExclusionGlobs(@Nullable String[] exclusionGlobs) {
        if (exclusionGlobs == null) {
            return null;
        }
        return BackupPathExclusionPatterns.sanitize(exclusionGlobs);
    }

    @Nullable
    private static String[] readOptionalStringArray(@NonNull JSONObject jsonObject, @NonNull String key)
            throws JSONException {
        Object value = jsonObject.opt(key);
        if (value == null || value == JSONObject.NULL) {
            return null;
        }
        if (!(value instanceof JSONArray)) {
            throw new JSONException("Invalid profile backup exclusion globs.");
        }
        JSONArray jsonArray = (JSONArray) value;
        String[] values = new String[jsonArray.length()];
        for (int i = 0; i < jsonArray.length(); ++i) {
            value = jsonArray.get(i);
            if (value == JSONObject.NULL) {
                values[i] = null;
                continue;
            }
            if (!(value instanceof String)) {
                throw new JSONException("Invalid profile backup exclusion glob.");
            }
            values[i] = (String) value;
        }
        return values;
    }
}
