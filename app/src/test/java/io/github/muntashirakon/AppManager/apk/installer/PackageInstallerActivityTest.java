// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.installer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Parcel;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.shadows.ShadowToast;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.apk.ApkSource;
import io.github.muntashirakon.AppManager.apk.CachedApkSource;
import io.github.muntashirakon.AppManager.settings.Ops;
import io.github.muntashirakon.AppManager.utils.Utils;

@RunWith(RobolectricTestRunner.class)
public class PackageInstallerActivityTest {
    private static final String MIME_APK = "application/vnd.android.package-archive";

    @Test
    public void aBatchStopsOnAnApkWithNoNativeCodeForThisDevice() {
        InstallDependencyChecker.Issue minSdk = new InstallDependencyChecker.Issue(
                InstallDependencyChecker.IssueKind.MIN_SDK_TOO_HIGH, 36, 34);
        InstallDependencyChecker.Issue abiSplit = new InstallDependencyChecker.Issue(
                InstallDependencyChecker.IssueKind.INCOMPATIBLE_ABI_SPLIT, 0, 0, Collections.singletonList("x86"));
        InstallDependencyChecker.Issue nativeAbi = InstallDependencyChecker.checkNativeAbis(
                Collections.singletonList("x86_64"), Collections.singletonList("arm64-v8a"));
        assertNotNull(nativeAbi);
        List<InstallDependencyChecker.Issue> all = Arrays.asList(minSdk, abiSplit, nativeAbi);

        // A single APK installed on its own listed these in its install confirmation
        assertTrue(PackageInstallerActivity.selectCompatibilityWarnings(all, false, false).isEmpty());
        // A batch only asks about a downgrade, and an x86_64-only APK went straight to the system
        assertEquals(Collections.singletonList(nativeAbi),
                PackageInstallerActivity.selectCompatibilityWarnings(all, false, true));
        assertEquals(Arrays.asList(abiSplit, nativeAbi),
                PackageInstallerActivity.selectCompatibilityWarnings(all, true, false));
        assertEquals(Arrays.asList(abiSplit, nativeAbi),
                PackageInstallerActivity.selectCompatibilityWarnings(all, true, true));
    }

    @Test
    public void getBatchInstallInstanceCopiesUrisBeforeBuildingIntent() {
        Uri first = Uri.parse("content://example.test/apk/one.apk");
        Uri second = Uri.parse("content://example.test/apk/two.apks");
        Uri replacement = Uri.parse("content://example.test/apk/replacement.apk");
        ArrayList<Uri> input = new ArrayList<>(Arrays.asList(first, second));

        Intent intent = PackageInstallerActivity.getBatchInstallInstance(RuntimeEnvironment.getApplication(), input);

        input.clear();
        input.add(replacement);
        List<Uri> streams = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
        assertNotNull(streams);
        assertEquals(Arrays.asList(first, second), streams);
        assertNotNull(intent.getClipData());
        assertEquals(2, intent.getClipData().getItemCount());
        assertEquals(first, intent.getClipData().getItemAt(0).getUri());
        assertEquals(second, intent.getClipData().getItemAt(1).getUri());
        assertTrue((intent.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
        assertTrue(PackageInstallerActivity.isBatchRequest(intent));
    }

    @Test
    public void getBatchInstallInstanceRejectsNullUri() {
        ArrayList<Uri> input = new ArrayList<>();
        input.add(null);

        assertThrows(IllegalArgumentException.class,
                () -> PackageInstallerActivity.getBatchInstallInstance(RuntimeEnvironment.getApplication(), input));
    }

    @Test
    public void batchInstanceForASourceCarriesThatSource() throws IOException {
        File apk = newCacheFile();
        CachedApkSource source = ApkSource.getOwnedCachedApkSource(apk, MIME_APK);

        Intent intent = PackageInstallerActivity.getBatchInstallInstance(RuntimeEnvironment.getApplication(), source);

        assertTrue(PackageInstallerActivity.isBatchRequest(intent));
        List<ApkQueueItem> items = PackageInstallerActivity.queueItemsFrom(intent, null);
        assertEquals(1, items.size());
        ApkSource queued = items.get(0).getApkSource();
        assertTrue(queued instanceof CachedApkSource);
        assertEquals(Uri.fromFile(apk), queued.getUri());
        assertEquals(apk, ((CachedApkSource) queued).getCachedFile());
    }

    @Test
    public void aSourceSentToARunningInstallerIsQueued() throws IOException {
        Intent intent = PackageInstallerActivity.getBatchInstallInstance(RuntimeEnvironment.getApplication(),
                ApkSource.getOwnedCachedApkSource(newCacheFile(), MIME_APK));
        PackageInstallerActivity activity = Robolectric.buildActivity(PackageInstallerActivity.class).get();
        assertFalse(activity.hasNext());

        activity.onNewIntent(intent);

        assertTrue("A second app sent while the installer is open must not be dropped", activity.hasNext());
        assertEquals(RuntimeEnvironment.getApplication().getString(R.string.added_to_queue),
                ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void bringingTheInstallerBackDoesNotSayAnythingWasQueued() {
        PackageInstallerActivity activity = Robolectric.buildActivity(PackageInstallerActivity.class).get();

        // A launch with nothing to install (the installer brought to the front) queued nothing
        // but still toasted "Added to queue"
        activity.onNewIntent(new Intent(RuntimeEnvironment.getApplication(), PackageInstallerActivity.class));

        assertFalse(activity.hasNext());
        assertNull(ShadowToast.getLatestToast());
    }

    @Test
    public void onlyTheAppItselfCanSkipTheInstallPrompt() throws IOException {
        // The installer is exported, so any app can send it an APK along with the batch flag.
        // In root or ADB mode that installed the APK with no prompt at all.
        Intent fromAnotherApp = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(Uri.parse("content://other.test/apk/payload.apk"), MIME_APK)
                .putExtra(PackageInstallerActivity.EXTRA_BATCH_INSTALL, true);
        assertFalse(PackageInstallerActivity.isBatchRequest(fromAnotherApp));
        fromAnotherApp.putExtra(PackageInstallerActivity.EXTRA_BATCH_INSTALL, "a guess");
        assertFalse(PackageInstallerActivity.isBatchRequest(fromAnotherApp));
        assertFalse(PackageInstallerActivity.isBatchRequest(PackageInstallerActivity.getLaunchableInstance(
                RuntimeEnvironment.getApplication(), ApkSource.getOwnedCachedApkSource(newCacheFile(), MIME_APK))));

        // The file manager and Local sync build their batches here and still skip it
        ArrayList<Uri> uris = new ArrayList<>(Collections.singletonList(Uri.parse("content://example.test/a.apk")));
        assertTrue(PackageInstallerActivity.isBatchRequest(
                PackageInstallerActivity.getBatchInstallInstance(RuntimeEnvironment.getApplication(), uris)));
        Intent fromLocalSync = PackageInstallerActivity.getBatchInstallInstance(RuntimeEnvironment.getApplication(),
                ApkSource.getOwnedCachedApkSource(newCacheFile(), MIME_APK));
        assertTrue(PackageInstallerActivity.isBatchRequest(fromLocalSync));

        // Batch mode also stuck to the activity, so an APK another app sent while a batch was
        // running went in without a prompt too
        PackageInstallerActivity activity = Robolectric.buildActivity(PackageInstallerActivity.class).get();
        activity.onNewIntent(fromLocalSync);
        activity.onNewIntent(fromAnotherApp);
        assertEquals("An APK from another app must get the usual prompt",
                Arrays.asList(true, false), activity.queuedItemsSkippingPrompt());
    }

    @Test
    public void ownedCacheFileSurvivesParcelingAndIsDeletedOnCleanup() throws IOException {
        File apk = newCacheFile();
        CachedApkSource source = ApkSource.getOwnedCachedApkSource(apk, MIME_APK);
        Parcel parcel = Parcel.obtain();
        CachedApkSource copy;
        try {
            source.writeToParcel(parcel, 0);
            parcel.setDataPosition(0);
            copy = CachedApkSource.CREATOR.createFromParcel(parcel);
        } finally {
            parcel.recycle();
        }
        assertEquals(apk.getAbsoluteFile(), copy.getCachedFile());

        copy.cleanup();

        assertFalse(apk.exists());
        assertNull(copy.getCachedFile());
    }

    @Test
    public void developerVerificationAdbRetryAllowsCachedApkSource() {
        ApkQueueItem item = ApkQueueItem.fromApkSource(ApkSource.getApkSource(
                Uri.parse("content://example.test/apk/blocked.apk"),
                "application/vnd.android.package-archive"));

        assertTrue(PackageInstallerActivity.canRetryDeveloperVerificationFailureViaAdb(
                "INSTALL_FAILED_ABORTED\nDeveloper verification: developer identity blocked or unverified (DEVELOPER_BLOCKED)",
                item,
                true));
    }

    @Test
    public void developerVerificationAdbRetryRequiresVerifierReasonAndAdb() {
        ApkQueueItem item = ApkQueueItem.fromApkSource(ApkSource.getApkSource(
                Uri.parse("file:///sdcard/Download/app.apk"),
                "application/vnd.android.package-archive"));

        assertEquals(false, PackageInstallerActivity.canRetryDeveloperVerificationFailureViaAdb(
                "INSTALL_FAILED_ABORTED",
                item,
                true));
        assertEquals(false, PackageInstallerActivity.canRetryDeveloperVerificationFailureViaAdb(
                "Developer verification: network unavailable during developer verification (NETWORK_UNAVAILABLE)",
                item,
                false));
    }

    @Test
    public void developerVerificationAdbRetryRejectsInstallExistingItems() {
        Intent intent = new Intent().setData(Uri.parse("package:com.example.blocked"));
        ApkQueueItem installExistingItem = ApkQueueItem.fromIntent(intent, null).get(0);

        assertEquals(false, PackageInstallerActivity.canRetryDeveloperVerificationFailureViaAdb(
                "Developer verification: developer identity blocked or unverified (DEVELOPER_BLOCKED)",
                installExistingItem,
                true));
    }

    @Test
    public void isDowngradeDetectsLowerQueuedVersion() {
        PackageInfo installed = packageInfo(12);
        PackageInfo queued = packageInfo(7);

        assertTrue(PackageInstallerActivity.isDowngrade(installed, queued));
    }

    @Test
    public void isDowngradeRejectsSameOrNewerQueuedVersion() {
        assertEquals(false, PackageInstallerActivity.isDowngrade(packageInfo(12), packageInfo(12)));
        assertEquals(false, PackageInstallerActivity.isDowngrade(packageInfo(12), packageInfo(13)));
        assertEquals(false, PackageInstallerActivity.isDowngrade(null, packageInfo(7)));
        assertEquals(false, PackageInstallerActivity.isDowngrade(packageInfo(12), null));
    }

    @Test
    public void installsSentWhileTheLockScreenIsUpEachRunOnceInOrder() {
        Uri first = Uri.parse("content://example.test/apk/first.apk");
        Uri second = Uri.parse("content://example.test/apk/second.apk");
        Context context = RuntimeEnvironment.getApplication();
        Ops.setAuthenticated(context, false);
        Intent launch = new Intent(Intent.ACTION_VIEW).setDataAndType(first, MIME_APK)
                .setClass(context, PackageInstallerActivity.class);
        ActivityController<PackageInstallerActivity> controller =
                Robolectric.buildActivity(PackageInstallerActivity.class, launch).create();
        try {
            PackageInstallerActivity activity = controller.get();

            // Another app sends an APK while the app lock screen is still up
            activity.onNewIntent(new Intent(Intent.ACTION_VIEW).setDataAndType(second, MIME_APK));
            assertFalse("nothing is queued before the lock screen is passed", activity.hasNext());
            assertNull(ShadowToast.getLatestToast());

            // The lock screen is passed. The first APK used to be lost and the second queued twice.
            activity.onAuthenticated(null);

            List<Uri> queued = new ArrayList<>();
            for (ApkQueueItem item : activity.queuedItems()) {
                queued.add(item.getApkSource().getUri());
            }
            assertEquals(Arrays.asList(first, second), queued);
            assertEquals(context.getString(R.string.added_to_queue), ShadowToast.getTextOfLatestToast());
        } finally {
            controller.destroy();
            Ops.setAuthenticated(context, false);
        }
    }

    @Test
    public void anApkSentWhileLockedIsCreditedToTheAppThatSentIt() throws Exception {
        Uri first = Uri.parse("content://example.test/apk/first.apk");
        Uri second = Uri.parse("content://example.test/apk/second.apk");
        Context context = RuntimeEnvironment.getApplication();
        Ops.setAuthenticated(context, false);
        Intent launch = new Intent(Intent.ACTION_VIEW).setDataAndType(first, MIME_APK)
                .setClass(context, PackageInstallerActivity.class);
        ActivityController<PackageInstallerActivity> controller =
                Robolectric.buildActivity(PackageInstallerActivity.class, launch).create();
        try {
            PackageInstallerActivity activity = controller.get();
            String launcher = Utils.getRealReferrer(activity);
            assertNotEquals("com.example.sender", launcher);
            deliverFrom(activity, new Intent(Intent.ACTION_VIEW).setDataAndType(second, MIME_APK),
                    "com.example.sender");

            activity.onAuthenticated(null);

            // Android forgets who sent a new intent once onNewIntent returns, so asking after the
            // lock screen credited the second APK to whoever launched the installer
            assertEquals(Arrays.asList(first, second), queuedUris(activity));
            assertEquals(Arrays.asList(launcher, "com.example.sender"), queuedSenders(activity));
        } finally {
            controller.destroy();
            Ops.setAuthenticated(context, false);
        }
    }

    @Test
    public void installsSentWhileLockedSurviveTheActivityBeingRecreated() throws Exception {
        Uri first = Uri.parse("content://example.test/apk/first.apk");
        Uri second = Uri.parse("content://example.test/apk/second.apk");
        Uri third = Uri.parse("content://example.test/apk/third.apk");
        Context context = RuntimeEnvironment.getApplication();
        Ops.setAuthenticated(context, false);
        Intent launch = new Intent(Intent.ACTION_VIEW).setDataAndType(first, MIME_APK)
                .setClass(context, PackageInstallerActivity.class);
        ActivityController<PackageInstallerActivity> locked =
                Robolectric.buildActivity(PackageInstallerActivity.class, launch).create();
        ActivityController<PackageInstallerActivity> lockedAgain = null;
        ActivityController<PackageInstallerActivity> unlocked = null;
        try {
            String launcher = Utils.getRealReferrer(locked.get());
            deliverFrom(locked.get(), new Intent(Intent.ACTION_VIEW).setDataAndType(second, MIME_APK),
                    "com.example.second");
            // Rotated, or the process stopped in the background, with the lock screen still up
            Bundle state = new Bundle();
            locked.saveInstanceState(state);
            locked.destroy();
            locked = null;
            state = parceled(state);
            lockedAgain = Robolectric.buildActivity(PackageInstallerActivity.class, launch)
                    .create(state).start().restoreInstanceState(state);
            deliverFrom(lockedAgain.get(), new Intent(Intent.ACTION_VIEW).setDataAndType(third, MIME_APK),
                    "com.example.third");
            // And again, before the lock screen was passed
            Bundle stateAgain = new Bundle();
            lockedAgain.saveInstanceState(stateAgain);
            lockedAgain.destroy();
            lockedAgain = null;
            Bundle restored = parceled(stateAgain);

            // The lock screen is passed by the time it comes back. Not started, so the installer
            // doesn't take the first APK off the queue before it's checked.
            Ops.setAuthenticated(context, true);
            unlocked = Robolectric.buildActivity(PackageInstallerActivity.class, launch)
                    .create(restored).restoreInstanceState(restored);
            PackageInstallerActivity activity = unlocked.get();

            assertEquals(Arrays.asList(first, second, third), queuedUris(activity));
            assertEquals(Arrays.asList(launcher, "com.example.second", "com.example.third"), queuedSenders(activity));
        } finally {
            if (locked != null) locked.destroy();
            if (lockedAgain != null) lockedAgain.destroy();
            if (unlocked != null) unlocked.destroy();
            Ops.setAuthenticated(context, false);
        }
    }

    @Test
    public void installsKeptAcrossARotationAreQueuedOnceWhenTheLockScreenIsPassed() throws Exception {
        Uri first = Uri.parse("content://example.test/apk/first.apk");
        Uri second = Uri.parse("content://example.test/apk/second.apk");
        Context context = RuntimeEnvironment.getApplication();
        Ops.setAuthenticated(context, false);
        Intent launch = new Intent(Intent.ACTION_VIEW).setDataAndType(first, MIME_APK)
                .setClass(context, PackageInstallerActivity.class);
        ActivityController<PackageInstallerActivity> locked =
                Robolectric.buildActivity(PackageInstallerActivity.class, launch).create();
        ActivityController<PackageInstallerActivity> rotated = null;
        try {
            String launcher = Utils.getRealReferrer(locked.get());
            deliverFrom(locked.get(), new Intent(Intent.ACTION_VIEW).setDataAndType(second, MIME_APK),
                    "com.example.second");
            Bundle state = new Bundle();
            locked.saveInstanceState(state);
            locked.destroy();
            locked = null;
            state = parceled(state);
            // Rotated with the lock screen up: onRestoreInstanceState reads the held APK back
            rotated = Robolectric.buildActivity(PackageInstallerActivity.class, launch)
                    .create(state).restoreInstanceState(state);
            PackageInstallerActivity activity = rotated.get();

            // Then the lock screen is passed, and onAuthenticated gets that same saved state
            Ops.setAuthenticated(context, true);
            activity.onAuthenticated(state);

            assertEquals(Arrays.asList(first, second), queuedUris(activity));
            assertEquals(Arrays.asList(launcher, "com.example.second"), queuedSenders(activity));
            // Nothing is left held, or the next rotation would queue it again
            Bundle after = new Bundle();
            rotated.saveInstanceState(after);
            assertFalse(after.containsKey("held_intents"));
        } finally {
            if (locked != null) locked.destroy();
            if (rotated != null) rotated.destroy();
            Ops.setAuthenticated(context, false);
        }
    }

    @Test
    public void anApkSentWhileLockedStillOpensTheInstallerWhenAConfirmationLaunchedIt() throws Exception {
        Uri apk = Uri.parse("content://example.test/apk/sent.apk");
        Context context = RuntimeEnvironment.getApplication();
        Ops.setAuthenticated(context, false);
        // An install this app started finished while the installer was closed, and Android wants
        // the user to confirm it
        Intent launch = new Intent(PackageInstallerActivity.ACTION_PACKAGE_INSTALLED)
                .setClass(context, PackageInstallerActivity.class)
                .putExtra(PackageInstaller.EXTRA_PACKAGE_NAME, "com.example.done");
        ActivityController<PackageInstallerActivity> controller =
                Robolectric.buildActivity(PackageInstallerActivity.class, launch).create();
        try {
            PackageInstallerActivity activity = controller.get();
            deliverFrom(activity, new Intent(Intent.ACTION_VIEW).setDataAndType(apk, MIME_APK),
                    "com.example.sender");

            activity.onAuthenticated(null);

            // The APK used to be queued on an installer that never set itself up, and the
            // confirmation's outcome then closed it with the APK still waiting
            assertEquals(Collections.singletonList(apk), queuedUris(activity));
            assertFalse(activity.isFinishing());
            assertNotNull(activity.getSupportFragmentManager().findFragmentByTag(InstallerDialogFragment.TAG));
        } finally {
            controller.destroy();
            Ops.setAuthenticated(context, false);
        }
    }

    @Test
    public void recreatingAfterUnlockKeepsCurrentAndQueuedApksWithoutDuplicating() throws Exception {
        Uri first = Uri.parse("content://example.test/apk/first.apk");
        Uri second = Uri.parse("content://example.test/apk/second.apk");
        Context context = RuntimeEnvironment.getApplication();
        Ops.setAuthenticated(context, true);
        Intent launch = new Intent(Intent.ACTION_VIEW).setDataAndType(first, MIME_APK)
                .setClass(context, PackageInstallerActivity.class);
        ActivityController<PackageInstallerActivity> controller =
                Robolectric.buildActivity(PackageInstallerActivity.class, launch).create().start().resume();
        ActivityController<PackageInstallerActivity> recreated = null;
        try {
            PackageInstallerActivity activity = controller.get();
            // First APK is now current (its dialog is up); queue a second APK while unlocked.
            deliverFrom(activity, new Intent(Intent.ACTION_VIEW).setDataAndType(second, MIME_APK),
                    "com.example.second");
            assertNotNull(activity.currentItem());
            assertEquals(first, activity.currentItem().getApkSource().getUri());
            assertEquals(Collections.singletonList(second), queuedUris(activity));

            // Simulate process-stop / activity recreation after unlock.
            Bundle state = new Bundle();
            controller.saveInstanceState(state);
            controller.pause().stop().destroy();
            controller = null;
            Bundle restored = parceled(state);

            recreated = Robolectric.buildActivity(PackageInstallerActivity.class, launch)
                    .create(restored).start().restoreInstanceState(restored).resume();
            PackageInstallerActivity next = recreated.get();

            assertNotNull(next.currentItem());
            assertEquals(first, next.currentItem().getApkSource().getUri());
            assertEquals("Second APK must stay queued without re-enqueueing launch intent",
                    Collections.singletonList(second), queuedUris(next));
            assertEquals(Collections.singletonList("com.example.second"), queuedSenders(next));
            // Cancelling the first advances to the second exactly once, then finishes.
            next.triggerCancel();
            assertNotNull(next.currentItem());
            assertEquals(second, next.currentItem().getApkSource().getUri());
            assertFalse(next.hasNext());
            next.triggerCancel();
            assertTrue(next.isFinishing());
        } finally {
            if (controller != null) controller.destroy();
            if (recreated != null) recreated.destroy();
            Ops.setAuthenticated(context, false);
        }
    }

    @Test
    public void recreatingAfterUnlockPreservesCachedApkFileAndBatchFlag() throws Exception {
        File cachedFirst = newCacheFile();
        File cachedSecond = newCacheFile();
        Context context = RuntimeEnvironment.getApplication();
        Ops.setAuthenticated(context, true);
        Intent launch = PackageInstallerActivity.getBatchInstallInstance(
                context, ApkSource.getOwnedCachedApkSource(cachedFirst, MIME_APK));
        ActivityController<PackageInstallerActivity> controller =
                Robolectric.buildActivity(PackageInstallerActivity.class, launch).create().start().resume();
        ActivityController<PackageInstallerActivity> recreated = null;
        try {
            PackageInstallerActivity activity = controller.get();
            activity.onNewIntent(PackageInstallerActivity.getBatchInstallInstance(
                    context, ApkSource.getOwnedCachedApkSource(cachedSecond, MIME_APK)));
            assertTrue(activity.isCurrentItemBatch());
            assertEquals(Collections.singletonList(true), activity.queuedItemsSkippingPrompt());

            Bundle state = new Bundle();
            controller.saveInstanceState(state);
            controller.pause().stop().destroy();
            controller = null;
            // Non-finishing destroy must NOT delete the owned cached APK needed after recreation.
            assertTrue("Cached APK file must survive recreation", cachedFirst.isFile());

            Bundle restored = parceled(state);
            recreated = Robolectric.buildActivity(PackageInstallerActivity.class, launch)
                    .create(restored).start().restoreInstanceState(restored).resume();
            PackageInstallerActivity next = recreated.get();

            assertTrue(next.isCurrentItemBatch());
            assertEquals(Collections.singletonList(true), next.queuedItemsSkippingPrompt());
            assertEquals(Uri.fromFile(cachedFirst), next.currentItem().getApkSource().getUri());
            assertEquals(Collections.singletonList(Uri.fromFile(cachedSecond)), queuedUris(next));
        } finally {
            if (controller != null) controller.destroy();
            if (recreated != null) recreated.destroy();
            cachedFirst.delete();
            cachedSecond.delete();
            Ops.setAuthenticated(context, false);
        }
    }

    @Test
    public void recreatingAfterConfirmationHandledDoesNotRelaunchConfirmation() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        Ops.setAuthenticated(context, true);
        Intent systemConfirm = registerFakeSystemConfirmActivity(context);
        Intent launch = new Intent(PackageInstallerActivity.ACTION_PACKAGE_INSTALLED)
                .setClass(context, PackageInstallerActivity.class)
                .putExtra(PackageInstaller.EXTRA_PACKAGE_NAME, "com.example.confirm")
                .putExtra(PackageInstaller.EXTRA_SESSION_ID, 42)
                .putExtra(Intent.EXTRA_INTENT, systemConfirm);

        ActivityController<PackageInstallerActivity> controller =
                Robolectric.buildActivity(PackageInstallerActivity.class, launch).create().start().resume();
        ActivityController<PackageInstallerActivity> recreated = null;
        try {
            PackageInstallerActivity activity = controller.get();
            ShadowActivity shadow = Shadows.shadowOf(activity);
            Intent started = shadow.getNextStartedActivity();
            assertNotNull("Initial confirmation launch should start system installer", started);
            assertNull("Only one confirmation launch expected initially", shadow.getNextStartedActivity());

            // Recreate while waiting for Android's confirmation screen.
            Bundle state = new Bundle();
            controller.saveInstanceState(state);
            controller.pause().stop().destroy();
            controller = null;
            Bundle restored = parceled(state);

            recreated = Robolectric.buildActivity(PackageInstallerActivity.class, launch)
                    .create(restored).start().restoreInstanceState(restored).resume();
            PackageInstallerActivity next = recreated.get();
            ShadowActivity nextShadow = Shadows.shadowOf(next);

            assertNull("Handled confirmation must not be launched a second time on recreate",
                    nextShadow.getNextStartedActivity());
            assertEquals(42, next.currentSessionId());
            assertEquals("com.example.confirm", next.currentPackageName());
        } finally {
            if (controller != null) controller.destroy();
            if (recreated != null) recreated.destroy();
            Ops.setAuthenticated(context, false);
        }
    }

    @Test
    public void recreatingAfterConfirmationDuringQueueKeepsApksAndSkipsRelaunch() throws Exception {
        Uri first = Uri.parse("content://example.test/apk/first.apk");
        Uri second = Uri.parse("content://example.test/apk/second.apk");
        Context context = RuntimeEnvironment.getApplication();
        Ops.setAuthenticated(context, true);
        Intent systemConfirm = registerFakeSystemConfirmActivity(context);
        Intent launch = new Intent(Intent.ACTION_VIEW).setDataAndType(first, MIME_APK)
                .setClass(context, PackageInstallerActivity.class);

        ActivityController<PackageInstallerActivity> controller =
                Robolectric.buildActivity(PackageInstallerActivity.class, launch).create().start().resume();
        ActivityController<PackageInstallerActivity> recreated = null;
        try {
            PackageInstallerActivity activity = controller.get();
            deliverFrom(activity, new Intent(Intent.ACTION_VIEW).setDataAndType(second, MIME_APK),
                    "com.example.second");
            Intent confirmDelivery = new Intent(PackageInstallerActivity.ACTION_PACKAGE_INSTALLED)
                    .putExtra(PackageInstaller.EXTRA_PACKAGE_NAME, "com.example.first")
                    .putExtra(PackageInstaller.EXTRA_SESSION_ID, 99)
                    .putExtra(Intent.EXTRA_INTENT, systemConfirm);
            activity.onNewIntent(confirmDelivery);

            ShadowActivity shadow = Shadows.shadowOf(activity);
            assertNotNull("Confirmation should launch once when delivered", shadow.getNextStartedActivity());

            // Recreate while the confirmation is up.
            Bundle state = new Bundle();
            controller.saveInstanceState(state);
            controller.pause().stop().destroy();
            controller = null;
            Bundle restored = parceled(state);

            recreated = Robolectric.buildActivity(PackageInstallerActivity.class, launch)
                    .create(restored).start().restoreInstanceState(restored).resume();
            PackageInstallerActivity next = recreated.get();
            ShadowActivity nextShadow = Shadows.shadowOf(next);

            assertNull("Confirmation must not be re-launched on recreate", nextShadow.getNextStartedActivity());
            assertEquals(99, next.currentSessionId());
            assertEquals("com.example.first", next.currentPackageName());
            assertNotNull(next.currentItem());
            assertEquals(first, next.currentItem().getApkSource().getUri());
            assertEquals(Collections.singletonList(second), queuedUris(next));
        } finally {
            if (controller != null) controller.destroy();
            if (recreated != null) recreated.destroy();
            Ops.setAuthenticated(context, false);
        }
    }

    @Test
    public void postAuthStateSurvivesRotationBehindLockScreenAfterProcessDeath() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        Uri first = Uri.parse("content://example/first-lock-rot.apk");
        Uri second = Uri.parse("content://example/second-lock-rot.apk");
        ActivityController<PackageInstallerActivity> controller = null;
        ActivityController<PackageInstallerActivity> locked = null;
        ActivityController<PackageInstallerActivity> unlocked = null;
        try {
            Ops.setAuthenticated(context, true);
            controller = Robolectric.buildActivity(PackageInstallerActivity.class,
                    PackageInstallerActivity.getLaunchableInstance(context, first));
            controller.create().start().resume();
            deliverFrom(controller.get(), PackageInstallerActivity.getLaunchableInstance(context, second),
                    "com.example.sender");
            Bundle saved = new Bundle();
            controller.pause().saveInstanceState(saved).stop();
            saved = parceled(saved);

            // Simulate process death + returning while locked, then rotating before unlock
            Ops.setAuthenticated(context, false);
            locked = Robolectric.buildActivity(PackageInstallerActivity.class,
                    PackageInstallerActivity.getLaunchableInstance(context, first));
            locked.create(saved).start().restoreInstanceState(saved);
            Bundle savedWhileLocked = new Bundle();
            locked.saveInstanceState(savedWhileLocked).stop();
            savedWhileLocked = parceled(savedWhileLocked);

            Ops.setAuthenticated(context, true);
            unlocked = Robolectric.buildActivity(PackageInstallerActivity.class,
                    PackageInstallerActivity.getLaunchableInstance(context, first));
            unlocked.create(savedWhileLocked).start().restoreInstanceState(savedWhileLocked).resume();
            org.robolectric.shadows.ShadowLooper.idleMainLooper();

            PackageInstallerActivity next = unlocked.get();
            assertNotNull(next.currentItem());
            assertEquals(first, next.currentItem().getApkSource().getUri());
            assertEquals(Collections.singletonList(second), queuedUris(next));
        } finally {
            if (controller != null) controller.destroy();
            if (locked != null) locked.destroy();
            if (unlocked != null) unlocked.destroy();
            Ops.setAuthenticated(context, false);
        }
    }

    @Test
    public void packageUninstalledLiveDataIsOneShotAndDoesNotReplayAfterRecreate() {
        PackageInstallerViewModel vm = new PackageInstallerViewModel(RuntimeEnvironment.getApplication());
        List<Boolean> firstObserver = new ArrayList<>();
        List<Boolean> secondObserver = new ArrayList<>();
        androidx.lifecycle.LifecycleRegistry lifecycle1 = new androidx.lifecycle.LifecycleRegistry(
                () -> null);
        androidx.lifecycle.LifecycleOwner owner1 = () -> lifecycle1;
        androidx.lifecycle.LifecycleRegistry owner1Registry = new androidx.lifecycle.LifecycleRegistry(owner1);
        owner1Registry.setCurrentState(androidx.lifecycle.Lifecycle.State.RESUMED);
        androidx.lifecycle.LifecycleOwner realOwner1 = () -> owner1Registry;

        vm.packageUninstalledLiveData().observe(realOwner1, firstObserver::add);
        ((androidx.lifecycle.MutableLiveData<Boolean>) vm.packageUninstalledLiveData()).setValue(Boolean.TRUE);
        assertEquals(Collections.singletonList(Boolean.TRUE), firstObserver);

        // Simulate activity recreation: a new observer attaches to the surviving ViewModel
        androidx.lifecycle.LifecycleRegistry owner2Registry = new androidx.lifecycle.LifecycleRegistry(() -> null);
        androidx.lifecycle.LifecycleOwner realOwner2 = () -> owner2Registry;
        androidx.lifecycle.LifecycleRegistry realOwner2Reg = new androidx.lifecycle.LifecycleRegistry(realOwner2);
        realOwner2Reg.setCurrentState(androidx.lifecycle.Lifecycle.State.RESUMED);
        androidx.lifecycle.LifecycleOwner owner2 = () -> realOwner2Reg;

        vm.packageUninstalledLiveData().observe(owner2, secondObserver::add);
        assertTrue("Reinstall uninstall result must not replay to a recreated activity",
                secondObserver.isEmpty());
    }

    private static Intent registerFakeSystemConfirmActivity(Context context) {
        ComponentName component = new ComponentName("com.android.packageinstaller",
                "com.android.packageinstaller.InstallStart");
        Intent confirmIntent = new Intent(Intent.ACTION_VIEW).setComponent(component);
        ShadowPackageManager spm = Shadows.shadowOf(context.getPackageManager());
        ActivityInfo ai = new ActivityInfo();
        ai.packageName = component.getPackageName();
        ai.name = component.getClassName();
        ai.applicationInfo = new ApplicationInfo();
        ai.applicationInfo.packageName = component.getPackageName();
        ai.applicationInfo.flags = ApplicationInfo.FLAG_SYSTEM;
        ResolveInfo ri = new ResolveInfo();
        ri.activityInfo = ai;
        spm.addResolveInfoForIntent(confirmIntent, ri);
        return confirmIntent;
    }

    /** How Android delivers a new intent: it names the sender only while onNewIntent runs. */
    private static void deliverFrom(Activity activity, Intent intent, String sender) throws Exception {
        Class<?> referrerIntent = Class.forName("com.android.internal.content.ReferrerIntent");
        Object delivered = referrerIntent.getConstructor(Intent.class, String.class).newInstance(intent, sender);
        Instrumentation.class.getMethod("callActivityOnNewIntent", Activity.class, referrerIntent)
                .invoke(new Instrumentation(), activity, delivered);
    }

    private static List<Uri> queuedUris(PackageInstallerActivity activity) {
        List<Uri> uris = new ArrayList<>();
        for (ApkQueueItem item : activity.queuedItems()) {
            uris.add(item.getApkSource().getUri());
        }
        return uris;
    }

    private static List<String> queuedSenders(PackageInstallerActivity activity) {
        List<String> senders = new ArrayList<>();
        for (ApkQueueItem item : activity.queuedItems()) {
            InstallerOptions options = InstallerOptions.getDefault();
            item.setInstallerOptions(options);
            senders.add(options.getOriginatingPackage());
        }
        return senders;
    }

    private static Bundle parceled(Bundle state) {
        Parcel parcel = Parcel.obtain();
        try {
            parcel.writeBundle(state);
            parcel.setDataPosition(0);
            return parcel.readBundle(PackageInstallerActivityTest.class.getClassLoader());
        } finally {
            parcel.recycle();
        }
    }

    private static File newCacheFile() throws IOException {
        File file = File.createTempFile("sync-", ".apk", RuntimeEnvironment.getApplication().getCacheDir());
        assertTrue(file.isFile());
        return file;
    }

    private static PackageInfo packageInfo(int versionCode) {
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.versionCode = versionCode;
        return packageInfo;
    }
}
