// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.debloat;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.os.RemoteException;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.util.ArrayList;
import java.util.Locale;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat;
import io.github.muntashirakon.AppManager.compat.ApplicationInfoCompat;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.ipc.LocalServices;
import io.github.muntashirakon.AppManager.runner.Runner;
import io.github.muntashirakon.AppManager.settings.Ops;
import io.github.muntashirakon.AppManager.types.UserPackagePair;
import io.github.muntashirakon.AppManager.users.Users;
import io.github.muntashirakon.AppManager.utils.BroadcastUtils;
import io.github.muntashirakon.AppManager.utils.ContextUtils;
import io.github.muntashirakon.AppManager.utils.FreezeUtils;

public final class RootlessDebloat {
    /** Android 17 (API 37) refuses shell {@code pm uninstall --user} on system apps. */
    public static final int ANDROID_17_API_LEVEL = 37;

    public static final class UninstallOutcome {
        public final boolean success;
        public final boolean refusedByPlatform;
        @NonNull
        public final String output;

        public UninstallOutcome(boolean success, boolean refusedByPlatform, @NonNull String output) {
            this.success = success;
            this.refusedByPlatform = refusedByPlatform;
            this.output = output;
        }
    }

    @VisibleForTesting
    public interface ShellCommandExecutor {
        @NonNull
        Runner.Result run(@NonNull String[] command);
    }

    @VisibleForTesting
    public interface SystemAppChecker {
        boolean isSystemApp(@NonNull String packageName, int userId);
    }

    @VisibleForTesting
    public interface FreezeApplier {
        void freeze(@NonNull String packageName, int userId, @FreezeUtils.FreezeMethod int method)
                throws RemoteException;
    }

    private static final ShellCommandExecutor DEFAULT_EXECUTOR = Runner::runCommand;
    private static final SystemAppChecker DEFAULT_SYSTEM_APP_CHECKER = (packageName, userId) -> {
        try {
            ApplicationInfo info = PackageManagerCompat.getApplicationInfo(
                    packageName, PackageManagerCompat.MATCH_UNINSTALLED_PACKAGES, userId);
            return ApplicationInfoCompat.isSystemApp(info);
        } catch (Throwable ignore) {
            return false;
        }
    };
    private static final FreezeApplier DEFAULT_FREEZE_APPLIER = FreezeUtils::freeze;

    private static volatile ShellCommandExecutor sExecutor = DEFAULT_EXECUTOR;
    private static volatile SystemAppChecker sSystemAppChecker = DEFAULT_SYSTEM_APP_CHECKER;
    @Nullable
    private static volatile Integer sSdkIntOverride;
    @Nullable
    private static volatile Boolean sCanUsePmUninstallOverride;

    private RootlessDebloat() {
    }

    @VisibleForTesting
    public static void setTestingHooks(@Nullable ShellCommandExecutor executor,
                                       @Nullable SystemAppChecker systemAppChecker,
                                       @Nullable Integer sdkIntOverride,
                                       @Nullable Boolean canUsePmUninstallOverride) {
        sExecutor = executor != null ? executor : DEFAULT_EXECUTOR;
        sSystemAppChecker = systemAppChecker != null ? systemAppChecker : DEFAULT_SYSTEM_APP_CHECKER;
        sSdkIntOverride = sdkIntOverride;
        sCanUsePmUninstallOverride = canUsePmUninstallOverride;
    }

    @VisibleForTesting
    public static void resetTestingHooks() {
        setTestingHooks(null, null, null, null);
    }

    public static int effectiveSdkInt() {
        Integer override = sSdkIntOverride;
        return override != null ? override : Build.VERSION.SDK_INT;
    }

    public static boolean canUsePmUninstall() {
        Boolean override = sCanUsePmUninstallOverride;
        if (override != null) {
            return override;
        }
        return LocalServices.alive() && Users.getSelfOrRemoteUid() == Ops.SHELL_UID;
    }

    public static boolean isShellCaller() {
        Boolean override = sCanUsePmUninstallOverride;
        if (override != null) {
            return override;
        }
        return Users.getSelfOrRemoteUid() == Ops.SHELL_UID;
    }

    @NonNull
    public static String getProviderLabel(@NonNull Context context) {
        return context.getString(Ops.isShizuku() ? R.string.shizuku : R.string.adb);
    }

    public static boolean uninstallForUser(@NonNull UserPackagePair pair, boolean keepData) {
        return uninstallForUserDetailed(pair, keepData).success;
    }

    @NonNull
    public static UninstallOutcome uninstallForUserDetailed(@NonNull UserPackagePair pair, boolean keepData) {
        return uninstallForUserDetailed(pair, keepData, effectiveSdkInt(), isShellCaller(),
                sExecutor, sSystemAppChecker);
    }

    @VisibleForTesting
    @NonNull
    static UninstallOutcome uninstallForUserDetailed(@NonNull UserPackagePair pair,
                                                     boolean keepData,
                                                     int sdkInt,
                                                     boolean isShellCaller,
                                                     @NonNull ShellCommandExecutor executor,
                                                     @NonNull SystemAppChecker systemAppChecker) {
        boolean isSystemApp = systemAppChecker.isSystemApp(pair.getPackageName(), pair.getUserId());
        if (!PackageInstallerCompat.factoryResetUpdatedSystemApp(pair.getPackageName(), pair.getUserId(), keepData)) {
            return new UninstallOutcome(false, false, "Factory reset of updated system app failed");
        }

        ArrayList<String> command = new ArrayList<>();
        command.add("pm");
        command.add("uninstall");
        if (keepData) {
            command.add("-k");
        }
        command.add("--user");
        command.add(String.valueOf(pair.getUserId()));
        command.add(pair.getPackageName());

        Runner.Result result = executor.run(command.toArray(new String[0]));
        String stdout = result.getOutput().trim();
        String stderr = result.getStderr() != null ? android.text.TextUtils.join("\n", result.getStderr()).trim() : "";
        String combinedOutput = stderr.isEmpty() ? stdout : (stdout.isEmpty() ? stderr : stdout + "\n" + stderr);
        // Match the final "Success" token rather than the start of the blob:
        // some OEM `pm` implementations print a deprecation/warning line on
        // stdout before the result, which made startsWith("Success") wrongly
        // report failure for a package that was actually removed. Mirrors
        // PackageInstallerCompat.factoryResetUpdatedSystemAppViaShell.
        boolean success = result.isSuccessful()
                && stdout.endsWith("Success")
                && !stdout.contains("Failure");
        if (success) {
            BroadcastUtils.sendPackageAltered(ContextUtils.getContext(), new String[]{pair.getPackageName()});
            return new UninstallOutcome(true, false, stdout);
        }
        boolean refusedByPlatform = isSystemUninstallRefusedByPlatform(
                sdkInt, isSystemApp, isShellCaller, combinedOutput);
        return new UninstallOutcome(false, refusedByPlatform, combinedOutput);
    }

    /**
     * Classifies whether {@code pm uninstall --user} failed because Android 17+ refused shell
     * removal of a system app. API 36 and below and root callers always return {@code false}.
     */
    public static boolean isSystemUninstallRefusedByPlatform(int sdkInt,
                                                             boolean isSystemApp,
                                                             boolean isShellCaller,
                                                             @Nullable String commandOutput) {
        if (sdkInt < ANDROID_17_API_LEVEL || !isSystemApp || !isShellCaller || commandOutput == null) {
            return false;
        }
        String normalized = commandOutput.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return false;
        }
        if (normalized.endsWith("success") && !normalized.contains("failure")) {
            return false;
        }
        if (normalized.contains("not installed")) {
            return false;
        }
        return normalized.contains("delete_failed")
                || normalized.contains("securityexception")
                || normalized.contains("permission denial")
                || normalized.contains("not allowed")
                || normalized.contains("cannot uninstall")
                || normalized.contains("can't uninstall")
                || normalized.contains("requires root")
                || normalized.contains("only root")
                || normalized.contains("operation not permitted")
                || normalized.contains("failure");
    }

    /**
     * Returns whether an error thrown while disabling an app via shell on Android 17+ indicates
     * that the platform/OEM refused {@code pm disable-user} (e.g. HyperOS 4.0 / ColorOS 17) so
     * callers can fall back to {@link FreezeUtils#FREEZE_SUSPEND}.
     */
    public static boolean isDisableRefusedByPlatform(int sdkInt, boolean isShellCaller, @Nullable Throwable error) {
        if (sdkInt < ANDROID_17_API_LEVEL || !isShellCaller || error == null) {
            return false;
        }
        Throwable cursor = error;
        while (cursor != null) {
            if (cursor instanceof SecurityException) {
                return true;
            }
            String message = cursor.getMessage();
            if (message != null) {
                String lower = message.toLowerCase(Locale.ROOT);
                if (lower.contains("not allowed")
                        || lower.contains("permission denial")
                        || lower.contains("cannot disable")
                        || lower.contains("can't disable")
                        || lower.contains("operation not permitted")
                        || lower.contains("securityexception")
                        || lower.contains("requires root")) {
                    return true;
                }
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    /**
     * Applies {@code requestedMethod}, falling back from {@link FreezeUtils#FREEZE_DISABLE} to
     * {@link FreezeUtils#FREEZE_SUSPEND} when Android 17+ / OEM shell refuses Disable.
     *
     * @return the {@link FreezeUtils.FreezeMethod} that actually succeeded.
     */
    @FreezeUtils.FreezeMethod
    public static int freezeWithDisableToSuspendFallback(@NonNull String packageName,
                                                         int userId,
                                                         @FreezeUtils.FreezeMethod int requestedMethod)
            throws RemoteException {
        return freezeWithDisableToSuspendFallback(packageName, userId, requestedMethod,
                effectiveSdkInt(), isShellCaller(), DEFAULT_FREEZE_APPLIER);
    }

    @VisibleForTesting
    @FreezeUtils.FreezeMethod
    static int freezeWithDisableToSuspendFallback(@NonNull String packageName,
                                                  int userId,
                                                  @FreezeUtils.FreezeMethod int requestedMethod,
                                                  int sdkInt,
                                                  boolean isShellCaller,
                                                  @NonNull FreezeApplier applier) throws RemoteException {
        try {
            applier.freeze(packageName, userId, requestedMethod);
            return requestedMethod;
        } catch (RemoteException | RuntimeException e) {
            if (requestedMethod == FreezeUtils.FREEZE_DISABLE
                    && sdkInt >= Build.VERSION_CODES.N
                    && isDisableRefusedByPlatform(sdkInt, isShellCaller, e)) {
                applier.freeze(packageName, userId, FreezeUtils.FREEZE_SUSPEND);
                return FreezeUtils.FREEZE_SUSPEND;
            }
            throw e;
        }
    }
}
