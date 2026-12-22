// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.onboarding;

import android.Manifest;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.color.MaterialColors;
import com.topjohnwu.superuser.NoShellException;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.adb.AdbTcpipProbe;
import io.github.muntashirakon.AppManager.dhizuku.DhizukuBridge;
import io.github.muntashirakon.AppManager.dhizuku.DhizukuCapabilities;
import io.github.muntashirakon.AppManager.dhizuku.DhizukuSession;
import io.github.muntashirakon.AppManager.dhizuku.DhizukuState;
import io.github.muntashirakon.AppManager.dhizuku.DhizukuStatusText;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.runner.RootManagerInfo;
import io.github.muntashirakon.AppManager.runner.RunnerUtils;
import io.github.muntashirakon.AppManager.servermanager.ServerConfig;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.settings.Ops;
import io.github.muntashirakon.AppManager.settings.SecurityAndOpsViewModel;
import io.github.muntashirakon.AppManager.shizuku.ShizukuBridge;
import io.github.muntashirakon.AppManager.utils.AppPref;
import io.github.muntashirakon.AppManager.utils.NotificationUtils;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * First-run picker for the privilege level AppManagerNG should use (Auto / Root /
 * Wireless ADB / ADB over TCP / No-root). Shown once after the user has accepted
 * the disclaimer; tracked via {@link AppPref.PrefKey#PREF_ONBOARDING_SHOWN_BOOL}.
 *
 * <p>The sheet primarily writes the user's choice to {@link Ops#setMode(String)}.
 * Wireless ADB also exposes a first-run setup affordance because pairing is an
 * explicit user-guided flow; other privilege bring-up still happens from the
 * normal mode initialisation path.
 *
 * <p>For Root, the card surfaces a "✓ Detected" / "Not detected" status by calling
 * {@link Ops#hasRoot()} on bind. Wireless ADB / ADB-TCP / No-root are always
 * pickable because their availability depends on user-configurable state we can't
 * cheaply check before the user has actually opted in (e.g. ADB pairing requires
 * permission).
 */
public class OnboardingFragment extends BottomSheetDialogFragment {
    public static final String TAG = "OnboardingFragment";
    private static final String MIN_RECOMMENDED_ADB_SECURITY_PATCH = "2026-05-01";
    @VisibleForTesting
    static final long CAPABILITY_PROBE_TIMEOUT_MS = 5_000L;

    @VisibleForTesting
    enum AsyncProbe {
        ROOT_MANAGER,
        ADB_TCPIP,
        DHIZUKU
    }

    /**
     * Tracks generation-scoped async capability probes so completion is announced once only after
     * every probe in the latest generation finishes (or times out), and stale generations or
     * callbacks arriving after view teardown are discarded.
     */
    @VisibleForTesting
    static final class ProbeCoordinator {
        private int mGeneration;
        @NonNull
        private final EnumSet<AsyncProbe> mPending = EnumSet.noneOf(AsyncProbe.class);
        private boolean mAnnounceOnFinish;
        private boolean mAnnounced;
        private boolean mTimedOut;
        private boolean mTornDown;

        int start(@NonNull EnumSet<AsyncProbe> probes, boolean announceOnFinish) {
            mTornDown = false;
            mTimedOut = false;
            ++mGeneration;
            mPending.clear();
            mPending.addAll(probes);
            mAnnounceOnFinish = announceOnFinish;
            mAnnounced = false;
            return mGeneration;
        }

        int currentGeneration() {
            return mGeneration;
        }

        boolean isCurrent(int generation) {
            return !mTornDown && generation == mGeneration;
        }

        boolean hasPending(int generation) {
            return isCurrent(generation) && !mPending.isEmpty();
        }

        /**
         * Marks {@code probe} finished for {@code generation}. Returns {@code false} when the
         * generation is stale, timed out, or torn down so the caller drops the result.
         */
        boolean onProbeFinished(int generation, @NonNull AsyncProbe probe) {
            if (!isCurrent(generation) || mTimedOut) {
                return false;
            }
            return mPending.remove(probe);
        }

        /**
         * Marks any remaining probes in {@code generation} timed out. Returns {@code true} if the
         * generation was still current and had pending probes.
         */
        boolean onTimeout(int generation) {
            if (!isCurrent(generation) || mPending.isEmpty()) {
                return false;
            }
            mTimedOut = true;
            mPending.clear();
            return true;
        }

        /**
         * Returns {@code true} exactly once per generation when an announcement was requested and
         * every pending probe has settled.
         */
        boolean consumeCompletionAnnouncement(int generation) {
            if (!isCurrent(generation) || !mAnnounceOnFinish || mAnnounced || !mPending.isEmpty()) {
                return false;
            }
            mAnnounced = true;
            return true;
        }

        void tearDown() {
            mTornDown = true;
            mTimedOut = false;
            ++mGeneration;
            mPending.clear();
            mAnnounceOnFinish = false;
            mAnnounced = false;
        }
    }

    private static final class CardSpec {
        final int cardId;
        final int statusId;
        final int secondaryStatusId;
        @NonNull final String mode;
        @StringRes final int titleRes;
        @StringRes final int summaryRes;

        CardSpec(int cardId, int statusId, int secondaryStatusId, @NonNull String mode,
                 @StringRes int titleRes, @StringRes int summaryRes) {
            this.cardId = cardId;
            this.statusId = statusId;
            this.secondaryStatusId = secondaryStatusId;
            this.mode = mode;
            this.titleRes = titleRes;
            this.summaryRes = summaryRes;
        }
    }

    private static final CardSpec[] CARD_SPECS = new CardSpec[]{
            new CardSpec(R.id.card_mode_auto, View.NO_ID, View.NO_ID, Ops.MODE_AUTO,
                    R.string.onboarding_mode_auto_title, R.string.onboarding_mode_auto_summary),
            new CardSpec(R.id.card_mode_root, R.id.status_root, View.NO_ID, Ops.MODE_ROOT,
                    R.string.onboarding_mode_root_title, R.string.onboarding_mode_root_summary),
            new CardSpec(R.id.card_mode_shizuku, R.id.status_shizuku, R.id.status_dhizuku, Ops.MODE_SHIZUKU,
                    R.string.onboarding_mode_shizuku_title, R.string.onboarding_mode_shizuku_summary),
            new CardSpec(R.id.card_mode_adb_wifi, R.id.status_adb_wifi, View.NO_ID, Ops.MODE_ADB_WIFI,
                    R.string.onboarding_mode_adb_wifi_title, R.string.onboarding_mode_adb_wifi_summary),
            new CardSpec(R.id.card_mode_adb_tcp, R.id.status_adb_tcp, View.NO_ID, Ops.MODE_ADB_OVER_TCP,
                    R.string.onboarding_mode_adb_tcp_title, R.string.onboarding_mode_adb_tcp_summary),
            new CardSpec(R.id.card_mode_no_root, View.NO_ID, View.NO_ID, Ops.MODE_NO_ROOT,
                    R.string.onboarding_mode_no_root_title, R.string.onboarding_mode_no_root_summary),
    };

    /** True when this fragment has not yet been dismissed for this user. */
    public static boolean shouldShow() {
        return !AppPref.getBoolean(AppPref.PrefKey.PREF_ONBOARDING_SHOWN_BOOL);
    }

    /** Optional callback fired after the user picks a mode or cancels. */
    @Nullable
    private Runnable mOnDismissCallback;
    @Nullable
    private Ops.AdbConnectionInterface mWirelessSetupCallback;
    private boolean mAdbTcpipSessionDetected;

    /**
     * Wires a continuation to run on the host activity once the user has finished
     * with the sheet (picked a mode or cancelled). Used by MainActivity to chain
     * the main-list tour onto the same first-launch flow without forcing the
     * user to navigate away and back. The callback fires from the dialog's
     * {@link androidx.fragment.app.DialogFragment#onDismiss} hook so it runs for
     * both pick-a-card and cancel paths.
     */
    public void setOnDismissCallback(@Nullable Runnable callback) {
        mOnDismissCallback = callback;
    }

    @Override
    public void onDismiss(@NonNull android.content.DialogInterface dialog) {
        super.onDismiss(dialog);
        dismissSheetDialogs();
        if (mOnDismissCallback != null) {
            // Defer to the next main-thread tick so the BottomSheet's exit animation
            // finishes before the follow-up dialog covers the same screen region.
            android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
            h.post(mOnDismissCallback);
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_onboarding, container, false);
    }

    /**
     * The fragment's bound root view, retained between onViewCreated and onResume so cached
     * capability badges can be rebound after focus changes without re-running root/ADB probes.
     * Cleared in onDestroyView to avoid retaining a detached view.
     */
    @Nullable
    private View mBoundView;
    @Nullable
    private CapabilitySnapshot mCapabilitySnapshot;
    private final ProbeCoordinator mProbeCoordinator = new ProbeCoordinator();
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    @Nullable
    private Runnable mProbeTimeoutRunnable;
    private int mRecheckAnnouncementCount;
    @Nullable
    private CharSequence mLastRecheckAnnouncement;
    private boolean mNotificationPermissionPromptShown;
    /** A Root pick is being checked, so another tap on Root waits for its answer. */
    private final RootPicks mRootPicks = new RootPicks();
    /** Dialogs opened from the sheet, which close with it. */
    private final List<Dialog> mSheetDialogs = new ArrayList<>();

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mBoundView = view;
        bindAdbPatchLevelWarning(view);
        refreshCapabilityStatuses(view, false);
        bindCardActions(view, R.id.card_mode_auto, R.id.info_mode_auto, View.NO_ID, Ops.MODE_AUTO,
                R.string.onboarding_mode_auto_title, R.string.onboarding_mode_auto_summary,
                R.string.onboarding_mode_auto_explainer);
        bindCardActions(view, R.id.card_mode_root, R.id.info_mode_root, R.id.status_root, Ops.MODE_ROOT,
                R.string.onboarding_mode_root_title, R.string.onboarding_mode_root_summary,
                R.string.onboarding_mode_root_explainer);
        bindCardActions(view, R.id.card_mode_shizuku, R.id.info_mode_shizuku, R.id.status_shizuku,
                Ops.MODE_SHIZUKU, R.string.onboarding_mode_shizuku_title,
                R.string.onboarding_mode_shizuku_summary, R.string.onboarding_mode_shizuku_explainer);
        bindCardActions(view, R.id.card_mode_adb_wifi, R.id.info_mode_adb_wifi, R.id.status_adb_wifi,
                Ops.MODE_ADB_WIFI, R.string.onboarding_mode_adb_wifi_title,
                R.string.onboarding_mode_adb_wifi_summary, R.string.onboarding_mode_adb_wifi_explainer);
        bindCardActions(view, R.id.card_mode_adb_tcp, R.id.info_mode_adb_tcp, R.id.status_adb_tcp,
                Ops.MODE_ADB_OVER_TCP, R.string.onboarding_mode_adb_tcp_title,
                R.string.onboarding_mode_adb_tcp_summary, R.string.onboarding_mode_adb_tcp_explainer);
        bindCardActions(view, R.id.card_mode_no_root, R.id.info_mode_no_root, View.NO_ID, Ops.MODE_NO_ROOT,
                R.string.onboarding_mode_no_root_title, R.string.onboarding_mode_no_root_summary,
                R.string.onboarding_mode_no_root_explainer);
        View setupWirelessAdb = view.findViewById(R.id.action_setup_adb_wifi);
        if (setupWirelessAdb != null) {
            setupWirelessAdb.setOnClickListener(v -> startWirelessAdbSetup());
        }
        View useAdbTcpip = view.findViewById(R.id.action_use_adb_tcpip);
        if (useAdbTcpip != null) {
            useAdbTcpip.setVisibility(View.GONE);
            useAdbTcpip.setOnClickListener(v -> startExistingAdbTcpipSession());
        }
        // Highlight the currently active mode card so a user replaying the wizard
        // from Settings can see at a glance which mode is in effect. Nothing to
        // highlight on a true first-run — the saved mode will already be the
        // default (MODE_AUTO) and that's still meaningful information.
        highlightActiveMode(view, Ops.getMode());
        bindNextStepTiles(view);
        maybePromptForNotificationPermission(view);
        // "Re-check capabilities" — for users who toggle Wireless debugging or
        // grant root from another app while the sheet is open. Re-bind the
        // capability badges and the active-mode highlight without dismissing
        // the sheet, then confirm with a Snackbar so the action is visible
        // even when the badges already showed the new state.
        View recheck = view.findViewById(R.id.btn_recheck);
        if (recheck != null) {
            recheck.setOnClickListener(v -> {
                refreshCapabilityStatuses(view, true, true);
                highlightActiveMode(view, Ops.getMode());
            });
        }
    }

    private void bindAdbPatchLevelWarning(@NonNull View view) {
        TextView warning = view.findViewById(R.id.warning_adb_patch_level);
        if (warning == null) return;
        String securityPatch = getSecurityPatchLevel();
        if (!isSecurityPatchBefore(securityPatch, MIN_RECOMMENDED_ADB_SECURITY_PATCH)) {
            warning.setVisibility(View.GONE);
            return;
        }
        warning.setText(getString(R.string.onboarding_adb_patch_level_warning, securityPatch));
        applyWarningTextStyle(warning);
        warning.setVisibility(View.VISIBLE);
    }

    private void bindShizukuWarning(@Nullable TextView warning, @NonNull CapabilitySnapshot snapshot) {
        if (warning == null) return;
        if (snapshot.shizukuRootBacked) {
            warning.setText(R.string.onboarding_mode_shizuku_root_backed_warning);
            applyWarningTextStyle(warning);
            warning.setOnClickListener(v -> startWirelessAdbSetup());
            warning.setVisibility(View.VISIBLE);
            return;
        }
        if (snapshot.shizukuOemWarning != null) {
            warning.setText(getString(snapshot.shizukuOemWarning.bannerTextRes,
                    snapshot.shizukuOemWarning.fallbackVersion));
            applyWarningTextStyle(warning);
            warning.setOnClickListener(v -> openShizukuPinnedArchive());
            warning.setVisibility(View.VISIBLE);
            return;
        }
        if (!snapshot.shizukuAndroid17Risk) {
            warning.setOnClickListener(null);
            warning.setVisibility(View.GONE);
            return;
        }
        warning.setText(R.string.onboarding_mode_shizuku_android17_warning);
        applyWarningTextStyle(warning);
        warning.setOnClickListener(v -> startWirelessAdbSetup());
        warning.setVisibility(View.VISIBLE);
    }

    private void applyWarningTextStyle(@NonNull TextView warning) {
        // Resolve from the theme attribute (not the raw color) so AMOLED keeps the dark pair.
        int warningColor = MaterialColors.getColor(warning, R.attr.premiumWarningContent,
                ContextCompat.getColor(requireContext(), R.color.premium_warning_content));
        warning.setTextColor(warningColor);
        warning.setCompoundDrawablePadding(getResources().getDimensionPixelSize(R.dimen.premium_space_8));
        Drawable icon = ContextCompat.getDrawable(requireContext(), R.drawable.ic_security_network);
        if (icon != null) {
            icon = DrawableCompat.wrap(icon.mutate());
            DrawableCompat.setTint(icon, warningColor);
        }
        warning.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null);
        warning.setContentDescription(warning.getText());
    }

    @Nullable
    private static String getSecurityPatchLevel() {
        return Build.VERSION.SECURITY_PATCH;
    }

    @VisibleForTesting
    static boolean isSecurityPatchBefore(@Nullable String securityPatch, @NonNull String minimumPatch) {
        if (!isIsoDate(securityPatch) || !isIsoDate(minimumPatch)) {
            return false;
        }
        return securityPatch.compareTo(minimumPatch) < 0;
    }

    private static boolean isIsoDate(@Nullable String value) {
        if (value == null || value.length() != 10) {
            return false;
        }
        return Character.isDigit(value.charAt(0))
                && Character.isDigit(value.charAt(1))
                && Character.isDigit(value.charAt(2))
                && Character.isDigit(value.charAt(3))
                && value.charAt(4) == '-'
                && Character.isDigit(value.charAt(5))
                && Character.isDigit(value.charAt(6))
                && value.charAt(7) == '-'
                && Character.isDigit(value.charAt(8))
                && Character.isDigit(value.charAt(9));
    }

    /**
     * Re-evaluate every capability badge against the current device state. The first bind
     * captures a snapshot; later lifecycle resumes only re-bind that snapshot. The explicit
     * "Re-check" action is the only post-bind path that refreshes root/Shizuku/Dhizuku/ADB
     * probes.
     */
    private void refreshCapabilityStatuses(@NonNull View view, boolean forceProbe) {
        refreshCapabilityStatuses(view, forceProbe, false);
    }

    private void refreshCapabilityStatuses(@NonNull View view, boolean forceProbe, boolean announceOnFinish) {
        CapabilitySnapshot snapshot = mCapabilitySnapshot;
        boolean runProbes = shouldRunCapabilityProbe(forceProbe, snapshot);
        int generation = mProbeCoordinator.currentGeneration();
        if (runProbes) {
            cancelProbeTimeout();
            snapshot = captureCapabilitySnapshot();
            mCapabilitySnapshot = snapshot;
            EnumSet<AsyncProbe> probesToRun = EnumSet.of(AsyncProbe.ADB_TCPIP, AsyncProbe.DHIZUKU);
            if (view.findViewById(R.id.status_root) != null) {
                probesToRun.add(AsyncProbe.ROOT_MANAGER);
            }
            generation = mProbeCoordinator.start(probesToRun, announceOnFinish);
            scheduleProbeTimeout(view, snapshot, generation);
        }
        bindCapabilityStatuses(view, snapshot, generation, runProbes);
        bindConfidenceChecklist(view, snapshot);
        updateCardContentDescriptions(view, Ops.getMode());
        if (runProbes) {
            maybeAnnounceRecheckFinished(view, snapshot, generation);
        }
    }

    private void scheduleProbeTimeout(@NonNull View view, @NonNull CapabilitySnapshot snapshot, int generation) {
        cancelProbeTimeout();
        mProbeTimeoutRunnable = () -> {
            mProbeTimeoutRunnable = null;
            if (!isAdded() || snapshot != mCapabilitySnapshot) {
                return;
            }
            if (!mProbeCoordinator.onTimeout(generation)) {
                return;
            }
            bindConfidenceChecklist(view, snapshot);
            updateCardContentDescriptions(view, Ops.getMode());
            maybeAnnounceRecheckFinished(view, snapshot, generation);
        };
        mMainHandler.postDelayed(mProbeTimeoutRunnable, CAPABILITY_PROBE_TIMEOUT_MS);
    }

    private void cancelProbeTimeout() {
        if (mProbeTimeoutRunnable != null) {
            mMainHandler.removeCallbacks(mProbeTimeoutRunnable);
            mProbeTimeoutRunnable = null;
        }
    }

    private void maybeAnnounceRecheckFinished(@NonNull View view, @NonNull CapabilitySnapshot snapshot,
                                              int generation) {
        if (!isAdded() || snapshot != mCapabilitySnapshot) {
            return;
        }
        if (!mProbeCoordinator.consumeCompletionAnnouncement(generation)) {
            return;
        }
        cancelProbeTimeout();
        String modeStatus = buildConfidenceModeStatus(snapshot);
        String message = getString(R.string.onboarding_recheck_done) + " " + modeStatus;
        mRecheckAnnouncementCount++;
        mLastRecheckAnnouncement = message;
        com.google.android.material.snackbar.Snackbar.make(view, message,
                com.google.android.material.snackbar.Snackbar.LENGTH_SHORT).show();
    }

    @VisibleForTesting
    int getRecheckAnnouncementCount() {
        return mRecheckAnnouncementCount;
    }

    @VisibleForTesting
    @Nullable
    CharSequence getLastRecheckAnnouncement() {
        return mLastRecheckAnnouncement;
    }

    @VisibleForTesting
    static boolean shouldRunCapabilityProbe(boolean forceProbe, @Nullable Object snapshot) {
        return forceProbe || snapshot == null;
    }

    @VisibleForTesting
    static boolean shouldPromptForNotificationPermission(int sdk, boolean permissionGranted,
                                                         boolean promptAlreadyShown) {
        return sdk >= Build.VERSION_CODES.TIRAMISU && !permissionGranted && !promptAlreadyShown;
    }

    @VisibleForTesting
    static int getConfidenceModeStatusRes(@NonNull String mode, boolean rootAvailable,
                                          boolean shizukuReady, boolean adbReady, boolean dhizukuPermitted) {
        switch (mode) {
            case Ops.MODE_ROOT:
                return rootAvailable
                        ? R.string.onboarding_confidence_mode_root_ready
                        : R.string.onboarding_confidence_mode_root_pending;
            case Ops.MODE_SHIZUKU:
                return shizukuReady
                        ? R.string.onboarding_confidence_mode_shizuku_ready
                        : R.string.onboarding_confidence_mode_shizuku_pending;
            case Ops.MODE_ADB_WIFI:
            case Ops.MODE_ADB_OVER_TCP:
                return adbReady
                        ? R.string.onboarding_confidence_mode_adb_ready
                        : R.string.onboarding_confidence_mode_adb_pending;
            case Ops.MODE_NO_ROOT:
                return dhizukuPermitted
                        ? R.string.onboarding_confidence_mode_no_root_dhizuku
                        : R.string.onboarding_confidence_mode_no_root;
            case Ops.MODE_AUTO:
            default:
                if (rootAvailable || shizukuReady || adbReady) {
                    return R.string.onboarding_confidence_mode_auto_ready;
                }
                return dhizukuPermitted
                        ? R.string.onboarding_confidence_mode_no_root_dhizuku
                        : R.string.onboarding_confidence_mode_auto_pending;
        }
    }

    @NonNull
    private String buildConfidenceModeStatus(@NonNull CapabilitySnapshot snapshot) {
        int modeStatusRes = getConfidenceModeStatusRes(Ops.getMode(),
                snapshot.rootAvailable, isShizukuReady(snapshot), isAdbReady(snapshot),
                snapshot.dhizukuState == DhizukuState.PERMITTED);
        return modeStatusRes == R.string.onboarding_confidence_mode_no_root_dhizuku
                ? getString(modeStatusRes, DhizukuStatusText.joinLabels(requireContext(),
                DhizukuCapabilities.runnable(snapshot.dhizukuState, Build.VERSION.SDK_INT)))
                : getString(modeStatusRes);
    }

    private void bindConfidenceChecklist(@NonNull View view, @NonNull CapabilitySnapshot snapshot) {
        TextView checklist = view.findViewById(R.id.onboarding_confidence_checklist);
        if (checklist == null) return;
        String modeStatus = buildConfidenceModeStatus(snapshot);
        checklist.setText(getString(R.string.onboarding_confidence_checklist_body,
                modeStatus,
                getString(R.string.onboarding_confidence_backup_restore),
                getString(R.string.onboarding_confidence_tracker_rules)));
        checklist.setContentDescription(checklist.getText());
    }

    private static boolean isShizukuReady(@NonNull CapabilitySnapshot snapshot) {
        return snapshot.shizukuHasPermission;
    }

    private static boolean isAdbReady(@NonNull CapabilitySnapshot snapshot) {
        return snapshot.wirelessDebuggingActive
                || snapshot.hasPairedAdbDevice
                || snapshot.adbTcpipSessionDetected;
    }

    @NonNull
    private CapabilitySnapshot captureCapabilitySnapshot() {
        CapabilitySnapshot snapshot = new CapabilitySnapshot();
        snapshot.rootAvailable = Ops.hasRoot();
        snapshot.shizukuRecommendedVersion = ShizukuBridge.isRecommendedManagerVersion(requireContext());
        snapshot.shizukuVersionName = ShizukuBridge.getInstalledVersionName(requireContext());
        snapshot.shizukuHasPermission = ShizukuBridge.hasPermission();
        snapshot.shizukuRootBacked = ShizukuBridge.isRootBacked();
        snapshot.shizukuSupportsUserService = ShizukuBridge.supportsUserService();
        snapshot.shizukuOemWarning = ShizukuBridge.getOemCompatibilityWarning(requireContext());
        snapshot.shizukuAndroid17Risk = ShizukuBridge.hasAndroid17CompatibilityRisk(requireContext());
        snapshot.shizukuOfferAutoStart = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ShizukuBridge.shouldOfferTrustedWlanAutoStart(requireContext());
        snapshot.dhizukuResult = DhizukuBridge.probe(requireContext());
        // Asking Dhizuku itself takes IPC, so that answer comes from refreshDhizukuStatus
        snapshot.dhizukuState = DhizukuSession.getCachedState();
        snapshot.wirelessDebuggingActive = isWirelessDebuggingActive();
        snapshot.hasPairedAdbDevice = ServerConfig.hasPairedAdbDevice();
        snapshot.usbDebuggingEnabled = isUsbDebuggingEnabled();
        snapshot.adbTcpipSessionDetected = mAdbTcpipSessionDetected;
        return snapshot;
    }

    private void bindCapabilityStatuses(@NonNull View view, @NonNull CapabilitySnapshot snapshot,
                                        int generation, boolean runAsyncProbes) {
        TextView rootStatus = view.findViewById(R.id.status_root);
        bindCapabilityStatus(rootStatus, snapshot.rootAvailable,
                R.string.onboarding_mode_root_status_detected,
                R.string.onboarding_mode_root_status_missing);
        bindRootManagerStatus(rootStatus, snapshot.rootManagerInfo);
        TextView shizukuStatus = view.findViewById(R.id.status_shizuku);
        TextView shizukuAutoStartHint = view.findViewById(R.id.hint_shizuku_autostart);
        View shizukuAutoStartAction = view.findViewById(R.id.action_shizuku_autostart);
        bindShizukuStatus(shizukuStatus, shizukuAutoStartHint, shizukuAutoStartAction, snapshot);
        TextView dhizukuStatus = view.findViewById(R.id.status_dhizuku);
        bindDhizukuStatus(dhizukuStatus, snapshot);
        TextView shizukuAndroid17Warning = view.findViewById(R.id.warning_shizuku_android17);
        bindShizukuWarning(shizukuAndroid17Warning, snapshot);
        TextView adbWifiStatus = view.findViewById(R.id.status_adb_wifi);
        bindAdbWifiStatus(adbWifiStatus, snapshot);
        TextView adbTcpStatus = view.findViewById(R.id.status_adb_tcp);
        View adbTcpipAction = view.findViewById(R.id.action_use_adb_tcpip);
        bindAdbTcpStatus(adbTcpStatus, adbTcpipAction, snapshot);
        // Run the root-manager probe off the UI thread — marker checks shell out
        // when root is granted (~50–150ms). Without root, falls back to a fast
        // PackageManager lookup. Either way, we don't want to block bind().
        if (runAsyncProbes) {
            refreshRootManagerStatus(rootStatus, snapshot, generation);
            refreshAdbTcpipSessionStatus(adbTcpStatus, adbTcpipAction, snapshot, generation);
            refreshDhizukuStatus(snapshot, generation);
        }
    }

    /**
     * Ask Dhizuku itself whether it answers and allows this app, then rebind its line and the
     * checklist.
     */
    private void refreshDhizukuStatus(@NonNull CapabilitySnapshot snapshot, int generation) {
        final Context appContext = requireContext().getApplicationContext();
        ThreadUtils.postOnBackgroundThread(() -> {
            DhizukuState state;
            try {
                state = DhizukuSession.refresh(appContext);
            } catch (Throwable e) {
                Log.w(TAG, "Could not check Dhizuku.", e);
                state = DhizukuSession.getCachedState();
            }
            final DhizukuState finalState = state;
            ThreadUtils.postOnMainThread(() -> {
                if (!isAdded() || snapshot != mCapabilitySnapshot
                        || !mProbeCoordinator.onProbeFinished(generation, AsyncProbe.DHIZUKU)) {
                    return;
                }
                applyDhizukuState(snapshot, finalState);
                View view = getView();
                if (view != null) {
                    maybeAnnounceRecheckFinished(view, snapshot, generation);
                }
            });
        });
    }

    private void applyDhizukuState(@NonNull CapabilitySnapshot snapshot, @Nullable DhizukuState state) {
        snapshot.dhizukuState = state;
        View view = getView();
        if (view == null) return;
        bindDhizukuStatus(view.findViewById(R.id.status_dhizuku), snapshot);
        bindConfidenceChecklist(view, snapshot);
        updateCardContentDescriptions(view, Ops.getMode());
    }

    private void requestDhizukuPermission(@NonNull CapabilitySnapshot snapshot) {
        DhizukuSession.requestPermission(requireContext(), state -> {
            if (!isAdded() || snapshot != mCapabilitySnapshot) {
                return;
            }
            applyDhizukuState(snapshot, state);
            if (state == DhizukuState.NOT_PERMITTED) {
                UIUtils.displayLongToast(DhizukuStatusText.requestResultRes(state));
            }
        });
    }

    /**
     * Async probe for which root manager (Magisk / KernelSU / APatch) owns
     * {@code /data/adb}, plus whether ZygiskNext is layered on top. When
     * resolved, appends e.g. " · Magisk" or " · KernelSU + ZygiskNext" to the
     * already-bound root status line so users replaying the wizard see exactly
     * which root provider is live.
     */
    private void refreshRootManagerStatus(@Nullable TextView rootStatus, @NonNull CapabilitySnapshot snapshot,
                                          int generation) {
        if (rootStatus == null) return;
        // Capture the Application context now, on the main thread, so a fragment that's been
        // detached by the time the background task starts can't trigger an
        // IllegalStateException out of requireContext() — the runnable lives on a worker thread
        // pool and any throw there is uncaught.
        final android.content.Context appContext = requireContext().getApplicationContext();
        ThreadUtils.postOnBackgroundThread(() -> {
            RootManagerInfo info = null;
            try {
                info = RootManagerInfo.detect(appContext);
            } catch (Throwable e) {
                Log.w(TAG, "Could not detect root manager.", e);
            }
            final RootManagerInfo finalInfo = info;
            ThreadUtils.postOnMainThread(() -> {
                if (!isAdded() || snapshot != mCapabilitySnapshot
                        || !mProbeCoordinator.onProbeFinished(generation, AsyncProbe.ROOT_MANAGER)) {
                    return;
                }
                snapshot.rootManagerInfo = finalInfo;
                bindRootManagerStatus(rootStatus, finalInfo);
                View view = getView();
                if (view != null) {
                    bindConfidenceChecklist(view, snapshot);
                    updateCardContentDescriptions(view, Ops.getMode());
                    maybeAnnounceRecheckFinished(view, snapshot, generation);
                }
            });
        });
    }

    private void bindRootManagerStatus(@Nullable TextView rootStatus, @Nullable RootManagerInfo info) {
        if (rootStatus == null || info == null) return;
        CharSequence base = rootStatus.getText();
        if (base == null) return;
        String suffix = buildRootManagerSuffix(info);
        if (suffix.isEmpty()) return;
        // Idempotent: avoid stacking suffixes if cached status is rebound repeatedly.
        String baseStr = base.toString();
        int sepIdx = baseStr.indexOf(" · ");
        if (sepIdx >= 0) baseStr = baseStr.substring(0, sepIdx);
        rootStatus.setText(baseStr + " · " + suffix);
    }

    @NonNull
    private static String buildRootManagerSuffix(@NonNull RootManagerInfo info) {
        String name = info.displayName();
        if (name == null) return "";
        StringBuilder sb = new StringBuilder(name);
        if (info.suiPresent) {
            sb.append(" + Sui");
        }
        if (info.zygiskNextPresent) {
            sb.append(" + ZygiskNext");
        }
        return sb.toString();
    }

    /** Marks the active mode with a filled surface while keeping the list borderless. */
    private void highlightActiveMode(@NonNull View root, @NonNull String activeMode) {
        int activeCardId = cardIdFor(activeMode);
        int[] allCards = {R.id.card_mode_auto, R.id.card_mode_root, R.id.card_mode_shizuku, R.id.card_mode_adb_wifi,
                R.id.card_mode_adb_tcp, R.id.card_mode_no_root};
        int activeBackground = MaterialColors.getColor(root,
                com.google.android.material.R.attr.colorSurfaceContainerHighest);
        int inactiveBackground = MaterialColors.getColor(root,
                com.google.android.material.R.attr.colorSurfaceContainerLow);
        int strokeWidth = getResources().getDimensionPixelSize(R.dimen.premium_stroke_none);
        for (int id : allCards) {
            View v = root.findViewById(id);
            if (!(v instanceof com.google.android.material.card.MaterialCardView)) continue;
            com.google.android.material.card.MaterialCardView card =
                    (com.google.android.material.card.MaterialCardView) v;
            card.setStrokeWidth(strokeWidth);
            card.setCardBackgroundColor(id == activeCardId ? activeBackground : inactiveBackground);
        }
        updateCardContentDescriptions(root, activeMode);
    }

    /**
     * Rebuilds every mode card's spoken description directly from the current visible status text
     * and active-mode selection, so TalkBack never reads stale pre-probe descriptions.
     */
    @VisibleForTesting
    void updateCardContentDescriptions(@NonNull View root, @NonNull String activeMode) {
        if (!isAdded()) return;
        for (CardSpec spec : CARD_SPECS) {
            View card = root.findViewById(spec.cardId);
            if (card == null) continue;
            String title = getString(spec.titleRes);
            String summary = getString(spec.summaryRes);
            StringBuilder statusBuilder = new StringBuilder();
            appendVisibleStatusText(root, spec.statusId, statusBuilder);
            appendVisibleStatusText(root, spec.secondaryStatusId, statusBuilder);
            String baseDescription = statusBuilder.length() > 0
                    ? getString(R.string.onboarding_mode_card_status_a11y, title, summary, statusBuilder.toString())
                    : getString(R.string.onboarding_mode_card_a11y, title, summary);
            card.setTag(baseDescription);
            if (spec.mode.equals(activeMode)) {
                card.setContentDescription(getString(R.string.onboarding_mode_card_active_a11y, baseDescription));
            } else {
                card.setContentDescription(baseDescription);
            }
        }
    }

    private static void appendVisibleStatusText(@NonNull View root, int statusViewId,
                                                @NonNull StringBuilder out) {
        if (statusViewId == View.NO_ID) {
            return;
        }
        TextView statusView = root.findViewById(statusViewId);
        if (statusView != null && statusView.getVisibility() == View.VISIBLE) {
            CharSequence text = statusView.getText();
            if (text != null && text.length() > 0) {
                if (out.length() > 0) {
                    out.append(", ");
                }
                out.append(text);
            }
        }
    }

    private int cardIdFor(@NonNull String mode) {
        switch (mode) {
            case Ops.MODE_ROOT:        return R.id.card_mode_root;
            case Ops.MODE_SHIZUKU:     return R.id.card_mode_shizuku;
            case Ops.MODE_ADB_WIFI:    return R.id.card_mode_adb_wifi;
            case Ops.MODE_ADB_OVER_TCP:return R.id.card_mode_adb_tcp;
            case Ops.MODE_NO_ROOT:     return R.id.card_mode_no_root;
            case Ops.MODE_AUTO:
            default:                   return R.id.card_mode_auto;
        }
    }

    private void bindCapabilityStatus(@Nullable TextView statusView, boolean available,
                                      int availableTextRes, int unavailableTextRes) {
        bindCapabilityStatus(statusView, available, availableTextRes, unavailableTextRes, null);
    }

    private void bindCapabilityStatus(@Nullable TextView statusView, boolean available,
                                      int availableTextRes, int unavailableTextRes,
                                      @Nullable Object[] formatArgs) {
        if (statusView == null) return;
        int color = MaterialColors.getColor(statusView, available
                ? androidx.appcompat.R.attr.colorPrimary
                : com.google.android.material.R.attr.colorOnSurfaceVariant);
        int textRes = available ? availableTextRes : unavailableTextRes;
        statusView.setText(formatArgs != null ? getString(textRes, formatArgs) : getString(textRes));
        statusView.setTextColor(color);
        statusView.setBackground(null);
        statusView.setCompoundDrawablePadding(getResources()
                .getDimensionPixelSize(io.github.muntashirakon.ui.R.dimen.padding_very_small));
        Drawable icon = ContextCompat.getDrawable(requireContext(), available
                ? R.drawable.ic_check_circle
                : io.github.muntashirakon.ui.R.drawable.ic_caution);
        if (icon != null) {
            icon = DrawableCompat.wrap(icon.mutate());
            DrawableCompat.setTint(icon, color);
        }
        statusView.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null);
    }

    private void bindShizukuStatus(@Nullable TextView statusView, @Nullable TextView autoStartHint,
                                   @Nullable View autoStartAction, @NonNull CapabilitySnapshot snapshot) {
        if (statusView == null) return;
        int statusRes;
        Object[] args = null;
        boolean available;
        if (!snapshot.shizukuRecommendedVersion && snapshot.shizukuSupportsUserService
                && snapshot.shizukuVersionName != null) {
            statusRes = R.string.onboarding_mode_shizuku_status_update_recommended;
            args = new Object[]{snapshot.shizukuVersionName};
            available = false;
        } else if (snapshot.shizukuHasPermission) {
            if (snapshot.shizukuRootBacked) {
                statusRes = R.string.onboarding_mode_shizuku_status_root_backed;
                available = false;
            } else {
                statusRes = R.string.onboarding_mode_shizuku_status_ready;
                available = true;
            }
        } else if (snapshot.shizukuSupportsUserService) {
            statusRes = R.string.onboarding_mode_shizuku_status_needs_permission;
            available = true;
        } else {
            statusRes = R.string.onboarding_mode_shizuku_status_missing;
            available = false;
        }
        bindCapabilityStatus(statusView, available, statusRes, statusRes, args);
        bindShizukuAutoStartHint(autoStartHint, autoStartAction, snapshot);
    }

    private void bindDhizukuStatus(@Nullable TextView statusView, @NonNull CapabilitySnapshot snapshot) {
        if (statusView == null) return;
        DhizukuBridge.Result result = snapshot.dhizukuResult;
        DhizukuState state = snapshot.dhizukuState;
        // A fork that acts as Dhizuku answers without the official app installed
        boolean answered = state == DhizukuState.NOT_PERMITTED || state == DhizukuState.PERMITTED;
        if (!result.isInstalled() && !result.isOfficialOwner() && !answered) {
            statusView.setVisibility(View.GONE);
            return;
        }
        statusView.setVisibility(View.VISIBLE);
        boolean available = state == DhizukuState.PERMITTED;
        String text = DhizukuStatusText.describe(requireContext(), state, Build.VERSION.SDK_INT);
        if (state == DhizukuState.NOT_PERMITTED) {
            text = text + "\n" + getString(R.string.privilege_health_dhizuku_allow);
            statusView.setOnClickListener(v -> requestDhizukuPermission(snapshot));
        } else {
            statusView.setOnClickListener(null);
            statusView.setClickable(false);
        }
        int color = MaterialColors.getColor(statusView, available
                ? androidx.appcompat.R.attr.colorPrimary
                : com.google.android.material.R.attr.colorOnSurfaceVariant);
        statusView.setText(text);
        statusView.setTextColor(color);
        statusView.setBackground(null);
        statusView.setCompoundDrawablePadding(getResources()
                .getDimensionPixelSize(io.github.muntashirakon.ui.R.dimen.padding_very_small));
        Drawable icon = ContextCompat.getDrawable(requireContext(), available
                ? R.drawable.ic_check_circle
                : io.github.muntashirakon.ui.R.drawable.ic_caution);
        if (icon != null) {
            icon = DrawableCompat.wrap(icon.mutate());
            DrawableCompat.setTint(icon, color);
        }
        statusView.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null);
    }

    private void bindShizukuAutoStartHint(@Nullable TextView autoStartHint, @Nullable View autoStartAction,
                                          @NonNull CapabilitySnapshot snapshot) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            if (autoStartHint != null) {
                autoStartHint.setVisibility(View.GONE);
            }
            if (autoStartAction != null) {
                autoStartAction.setVisibility(View.GONE);
            }
            return;
        }
        if (autoStartHint != null) {
            autoStartHint.setVisibility(View.VISIBLE);
            autoStartHint.setText(snapshot.shizukuRecommendedVersion
                    ? R.string.onboarding_mode_shizuku_autostart_tip
                    : R.string.onboarding_mode_shizuku_update_for_autostart);
        }
        if (autoStartAction != null) {
            autoStartAction.setVisibility(snapshot.shizukuOfferAutoStart ? View.VISIBLE : View.GONE);
            autoStartAction.setOnClickListener(v -> openShizukuAutoStartSettings());
        }
    }

    private void openShizukuAutoStartSettings() {
        Intent intent = ShizukuBridge.getTrustedWlanAutoStartIntent(requireContext());
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            UIUtils.displayShortToast(R.string.shizuku_autostart_open_failed);
        }
    }

    private void openRootManager(@NonNull Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            UIUtils.displayShortToast(R.string.no_apps_to_handle);
        }
    }

    private void openShizukuPinnedArchive() {
        try {
            startActivity(ShizukuBridge.getPinnedSafeManagerArchiveIntent());
        } catch (ActivityNotFoundException | SecurityException e) {
            UIUtils.displayShortToast(R.string.shizuku_oem_archive_open_failed);
        }
    }

    private void bindAdbWifiStatus(@Nullable TextView statusView, @NonNull CapabilitySnapshot snapshot) {
        if (statusView == null) return;
        if (snapshot.wirelessDebuggingActive) {
            bindCapabilityStatus(statusView, true,
                    R.string.onboarding_mode_adb_wifi_status_active,
                    R.string.onboarding_mode_adb_wifi_status_active);
        } else if (snapshot.hasPairedAdbDevice) {
            bindCapabilityStatus(statusView, false,
                    R.string.onboarding_mode_adb_wifi_status_paired,
                    R.string.onboarding_mode_adb_wifi_status_paired);
        } else {
            bindCapabilityStatus(statusView, false,
                    R.string.onboarding_mode_adb_wifi_status_inactive,
                    R.string.onboarding_mode_adb_wifi_status_inactive);
        }
    }

    private void bindAdbTcpStatus(@Nullable TextView statusView, @Nullable View useTcpipAction,
                                  @NonNull CapabilitySnapshot snapshot) {
        if (snapshot.adbTcpipSessionDetected) {
            bindCapabilityStatus(statusView, true,
                    R.string.onboarding_mode_adb_tcp_status_tcpip_detected,
                    R.string.onboarding_mode_adb_tcp_status_tcpip_detected,
                    new Object[]{AdbTcpipProbe.DEFAULT_TCPIP_PORT});
        } else {
            bindCapabilityStatus(statusView, snapshot.usbDebuggingEnabled,
                    R.string.onboarding_mode_adb_tcp_status_active,
                    R.string.onboarding_mode_adb_tcp_status_inactive);
        }
        if (useTcpipAction != null) {
            useTcpipAction.setVisibility(snapshot.adbTcpipSessionDetected ? View.VISIBLE : View.GONE);
        }
    }

    private void refreshAdbTcpipSessionStatus(@Nullable TextView statusView, @Nullable View useTcpipAction,
                                              @NonNull CapabilitySnapshot snapshot, int generation) {
        ThreadUtils.postOnBackgroundThread(() -> {
            boolean reachable = false;
            try {
                reachable = AdbTcpipProbe.isDefaultTcpipSessionReachable();
            } catch (Throwable e) {
                Log.w(TAG, "Could not probe ADB TCP/IP session.", e);
            }
            final boolean finalReachable = reachable;
            ThreadUtils.postOnMainThread(() -> {
                if (!isAdded() || snapshot != mCapabilitySnapshot
                        || !mProbeCoordinator.onProbeFinished(generation, AsyncProbe.ADB_TCPIP)) {
                    return;
                }
                mAdbTcpipSessionDetected = finalReachable;
                snapshot.adbTcpipSessionDetected = finalReachable;
                bindAdbTcpStatus(statusView, useTcpipAction, snapshot);
                View view = getView();
                if (view != null) {
                    bindConfidenceChecklist(view, snapshot);
                    updateCardContentDescriptions(view, Ops.getMode());
                    maybeAnnounceRecheckFinished(view, snapshot, generation);
                }
            });
        });
    }

    /**
     * Wire tap-to-pick plus a visible details affordance on a mode card. Tap commits
     * the choice via {@link #pick}; details/long-press surfaces an extended explainer
     * dialog so users can read more before picking without committing first.
     */
    private void bindCardActions(@NonNull View root, int cardId, int infoId, int statusId,
                                 @NonNull @Ops.Mode String mode,
                                 int titleRes, int summaryRes, int explainerRes) {
        View card = root.findViewById(cardId);
        if (card == null) return;
        String title = getString(titleRes);
        String summary = getString(summaryRes);
        TextView status = statusId != View.NO_ID ? root.findViewById(statusId) : null;
        CharSequence statusText = status != null ? status.getText() : null;
        card.setContentDescription(statusText != null && statusText.length() > 0
                ? getString(R.string.onboarding_mode_card_status_a11y, title, summary, statusText)
                : getString(R.string.onboarding_mode_card_a11y, title, summary));
        card.setTag(card.getContentDescription());
        card.setOnClickListener(v -> pick(mode));
        card.setOnLongClickListener(v -> {
            showModeExplainer(mode, titleRes, explainerRes);
            return true;
        });
        View info = root.findViewById(infoId);
        if (info != null) {
            info.setContentDescription(getString(R.string.onboarding_mode_info_a11y, title));
            info.setOnClickListener(v -> showModeExplainer(mode, titleRes, explainerRes));
        }
    }

    private void showModeExplainer(@NonNull @Ops.Mode String mode, int titleRes, int explainerRes) {
        showOverSheet(new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle(titleRes)
                .setMessage(explainerRes)
                .setPositiveButton(R.string.onboarding_explainer_pick_this, (d, w) -> pick(mode))
                .setNegativeButton(R.string.close, null));
    }

    /**
     * Shows a dialog that closes with the sheet. A slow Root check can close the sheet while one is
     * up, and its buttons would then act on a sheet that's gone.
     */
    private void showOverSheet(@NonNull com.google.android.material.dialog.MaterialAlertDialogBuilder builder) {
        Dialog dialog = builder.create();
        mSheetDialogs.add(dialog);
        dialog.setOnDismissListener(d -> mSheetDialogs.remove(dialog));
        dialog.show();
    }

    private void dismissSheetDialogs() {
        for (Dialog dialog : new ArrayList<>(mSheetDialogs)) {
            dialog.dismiss();
        }
        mSheetDialogs.clear();
    }

    private void startWirelessAdbSetup() {
        // Setting up wireless debugging is a pick too, so a Root check still running loses to it
        mRootPicks.onPick(false);
        startWirelessAdbSetup(false, false);
    }

    private void startWirelessAdbSetup(boolean skipUsbDebuggingPreflight) {
        startWirelessAdbSetup(skipUsbDebuggingPreflight, true);
    }

    private void startWirelessAdbSetup(boolean skipUsbDebuggingPreflight, boolean skipTcpipPrompt) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            showOverSheet(new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.onboarding_mode_adb_wifi_title)
                    .setMessage(R.string.onboarding_mode_adb_wifi_requires_android_11)
                    .setPositiveButton(R.string.onboarding_mode_adb_tcp_title, (d, w) -> commit(Ops.MODE_ADB_OVER_TCP))
                    .setNegativeButton(R.string.cancel, null));
            return;
        }
        if (!skipTcpipPrompt && mAdbTcpipSessionDetected) {
            showOverSheet(new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.onboarding_adb_tcpip_detected_title)
                    .setMessage(R.string.onboarding_adb_tcpip_detected_message)
                    .setPositiveButton(R.string.onboarding_adb_tcpip_use_existing,
                            (d, w) -> startExistingAdbTcpipSession())
                    .setNeutralButton(R.string.onboarding_mode_adb_wifi_setup,
                            (d, w) -> startWirelessAdbSetup(false, true))
                    .setNegativeButton(R.string.cancel, null));
            return;
        }
        if (!skipUsbDebuggingPreflight && !isUsbDebuggingEnabled()) {
            showOverSheet(new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.onboarding_adb_wifi_enable_usb_debugging_title)
                    .setMessage(R.string.onboarding_adb_wifi_enable_usb_debugging_message)
                    .setPositiveButton(R.string.open, (d, w) -> openDeveloperOptions())
                    .setNeutralButton(R.string.action_continue, (d, w) -> startWirelessAdbSetup(true, true))
                    .setNegativeButton(R.string.cancel, null));
            return;
        }
        FragmentActivity activity = requireActivity();
        Ops.AdbConnectionInterface callback = getWirelessSetupCallback(activity);
        Ops.setMode(Ops.MODE_ADB_WIFI);
        AppPref.set(AppPref.PrefKey.PREF_ONBOARDING_SHOWN_BOOL, true);
        mOnDismissCallback = null;
        dismissAllowingStateLoss();
        new Handler(Looper.getMainLooper()).post(() -> {
            if (ServerConfig.hasPairedAdbDevice()) {
                Ops.connectWirelessDebugging(activity, callback);
            } else {
                Ops.pairAdbInput(activity, callback);
            }
        });
    }

    private void startExistingAdbTcpipSession() {
        FragmentActivity activity = requireActivity();
        Ops.setMode(Ops.MODE_ADB_OVER_TCP);
        ServerConfig.setAdbPort(AdbTcpipProbe.DEFAULT_TCPIP_PORT);
        AppPref.set(AppPref.PrefKey.PREF_ONBOARDING_SHOWN_BOOL, true);
        mOnDismissCallback = null;
        dismissAllowingStateLoss();
        ThreadUtils.postOnBackgroundThread(() -> {
            int status = Ops.connectAdb(activity.getApplicationContext(),
                    AdbTcpipProbe.DEFAULT_TCPIP_PORT, Ops.STATUS_FAILURE);
            ThreadUtils.postOnMainThread(() -> handleAdbTcpipSetupStatus(activity, status));
        });
    }

    @NonNull
    private Ops.AdbConnectionInterface getWirelessSetupCallback(@NonNull FragmentActivity activity) {
        if (mWirelessSetupCallback != null) return mWirelessSetupCallback;
        mWirelessSetupCallback = new Ops.AdbConnectionInterface() {
            @Override
            public void connectAdb(int port) {
                ThreadUtils.postOnBackgroundThread(() -> {
                    int status = Ops.connectAdb(activity.getApplicationContext(), port, Ops.STATUS_FAILURE);
                    ThreadUtils.postOnMainThread(() -> handleWirelessSetupStatus(activity, status));
                });
            }

            @Override
            public void pairAdb() {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                    onStatusReceived(Ops.STATUS_FAILURE);
                    return;
                }
                ThreadUtils.postOnBackgroundThread(() -> {
                    int status = Ops.pairAdb(activity.getApplicationContext());
                    ThreadUtils.postOnMainThread(() -> handleWirelessSetupStatus(activity, status));
                });
            }

            @Override
            public void onStatusReceived(int status) {
                ThreadUtils.postOnMainThread(() -> handleWirelessSetupStatus(activity, status));
            }
        };
        return mWirelessSetupCallback;
    }

    private void handleWirelessSetupStatus(@NonNull FragmentActivity activity, @Ops.Status int status) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        Ops.AdbConnectionInterface callback = getWirelessSetupCallback(activity);
        switch (status) {
            case Ops.STATUS_AUTO_CONNECT_WIRELESS_DEBUGGING:
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    ThreadUtils.postOnBackgroundThread(() -> {
                        int next = Ops.autoConnectWirelessDebugging(activity.getApplicationContext());
                        ThreadUtils.postOnMainThread(() -> handleWirelessSetupStatus(activity, next));
                    });
                }
                return;
            case Ops.STATUS_WIRELESS_DEBUGGING_CHOOSER_REQUIRED:
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Ops.connectWirelessDebugging(activity, callback);
                }
                return;
            case Ops.STATUS_ADB_CONNECT_REQUIRED:
                Ops.connectAdbInput(activity, callback);
                return;
            case Ops.STATUS_ADB_PAIRING_REQUIRED:
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Ops.pairAdbInput(activity, callback);
                }
                return;
            case Ops.STATUS_LOCAL_NETWORK_PERMISSION_REQUIRED:
                Ops.displayLocalNetworkPermissionMessage(activity, callback);
                return;
            case Ops.STATUS_FAILURE_ADB_NEED_MORE_PERMS:
                Ops.displayIncompleteUsbDebuggingMessage(activity, null);
                return;
            case Ops.STATUS_SUCCESS:
                UIUtils.displayShortToast(R.string.adb_pairing_connected);
                return;
            case Ops.STATUS_FAILURE_SERVER_START:
            case Ops.STATUS_FAILURE_SERVER_UNRESPONSIVE:
            case Ops.STATUS_FAILURE_SERVER_NOT_ACKNOWLEDGED:
                // Ops already told the user what went wrong
                return;
            case Ops.STATUS_FAILURE:
            default:
                UIUtils.displayShortToast(R.string.adb_pairing_not_finished);
        }
    }

    private void handleAdbTcpipSetupStatus(@NonNull FragmentActivity activity, @Ops.Status int status) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        switch (status) {
            case Ops.STATUS_SUCCESS:
                UIUtils.displayShortToast(R.string.adb_tcpip_connected);
                return;
            case Ops.STATUS_FAILURE_ADB_NEED_MORE_PERMS:
                Ops.displayIncompleteUsbDebuggingMessage(activity, null);
                return;
            case Ops.STATUS_LOCAL_NETWORK_PERMISSION_REQUIRED:
                Ops.displayLocalNetworkPermissionMessage(activity, getWirelessSetupCallback(activity));
                return;
            case Ops.STATUS_FAILURE_SERVER_START:
            case Ops.STATUS_FAILURE_SERVER_UNRESPONSIVE:
            case Ops.STATUS_FAILURE_SERVER_NOT_ACKNOWLEDGED:
                // Ops already told the user what went wrong
                return;
            case Ops.STATUS_FAILURE:
            default:
                UIUtils.displayShortToast(R.string.adb_tcpip_not_finished);
        }
    }

    /**
     * Wire the three "Next steps" tiles on the final onboarding card: jump to
     * Settings -> Privileges (Mode Doctor home), Permission Inspector, and
     * Settings -> Backup/Restore. Each tile dismisses the sheet on tap so the
     * destination screen is the user's next focus.
     */
    private void bindNextStepTiles(@NonNull View root) {
        bindNotificationPermissionTile(root);
        View privileges = root.findViewById(R.id.onboarding_next_step_privileges);
        if (privileges != null) {
            privileges.setOnClickListener(v -> launchNextStep(
                    io.github.muntashirakon.AppManager.settings.SettingsActivity
                            .getSettingsIntent(requireContext(), "privilege_health")));
        }
        View permInspector = root.findViewById(R.id.onboarding_next_step_permission_inspector);
        if (permInspector != null) {
            permInspector.setOnClickListener(v -> launchNextStep(new android.content.Intent(requireContext(),
                    io.github.muntashirakon.AppManager.permissions.PermissionInspectorActivity.class)));
        }
        View backup = root.findViewById(R.id.onboarding_next_step_backup);
        if (backup != null) {
            backup.setOnClickListener(v -> launchNextStep(
                    io.github.muntashirakon.AppManager.settings.SettingsActivity
                            .getSettingsIntent(requireContext(), "backup_restore_prefs")));
        }
    }

    private void launchNextStep(@NonNull android.content.Intent intent) {
        try {
            startActivity(intent);
        } catch (Exception ignored) {
            // Fall through; sheet stays open so the user can pick another tile.
            return;
        }
        // Mark onboarding as shown so a fresh-install user who explores the next
        // step does not get the wizard again on the next launch.
        AppPref.set(AppPref.PrefKey.PREF_ONBOARDING_SHOWN_BOOL, true);
        dismissAllowingStateLoss();
    }

    /** True when USB debugging (ADB over USB) is enabled in Developer options. */
    private boolean isUsbDebuggingEnabled() {
        try {
            return android.provider.Settings.Global.getInt(
                    requireContext().getContentResolver(), "adb_enabled", 0) != 0;
        } catch (Exception t) {
            return false;
        }
    }

    private void openDeveloperOptions() {
        try {
            startActivity(new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignore) {
        }
    }

    /**
     * True when Android 11+ Wireless Debugging is currently active. Returns false on
     * Android &lt; 11 (the setting key didn't exist) and on any read failure (we'd
     * rather show "not active" conservatively than mislead the user).
     */
    private boolean isWirelessDebuggingActive() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) {
            return false;
        }
        try {
            return android.provider.Settings.Global.getInt(
                    requireContext().getContentResolver(), "adb_wifi_enabled", 0) != 0;
        } catch (Exception t) {
            return false;
        }
    }

    /**
     * What to warn about when Root is picked, or 0 when root is already granted. It's an explicit
     * pick, so su is asked again: root granted in the root manager since su refused (the only way
     * on Magisk 31.1+, which never shows a prompt) is picked up without a restart.
     */
    @VisibleForTesting
    @WorkerThread
    @StringRes
    static int checkRootPick(@NonNull Context context) {
        try {
            RunnerUtils.retryRootGrant();
            if (Ops.hasRoot()) {
                return 0;
            }
            return RootManagerInfo.waitsForMagiskGrant(context) ? R.string.onboarding_mode_root_pick_magisk_grant_first
                    : R.string.onboarding_mode_root_pick_without_detection;
        } catch (NoShellException e) {
            // libsu couldn't start a shell at all, so there's no root to detect
            Log.w(TAG, "Could not check for root", e);
            return R.string.onboarding_mode_root_pick_without_detection;
        }
    }

    /**
     * Root taps share one su check, which can take seconds, and its answer is dropped when
     * something else was picked after the last Root tap.
     */
    @VisibleForTesting
    static final class RootPicks {
        private int mPicks;
        private int mLastRootPick;
        private boolean mChecking;

        /** Any pick. For Root, whether a su check has to start for it. */
        boolean onPick(boolean root) {
            ++mPicks;
            if (!root) {
                return false;
            }
            mLastRootPick = mPicks;
            if (mChecking) {
                return false;
            }
            mChecking = true;
            return true;
        }

        /** The su check finished. Whether its answer still stands. */
        boolean onChecked() {
            mChecking = false;
            return mLastRootPick == mPicks;
        }
    }

    private void pickRoot() {
        Context appContext = requireContext().getApplicationContext();
        ThreadUtils.postOnBackgroundThread(() -> {
            int warning = R.string.onboarding_mode_root_pick_without_detection;
            try {
                warning = checkRootPick(appContext);
            } finally {
                // Always answer, or every later Root tap would wait on a check that's gone
                int checked = warning;
                ThreadUtils.postOnMainThread(() -> onRootPickChecked(checked));
            }
        });
    }

    private void onRootPickChecked(@StringRes int warning) {
        // A sheet that's closing still counts as added until the fragment manager removes it
        Dialog sheet = getDialog();
        if (!mRootPicks.onChecked() || !isAdded() || sheet == null || !sheet.isShowing()) return;
        if (warning == 0) {
            commit(Ops.MODE_ROOT);
            return;
        }
        // Warn before committing to Root when su didn't grant it. Picking it anyway is
        // fine (some setups hide su until the first request), but the dialog lets the
        // user back out without burning the onboarding-shown flag.
        com.google.android.material.dialog.MaterialAlertDialogBuilder builder =
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.onboarding_mode_root_title)
                        .setMessage(warning)
                        .setPositiveButton(R.string.onboarding_explainer_pick_this,
                                (d, w) -> commit(Ops.MODE_ROOT))
                        .setNegativeButton(R.string.cancel, null);
        Intent magisk = warning == R.string.onboarding_mode_root_pick_magisk_grant_first
                ? RootManagerInfo.getMagiskLaunchIntent(requireContext()) : null;
        if (magisk != null) {
            builder.setNeutralButton(R.string.onboarding_mode_root_open_magisk,
                    (d, w) -> openRootManager(magisk));
        }
        showOverSheet(builder);
    }

    private void pick(@NonNull @Ops.Mode String mode) {
        boolean root = Ops.MODE_ROOT.equals(mode);
        if (mRootPicks.onPick(root)) {
            pickRoot();
        }
        if (root) {
            return;
        }
        if (Ops.MODE_ADB_WIFI.equals(mode)) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                showOverSheet(new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.onboarding_mode_adb_wifi_title)
                        .setMessage(R.string.onboarding_mode_adb_wifi_requires_android_11)
                        .setPositiveButton(R.string.onboarding_mode_adb_tcp_title, (d, w) -> commit(Ops.MODE_ADB_OVER_TCP))
                        .setNegativeButton(R.string.cancel, null));
                return;
            }
            if (!isWirelessDebuggingActive() || !ServerConfig.hasPairedAdbDevice()) {
                showOverSheet(new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.onboarding_mode_adb_wifi_title)
                        .setMessage(R.string.onboarding_mode_adb_wifi_setup_prompt)
                        .setPositiveButton(R.string.onboarding_mode_adb_wifi_setup, (d, w) -> startWirelessAdbSetup())
                        .setNeutralButton(R.string.onboarding_mode_adb_wifi_pick_only, (d, w) -> commit(mode))
                        .setNegativeButton(R.string.cancel, null));
                return;
            }
        }
        commit(mode);
    }

    @Override
    public void onResume() {
        super.onResume();
        // Re-bind cached capability badges when the wizard regains focus without
        // shelling out or probing ADB again. Users can tap Re-check for a fresh read.
        if (mBoundView != null) {
            refreshCapabilityStatuses(mBoundView, false);
        }
    }

    private void bindNotificationPermissionTile(@NonNull View root) {
        View notifications = root.findViewById(R.id.onboarding_next_step_notifications);
        if (notifications == null) return;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || hasPostNotificationsPermission()) {
            notifications.setVisibility(View.GONE);
            notifications.setOnClickListener(null);
            return;
        }
        notifications.setVisibility(View.VISIBLE);
        notifications.setOnClickListener(v -> requestNotificationPermission(root));
    }

    private void maybePromptForNotificationPermission(@NonNull View root) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || mNotificationPermissionPromptShown
                || hasPostNotificationsPermission()) {
            return;
        }
        mNotificationPermissionPromptShown = true;
        root.post(() -> {
            if (isAdded()) {
                requestNotificationPermission(root);
            }
        });
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private static boolean hasPostNotificationsPermission() {
        return SelfPermissions.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS);
    }

    private void requestNotificationPermission(@NonNull View root) {
        FragmentActivity activity = requireActivity();
        NotificationUtils.requestPostNotificationsForWorkflow(activity,
                R.string.onboarding_notification_permission_title,
                R.string.onboarding_notification_permission_message,
                () -> {
                    if (isAdded()) {
                        bindNotificationPermissionTile(root);
                    }
                });
    }

    @Override
    public void onDestroyView() {
        cancelProbeTimeout();
        mProbeCoordinator.tearDown();
        dismissSheetDialogs();
        mWirelessSetupCallback = null;
        mBoundView = null;
        super.onDestroyView();
    }

    private void commit(@NonNull @Ops.Mode String mode) {
        Ops.setMode(mode);
        AppPref.set(AppPref.PrefKey.PREF_ONBOARDING_SHOWN_BOOL, true);
        // Saving alone kept the session on whatever the startup check had connected, so a No root
        // pick on a device with ADB over TCP still ran everything as shell until the next start.
        // Wireless ADB picked without setup pairs on the next launch, as its prompt says.
        FragmentActivity activity = getActivity();
        if (activity != null && !Ops.MODE_ADB_WIFI.equals(mode)) {
            new ViewModelProvider(activity).get(SecurityAndOpsViewModel.class).applyPickedMode();
        }
        dismissAllowingStateLoss();
    }

    @Override
    public void onCancel(@NonNull android.content.DialogInterface dialog) {
        // Cancelling without picking still counts as "shown" — don't bother the user
        // again. They land on Auto by default which auto-detects at runtime anyway.
        AppPref.set(AppPref.PrefKey.PREF_ONBOARDING_SHOWN_BOOL, true);
        super.onCancel(dialog);
    }

    private static final class CapabilitySnapshot {
        boolean rootAvailable;
        boolean shizukuRecommendedVersion;
        @Nullable
        String shizukuVersionName;
        boolean shizukuHasPermission;
        boolean shizukuRootBacked;
        boolean shizukuSupportsUserService;
        @Nullable
        ShizukuBridge.OemCompatibilityWarning shizukuOemWarning;
        boolean shizukuAndroid17Risk;
        boolean shizukuOfferAutoStart;
        @NonNull
        DhizukuBridge.Result dhizukuResult;
        @Nullable
        DhizukuState dhizukuState;
        boolean wirelessDebuggingActive;
        boolean hasPairedAdbDevice;
        boolean usbDebuggingEnabled;
        boolean adbTcpipSessionDetected;
        @Nullable
        RootManagerInfo rootManagerInfo;
    }
}
