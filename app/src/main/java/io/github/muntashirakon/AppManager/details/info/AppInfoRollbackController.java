// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import android.content.Context;
import android.view.View;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.batchops.BatchOpsService;
import io.github.muntashirakon.AppManager.compat.AppOpsManagerCompat;
import io.github.muntashirakon.AppManager.details.AppDetailsViewModel;
import io.github.muntashirakon.AppManager.history.ops.MutationState;
import io.github.muntashirakon.AppManager.history.ops.PerAppRollbackManager;
import io.github.muntashirakon.AppManager.utils.PackageUtils;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.dialog.DialogTitleBuilder;
import io.github.muntashirakon.dialog.SearchableMultiChoiceDialogBuilder;

/**
 * Per-app rollback dry-run preview and execution controller extracted from {@link AppInfoFragment}.
 */
final class AppInfoRollbackController {
    interface ProgressCallback {
        void setProgressVisible(boolean visible);
    }

    private AppInfoRollbackController() {
    }

    static void showConfirmation(@NonNull Fragment fragment,
                                 @NonNull String packageName,
                                 int userId,
                                 @NonNull CharSequence label,
                                 @Nullable AppDetailsViewModel mainModel,
                                 @NonNull ProgressCallback progress) {
        progress.setProgressVisible(true);
        ThreadUtils.postOnBackgroundThread(() -> {
            PerAppRollbackManager.RollbackPlan plan = PerAppRollbackManager.buildPlan(packageName, userId);
            ThreadUtils.postOnMainThread(() -> {
                if (!fragment.isAdded()) {
                    return;
                }
                progress.setProgressVisible(false);
                if (!plan.hasRunnableActions() && plan.getChangedElsewhere().isEmpty()) {
                    UIUtils.displayLongToast(R.string.per_app_rollback_none);
                    return;
                }
                showPreview(fragment, plan, label, mainModel);
            });
        });
    }

    private static void showPreview(@NonNull Fragment fragment,
                                    @NonNull PerAppRollbackManager.RollbackPlan plan,
                                    @NonNull CharSequence label,
                                    @Nullable AppDetailsViewModel mainModel) {
        Context context = fragment.requireContext();
        List<PerAppRollbackManager.Step> steps = plan.getSteps();
        List<PerAppRollbackManager.Step> changedElsewhere = plan.getChangedElsewhere();
        List<Integer> rows = new ArrayList<>(steps.size() + changedElsewhere.size());
        List<CharSequence> rowLabels = new ArrayList<>(steps.size() + changedElsewhere.size());
        List<Integer> runnableRows = new ArrayList<>(steps.size());
        List<Integer> disabledRows = new ArrayList<>(changedElsewhere.size());
        for (int i = 0; i < steps.size(); ++i) {
            rows.add(i);
            runnableRows.add(i);
            rowLabels.add(stepLabel(context, steps.get(i)));
        }
        for (int i = 0; i < changedElsewhere.size(); ++i) {
            PerAppRollbackManager.Step step = changedElsewhere.get(i);
            int row = steps.size() + i;
            rows.add(row);
            disabledRows.add(row);
            rowLabels.add(context.getString(R.string.per_app_rollback_changed_elsewhere,
                    targetLabel(context, step), valueLabel(context, step, step.getRecordedValue()),
                    valueLabel(context, step, step.getCurrentValue())));
        }
        View title = new DialogTitleBuilder(context)
                .setTitle(R.string.per_app_rollback_confirm_title)
                .setSubtitle(buildMessage(context, plan, label))
                .build();
        new SearchableMultiChoiceDialogBuilder<>(context, rows, rowLabels)
                .setTitle(title)
                .addSelections(runnableRows)
                .addDisabledItems(disabledRows)
                .showSelectAll(false)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.per_app_rollback, (dialog, which, selectedItems) -> {
                    boolean[] keep = new boolean[steps.size()];
                    for (int row : selectedItems) {
                        if (row < keep.length) {
                            keep[row] = true;
                        }
                    }
                    startRollback(fragment, plan, keep, mainModel);
                })
                .show();
    }

    @NonNull
    private static CharSequence stepLabel(@NonNull Context context, @NonNull PerAppRollbackManager.Step step) {
        CharSequence operation = BatchOpsService.getDesiredOpTitle(context, step.getQueueItem().getOp());
        if (!step.isImageStep()) {
            return operation;
        }
        return context.getString(R.string.per_app_rollback_image_step, operation, targetLabel(context, step),
                valueLabel(context, step, step.getRestoreValue()));
    }

    @NonNull
    private static CharSequence targetLabel(@NonNull Context context, @NonNull PerAppRollbackManager.Step step) {
        String kind = Objects.requireNonNull(step.getKind());
        String target = Objects.requireNonNull(step.getTarget());
        switch (kind) {
            case MutationState.KIND_FREEZE:
                return context.getString(R.string.os_revert_operation_freeze);
            case MutationState.KIND_NET_POLICY:
                return context.getString(R.string.per_app_rollback_target_net_policy);
            case MutationState.KIND_APP_OP:
                try {
                    return AppOpsManagerCompat.opToName(Integer.parseInt(target));
                } catch (NumberFormatException e) {
                    return target;
                }
            default:
                return target;
        }
    }

    @NonNull
    private static CharSequence valueLabel(@NonNull Context context,
                                           @NonNull PerAppRollbackManager.Step step,
                                           @Nullable String value) {
        if (value == null) {
            return "";
        }
        if (MutationState.KIND_APP_OP.equals(step.getKind())) {
            try {
                return PackageUtils.getAppOpModeLabel(context, Integer.parseInt(value));
            } catch (NumberFormatException e) {
                return value;
            }
        }
        return value;
    }

    @NonNull
    private static String buildMessage(@NonNull Context context,
                                       @NonNull PerAppRollbackManager.RollbackPlan plan,
                                       @NonNull CharSequence label) {
        String inverseCount = context.getResources().getQuantityString(
                R.plurals.per_app_rollback_inverse_count,
                plan.getRunnableCount(),
                plan.getRunnableCount());
        StringBuilder suffix = new StringBuilder();
        if (plan.getManualReviewCount() > 0) {
            String manualCount = context.getResources().getQuantityString(
                    R.plurals.per_app_rollback_manual_count,
                    plan.getManualReviewCount(),
                    plan.getManualReviewCount());
            suffix.append(context.getString(R.string.per_app_rollback_manual_suffix, manualCount));
        }
        int changedElsewhere = plan.getChangedElsewhere().size();
        if (changedElsewhere > 0) {
            suffix.append("\n\n").append(context.getResources().getQuantityString(
                    R.plurals.per_app_rollback_changed_elsewhere_count, changedElsewhere, changedElsewhere));
        }
        return context.getString(R.string.per_app_rollback_confirm_message, inverseCount, label, suffix.toString());
    }

    private static void startRollback(@NonNull Fragment fragment,
                                      @NonNull PerAppRollbackManager.RollbackPlan plan,
                                      @NonNull boolean[] keep,
                                      @Nullable AppDetailsViewModel mainModel) {
        Context appContext = fragment.requireContext().getApplicationContext();
        ThreadUtils.postOnBackgroundThread(() -> {
            int queuedCount = PerAppRollbackManager.start(appContext, plan, keep);
            ThreadUtils.postOnMainThread(() -> onRollbackQueued(fragment, queuedCount, mainModel));
        });
    }

    @MainThread
    private static void onRollbackQueued(@NonNull Fragment fragment,
                                         int queuedCount,
                                         @Nullable AppDetailsViewModel mainModel) {
        if (queuedCount == 0) {
            UIUtils.displayLongToast(R.string.per_app_rollback_none);
            return;
        }
        if (!fragment.isAdded()) {
            return;
        }
        String queued = fragment.getResources().getQuantityString(
                R.plurals.per_app_rollback_inverse_count,
                queuedCount,
                queuedCount);
        UIUtils.displayShortToast(fragment.getString(R.string.per_app_rollback_queued, queued));
        if (mainModel != null) {
            mainModel.getTagsAlteredLiveData().setValue(true);
        }
    }
}
