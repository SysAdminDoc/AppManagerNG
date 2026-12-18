// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.batchops;

import android.content.pm.IPackageManager;
import android.os.Build;
import android.os.RemoteException;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import io.github.muntashirakon.AppManager.BuildConfig;
import io.github.muntashirakon.AppManager.apk.dexopt.DexOptOptions;
import io.github.muntashirakon.AppManager.apk.dexopt.DexOptimizer;
import io.github.muntashirakon.AppManager.batchops.BatchOpsManager.BatchOpsInfo;
import io.github.muntashirakon.AppManager.batchops.struct.BatchDexOptOptions;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.types.UserPackagePair;

/**
 * Batch dexopt executor and root-only option warning formatter extracted from {@link BatchOpsManager}.
 */
final class BatchDexOptExecutor {
    private BatchDexOptExecutor() {
    }

    @RequiresApi(Build.VERSION_CODES.N)
    @NonNull
    static BatchOpsManager.Result execute(@NonNull BatchOpsManager manager, @NonNull BatchOpsInfo info) {
        List<UserPackagePair> failedPackages = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        IPackageManager pm = PackageManagerCompat.getPackageManager();
        DexOptOptions rawOptions = ((BatchDexOptOptions) Objects.requireNonNull(info.options)).getDexOptOptions();
        DexOptOptions.SanitizationResult sanitizationResult = rawOptions.sanitizeForExecution(
                SelfPermissions.isSystemOrRoot());
        DexOptOptions options = sanitizationResult.options;
        if (sanitizationResult.hasSkippedRootOnlyOptions()) {
            manager.log("====> op=DEXOPT, skipped-root-only-options="
                    + sanitizationResult.getSkippedRootOnlyOptionsSummary());
        }
        if (info.size() > 0) {
            Set<String> packages = new HashSet<>(info.size());
            packages.addAll(info.packages);
            options.packages = packages.toArray(new String[0]);
        } else if (options.packages == null) {
            try {
                options.packages = pm.getAllPackages().toArray(new String[0]);
            } catch (RemoteException e) {
                manager.log("====> op=DEXOPT", e);
                return new BatchOpsManager.Result(failedPackages, false);
            }
        }
        manager.fixProgress(options.packages.length);
        float lastProgress = manager.getLastProgress();
        int i = 0;
        for (String packageName : options.packages) {
            manager.updateProgress(lastProgress, ++i);
            UserPackagePair pair = new UserPackagePair(packageName, 0);
            if (packageName.equals(BuildConfig.APPLICATION_ID)) {
                manager.recordTargetFinished(pair, false);
                continue;
            }
            String skippedRootOnlyWarning = getRootOnlySkipWarning(packageName, sanitizationResult);
            if (skippedRootOnlyWarning != null) {
                manager.log("====> op=DEXOPT, pkg=" + packageName + ", skipped-root-only-options="
                        + sanitizationResult.getSkippedRootOnlyOptionsSummary());
                warnings.add(skippedRootOnlyWarning);
            }
            boolean failed = false;
            DexOptimizer dexOptimizer = new DexOptimizer(pm, packageName);
            if (options.compilerFiler != null) {
                boolean result = true;
                if (options.clearProfileData) {
                    result &= dexOptimizer.clearApplicationProfileData();
                }
                result &= dexOptimizer.performDexOptMode(options.checkProfiles, options.compilerFiler,
                        options.forceCompilation, options.bootComplete, null);
                if (!result) {
                    manager.log("====> op=DEXOPT, pkg=" + packageName + ", failed=dexopt-mode",
                            dexOptimizer.getLastError());
                    failed = true;
                    failedPackages.add(pair);
                    manager.recordTargetFinished(pair, true);
                    continue;
                }
            }
            if (options.compileLayouts && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                boolean result = true;
                if (options.clearProfileData) {
                    result &= dexOptimizer.clearApplicationProfileData();
                }
                result &= dexOptimizer.compileLayouts();
                if (!result) {
                    manager.log("====> op=DEXOPT, pkg=" + packageName + ", failed=compile-layouts",
                            dexOptimizer.getLastError());
                    failed = true;
                    failedPackages.add(pair);
                    manager.recordTargetFinished(pair, true);
                    continue;
                }
            }
            if (options.forceDexOpt) {
                if (!dexOptimizer.forceDexOpt()) {
                    manager.log("====> op=DEXOPT, pkg=" + packageName + ", failed=force-dexopt",
                            dexOptimizer.getLastError());
                    failed = true;
                    failedPackages.add(pair);
                }
            }
            manager.recordTargetFinished(pair, failed);
        }
        BatchOpsManager.Result result = new BatchOpsManager.Result(failedPackages);
        result.addWarnings(warnings);
        return result;
    }

    @Nullable
    static String getRootOnlySkipWarning(@NonNull String packageName,
                                         @NonNull DexOptOptions.SanitizationResult sanitizationResult) {
        if (!sanitizationResult.hasSkippedRootOnlyOptions()) {
            return null;
        }
        List<String> optionLabels = new ArrayList<>(sanitizationResult.skippedRootOnlyOptions.size());
        for (String option : sanitizationResult.skippedRootOnlyOptions) {
            optionLabels.add(getRootOnlyOptionLabel(option));
        }
        return packageName + ": skipped " + String.join(", ", optionLabels)
                + " because this dexopt mode requires root/system privileges.";
    }

    @NonNull
    private static String getRootOnlyOptionLabel(@NonNull String option) {
        switch (option) {
            case DexOptOptions.ROOT_ONLY_CLEAR_PROFILE_DATA:
                return "clear profile data";
            case DexOptOptions.ROOT_ONLY_FORCE_DEX_OPT:
                return "force dexopt";
            default:
                return option;
        }
    }
}
