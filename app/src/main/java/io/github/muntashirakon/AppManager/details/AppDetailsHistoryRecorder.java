// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import android.app.AppOpsManager;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import java.util.ArrayList;
import java.util.List;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.compat.AppOpsManagerCompat;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsAppOpItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsPermissionItem;
import io.github.muntashirakon.AppManager.history.ops.MutationRecorder;
import io.github.muntashirakon.AppManager.history.ops.MutationState;
import io.github.muntashirakon.AppManager.history.ops.OpHistoryManager;
import io.github.muntashirakon.AppManager.history.ops.OperationJournalMetadata;
import io.github.muntashirakon.AppManager.history.ops.SingleAppActionHistoryItem;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.permission.Permission;
import io.github.muntashirakon.AppManager.rules.RuleType;

/**
 * Single-app operation history and pre-mutation rollback image recorder extracted from {@link AppDetailsViewModel}.
 */
final class AppDetailsHistoryRecorder {
    private static final String TAG = AppDetailsHistoryRecorder.class.getSimpleName();

    private AppDetailsHistoryRecorder() {
    }

    @NonNull
    static MutationRecorder newMutationRecorder(@NonNull String action) {
        return MutationRecorder.forSystem(MutationRecorder.newExecutionId(),
                MutationRecorder.singleOperation(action));
    }

    @WorkerThread
    static void recordSingleAppAction(@NonNull Context context,
                                      @Nullable String packageName,
                                      int userId,
                                      @NonNull String action,
                                      @NonNull String operationLabel,
                                      @NonNull String targetLabel,
                                      @Nullable String detail,
                                      boolean success,
                                      @OperationJournalMetadata.Risk int risk,
                                      boolean reversible,
                                      @Nullable Throwable failure,
                                      @Nullable String executionId) {
        if (packageName == null) {
            return;
        }
        try {
            SingleAppActionHistoryItem item = new SingleAppActionHistoryItem(
                    action, operationLabel, packageName, userId, targetLabel, detail);
            OperationJournalMetadata metadata = OperationJournalMetadata.forSingleAppAction(context, item,
                    success, risk, reversible, failure);
            OpHistoryManager.addHistoryItem(OpHistoryManager.HISTORY_TYPE_SINGLE_APP_ACTION, item, success,
                    executionId != null ? metadata.withExecutionId(executionId) : metadata);
        } catch (Exception e) {
            Log.e(TAG, "Could not record single-app operation history.", e);
        }
    }

    @WorkerThread
    static void recordPermissionHistory(@NonNull Context context,
                                        @Nullable String packageName,
                                        int userId,
                                        @NonNull AppDetailsPermissionItem permissionItem,
                                        boolean grant,
                                        boolean success,
                                        @Nullable Throwable failure,
                                        @NonNull MutationRecorder recorder) {
        recordSingleAppAction(context, packageName, userId,
                grant ? SingleAppActionHistoryItem.ACTION_PERMISSION_GRANT
                        : SingleAppActionHistoryItem.ACTION_PERMISSION_REVOKE,
                context.getString(grant
                        ? R.string.op_history_single_action_grant_permission
                        : R.string.op_history_single_action_revoke_permission),
                permissionItem.name,
                null,
                success,
                OperationJournalMetadata.RISK_MEDIUM,
                false,
                failure,
                recorder.getExecutionId());
    }

    @WorkerThread
    static void recordAppOpHistory(@NonNull Context context,
                                   @Nullable String packageName,
                                   int userId,
                                   int op,
                                   int mode,
                                   boolean success,
                                   @Nullable Throwable failure,
                                   @NonNull MutationRecorder recorder) {
        String opName = AppOpsManagerCompat.opToName(op);
        recordSingleAppAction(context, packageName, userId,
                SingleAppActionHistoryItem.ACTION_APP_OP_SET,
                context.getString(R.string.op_history_single_action_set_app_op),
                opName,
                AppOpsManagerCompat.modeToName(mode),
                success,
                OperationJournalMetadata.RISK_MEDIUM,
                false,
                failure,
                recorder.getExecutionId());
    }

    @WorkerThread
    static void recordComponentRuleHistory(@NonNull Context context,
                                           @Nullable String packageName,
                                           int userId,
                                           @NonNull String componentName,
                                           @NonNull RuleType type,
                                           @NonNull String componentStatus,
                                           boolean success,
                                           @Nullable Throwable failure) {
        recordSingleAppAction(context, packageName, userId,
                SingleAppActionHistoryItem.ACTION_COMPONENT_RULE,
                context.getString(R.string.op_history_single_action_component_rule),
                componentName,
                type.name() + ":" + componentStatus,
                success,
                OperationJournalMetadata.RISK_MEDIUM,
                true,
                failure,
                null);
    }

    @WorkerThread
    @NonNull
    static List<MutationRecorder.Pending> beginPermissionImages(@NonNull MutationRecorder recorder,
                                                                @Nullable String packageName,
                                                                int userId,
                                                                @NonNull Permission permission,
                                                                boolean grant) {
        List<MutationRecorder.Pending> images = new ArrayList<>(2);
        images.add(recorder.begin(packageName, userId, MutationState.KIND_PERMISSION, permission.getName(),
                grant ? MutationState.GRANTED : MutationState.DENIED));
        if (permission.affectsAppOp()) {
            images.add(recorder.begin(packageName, userId, MutationState.KIND_APP_OP,
                    String.valueOf(permission.getAppOp()),
                    String.valueOf(grant ? AppOpsManager.MODE_ALLOWED : AppOpsManager.MODE_IGNORED)));
        }
        return images;
    }

    @WorkerThread
    @NonNull
    static List<MutationRecorder.Pending> beginAppOpImages(@NonNull MutationRecorder recorder,
                                                           @Nullable String packageName,
                                                           int userId,
                                                           @NonNull AppDetailsAppOpItem appOpItem,
                                                           int mode) {
        List<MutationRecorder.Pending> images = new ArrayList<>(2);
        images.add(recorder.begin(packageName, userId, MutationState.KIND_APP_OP,
                String.valueOf(appOpItem.getOp()), String.valueOf(mode)));
        if (appOpItem.hasModifiablePermission && appOpItem.permission != null) {
            images.add(recorder.begin(packageName, userId, MutationState.KIND_PERMISSION,
                    appOpItem.permission.getName(), AppDetailsAppOpItem.grantsLinkedPermission(mode)
                            ? MutationState.GRANTED : MutationState.DENIED));
        }
        return images;
    }
}
