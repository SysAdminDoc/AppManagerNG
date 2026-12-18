// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.oneclickops;

import android.app.Dialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.PowerManager;
import android.text.SpannableStringBuilder;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.UiThread;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Future;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.backup.BackupItems;
import io.github.muntashirakon.AppManager.backup.BackupManager;
import io.github.muntashirakon.AppManager.backup.BackupUtils;
import io.github.muntashirakon.AppManager.backup.dialog.BackupRestoreDialogFragment;
import io.github.muntashirakon.AppManager.db.entity.Backup;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.main.ApplicationItem;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.settings.FeatureController;
import io.github.muntashirakon.AppManager.usage.AppUsageStatsManager;
import io.github.muntashirakon.AppManager.usage.TimeInterval;
import io.github.muntashirakon.AppManager.utils.CpuUtils;
import io.github.muntashirakon.AppManager.utils.LangUtils;
import io.github.muntashirakon.AppManager.utils.PackageUtils;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.dialog.SearchableMultiChoiceDialogBuilder;
import io.github.muntashirakon.io.DirectoryUtils;
import io.github.muntashirakon.io.Paths;

public class BackupTasksDialogFragment extends DialogFragment {
    public static final String TAG = "BackupTasksDialogFragment";

    private OneClickOpsActivity mActivity;
    private Future<?> mFuture;

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        mActivity = (OneClickOpsActivity) requireActivity();
        View view = View.inflate(requireContext(), R.layout.dialog_backup_tasks, null);
        // Backup all installed apps
        view.findViewById(R.id.backup_all).setOnClickListener(v -> {
            mActivity.progressIndicator.show();
            if (mFuture != null) {
                mFuture.cancel(true);
            }
            WeakReference<PowerManager.WakeLock> wakeLockRef = new WeakReference<>(mActivity.wakeLock);
            mFuture = ThreadUtils.postOnBackgroundThread(() -> {
                PowerManager.WakeLock wakeLock = wakeLockRef.get();
                if (wakeLock != null && !wakeLock.isHeld()) {
                    wakeLock.acquire();
                }
                try {
                    List<ApplicationItem> applicationItems = new ArrayList<>();
                    List<CharSequence> applicationLabels = new ArrayList<>();
                    for (ApplicationItem item : PackageUtils.getInstalledOrBackedUpApplicationsFromDb(requireContext(), false, true)) {
                        if (ThreadUtils.isInterrupted()) return;
                        if (item.isInstalled) {
                            applicationItems.add(item);
                            applicationLabels.add(item.label);
                        }
                    }
                    if (ThreadUtils.isInterrupted()) return;
                    ThreadUtils.postOnMainThread(() -> runMultiChoiceDialog(applicationItems, applicationLabels,
                            R.string.backup_empty_all_apps_title, R.string.backup_empty_all_apps_summary));
                } finally {
                    CpuUtils.releaseWakeLock(wakeLock);
                }
            });
        });
        // Redo existing backups for the installed apps
        view.findViewById(R.id.redo_existing_backups).setOnClickListener(v -> {
            mActivity.progressIndicator.show();
            if (mFuture != null) {
                mFuture.cancel(true);
            }
            WeakReference<PowerManager.WakeLock> wakeLockRef = new WeakReference<>(mActivity.wakeLock);
            mFuture = ThreadUtils.postOnBackgroundThread(() -> {
                PowerManager.WakeLock wakeLock = wakeLockRef.get();
                if (wakeLock != null && !wakeLock.isHeld()) {
                    wakeLock.acquire();
                }
                try {
                    List<ApplicationItem> applicationItems = new ArrayList<>();
                    List<CharSequence> applicationLabels = new ArrayList<>();
                    for (ApplicationItem item : PackageUtils.getInstalledOrBackedUpApplicationsFromDb(requireContext(), false, true)) {
                        if (ThreadUtils.isInterrupted()) return;
                        if (item.isInstalled && item.backup != null) {
                            applicationItems.add(item);
                            applicationLabels.add(item.label);
                        }
                    }
                    if (ThreadUtils.isInterrupted()) return;
                    ThreadUtils.postOnMainThread(() -> runMultiChoiceDialog(applicationItems, applicationLabels,
                            R.string.backup_empty_existing_backups_title, R.string.backup_empty_existing_backups_summary));
                } finally {
                    CpuUtils.releaseWakeLock(wakeLock);
                }
            });
        });
        // Backup apps without any previous backups
        view.findViewById(R.id.backup_apps_without_backup).setOnClickListener(v -> {
            mActivity.progressIndicator.show();
            if (mFuture != null) {
                mFuture.cancel(true);
            }
            WeakReference<PowerManager.WakeLock> wakeLockRef = new WeakReference<>(mActivity.wakeLock);
            mFuture = ThreadUtils.postOnBackgroundThread(() -> {
                PowerManager.WakeLock wakeLock = wakeLockRef.get();
                if (wakeLock != null && !wakeLock.isHeld()) {
                    wakeLock.acquire();
                }
                try {
                    List<ApplicationItem> applicationItems = new ArrayList<>();
                    List<CharSequence> applicationLabels = new ArrayList<>();
                    for (ApplicationItem item : PackageUtils.getInstalledOrBackedUpApplicationsFromDb(requireContext(), false, true)) {
                        if (ThreadUtils.isInterrupted()) return;
                        if (item.isInstalled && item.backup == null) {
                            applicationItems.add(item);
                            applicationLabels.add(item.label);
                        }
                    }
                    if (ThreadUtils.isInterrupted()) return;
                    ThreadUtils.postOnMainThread(() -> runMultiChoiceDialog(applicationItems, applicationLabels,
                            R.string.backup_empty_without_backups_title, R.string.backup_empty_without_backups_summary));
                } finally {
                    CpuUtils.releaseWakeLock(wakeLock);
                }
            });
        });
        view.findViewById(R.id.verify_and_redo_backups).setOnClickListener(v -> {
            mActivity.progressIndicator.show();
            if (mFuture != null) {
                mFuture.cancel(true);
            }
            WeakReference<PowerManager.WakeLock> wakeLockRef = new WeakReference<>(mActivity.wakeLock);
            mFuture = ThreadUtils.postOnBackgroundThread(() -> {
                PowerManager.WakeLock wakeLock = wakeLockRef.get();
                if (wakeLock != null && !wakeLock.isHeld()) {
                    wakeLock.acquire();
                }
                try {
                    List<ApplicationItem> applicationItems = new ArrayList<>();
                    List<CharSequence> applicationLabels = new ArrayList<>();
                    Backup backup;
                    BackupManager backupManager = new BackupManager();
                    for (ApplicationItem item : PackageUtils.getInstalledOrBackedUpApplicationsFromDb(requireContext(), false, true)) {
                        if (ThreadUtils.isInterrupted()) return;
                        backup = item.backup;
                        if (backup == null || !item.isInstalled) continue;
                        try {
                            backupManager.verify(backup.relativeDir);
                        } catch (Throwable e) { // Throwable: an unreadable backup can throw Errors too; any failure means "not verified"
                            applicationItems.add(item);
                            applicationLabels.add(new SpannableStringBuilder(backup.label)
                                    .append(LangUtils.getSeparatorString())
                                    .append(BackupUtils.getDisplayBackupName(mActivity, backup.backupName))
                                    .append('\n')
                                    .append(UIUtils.getSmallerText(UIUtils.getSecondaryText(mActivity,
                                            new SpannableStringBuilder(backup.packageName)
                                                    .append('\n')
                                                    .append(getString(R.string.backup_verification_failed_action))))));
                            Log.w(TAG, "Backup verification failed for " + backup.relativeDir, e);
                        }
                    }
                    if (ThreadUtils.isInterrupted()) return;
                    ThreadUtils.postOnMainThread(() -> runMultiChoiceDialog(applicationItems, applicationLabels,
                            R.string.backup_empty_failed_verification_title, R.string.backup_empty_failed_verification_summary));
                } finally {
                    CpuUtils.releaseWakeLock(wakeLock);
                }
            });
        });
        view.findViewById(R.id.backup_apps_with_changes).setOnClickListener(v -> {
            mActivity.progressIndicator.show();
            if (mFuture != null) {
                mFuture.cancel(true);
            }
            WeakReference<PowerManager.WakeLock> wakeLockRef = new WeakReference<>(mActivity.wakeLock);
            mFuture = ThreadUtils.postOnBackgroundThread(() -> {
                PowerManager.WakeLock wakeLock = wakeLockRef.get();
                if (wakeLock != null && !wakeLock.isHeld()) {
                    wakeLock.acquire();
                }
                try {
                    List<ApplicationItem> applicationItems = new ArrayList<>();
                    List<CharSequence> applicationLabels = new ArrayList<>();
                    Set<String> ignoredDirs = new HashSet<>();
                    ignoredDirs.add("cache");
                    ignoredDirs.add("code_cache");
                    ignoredDirs.add("no_backup");
                    boolean hasUsageAccess = FeatureController.isUsageAccessEnabled() && SelfPermissions.checkUsageStatsPermission();
                    BackupManager backupManager = new BackupManager();
                    Backup backup;
                    for (ApplicationItem item : PackageUtils.getInstalledOrBackedUpApplicationsFromDb(requireContext(), false, true)) {
                        if (ThreadUtils.isInterrupted()) return;
                        backup = item.backup;
                        if (backup == null) continue;
                        // Checks
                        // 0. App is installed (Skip backup)
                        if (!item.isInstalled) continue;
                        // 1. App version code and 2. last update date (Whether to back up source)
                        boolean needSourceUpdate = item.versionCode > backup.versionCode
                                || item.lastUpdateTime > backup.backupTime;
                        if (needSourceUpdate
                                // 3. Last activity date
                                || (hasUsageAccess && AppUsageStatsManager.getLastActivityTime(item.packageName,
                                new TimeInterval(backup.backupTime, System.currentTimeMillis())) > backup.backupTime)
                                // 4. Check directory change
                                || isDataDirectoryChanged(backup, ignoredDirs)
                                // 5. Check integrity
                                || !isVerified(backupManager, backup)) {
                            applicationItems.add(item);
                            applicationLabels.add(new SpannableStringBuilder().append(backup.label)
                                    .append(LangUtils.getSeparatorString())
                                    .append(BackupUtils.getDisplayBackupName(mActivity, backup.backupName))
                                    .append('\n')
                                    .append(UIUtils.getSmallerText(UIUtils.getSecondaryText(mActivity, backup.packageName))));
                        }
                    }
                    if (ThreadUtils.isInterrupted()) return;
                    ThreadUtils.postOnMainThread(() -> runMultiChoiceDialog(applicationItems, applicationLabels,
                            R.string.backup_empty_changed_apps_title, R.string.backup_empty_changed_apps_summary));
                } finally {
                    CpuUtils.releaseWakeLock(wakeLock);
                }
            });
        });
        return new MaterialAlertDialogBuilder(mActivity)
                .setView(view)
                .setTitle(R.string.back_up)
                .setNegativeButton(R.string.cancel, null)
                .create();
    }

    @UiThread
    private void runMultiChoiceDialog(List<ApplicationItem> applicationItems, List<CharSequence> applicationLabels,
                                      @StringRes int emptyTitleRes, @StringRes int emptyMessageRes) {
        if (isDetached()) return;
        mActivity.progressIndicator.hide();
        if (applicationItems.isEmpty()) {
            new MaterialAlertDialogBuilder(mActivity)
                    .setIcon(R.drawable.ic_information_circle)
                    .setTitle(emptyTitleRes)
                    .setMessage(emptyMessageRes)
                    .setPositiveButton(R.string.ok, null)
                    .show();
            return;
        }
        final int[] selectedItemCount = {applicationItems.size()};
        SearchableMultiChoiceDialogBuilder<ApplicationItem> dialogBuilder =
                new SearchableMultiChoiceDialogBuilder<>(mActivity, applicationItems, applicationLabels)
                .addSelections(applicationItems)
                .setTitle(R.string.backup_review_apps_title)
                .setOnMultiChoiceClickListener((dialog, which, item, isChecked) -> {
                    selectedItemCount[0] += isChecked ? 1 : -1;
                    ((AlertDialog) dialog).getButton(DialogInterface.BUTTON_POSITIVE)
                            .setEnabled(selectedItemCount[0] > 0);
                })
                .setPositiveButton(R.string.back_up, (dialog, which, selectedItems) -> {
                    if (isDetached()) return;
                    BackupRestoreDialogFragment fragment = BackupRestoreDialogFragment.getInstance(
                            PackageUtils.getUserPackagePairs(selectedItems), BackupRestoreDialogFragment.MODE_BACKUP);
                    fragment.setOnActionBeginListener(mode -> mActivity.progressIndicator.show());
                    fragment.setOnActionCompleteListener((mode, failedPackages) -> mActivity.progressIndicator.hide());
                    if (isDetached()) return;
                    fragment.show(getParentFragmentManager(), BackupRestoreDialogFragment.TAG);
                })
                .setNegativeButton(R.string.cancel, null);
        AlertDialog dialog = dialogBuilder.create();
        dialog.setOnShowListener(dialogInterface -> dialog.getButton(DialogInterface.BUTTON_POSITIVE)
                .setEnabled(selectedItemCount[0] > 0));
        dialog.show();
    }

    @Override
    public void onDestroy() {
        if (mFuture != null) {
            mFuture.cancel(true);
        }
        super.onDestroy();
    }

    private boolean isVerified(@NonNull BackupManager backupManager, @NonNull Backup backup) {
        try {
            backupManager.verify(backup.relativeDir);
            return true;
        } catch (Throwable ignore) { // Throwable: an unreadable backup can throw Errors too; any failure means "not verified"
            return false;
        }
    }

    private static boolean isDataDirectoryChanged(@NonNull Backup backup, Set<String> ignoredDirs) {
        try (BackupItems.BackupItem item = backup.getItem()) {
            if (item == null) return false;
            for (String dir : item.getMetadata().metadata.dataDirs) {
                if (DirectoryUtils.isDirectoryChanged(Paths.get(dir), backup.backupTime, 3, ignoredDirs)) {
                    return true;
                }
            }
        } catch (IOException ignore) {
        }
        return false;
    }
}
