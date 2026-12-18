// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static io.github.muntashirakon.AppManager.utils.UIUtils.displayLongToast;
import static io.github.muntashirakon.AppManager.utils.UIUtils.displayShortToast;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.util.List;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.details.profile.AppProfileCapture;
import io.github.muntashirakon.AppManager.details.profile.CpuProfileCommandBuilder;
import io.github.muntashirakon.AppManager.details.profile.PerfettoCommandBuilder;
import io.github.muntashirakon.AppManager.details.profile.PerfettoConfigInspector;
import io.github.muntashirakon.AppManager.details.profile.PerfettoTraceConfigBuilder;
import io.github.muntashirakon.AppManager.details.profile.ProfileCaptureOptionCatalog;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.dialog.ScrollableDialogBuilder;
import io.github.muntashirakon.dialog.TextInputDropdownDialogBuilder;

/**
 * Diagnostics, Perfetto trace, and CPU profiling dialogs extracted from {@link AppInfoFragment}.
 */
final class AppInfoDiagnosticsDialogs {
    interface ProgressCallback {
        void setProgressVisible(boolean visible);
    }

    private AppInfoDiagnosticsDialogs() {
    }

    static void showMemorySnapshot(@NonNull Fragment fragment,
                                   @NonNull FragmentActivity activity,
                                   @NonNull String packageName,
                                   @NonNull ProgressCallback progress) {
        if (!SelfPermissions.isSystemOrRootOrShell()) {
            new MaterialAlertDialogBuilder(activity)
                    .setIcon(R.drawable.ic_information_circle)
                    .setTitle(R.string.root_or_adb_required)
                    .setMessage(R.string.memory_snapshot_permission_required)
                    .setPositiveButton(R.string.ok, null)
                    .show();
            return;
        }
        loadAndShowMemorySnapshot(fragment, activity, packageName, progress);
    }

    private static void loadAndShowMemorySnapshot(@NonNull Fragment fragment,
                                                  @NonNull FragmentActivity activity,
                                                  @NonNull String packageName,
                                                  @NonNull ProgressCallback progress) {
        progress.setProgressVisible(true);
        ThreadUtils.postOnBackgroundThread(() -> {
            MemorySnapshotComposer.AppMemorySnapshot snapshot = AppMemorySnapshotLoader.load(packageName);
            ThreadUtils.postOnMainThread(() -> {
                if (!fragment.isAdded()) {
                    return;
                }
                progress.setProgressVisible(false);
                showMemorySnapshotDialog(fragment, activity, packageName, snapshot, progress);
            });
        });
    }

    private static void showMemorySnapshotDialog(@NonNull Fragment fragment,
                                                 @NonNull FragmentActivity activity,
                                                 @NonNull String packageName,
                                                 @NonNull MemorySnapshotComposer.AppMemorySnapshot snapshot,
                                                 @NonNull ProgressCallback progress) {
        new ScrollableDialogBuilder(activity)
                .setTitle(R.string.action_memory_snapshot)
                .setMessage(AppMemorySnapshotLoader.format(activity, snapshot))
                .enableAnchors()
                .setNeutralButton(R.string.refresh, (dialog, which, isChecked) ->
                        loadAndShowMemorySnapshot(fragment, activity, packageName, progress))
                .setNegativeButton(R.string.close, null)
                .show();
    }

    static void showPerfettoTraceCapture(@NonNull Fragment fragment,
                                         @NonNull FragmentActivity activity,
                                         @NonNull String packageName,
                                         @NonNull ProgressCallback progress) {
        if (!SelfPermissions.isSystemOrRootOrShell()) {
            new MaterialAlertDialogBuilder(activity)
                    .setIcon(R.drawable.ic_information_circle)
                    .setTitle(R.string.root_or_adb_required)
                    .setMessage(R.string.profile_capture_permission_required)
                    .setPositiveButton(R.string.ok, null)
                    .setNeutralButton(R.string.open_developer_options, (d, w) -> {
                        try {
                            fragment.startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        } catch (Exception th) {
                            UIUtils.displayShortToast(activity.getString(R.string.error_with_details, th.getLocalizedMessage()));
                        }
                    })
                    .show();
            return;
        }
        showPerfettoTraceOptions(fragment, activity, packageName, progress);
    }

    private static void showPerfettoTraceOptions(@NonNull Fragment fragment,
                                                 @NonNull FragmentActivity activity,
                                                 @NonNull String packageName,
                                                 @NonNull ProgressCallback progress) {
        List<String> durationLabels = ProfileCaptureOptionCatalog.durationLabels();
        new TextInputDropdownDialogBuilder(activity, R.string.profile_capture_duration)
                .setTitle(R.string.action_export_trace)
                .setDropdownItems(durationLabels,
                        ProfileCaptureOptionCatalog.indexOfDuration(
                                (int) (PerfettoTraceConfigBuilder.DEFAULT_DURATION_MS / 1000L)),
                        false)
                .setHelperText(R.string.profile_capture_duration_helper)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.action_continue, (dialog, which, inputText, isChecked) -> {
                    int durationSeconds = ProfileCaptureOptionCatalog.durationFromLabel(inputText,
                            (int) (PerfettoTraceConfigBuilder.DEFAULT_DURATION_MS / 1000L));
                    confirmPerfettoTraceCapture(fragment, activity, packageName, durationSeconds * 1000L, progress);
                })
                .show();
    }

    private static void confirmPerfettoTraceCapture(@NonNull Fragment fragment,
                                                    @NonNull FragmentActivity activity,
                                                    @NonNull String packageName,
                                                    long durationMillis,
                                                    @NonNull ProgressCallback progress) {
        String configPreview = PerfettoConfigInspector.oneLineSummary(PerfettoConfigInspector.inspect(
                PerfettoTraceConfigBuilder.buildTextProto(packageName, durationMillis)));
        String durationLabel = ProfileCaptureOptionCatalog.formatDurationSeconds((int) (durationMillis / 1000L));
        CharSequence confirmMessage = activity.getString(R.string.perfetto_trace_confirm_with_duration, durationLabel)
                + "\n\n" + activity.getString(R.string.perfetto_trace_preview, configPreview);
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.action_export_trace)
                .setMessage(confirmMessage)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.action_continue, (d, w) -> {
                    String outputPath = profileOutputPath(packageName, ".perfetto-trace");
                    progress.setProgressVisible(true);
                    displayShortToast(R.string.profile_capturing);
                    ThreadUtils.postOnBackgroundThread(() -> {
                        AppProfileCapture.Result result = AppProfileCapture.capturePerfettoTrace(
                                packageName, durationMillis, outputPath);
                        ThreadUtils.postOnMainThread(() -> {
                            if (!fragment.isAdded()) {
                                return;
                            }
                            progress.setProgressVisible(false);
                            if (result.success) {
                                new MaterialAlertDialogBuilder(activity)
                                        .setTitle(R.string.profile_capture_result_title)
                                        .setMessage(activity.getString(R.string.perfetto_trace_saved, result.outputPath))
                                        .setNegativeButton(R.string.close, null)
                                        .setPositiveButton(R.string.open_perfetto_ui, (d2, w2) -> openUrl(
                                                fragment, activity, PerfettoCommandBuilder.perfettoUiUrl()))
                                        .show();
                            } else {
                                displayLongToast(activity.getString(R.string.profile_capture_failed,
                                        result.error != null ? result.error : "?"));
                            }
                        });
                    });
                })
                .show();
    }

    static void showCpuProfileCapture(@NonNull Fragment fragment,
                                      @NonNull FragmentActivity activity,
                                      @NonNull String packageName,
                                      @NonNull ProgressCallback progress) {
        if (!SelfPermissions.isSystemOrRootOrShell()) {
            new MaterialAlertDialogBuilder(activity)
                    .setIcon(R.drawable.ic_information_circle)
                    .setTitle(R.string.root_or_adb_required)
                    .setMessage(R.string.profile_capture_permission_required)
                    .setPositiveButton(R.string.ok, null)
                    .show();
            return;
        }
        showCpuProfileOptions(fragment, activity, packageName, progress);
    }

    private static void showCpuProfileOptions(@NonNull Fragment fragment,
                                              @NonNull FragmentActivity activity,
                                              @NonNull String packageName,
                                              @NonNull ProgressCallback progress) {
        List<String> durationLabels = ProfileCaptureOptionCatalog.durationLabels();
        List<String> events = ProfileCaptureOptionCatalog.cpuEventsForDevice(Build.VERSION.SDK_INT, Build.SUPPORTED_ABIS);
        String defaultEvent = ProfileCaptureOptionCatalog.eventFromLabel(CpuProfileCommandBuilder.DEFAULT_EVENT, events);
        int defaultEventIndex = Math.max(0, events.indexOf(defaultEvent));
        TextInputDropdownDialogBuilder builder = new TextInputDropdownDialogBuilder(
                activity, R.string.profile_capture_duration);
        builder.setTitle(R.string.action_record_cpu_profile)
                .setDropdownItems(durationLabels,
                        ProfileCaptureOptionCatalog.indexOfDuration(CpuProfileCommandBuilder.DEFAULT_DURATION_SECONDS),
                        false)
                .setHelperText(R.string.profile_capture_duration_helper)
                .setAuxiliaryInput(activity.getString(R.string.profile_capture_event),
                        activity.getString(R.string.cpu_profile_event_helper),
                        events.get(defaultEventIndex),
                        events,
                        false)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.action_continue, (dialog, which, inputText, isChecked) -> {
                    int durationSeconds = ProfileCaptureOptionCatalog.durationFromLabel(inputText,
                            CpuProfileCommandBuilder.DEFAULT_DURATION_SECONDS);
                    String event = ProfileCaptureOptionCatalog.eventFromLabel(builder.getAuxiliaryInput(), events);
                    confirmCpuProfileCapture(fragment, activity, packageName, durationSeconds, event, progress);
                })
                .show();
    }

    private static void confirmCpuProfileCapture(@NonNull Fragment fragment,
                                                 @NonNull FragmentActivity activity,
                                                 @NonNull String packageName,
                                                 int durationSeconds,
                                                 @NonNull String event,
                                                 @NonNull ProgressCallback progress) {
        String durationLabel = ProfileCaptureOptionCatalog.formatDurationSeconds(durationSeconds);
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.action_record_cpu_profile)
                .setMessage(activity.getString(R.string.cpu_profile_confirm_with_options, durationLabel, event))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.action_continue, (d, w) -> {
                    String outputPath = profileOutputPath(packageName, ".perf.data");
                    progress.setProgressVisible(true);
                    displayShortToast(R.string.profile_capturing);
                    ThreadUtils.postOnBackgroundThread(() -> {
                        AppProfileCapture.Result result = AppProfileCapture.captureCpuProfile(
                                packageName, durationSeconds, event, outputPath);
                        ThreadUtils.postOnMainThread(() -> {
                            if (!fragment.isAdded()) {
                                return;
                            }
                            progress.setProgressVisible(false);
                            if (result.success) {
                                new MaterialAlertDialogBuilder(activity)
                                        .setTitle(R.string.profile_capture_result_title)
                                        .setMessage(activity.getString(R.string.cpu_profile_saved, result.outputPath))
                                        .setPositiveButton(R.string.close, null)
                                        .show();
                            } else {
                                displayLongToast(activity.getString(R.string.profile_capture_failed,
                                        result.error != null ? result.error : "?"));
                            }
                        });
                    });
                })
                .show();
    }

    @NonNull
    private static String profileOutputPath(@NonNull String packageName, @NonNull String extension) {
        File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        return new File(downloads, packageName + "-" + System.currentTimeMillis() + extension).getAbsolutePath();
    }

    private static void openUrl(@NonNull Fragment fragment, @NonNull FragmentActivity activity, @NonNull String url) {
        try {
            fragment.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception th) {
            UIUtils.displayShortToast(activity.getString(R.string.error_with_details, th.getLocalizedMessage()));
        }
    }
}
