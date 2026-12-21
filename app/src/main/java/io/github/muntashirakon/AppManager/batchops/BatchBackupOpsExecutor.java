// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.batchops;

import android.content.Context;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.UserHandleHidden;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.apk.ApkUtils;
import io.github.muntashirakon.AppManager.backup.BackupDestinationGrants;
import io.github.muntashirakon.AppManager.backup.BackupManager;
import io.github.muntashirakon.AppManager.backup.DefaultAppRoleBackupHelper;
import io.github.muntashirakon.AppManager.backup.convert.ConvertUtils;
import io.github.muntashirakon.AppManager.backup.convert.Converter;
import io.github.muntashirakon.AppManager.backup.dialog.BackupRestoreDialogFragment;
import io.github.muntashirakon.AppManager.batchops.BatchOpsManager.BatchOpsInfo;
import io.github.muntashirakon.AppManager.batchops.struct.BatchBackupImportOptions;
import io.github.muntashirakon.AppManager.batchops.struct.BatchBackupOptions;
import io.github.muntashirakon.AppManager.progress.ProgressHandler;
import io.github.muntashirakon.AppManager.types.UserPackagePair;
import io.github.muntashirakon.AppManager.utils.ContextUtils;
import io.github.muntashirakon.AppManager.utils.MultithreadedExecutor;
import io.github.muntashirakon.AppManager.utils.PackageUtils;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;

/**
 * Backup, restore, delete, APK export, and external backup import batch executors
 * extracted from {@link BatchOpsManager}.
 */
final class BatchBackupOpsExecutor {
    private BatchBackupOpsExecutor() {
    }

    @NonNull
    static BatchOpsManager.Result opBackupApk(@NonNull BatchOpsManager manager, @NonNull BatchOpsInfo info) {
        List<UserPackagePair> failedPackages = new ArrayList<>();
        int max = info.size();
        int alreadySavedCount = 0;
        float lastProgress = manager.getLastProgress();
        Context context = ContextUtils.getContext();
        for (int i = 0; i < max; ++i) {
            UserPackagePair pair = info.getPair(i);
            manager.updateProgress(lastProgress, i + 1);
            boolean failed = false;
            try {
                ApkUtils.SaveResult saveResult = ApkUtils.backupApk(context, pair.getPackageName(), pair.getUserId());
                if (saveResult.alreadySaved) {
                    ++alreadySavedCount;
                }
            } catch (Exception e) {
                failed = true;
                failedPackages.add(pair);
                manager.log("====> op=BACKUP_APK, pkg=" + pair, e);
            }
            manager.recordTargetFinished(pair, failed);
        }
        if (alreadySavedCount > 0) {
            notifyAlreadySavedApks(context, alreadySavedCount, max);
        }
        return new BatchOpsManager.Result(failedPackages);
    }

    static void notifyAlreadySavedApks(@NonNull Context context, int alreadySavedCount, int totalCount) {
        if (alreadySavedCount <= 0) {
            return;
        }
        CharSequence message = totalCount == 1
                ? context.getString(R.string.apk_already_saved)
                : context.getResources().getQuantityString(
                        R.plurals.apk_already_saved_count, alreadySavedCount, alreadySavedCount);
        ThreadUtils.postOnMainThread(() -> UIUtils.displayShortToast(message));
    }

    @NonNull
    static BatchOpsManager.Result opBackupRestore(@NonNull BatchOpsManager manager, @NonNull BatchOpsInfo info,
                                                  @BackupRestoreDialogFragment.ActionMode int mode) {
        switch (mode) {
            case BackupRestoreDialogFragment.MODE_BACKUP:
                return backup(manager, info);
            case BackupRestoreDialogFragment.MODE_RESTORE:
                return restoreBackups(manager, info);
            case BackupRestoreDialogFragment.MODE_DELETE:
                return deleteBackups(manager, info);
            default:
                return new BatchOpsManager.Result(info.getPairList());
        }
    }

    @NonNull
    private static BatchOpsManager.Result backup(@NonNull BatchOpsManager manager, @NonNull BatchOpsInfo info) {
        List<UserPackagePair> failedPackages = Collections.synchronizedList(new ArrayList<>());
        Context context = ContextUtils.getContext();
        PackageManager pm = context.getPackageManager();
        CharSequence operationName = context.getString(R.string.backup_restore);
        MultithreadedExecutor executor = MultithreadedExecutor.getNewInstance();
        AtomicInteger counter = new AtomicInteger(0);
        float lastProgress = manager.getLastProgress();
        int nextToSubmit = 0;
        try {
            BatchBackupOptions options = Objects.requireNonNull((BatchBackupOptions) info.options);
            int max = info.size();
            BackupManager backupManager = new BackupManager();
            for (int i = 0; i < max; ++i) {
                UserPackagePair pair = info.getPair(i);
                executor.submit(() -> {
                    synchronized (counter) {
                        manager.updateProgress(lastProgress, counter.incrementAndGet());
                    }
                    CharSequence appLabel = PackageUtils.getPackageLabel(pm, pair.getPackageName(), pair.getUserId());
                    CharSequence title = context.getString(R.string.backing_up_app, appLabel);
                    ProgressHandler subProgressHandler = manager.newSubProgress(operationName, title);
                    boolean failed = false;
                    try {
                        backupManager.backup(options.getBackupOpOptions(pair.getPackageName(), pair.getUserId()),
                                subProgressHandler);
                    } catch (Throwable e) {
                        // Catch Throwable, not just BackupException: a RuntimeException or an Error
                        // would otherwise vanish into the unread Future, leaving the package out
                        // of failedPackages so the op is wrongly reported successful.
                        failed = true;
                        manager.log("====> op=BACKUP_RESTORE, mode=BACKUP pkg=" + pair, e);
                        failedPackages.add(pair);
                    } finally {
                        manager.recordTargetFinished(pair, failed);
                        if (subProgressHandler != null) {
                            ThreadUtils.postOnMainThread(() -> subProgressHandler.onResult(null));
                        }
                    }
                });
                nextToSubmit = i + 1;
            }
        } catch (Exception th) {
            manager.log("====> op=BACKUP_RESTORE, mode=BACKUP", th);
            for (int i = nextToSubmit; i < info.size(); ++i) {
                failedPackages.add(info.getPair(i));
            }
        }
        executor.awaitCompletion();
        return new BatchOpsManager.Result(failedPackages);
    }

    @NonNull
    private static BatchOpsManager.Result restoreBackups(@NonNull BatchOpsManager manager, @NonNull BatchOpsInfo info) {
        List<UserPackagePair> failedPackages = Collections.synchronizedList(new ArrayList<>());
        Context context = ContextUtils.getContext();
        PackageManager pm = context.getPackageManager();
        CharSequence operationName = context.getString(R.string.backup_restore);
        MultithreadedExecutor executor = MultithreadedExecutor.getNewInstance();
        AtomicBoolean requiresRestart = new AtomicBoolean();
        List<DefaultAppRoleBackupHelper.RoleRebindRequest> pendingDefaultRoleRebindRequests =
                Collections.synchronizedList(new ArrayList<>());
        List<String> restoreExtraWarnings = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger count = new AtomicInteger(0);
        float lastProgress = manager.getLastProgress();
        int nextToSubmit = 0;
        try {
            BatchBackupOptions options = Objects.requireNonNull((BatchBackupOptions) info.options);
            int max = info.size();
            for (int i = 0; i < max; ++i) {
                UserPackagePair pair = info.getPair(i);
                executor.submit(() -> {
                    synchronized (count) {
                        manager.updateProgress(lastProgress, count.incrementAndGet());
                    }
                    CharSequence appLabel = PackageUtils.getPackageLabel(pm, pair.getPackageName(), pair.getUserId());
                    CharSequence title = context.getString(R.string.restoring_app, appLabel);
                    ProgressHandler subProgressHandler = manager.newSubProgress(operationName, title);
                    boolean failed = false;
                    BackupManager backupManager = new BackupManager();
                    try {
                        backupManager.restore(options.getRestoreOpOptions(pair.getPackageName(), pair.getUserId()),
                                subProgressHandler);
                    } catch (Throwable e) {
                        // Catch Throwable, not just BackupException: a RuntimeException or an Error
                        // would otherwise vanish into the unread Future, leaving the package out
                        // of failedPackages so the op is wrongly reported successful.
                        failed = true;
                        manager.log("====> op=BACKUP_RESTORE, mode=RESTORE pkg=" + pair, e);
                        failedPackages.add(pair);
                    }
                    if (backupManager.requiresRestart()) {
                        requiresRestart.set(true);
                    }
                    pendingDefaultRoleRebindRequests.addAll(backupManager.getPendingDefaultRoleRebindRequests());
                    restoreExtraWarnings.addAll(backupManager.getRestoreExtraWarnings());
                    manager.recordTargetFinished(pair, failed);
                    if (subProgressHandler != null) {
                        ThreadUtils.postOnMainThread(() -> subProgressHandler.onResult(null));
                    }
                });
                nextToSubmit = i + 1;
            }
        } catch (Exception th) {
            manager.log("====> op=BACKUP_RESTORE, mode=RESTORE", th);
            for (int i = nextToSubmit; i < info.size(); ++i) {
                failedPackages.add(info.getPair(i));
            }
        }
        executor.awaitCompletion();
        BatchOpsManager.Result result = new BatchOpsManager.Result(failedPackages);
        result.setRequiresRestart(requiresRestart.get());
        result.addPendingDefaultRoleRebindRequests(pendingDefaultRoleRebindRequests);
        result.addWarnings(restoreExtraWarnings);
        return result;
    }

    @NonNull
    private static BatchOpsManager.Result deleteBackups(@NonNull BatchOpsManager manager, @NonNull BatchOpsInfo info) {
        List<UserPackagePair> failedPackages = new ArrayList<>();
        float lastProgress = manager.getLastProgress();
        int nextToProcess = 0;
        try {
            BatchBackupOptions options = Objects.requireNonNull((BatchBackupOptions) info.options);
            int max = info.size();
            BackupManager backupManager = new BackupManager();
            for (int i = 0; i < max; ++i) {
                nextToProcess = i;
                manager.updateProgress(lastProgress, i + 1);
                UserPackagePair pair = info.getPair(i);
                boolean failed = false;
                try {
                    backupManager.deleteBackup(options.getDeleteOpOptions(pair.getPackageName(), pair.getUserId()));
                } catch (Exception e) {
                    failed = true;
                    manager.log("====> op=BACKUP_RESTORE, mode=DELETE pkg=" + pair, e);
                    failedPackages.add(pair);
                }
                manager.recordTargetFinished(pair, failed);
                nextToProcess = i + 1;
            }
        } catch (Exception th) {
            manager.log("====> op=BACKUP_RESTORE, mode=DELETE", th);
            for (int i = nextToProcess; i < info.size(); ++i) {
                failedPackages.add(info.getPair(i));
            }
        }
        return new BatchOpsManager.Result(failedPackages);
    }

    @NonNull
    static BatchOpsManager.Result opImportBackups(@NonNull BatchOpsManager manager, @NonNull BatchOpsInfo info) {
        final List<UserPackagePair> failedPkgList = Collections.synchronizedList(new ArrayList<>());
        MultithreadedExecutor executor = MultithreadedExecutor.getNewInstance();
        Context context = ContextUtils.getContext();
        Uri importDirectory = null;
        int importType = 0;
        boolean completed = false;
        try {
            int userId = UserHandleHidden.myUserId();
            BatchBackupImportOptions options = (BatchBackupImportOptions) Objects.requireNonNull(info.options);
            importType = options.getImportType();
            importDirectory = options.getDirectory();
            BackupDestinationGrants.importStarted(context, importDirectory, importType);
            Path backupPath = Paths.get(importDirectory);
            if (!backupPath.isDirectory()) {
                manager.log("====> op=IMPORT_BACKUP, Not a directory.");
                BackupDestinationGrants.importFailed(context, importDirectory, importType);
                return new BatchOpsManager.Result(Collections.emptyList(), false);
            }
            Path[] files = ConvertUtils.getRelevantImportFiles(backupPath, options.getImportType());
            manager.fixProgress(files.length);
            float lastProgress = manager.getLastProgress();
            AtomicInteger i = new AtomicInteger(0);
            for (Path file : files) {
                executor.submit(() -> {
                    synchronized (i) {
                        manager.updateProgress(lastProgress, i.incrementAndGet());
                    }
                    Converter converter = ConvertUtils.getConversionUtil(options.getImportType(), file);
                    try {
                        converter.convert();
                        if (options.isRemoveImportedDirectory()) {
                            converter.cleanup();
                        }
                    } catch (Throwable e) {
                        // Catch Throwable so a RuntimeException or an Error doesn't vanish into the
                        // unread Future and leave the file silently counted as imported.
                        manager.log("====> op=IMPORT_BACKUP, pkg=" + converter.getPackageName(), e);
                        failedPkgList.add(new UserPackagePair(converter.getPackageName(), userId));
                    }
                });
            }
            completed = true;
        } catch (Exception th) {
            manager.log("====> op=IMPORT_BACKUP", th);
        }
        executor.awaitCompletion();
        boolean successful = completed && failedPkgList.isEmpty();
        if (importDirectory != null) {
            if (successful) {
                BackupDestinationGrants.releaseAfterImport(context, importDirectory, importType);
            } else {
                BackupDestinationGrants.importFailed(context, importDirectory, importType);
            }
        }
        return new BatchOpsManager.Result(failedPkgList, successful);
    }
}
