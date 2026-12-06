// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.installer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Looper;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowApplicationPackageManager;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLog;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.settings.Ops;
import io.github.muntashirakon.io.IoUtils;
import io.github.muntashirakon.test.shadows.ShadowAhoCorasick;

/**
 * Installing a split bundle (.xapk, .apks, .apkm) used to end on "Undefined: App installed" (#118):
 * the split signer check put the dialog back into its blank loading state, title included, and
 * nothing set the title again before the result.
 */
@RunWith(RobolectricTestRunner.class)
public class InstallerBundleTitleTest {
    private static final long WAIT_MS = 60_000;

    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    @Config(shadows = {InstallerBundleTitleTest.ShadowArchiveParserWithoutSigners.class, ShadowAhoCorasick.class})
    public void aBundleKeepsItsAppNameThroughTheInstallAndOnTheResult() throws Exception {
        Application context = RuntimeEnvironment.getApplication();
        String undefined = context.getString(R.string._undefined);
        File bundle = copyFixture(temporaryFolder.newFile("AppManager_v2.5.22.apks"));
        Ops.setAuthenticated(context, true);
        // The screen binds the install service and casts its binder, as on a device. Robolectric
        // hands a null binder to a service nobody registered, so register the real one (never started).
        PackageInstallerService service = Robolectric.buildService(PackageInstallerService.class).get();
        shadowOf(context).setComponentNameAndServiceForBindService(
                new ComponentName(context, PackageInstallerService.class),
                service.onBind(new Intent(context, PackageInstallerService.class)));
        Intent launch = new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(bundle), "application/x-apks")
                .setClass(context, PackageInstallerActivity.class);
        ActivityController<PackageInstallerActivity> controller =
                Robolectric.buildActivity(PackageInstallerActivity.class, launch).create().start().resume();
        try {
            // Already unlocked, so create() ran onAuthenticated; a second call would open a second,
            // blank installer dialog and the test would watch that one
            PackageInstallerActivity activity = controller.get();
            String label = waitForTitleOtherThan(undefined);
            assertNotNull("The bundle never finished loading", label);
            // A failed load names the file instead of the app; say why so a failure here is readable
            assertNotEquals("The bundle didn't load: " + loadFailure(), bundle.getName(), label);

            activity.triggerInstall();
            assertEquals("The title changed while the split signers were checked" + shownDialog(), label, title());

            activity.showInstallationFinishedDialog("io.github.muntashirakon.AppManager",
                    PackageInstallerCompat.STATUS_SUCCESS, null, null);
            assertEquals("The result must name the app", label, title());
            assertNotEquals(undefined, title());
        } finally {
            controller.pause().stop().destroy();
            Ops.setAuthenticated(context, false);
        }
    }

    @Nullable
    private static String waitForTitleOtherThan(@NonNull String undefined) throws InterruptedException {
        long deadline = System.nanoTime() + WAIT_MS * 1_000_000L;
        while (System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle();
            String title = title();
            if (title != null && !title.isEmpty() && !title.equals(undefined)) {
                return title;
            }
            Thread.sleep(50);
        }
        return null;
    }

    /**
     * Android's signature verifier maps the APK through java.nio.DirectByteBuffer, a class the host
     * JDK keeps to itself, so on the host it fails with IllegalAccessError and the bundle never
     * loads. A device has no such limit. The host reads the package without its signers, which
     * nothing in this test looks at.
     */
    @Implements(className = "android.app.ApplicationPackageManager", isInAndroidSdk = false)
    public static class ShadowArchiveParserWithoutSigners extends ShadowApplicationPackageManager {
        @SuppressWarnings("deprecation")
        @Implementation
        @Override
        protected PackageInfo getPackageArchiveInfo(String archiveFilePath, int flags) {
            return super.getPackageArchiveInfo(archiveFilePath,
                    flags & ~(PackageManager.GET_SIGNATURES | PackageManager.GET_SIGNING_CERTIFICATES));
        }
    }

    /** Names the dialog in front when it isn't the installer's, which has no title view of its own. */
    @NonNull
    private static String shownDialog() {
        Dialog dialog = ShadowDialog.getLatestDialog();
        if (dialog == null || title() != null) {
            return "";
        }
        return " (in front: " + dialog.getClass().getSimpleName() + " \"" + shadowOf(dialog).getTitle() + "\")";
    }

    @NonNull
    private static String loadFailure() {
        StringBuilder failure = new StringBuilder();
        for (ShadowLog.LogItem item : ShadowLog.getLogsForTag("PIVM")) {
            failure.append(item.msg);
            if (item.throwable != null) {
                StringWriter trace = new StringWriter();
                item.throwable.printStackTrace(new PrintWriter(trace));
                failure.append(System.lineSeparator()).append(trace);
            }
        }
        return failure.length() > 0 ? failure.toString() : "nothing logged";
    }

    @Nullable
    private static String title() {
        Dialog dialog = ShadowDialog.getLatestDialog();
        if (dialog == null) {
            return null;
        }
        TextView title = dialog.findViewById(io.github.muntashirakon.ui.R.id.title);
        return title != null ? String.valueOf(title.getText()) : null;
    }

    @NonNull
    private static File copyFixture(@NonNull File out) throws Exception {
        ClassLoader classLoader = InstallerBundleTitleTest.class.getClassLoader();
        assertNotNull(classLoader);
        try (InputStream in = classLoader.getResourceAsStream("AppManager_v2.5.22.apks");
             OutputStream os = new FileOutputStream(out)) {
            assertNotNull(in);
            IoUtils.copy(in, os);
        }
        return out;
    }
}
