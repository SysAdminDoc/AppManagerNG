// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.onboarding;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.EnumSet;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.onboarding.OnboardingFragment.AsyncProbe;
import io.github.muntashirakon.AppManager.onboarding.OnboardingFragment.ProbeCoordinator;
import io.github.muntashirakon.AppManager.settings.Ops;

public class OnboardingFragmentTest {
    @Test
    public void isSecurityPatchBeforeComparesIsoPatchDates() {
        assertTrue(OnboardingFragment.isSecurityPatchBefore("2026-04-01", "2026-05-01"));
        assertFalse(OnboardingFragment.isSecurityPatchBefore("2026-05-01", "2026-05-01"));
        assertFalse(OnboardingFragment.isSecurityPatchBefore("2026-06-01", "2026-05-01"));
    }

    @Test
    public void isSecurityPatchBeforeIgnoresUnknownPatchDates() {
        assertFalse(OnboardingFragment.isSecurityPatchBefore("", "2026-05-01"));
        assertFalse(OnboardingFragment.isSecurityPatchBefore(null, "2026-05-01"));
        assertFalse(OnboardingFragment.isSecurityPatchBefore("2026-5-1", "2026-05-01"));
        assertFalse(OnboardingFragment.isSecurityPatchBefore("2026-04-01", "unknown"));
    }

    @Test
    public void capabilityProbeRunsOnlyForMissingSnapshotOrForcedRefresh() {
        Object cachedSnapshot = new Object();

        assertTrue(OnboardingFragment.shouldRunCapabilityProbe(false, null));
        assertTrue(OnboardingFragment.shouldRunCapabilityProbe(true, cachedSnapshot));
        assertFalse(OnboardingFragment.shouldRunCapabilityProbe(false, cachedSnapshot));
    }

    @Test
    public void notificationPermissionPromptIsAndroid13OnlyAndOneShot() {
        assertTrue(OnboardingFragment.shouldPromptForNotificationPermission(33, false, false));
        assertFalse(OnboardingFragment.shouldPromptForNotificationPermission(32, false, false));
        assertFalse(OnboardingFragment.shouldPromptForNotificationPermission(33, true, false));
        assertFalse(OnboardingFragment.shouldPromptForNotificationPermission(33, false, true));
    }

    @Test
    public void confidenceModeStatusReflectsCurrentModeReadiness() {
        assertEquals(R.string.onboarding_confidence_mode_root_ready,
                OnboardingFragment.getConfidenceModeStatusRes(Ops.MODE_ROOT, true, false, false, false));
        assertEquals(R.string.onboarding_confidence_mode_root_pending,
                OnboardingFragment.getConfidenceModeStatusRes(Ops.MODE_ROOT, false, false, false, false));
        assertEquals(R.string.onboarding_confidence_mode_shizuku_ready,
                OnboardingFragment.getConfidenceModeStatusRes(Ops.MODE_SHIZUKU, false, true, false, false));
        assertEquals(R.string.onboarding_confidence_mode_adb_pending,
                OnboardingFragment.getConfidenceModeStatusRes(Ops.MODE_ADB_WIFI, false, false, false, false));
        assertEquals(R.string.onboarding_confidence_mode_no_root,
                OnboardingFragment.getConfidenceModeStatusRes(Ops.MODE_NO_ROOT, false, false, false, false));
        assertEquals(R.string.onboarding_confidence_mode_auto_ready,
                OnboardingFragment.getConfidenceModeStatusRes(Ops.MODE_AUTO, false, false, true, false));
        assertEquals(R.string.onboarding_confidence_mode_auto_pending,
                OnboardingFragment.getConfidenceModeStatusRes(Ops.MODE_AUTO, false, false, false, false));
    }

    @Test
    public void dhizukuNeverCountsAsShizukuReadiness() {
        assertEquals(R.string.onboarding_confidence_mode_shizuku_pending,
                OnboardingFragment.getConfidenceModeStatusRes(Ops.MODE_SHIZUKU, false, false, false, true));
    }

    @Test
    public void dhizukuIsNamedWhenNoShellModeIsReady() {
        assertEquals(R.string.onboarding_confidence_mode_no_root_dhizuku,
                OnboardingFragment.getConfidenceModeStatusRes(Ops.MODE_NO_ROOT, false, false, false, true));
        assertEquals(R.string.onboarding_confidence_mode_no_root_dhizuku,
                OnboardingFragment.getConfidenceModeStatusRes(Ops.MODE_AUTO, false, false, false, true));
        // A ready shell mode already covers what Dhizuku does
        assertEquals(R.string.onboarding_confidence_mode_auto_ready,
                OnboardingFragment.getConfidenceModeStatusRes(Ops.MODE_AUTO, true, false, false, true));
    }

    @Test
    public void probeCoordinatorAnnouncesExactlyOnceAfterAllProbesComplete() {
        ProbeCoordinator coordinator = new ProbeCoordinator();
        int gen = coordinator.start(EnumSet.allOf(AsyncProbe.class), true);

        assertFalse(coordinator.consumeCompletionAnnouncement(gen));
        assertTrue(coordinator.onProbeFinished(gen, AsyncProbe.ROOT_MANAGER));
        assertFalse(coordinator.consumeCompletionAnnouncement(gen));
        assertTrue(coordinator.onProbeFinished(gen, AsyncProbe.ADB_TCPIP));
        assertFalse(coordinator.consumeCompletionAnnouncement(gen));
        assertTrue(coordinator.onProbeFinished(gen, AsyncProbe.DHIZUKU));
        assertTrue(coordinator.consumeCompletionAnnouncement(gen));
        assertFalse("Completion must announce at most once per generation",
                coordinator.consumeCompletionAnnouncement(gen));
    }

    @Test
    public void probeCoordinatorDiscardsStaleGenerationsAndTeardown() {
        ProbeCoordinator coordinator = new ProbeCoordinator();
        int gen1 = coordinator.start(EnumSet.allOf(AsyncProbe.class), true);
        int gen2 = coordinator.start(EnumSet.allOf(AsyncProbe.class), true);

        assertFalse("Stale generation probe must be rejected",
                coordinator.onProbeFinished(gen1, AsyncProbe.ROOT_MANAGER));
        assertFalse(coordinator.consumeCompletionAnnouncement(gen1));

        // Timeout settles remaining probes in gen2 once and permits announcement
        assertTrue(coordinator.onTimeout(gen2));
        assertFalse(coordinator.onTimeout(gen2));
        assertTrue(coordinator.consumeCompletionAnnouncement(gen2));

        // Teardown invalidates active generation
        int gen3 = coordinator.start(EnumSet.of(AsyncProbe.ROOT_MANAGER), true);
        coordinator.tearDown();
        assertFalse(coordinator.onProbeFinished(gen3, AsyncProbe.ROOT_MANAGER));
        assertFalse(coordinator.consumeCompletionAnnouncement(gen3));
    }
}
