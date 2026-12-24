// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import android.content.Context;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.annotation.WorkerThread;

import java.security.MessageDigest;
import java.util.Locale;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.compat.InstallSourceInfoCompat;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.debloat.RootlessDebloat;
import io.github.muntashirakon.AppManager.history.ops.MutationRecorder;
import io.github.muntashirakon.AppManager.history.ops.MutationState;
import io.github.muntashirakon.AppManager.history.ops.OpHistoryManager;
import io.github.muntashirakon.AppManager.history.ops.OperationJournalMetadata;
import io.github.muntashirakon.AppManager.history.ops.SingleAppActionHistoryItem;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.utils.FreezeUtils;

/**
 * Pure worker-thread package mutation and certificate-fingerprint helpers extracted from
 * {@link AppInfoFragment} to decouple domain operations and audit journaling from UI state.
 */
final class AppInfoPackageActions {
    private static final String TAG = AppInfoPackageActions.class.getSimpleName();

    private AppInfoPackageActions() {
    }

    @WorkerThread
    static boolean freeze(@NonNull Context context,
                          @NonNull String packageName,
                          int userId,
                          @FreezeUtils.FreezeMethod int freezeType,
                          boolean remember) {
        MutationRecorder recorder = MutationRecorder.forSystem(MutationRecorder.newExecutionId(),
                MutationRecorder.singleOperation(SingleAppActionHistoryItem.ACTION_FREEZE));
        MutationRecorder.Pending image = recorder.begin(packageName, userId, MutationState.KIND_FREEZE, "",
                MutationState.requestedFreezeValue(freezeType));
        try {
            if (remember) {
                FreezeUtils.storeFreezeMethod(packageName, freezeType);
            } else {
                FreezeUtils.deleteFreezeMethod(packageName);
            }
            int appliedMethod = RootlessDebloat.freezeWithDisableToSuspendFallback(
                    packageName, userId, freezeType);
            image.setRequestedValue(MutationState.requestedFreezeValue(appliedMethod));
            image.finish(true);
            recordFreezeHistory(context, packageName, userId, true, true, null, recorder.getExecutionId());
            return true;
        } catch (Exception th) {
            Log.e(TAG, th);
            image.finish(false);
            recordFreezeHistory(context, packageName, userId, true, false, th, recorder.getExecutionId());
            return false;
        }
    }

    @WorkerThread
    static boolean unfreeze(@NonNull Context context, @NonNull String packageName, int userId) {
        MutationRecorder recorder = MutationRecorder.forSystem(MutationRecorder.newExecutionId(),
                MutationRecorder.singleOperation(SingleAppActionHistoryItem.ACTION_UNFREEZE));
        MutationRecorder.Pending image = recorder.begin(packageName, userId, MutationState.KIND_FREEZE, "",
                MutationState.UNFROZEN);
        try {
            boolean fullyUnfrozen = FreezeUtils.unfreezeRespectingExternalPause(packageName, userId);
            if (!fullyUnfrozen) {
                image.finish(false);
                recordFreezeHistory(context, packageName, userId, false, false, null, recorder.getExecutionId());
                return false;
            }
            image.finish(true);
            recordFreezeHistory(context, packageName, userId, false, true, null, recorder.getExecutionId());
            return true;
        } catch (Exception th) {
            Log.e(TAG, th);
            image.finish(false);
            recordFreezeHistory(context, packageName, userId, false, false, th, recorder.getExecutionId());
            return false;
        }
    }

    @WorkerThread
    static boolean liftExternalSuspension(@NonNull Context context, @NonNull String packageName, int userId) {
        MutationRecorder recorder = MutationRecorder.forSystem(MutationRecorder.newExecutionId(),
                MutationRecorder.singleOperation(SingleAppActionHistoryItem.ACTION_UNFREEZE));
        MutationRecorder.Pending image = recorder.begin(packageName, userId, MutationState.KIND_FREEZE, "",
                MutationState.UNFROZEN);
        try {
            FreezeUtils.liftExternalSuspension(packageName, userId);
            image.finish(true);
            recordFreezeHistory(context, packageName, userId, false, true, null, recorder.getExecutionId());
            return true;
        } catch (Exception th) {
            Log.e(TAG, th);
            image.finish(false);
            recordFreezeHistory(context, packageName, userId, false, false, th, recorder.getExecutionId());
            return false;
        }
    }

    @WorkerThread
    static boolean hide(@NonNull String packageName, int userId, boolean hide) {
        try {
            PackageManagerCompat.hidePackage(packageName, userId, hide);
            return true;
        } catch (Throwable th) {
            // Throwable, as before the move: a ROM without the hidden API throws a LinkageError,
            // which must end in "failed to hide", not a crash on the worker thread.
            Log.e(TAG, th);
            return false;
        }
    }

    @WorkerThread
    private static void recordFreezeHistory(@NonNull Context context,
                                            @NonNull String packageName,
                                            int userId,
                                            boolean freeze,
                                            boolean success,
                                            @Nullable Throwable failure,
                                            @NonNull String executionId) {
        try {
            String operationLabel = context.getString(freeze ? R.string.freeze : R.string.unfreeze);
            SingleAppActionHistoryItem item = new SingleAppActionHistoryItem(
                    freeze ? SingleAppActionHistoryItem.ACTION_FREEZE : SingleAppActionHistoryItem.ACTION_UNFREEZE,
                    operationLabel,
                    packageName,
                    userId,
                    operationLabel,
                    null);
            OpHistoryManager.addHistoryItem(OpHistoryManager.HISTORY_TYPE_SINGLE_APP_ACTION, item, success,
                    OperationJournalMetadata.forSingleAppAction(context, item, success,
                            OperationJournalMetadata.RISK_MEDIUM, true, failure).withExecutionId(executionId));
        } catch (Exception th) {
            Log.e(TAG, "Could not record single-app operation history.", th);
        }
    }

    /**
     * Compute a colon-separated SHA-256 hex digest of the initiating installer's first signing
     * certificate, when available, to detect spoofed installer labels.
     */
    @Nullable
    @RequiresApi(Build.VERSION_CODES.P)
    static String computeInitiatingCertSha256(@NonNull InstallSourceInfoCompat installSource) {
        SigningInfo signingInfo = installSource.getInitiatingPackageSigningInfo();
        if (signingInfo == null) return null;
        try {
            Signature[] sigs = signingInfo.hasMultipleSigners()
                    ? signingInfo.getApkContentsSigners()
                    : signingInfo.getSigningCertificateHistory();
            if (sigs == null || sigs.length == 0) return null;
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(sigs[0].toByteArray());
            StringBuilder sb = new StringBuilder(digest.length * 3);
            for (int i = 0; i < digest.length; ++i) {
                if (i > 0) sb.append(':');
                int v = digest[i] & 0xff;
                sb.append(Character.forDigit(v >>> 4, 16));
                sb.append(Character.forDigit(v & 0x0f, 16));
            }
            return sb.toString().toUpperCase(Locale.ROOT);
        } catch (Exception t) {
            return null;
        }
    }
}
