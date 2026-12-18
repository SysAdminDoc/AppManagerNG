// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static io.github.muntashirakon.AppManager.utils.UIUtils.getSmallerText;
import static io.github.muntashirakon.AppManager.utils.UIUtils.getTitleText;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.format.Formatter;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.FileNotFoundException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.compat.InstallSourceInfoCompat;
import io.github.muntashirakon.AppManager.details.AppDetailsActivity;
import io.github.muntashirakon.AppManager.misc.XposedModuleInfo;
import io.github.muntashirakon.AppManager.types.PackageSizeInfo;
import io.github.muntashirakon.dialog.SearchableItemsDialogBuilder;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;

/**
 * Builders for APK contents, media capture, storage/cache summary rows, and install-source
 * inspection dialogs extracted from {@link AppInfoFragment}.
 */
final class AppInfoSectionsBuilder {
    private AppInfoSectionsBuilder() {
    }

    static void addApkContents(@NonNull Context appContext,
                               @NonNull List<ListItem> listItems,
                               @Nullable AppInfoViewModel.ApkContents contents,
                               @Nullable Integer tvSupport,
                               @NonNull LicenseFilesCallback onShowLicenseFiles) {
        if (contents == null) {
            return;
        }
        synchronized (listItems) {
            listItems.add(ListItem.newGroupStart(appContext.getString(R.string.apk_contents)));
            XposedModuleInfo xposedModule = contents.xposedModule;
            if (xposedModule != null) {
                listItems.add(ListItem.newSelectableRegularItem(appContext.getString(R.string.xposed_module),
                        xposedModule.legacy
                                ? appContext.getString(R.string.xposed_module_legacy_summary, xposedModule.minVersion)
                                : appContext.getString(R.string.xposed_module_modern_summary, xposedModule.minVersion,
                                xposedModule.targetVersion)));
            }
            if (contents.glEsVersion != null) {
                listItems.add(ListItem.newSelectableRegularItem(appContext.getString(R.string.gles_version),
                        contents.glEsVersion));
            }
            if (!contents.splits.isEmpty()) {
                listItems.add(ListItem.newSelectableRegularItem(appContext.getString(R.string.splits),
                        ApkSplits.summarize(appContext, contents.splits)));
            }
            Integer apexStatus = contents.apexStatus;
            if (apexStatus != null && apexStatus != ApexStatus.REGULAR) {
                listItems.add(ListItem.newSelectableRegularItem(appContext.getString(R.string.apex_and_mainline),
                        appContext.getString(ApexStatus.labelRes(apexStatus))));
            }
            LicenseDetector.Result license = contents.license;
            if (license == null || license.files.isEmpty()) {
                listItems.add(ListItem.newSelectableRegularItem(appContext.getString(R.string.license),
                        appContext.getString(R.string.not_declared)));
            } else {
                CharSequence licenses = license.licenses.isEmpty()
                        ? appContext.getString(R.string.license_not_recognized)
                        : TextUtils.join(", ", license.licenses);
                ListItem licenseItem = ListItem.newSelectableRegularItem(appContext.getString(R.string.license),
                        licenses, v -> onShowLicenseFiles.showLicenseFiles(license));
                licenseItem.setActionIcon(io.github.muntashirakon.ui.R.drawable.ic_information);
                licenseItem.setActionContentDescription(R.string.license_files);
                listItems.add(licenseItem);
            }
            if (tvSupport != null) {
                listItems.add(ListItem.newSelectableRegularItem(appContext.getString(R.string.android_tv),
                        appContext.getString(TvSupport.labelRes(tvSupport))));
            }
        }
    }

    interface LicenseFilesCallback {
        void showLicenseFiles(@NonNull LicenseDetector.Result license);
    }

    static void showLicenseFiles(@NonNull Context activityContext, @NonNull LicenseDetector.Result license) {
        List<String> files = new ArrayList<>(license.files.size());
        for (Map.Entry<String, String> file : license.files.entrySet()) {
            files.add(file.getValue() != null ? file.getKey() + " (" + file.getValue() + ")" : file.getKey());
        }
        new MaterialAlertDialogBuilder(activityContext)
                .setTitle(R.string.license_files)
                .setItems(files.toArray(new String[0]), null)
                .setPositiveButton(R.string.close, null)
                .show();
    }

    static void addMediaCapture(@NonNull Context appContext,
                                @NonNull List<ListItem> listItems,
                                @Nullable AppInfoViewModel.MediaCapture capture) {
        synchronized (listItems) {
            listItems.add(ListItem.newGroupStart(appContext.getString(R.string.media_capture)));
            if (capture == null) {
                listItems.add(ListItem.newRegularItem(appContext.getString(R.string.media_capture_screen),
                        appContext.getString(R.string.media_capture_scanning)));
                return;
            }
            int screen;
            if (Boolean.TRUE.equals(capture.secureWindowNow)) {
                screen = R.string.media_capture_screen_blocked_now;
            } else if (!capture.readable) {
                screen = R.string.media_capture_unreadable;
            } else if (MediaCaptureScanner.blocksScreenCapture(capture.flags)) {
                screen = R.string.media_capture_screen_likely_blocked;
            } else if ((capture.flags & MediaCaptureScanner.FLAG_HIDES_RECENTS) != 0) {
                screen = R.string.media_capture_screen_hides_recents;
            } else {
                screen = R.string.media_capture_screen_no_evidence;
            }
            listItems.add(ListItem.newSelectableRegularItem(appContext.getString(R.string.media_capture_screen),
                    appContext.getString(screen)));
            String audio;
            if (!capture.audioSupported) {
                audio = appContext.getString(R.string.media_capture_audio_unsupported);
            } else {
                audio = appContext.getString(capture.audioAllowed ? R.string.media_capture_audio_allowed
                        : R.string.media_capture_audio_blocked);
                if ((capture.flags & MediaCaptureScanner.FLAG_AUDIO_CAPTURE_POLICY) != 0) {
                    audio += "\n" + appContext.getString(R.string.media_capture_audio_policy_in_code);
                }
            }
            listItems.add(ListItem.newSelectableRegularItem(appContext.getString(R.string.media_capture_audio),
                    audio));
            int drm = !capture.readable ? R.string.media_capture_unreadable
                    : (capture.flags & MediaCaptureScanner.FLAG_DRM) != 0 ? R.string.media_capture_drm_found
                    : R.string.media_capture_drm_none;
            listItems.add(ListItem.newSelectableRegularItem(appContext.getString(R.string.media_capture_drm),
                    appContext.getString(drm)));
        }
    }

    @Nullable
    static Path[] getSharedPrefs(@Nullable String sourceDir) {
        if (sourceDir == null) return null;
        try {
            Path sharedPath = Paths.get(sourceDir).findFile("shared_prefs");
            return sharedPath.listFiles();
        } catch (FileNotFoundException e) {
            return null;
        }
    }

    @Nullable
    static Path[] getDatabases(@Nullable String sourceDir) {
        if (sourceDir == null) return null;
        try {
            Path sharedPath = Paths.get(sourceDir).findFile("databases");
            return sharedPath.listFiles((dir, name) -> !(name.endsWith("-journal")
                    || name.endsWith("-wal") || name.endsWith("-shm")));
        } catch (FileNotFoundException e) {
            return null;
        }
    }

    static void addStorageAndCacheItems(@NonNull Context appContext,
                                        @NonNull List<ListItem> listItems,
                                        @NonNull PackageSizeInfo sizeInfo) {
        synchronized (listItems) {
            listItems.add(ListItem.newGroupStart(appContext.getString(R.string.storage_and_cache)));
            listItems.add(ListItem.newInlineItem(appContext.getString(R.string.app_size),
                    Formatter.formatFileSize(appContext, sizeInfo.codeSize)));
            listItems.add(ListItem.newInlineItem(appContext.getString(R.string.data_size),
                    Formatter.formatFileSize(appContext, sizeInfo.dataSize)));
            listItems.add(ListItem.newInlineItem(appContext.getString(R.string.cache_size),
                    Formatter.formatFileSize(appContext, sizeInfo.cacheSize)));
            if (sizeInfo.obbSize != 0) {
                listItems.add(ListItem.newInlineItem(appContext.getString(R.string.obb_size),
                        Formatter.formatFileSize(appContext, sizeInfo.obbSize)));
            }
            if (sizeInfo.mediaSize != 0) {
                listItems.add(ListItem.newInlineItem(appContext.getString(R.string.media_size),
                        Formatter.formatFileSize(appContext, sizeInfo.mediaSize)));
            }
            listItems.add(ListItem.newInlineItem(appContext.getString(R.string.total_size),
                    Formatter.formatFileSize(appContext, sizeInfo.getTotalSize())));
        }
    }

    static void displayInstallerDialog(@NonNull Context context,
                                       @NonNull InstallSourceInfoCompat installSource,
                                       int userId) {
        List<CharSequence> installerInfoList = new ArrayList<>(4);
        List<String> packageNames = new ArrayList<>(4);
        if (installSource.getInstallingPackageLabel() != null) {
            CharSequence info = new SpannableStringBuilder(getSmallerText(context.getString(R.string.installer)))
                    .append("\n")
                    .append(getTitleText(context, installSource.getInstallingPackageLabel()))
                    .append("\n")
                    .append(installSource.getInstallingPackageName());
            installerInfoList.add(info);
            packageNames.add(installSource.getInstallingPackageName());
        }
        if (installSource.getInitiatingPackageLabel() != null) {
            SpannableStringBuilder info = new SpannableStringBuilder(getSmallerText(context.getString(R.string.actual_installer)))
                    .append("\n")
                    .append(getTitleText(context, installSource.getInitiatingPackageLabel()))
                    .append("\n")
                    .append(installSource.getInitiatingPackageName());
            String certDigest = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? AppInfoPackageActions.computeInitiatingCertSha256(installSource) : null;
            if (certDigest != null) {
                info.append("\n")
                        .append(getSmallerText(context.getString(R.string.install_source_initiator_cert_sha256,
                                certDigest)));
            }
            installerInfoList.add(info);
            packageNames.add(installSource.getInitiatingPackageName());
        }
        if (installSource.getUpdateOwnerPackageLabel() != null) {
            CharSequence info = new SpannableStringBuilder(getSmallerText(context.getString(R.string.update_owner)))
                    .append("\n")
                    .append(getTitleText(context, installSource.getUpdateOwnerPackageLabel()))
                    .append("\n")
                    .append(installSource.getUpdateOwnerPackageName());
            installerInfoList.add(info);
            packageNames.add(installSource.getUpdateOwnerPackageName());
        }
        if (installSource.getOriginatingPackageLabel() != null) {
            CharSequence info = new SpannableStringBuilder(getSmallerText(context.getString(R.string.apk_source)))
                    .append("\n")
                    .append(getTitleText(context, installSource.getOriginatingPackageLabel()))
                    .append("\n")
                    .append(installSource.getOriginatingPackageName());
            installerInfoList.add(info);
            packageNames.add(installSource.getOriginatingPackageName());
        }
        new SearchableItemsDialogBuilder<>(context, installerInfoList)
                .setTitle(R.string.installer)
                .setOnItemClickListener((dialog, which, item) -> {
                    String packageName = packageNames.get(which);
                    Intent intent = AppDetailsActivity.getIntent(context, packageName, userId);
                    context.startActivity(intent);
                })
                .setNegativeButton(R.string.close, null)
                .show();
    }
}
