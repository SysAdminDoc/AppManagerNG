// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.debloat;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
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

    public enum FailureReason {
        NONE,
        PLATFORM_COMMAND_REFUSED,
        OEM_PROTECTED,
        OTHER
    }

    public static final class ServiceUninstallResult {
        public final boolean success;
        @NonNull
        public final String statusMessage;

        public ServiceUninstallResult(boolean success, @Nullable String statusMessage) {
            this.success = success;
            this.statusMessage = statusMessage != null ? statusMessage : "";
        }
    }

    public static final class UninstallOutcome {
        public final boolean success;
        public final boolean refusedByPlatform;
        @NonNull
        public final FailureReason failureReason;
        @NonNull
        public final String output;

        public UninstallOutcome(boolean success, boolean refusedByPlatform, @NonNull String output) {
            this(success, refusedByPlatform,
                    refusedByPlatform ? FailureReason.PLATFORM_COMMAND_REFUSED : FailureReason.NONE,
                    output);
        }

        public UninstallOutcome(boolean success,
                                boolean refusedByPlatform,
                                @NonNull FailureReason failureReason,
                                @NonNull String output) {
            this.success = success;
            this.refusedByPlatform = refusedByPlatform;
            this.failureReason = failureReason;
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
    public interface PackageServiceUninstaller {
        @NonNull
        ServiceUninstallResult uninstallViaService(@NonNull String packageName, int userId, boolean keepData);
    }

    @VisibleForTesting
    public interface PackageInstalledChecker {
        boolean isInstalledForUser(@NonNull String packageName, int userId);
    }

    @VisibleForTesting
    public interface FactoryResetter {
        boolean factoryResetUpdatedSystemApp(@NonNull String packageName, int userId, boolean keepData);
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
    private static final PackageServiceUninstaller DEFAULT_SERVICE_UNINSTALLER = (packageName, userId, keepData) -> {
        PackageInstallerCompat installer = PackageInstallerCompat.getNewInstance();
        boolean ok = installer.uninstall(packageName, userId, keepData, false);
        return new ServiceUninstallResult(ok, installer.getStatusMessage());
    };
    private static final PackageInstalledChecker DEFAULT_INSTALLED_CHECKER = (packageName, userId) -> {
        try {
            ApplicationInfo info = PackageManagerCompat.getApplicationInfo(
                    packageName, PackageManagerCompat.MATCH_UNINSTALLED_PACKAGES, userId);
            return ApplicationInfoCompat.isInstalled(info);
        } catch (PackageManager.NameNotFoundException notFound) {
            return false;
        } catch (Throwable readError) {
            // Cannot confirm removal when the package manager read fails.
            return true;
        }
    };
    private static final FactoryResetter DEFAULT_FACTORY_RESETTER =
            PackageInstallerCompat::factoryResetUpdatedSystemApp;
    private static final FreezeApplier DEFAULT_FREEZE_APPLIER = FreezeUtils::freeze;

    private static volatile ShellCommandExecutor sExecutor = DEFAULT_EXECUTOR;
    private static volatile SystemAppChecker sSystemAppChecker = DEFAULT_SYSTEM_APP_CHECKER;
    private static volatile PackageServiceUninstaller sServiceUninstaller = DEFAULT_SERVICE_UNINSTALLER;
    private static volatile PackageInstalledChecker sInstalledChecker = DEFAULT_INSTALLED_CHECKER;
    private static volatile FactoryResetter sFactoryResetter = DEFAULT_FACTORY_RESETTER;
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
        setTestingHooks(executor, systemAppChecker, sdkIntOverride, canUsePmUninstallOverride,
                null, null, null);
    }

    @VisibleForTesting
    public static void setTestingHooks(@Nullable ShellCommandExecutor executor,
                                       @Nullable SystemAppChecker systemAppChecker,
                                       @Nullable Integer sdkIntOverride,
                                       @Nullable Boolean canUsePmUninstallOverride,
                                       @Nullable PackageServiceUninstaller serviceUninstaller,
                                       @Nullable PackageInstalledChecker installedChecker,
                                       @Nullable FactoryResetter factoryResetter) {
        sExecutor = executor != null ? executor : DEFAULT_EXECUTOR;
        sSystemAppChecker = systemAppChecker != null ? systemAppChecker : DEFAULT_SYSTEM_APP_CHECKER;
        sSdkIntOverride = sdkIntOverride;
        sCanUsePmUninstallOverride = canUsePmUninstallOverride;
        sServiceUninstaller = serviceUninstaller != null ? serviceUninstaller : DEFAULT_SERVICE_UNINSTALLER;
        sInstalledChecker = installedChecker != null ? installedChecker : DEFAULT_INSTALLED_CHECKER;
        sFactoryResetter = factoryResetter != null ? factoryResetter : DEFAULT_FACTORY_RESETTER;
    }

    @VisibleForTesting
    public static void resetTestingHooks() {
        setTestingHooks(null, null, null, null, null, null, null);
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
                sExecutor, sSystemAppChecker, sServiceUninstaller, sInstalledChecker, sFactoryResetter);
    }

    @VisibleForTesting
    @NonNull
    static UninstallOutcome uninstallForUserDetailed(@NonNull UserPackagePair pair,
                                                     boolean keepData,
                                                     int sdkInt,
                                                     boolean isShellCaller,
                                                     @NonNull ShellCommandExecutor executor,
                                                     @NonNull SystemAppChecker systemAppChecker) {
        return uninstallForUserDetailed(pair, keepData, sdkInt, isShellCaller, executor,
                systemAppChecker, sServiceUninstaller, sInstalledChecker, sFactoryResetter);
    }

    @VisibleForTesting
    @NonNull
    static UninstallOutcome uninstallForUserDetailed(@NonNull UserPackagePair pair,
                                                     boolean keepData,
                                                     int sdkInt,
                                                     boolean isShellCaller,
                                                     @NonNull ShellCommandExecutor executor,
                                                     @NonNull SystemAppChecker systemAppChecker,
                                                     @NonNull PackageServiceUninstaller serviceUninstaller,
                                                     @NonNull PackageInstalledChecker installedChecker,
                                                     @NonNull FactoryResetter factoryResetter) {
        String pkg = pair.getPackageName();
        int userId = pair.getUserId();
        boolean isSystemApp = systemAppChecker.isSystemApp(pkg, userId);

        // Android 17+ refuses `pm uninstall` of a system app for shell (UID 2000), while the
        // PackageInstaller service path (DeletePackageHelper) has no such shell-command guard.
        // Do NOT factory-reset updated system apps before calling the service, so a refused
        // removal never strips the user's app updates.
        if (sdkInt >= ANDROID_17_API_LEVEL && isSystemApp && isShellCaller) {
            ServiceUninstallResult first = serviceUninstaller.uninstallViaService(pkg, userId, keepData);
            if (first.success) {
                if (!installedChecker.isInstalledForUser(pkg, userId)) {
                    BroadcastUtils.sendPackageAltered(ContextUtils.getContext(), new String[]{pkg});
                    return new UninstallOutcome(true, false, FailureReason.NONE, first.statusMessage);
                }
                // For an updated system app, the first service uninstall may only revert the update;
                // attempt one more service uninstall to remove the base system package for this user.
                ServiceUninstallResult second = serviceUninstaller.uninstallViaService(pkg, userId, keepData);
                if (second.success && !installedChecker.isInstalledForUser(pkg, userId)) {
                    BroadcastUtils.sendPackageAltered(ContextUtils.getContext(), new String[]{pkg});
                    return new UninstallOutcome(true, false, FailureReason.NONE, second.statusMessage);
                }
                String msg = !second.statusMessage.isEmpty() ? second.statusMessage : first.statusMessage;
                FailureReason reason = classifyUninstallFailure(sdkInt, true, true, pkg, msg);
                if (reason == FailureReason.NONE || reason == FailureReason.OTHER) {
                    // Package service returned without removing the system package for this user.
                    reason = OemBloatRiskTable.getUninstallFallback(pkg) != null
                            ? FailureReason.OEM_PROTECTED
                            : FailureReason.PLATFORM_COMMAND_REFUSED;
                }
                return new UninstallOutcome(false,
                        reason == FailureReason.PLATFORM_COMMAND_REFUSED || reason == FailureReason.OEM_PROTECTED,
                        reason,
                        msg);
            }
            FailureReason reason = classifyUninstallFailure(sdkInt, true, true, pkg, first.statusMessage);
            boolean offersFreeze = reason == FailureReason.PLATFORM_COMMAND_REFUSED
                    || reason == FailureReason.OEM_PROTECTED;
            return new UninstallOutcome(false, offersFreeze, reason, first.statusMessage);
        }

        if (!factoryResetter.factoryResetUpdatedSystemApp(pkg, userId, keepData)) {
            String msg = "Factory reset of updated system app failed";
            FailureReason reason = classifyUninstallFailure(sdkInt, isSystemApp, isShellCaller, pkg, msg);
            boolean offersFreeze = reason == FailureReason.PLATFORM_COMMAND_REFUSED
                    || reason == FailureReason.OEM_PROTECTED;
            return new UninstallOutcome(false, offersFreeze, reason, msg);
        }

        ArrayList<String> command = new ArrayList<>();
        command.add("pm");
        command.add("uninstall");
        if (keepData) {
            command.add("-k");
        }
        command.add("--user");
        command.add(String.valueOf(userId));
        command.add(pkg);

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
            BroadcastUtils.sendPackageAltered(ContextUtils.getContext(), new String[]{pkg});
            return new UninstallOutcome(true, false, FailureReason.NONE, stdout);
        }
        FailureReason reason = classifyUninstallFailure(sdkInt, isSystemApp, isShellCaller, pkg, combinedOutput);
        boolean refusedByPlatform = reason == FailureReason.PLATFORM_COMMAND_REFUSED
                || reason == FailureReason.OEM_PROTECTED;
        return new UninstallOutcome(false, refusedByPlatform, reason, combinedOutput);
    }

    /**
     * Distinguishes a platform/shell-command refusal on Android 17+ from a package protected by
     * the device maker or device policy, and avoids misclassifying generic failures.
     */
    @NonNull
    public static FailureReason classifyUninstallFailure(int sdkInt,
                                                         boolean isSystemApp,
                                                         boolean isShellCaller,
                                                         @Nullable String packageName,
                                                         @Nullable String commandOutput) {
        String normalized = commandOutput != null ? commandOutput.trim().toLowerCase(Locale.ROOT) : "";
        if (normalized.endsWith("success") && !normalized.contains("failure")) {
            return FailureReason.NONE;
        }
        if (normalized.contains("not installed")) {
            return FailureReason.OTHER;
        }
        boolean oemProtectedPackage = packageName != null
                && OemBloatRiskTable.getUninstallFallback(packageName) != null;
        if (isSystemApp && (oemProtectedPackage || isOemProtectedMessage(normalized))) {
            return FailureReason.OEM_PROTECTED;
        }
        if (isSystemUninstallRefusedByPlatform(sdkInt, isSystemApp, isShellCaller, commandOutput)) {
            return FailureReason.PLATFORM_COMMAND_REFUSED;
        }
        return FailureReason.OTHER;
    }

    private static boolean isOemProtectedMessage(@NonNull String normalized) {
        return normalized.contains("delete_failed_owner_blocked")
                || normalized.contains("delete_failed_device_policy_manager")
                || normalized.contains("delete_failed_user_restricted")
                || normalized.contains("uninstall blocked")
                || normalized.contains("cannot be uninstalled")
                || normalized.contains("protected")
                || normalized.contains("device policy")
                || normalized.contains("oem protected")
                || normalized.contains("oem_protected")
                || normalized.contains("oem-protected")
                || normalized.contains("oem blocked")
                || normalized.contains("vendor protected");
    }

    /**
     * Classifies whether system-app removal failed because Android 17+ refused shell removal.
     * API 36 and below and root callers always return {@code false}. Generic "Failure" lines
     * without a refusal reason are NOT treated as platform refusals.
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
        return normalized.contains("delete_failed_internal_error")
                || normalized.contains("status_failure_blocked")
                || normalized.contains("securityexception")
                || normalized.contains("permission denial")
                || normalized.contains("not allowed")
                || normalized.contains("cannot uninstall")
                || normalized.contains("can't uninstall")
                || normalized.contains("shell cannot")
                || normalized.contains("requires root")
                || normalized.contains("only root")
                || normalized.contains("operation not permitted");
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
