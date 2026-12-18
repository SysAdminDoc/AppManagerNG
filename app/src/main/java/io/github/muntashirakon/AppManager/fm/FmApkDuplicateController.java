// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.fm;

import static io.github.muntashirakon.AppManager.utils.UIUtils.getSmallerText;

import android.content.Context;
import android.content.pm.PackageManager;
import android.text.SpannableStringBuilder;
import android.text.format.Formatter;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.core.util.Pair;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.crypto.auth.ActionAuthGate;
import io.github.muntashirakon.AppManager.oneclickops.ApkDuplicateOperations;
import io.github.muntashirakon.AppManager.oneclickops.ApkDuplicateSelector;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.dialog.SearchableMultiChoiceDialogBuilder;
import io.github.muntashirakon.io.Path;

/**
 * Selected APK duplicate-scan, review, and authenticated deletion controller extracted from {@link FmFragment}.
 */
final class FmApkDuplicateController {
    private FmApkDuplicateController() {
    }

    static void startSelectedApkDuplicateScan(@NonNull Fragment fragment,
                                              @NonNull FragmentActivity activity,
                                              @NonNull List<Path> selectedFiles,
                                              @NonNull Runnable cancelSelection,
                                              @NonNull Runnable reloadList) {
        if (!FmDuplicateApkSelectionUtils.canOfferDuplicateScan(selectedFiles)) {
            UIUtils.displayShortToast(R.string.no_duplicate_apk_files_selected);
            return;
        }
        List<File> apkFiles = FmDuplicateApkSelectionUtils.toLocalFiles(selectedFiles);
        cancelSelection.run();
        Context context = fragment.requireContext();
        PackageManager packageManager = context.getPackageManager();
        File cacheDir = context.getCacheDir();
        AtomicReference<Future<?>> scanThread = new AtomicReference<>();
        AlertDialog progressDialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.find_duplicate_apks)
                .setMessage(R.string.scan_selected_duplicate_apks)
                .setPositiveButton(R.string.action_stop_service, (dialog, which) -> {
                    Future<?> future = scanThread.get();
                    if (future != null) {
                        future.cancel(true);
                    }
                })
                .setCancelable(false)
                .show();
        scanThread.set(ThreadUtils.postOnBackgroundThread(() -> {
            List<ApkDuplicateSelector.DuplicateGroup> groups = Collections.emptyList();
            boolean cancelled = false;
            try {
                List<ApkDuplicateSelector.Candidate> candidates = new ArrayList<>(apkFiles.size());
                for (File apkFile : apkFiles) {
                    if (ThreadUtils.isInterrupted()) {
                        cancelled = true;
                        break;
                    }
                    ApkDuplicateSelector.Candidate candidate = ApkDuplicateOperations.buildCandidate(
                            packageManager, cacheDir, apkFile);
                    if (candidate != null) {
                        candidates.add(candidate);
                    }
                }
                if (!cancelled && !ThreadUtils.isInterrupted()) {
                    groups = ApkDuplicateSelector.selectDuplicates(candidates,
                            ApkDuplicateSelector.KeepStrategy.LARGEST);
                } else {
                    cancelled = true;
                }
            } finally {
                List<ApkDuplicateSelector.DuplicateGroup> finalGroups = groups;
                boolean finalCancelled = cancelled || ThreadUtils.isInterrupted();
                ThreadUtils.postOnMainThread(() -> {
                    progressDialog.dismiss();
                    if (!fragment.isAdded()) {
                        return;
                    }
                    if (!finalCancelled) {
                        reviewSelectedApkDuplicates(fragment, activity, finalGroups, reloadList);
                    }
                });
            }
        }));
    }

    private static void reviewSelectedApkDuplicates(@NonNull Fragment fragment,
                                                    @NonNull FragmentActivity activity,
                                                    @Nullable List<ApkDuplicateSelector.DuplicateGroup> groups,
                                                    @NonNull Runnable reloadList) {
        Context context = fragment.requireContext();
        if (groups == null || groups.isEmpty()) {
            showInfo(context, R.string.find_duplicate_apks, R.string.no_duplicate_apks_found_message);
            return;
        }
        final ArrayList<ApkDuplicateSelector.Candidate> drops = new ArrayList<>();
        final ArrayList<Integer> indices = new ArrayList<>();
        final List<CharSequence> labels = new ArrayList<>();
        for (ApkDuplicateSelector.DuplicateGroup group : groups) {
            for (ApkDuplicateSelector.Candidate drop : group.drop) {
                indices.add(drops.size());
                drops.add(drop);
                String dropName = FmUtils.getFileDisplayName(drop.path);
                String keeperName = FmUtils.getFileDisplayName(group.keeper.path);
                labels.add(new SpannableStringBuilder(dropName)
                        .append("\n").append(getSmallerText(drop.packageName + " v" + drop.versionCode
                                + " · " + Formatter.formatShortFileSize(context, drop.sizeBytes)
                                + " · " + context.getString(R.string.apk_duplicate_keeping, keeperName))));
            }
        }
        new SearchableMultiChoiceDialogBuilder<>(context, indices, labels)
                .addSelections(indices)
                .setTitle(R.string.duplicate_apks_review_title)
                .setPositiveButton(R.string.delete, (dialog, which, selectedIndices) -> {
                    if (selectedIndices.isEmpty()) {
                        UIUtils.displayShortToast(R.string.no_duplicate_apk_delete_selection);
                        return;
                    }
                    List<ApkDuplicateSelector.Candidate> selected = new ArrayList<>(selectedIndices.size());
                    for (Integer index : selectedIndices) {
                        selected.add(drops.get(index));
                    }
                    confirmDelete(fragment, activity, selected, reloadList);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static void confirmDelete(@NonNull Fragment fragment,
                                      @NonNull FragmentActivity activity,
                                      @NonNull List<ApkDuplicateSelector.Candidate> dropFiles,
                                      @NonNull Runnable reloadList) {
        new MaterialAlertDialogBuilder(fragment.requireContext())
                .setTitle(R.string.find_duplicate_apks)
                .setMessage(R.string.delete_duplicate_apks_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (dialog, which) ->
                        ActionAuthGate.authenticate(activity, R.string.authenticate_to_clear_data,
                                () -> deleteDuplicates(fragment, dropFiles, reloadList)))
                .show();
    }

    private static void deleteDuplicates(@NonNull Fragment fragment,
                                         @NonNull List<ApkDuplicateSelector.Candidate> dropFiles,
                                         @NonNull Runnable reloadList) {
        Context context = fragment.requireContext();
        AlertDialog progressDialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.find_duplicate_apks)
                .setMessage(R.string.loading)
                .setCancelable(false)
                .show();
        ThreadUtils.postOnBackgroundThread(() -> {
            Pair<Integer, Long> result = ApkDuplicateOperations.deleteCandidates(dropFiles);
            ThreadUtils.postOnMainThread(() -> {
                progressDialog.dismiss();
                if (!fragment.isAdded()) {
                    return;
                }
                UIUtils.displayLongToast(fragment.getResources().getQuantityString(R.plurals.duplicate_apks_deleted,
                        result.first, result.first,
                        Formatter.formatShortFileSize(fragment.requireContext(), result.second)));
                reloadList.run();
            });
        });
    }

    private static void showInfo(@NonNull Context context, @StringRes int titleRes, @StringRes int messageRes) {
        new MaterialAlertDialogBuilder(context)
                .setIcon(R.drawable.ic_information_circle)
                .setTitle(titleRes)
                .setMessage(messageRes)
                .setPositiveButton(R.string.ok, null)
                .show();
    }
}
