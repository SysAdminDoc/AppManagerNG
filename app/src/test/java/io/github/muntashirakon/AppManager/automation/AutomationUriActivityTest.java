// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.automation;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.backup.BackupFlags;
import io.github.muntashirakon.AppManager.batchops.struct.BatchBackupOptions;
import io.github.muntashirakon.AppManager.batchops.struct.IBatchOpOptions;
import io.github.muntashirakon.AppManager.settings.Ops;

@RunWith(RobolectricTestRunner.class)
public class AutomationUriActivityTest {
    private Application mApp;

    @Before
    public void setUp() {
        mApp = ApplicationProvider.getApplicationContext();
        Ops.setAuthenticated(mApp, true);
        installFakeApp("com.example.alpha", "Alpha App");
        installFakeApp("com.example.beta", "Beta App");
    }

    @After
    public void tearDown() {
        Ops.setAuthenticated(mApp, false);
    }

    private void installFakeApp(String packageName, String label) {
        PackageInfo pi = new PackageInfo();
        pi.packageName = packageName;
        ApplicationInfo ai = new ApplicationInfo();
        ai.packageName = packageName;
        ai.nonLocalizedLabel = label;
        pi.applicationInfo = ai;
        shadowOf(mApp.getPackageManager()).installPackage(pi);
    }

    @Test
    public void restoreLinkNamesExactActionListsAllTargetsOptionsWarningAndStripsSkipCheck() throws Exception {
        int flags = BackupFlags.BACKUP_APK_FILES | BackupFlags.BACKUP_INT_DATA
                | BackupFlags.BACKUP_NO_SIGNATURE_CHECK;
        Uri uri = Uri.parse("am://restore?packages=com.example.alpha,com.example.beta"
                + "&user=10&backup_name=nightly&backup_flags=" + flags);
        Intent intent = new Intent(Intent.ACTION_VIEW, uri);

        ActivityController<AutomationUriActivity> controller =
                Robolectric.buildActivity(AutomationUriActivity.class, intent).create();
        try {
            AutomationUriActivity activity = controller.get();
            AutomationRequest request = AutomationRequest.fromUri(uri);
            assertNotNull(request);

            String message = activity.getConfirmationMessage(request);
            assertTrue(message, message.contains(activity.getString(R.string.restore)));
            assertFalse("Restore must not be titled Backup/restore: " + message,
                    message.contains(activity.getString(R.string.backup_restore)));
            assertTrue(message, message.contains("Alpha App"));
            assertTrue(message, message.contains("com.example.alpha"));
            assertTrue(message, message.contains("Beta App"));
            assertTrue(message, message.contains("com.example.beta"));
            assertFalse("Must list every package instead of N packages: " + message,
                    message.contains("2 packages"));
            assertTrue(message, message.contains("10"));
            assertTrue(message, message.contains("nightly"));
            assertTrue(message, message.contains(activity.getString(R.string.backup_apk_files)));
            assertTrue(message, message.contains(activity.getString(R.string.internal_data)));
            assertFalse("Must not show stripped skip-signature-checks option: " + message,
                    message.contains(activity.getString(R.string.skip_signature_checks)));
            assertTrue(message, message.contains(
                    activity.getString(R.string.automation_request_warning_restore_replaces_data)));

            IBatchOpOptions options = activity.getOptionsForRequest(request);
            assertTrue(options instanceof BatchBackupOptions);
            assertFalse("Dispatched options must never carry BACKUP_NO_SIGNATURE_CHECK",
                    ((BatchBackupOptions) options).getBackupOpOptions("com.example.alpha", 10)
                            .flags.skipSignatureCheck());
        } finally {
            shadowOf(Looper.getMainLooper()).idle();
            controller.destroy();
        }
    }

    @Test
    public void clearDataLinkWarnsThatCurrentDataWillBeErased() throws Exception {
        Uri uri = Uri.parse("am://clear-data/com.example.alpha?user=0");
        Intent intent = new Intent(Intent.ACTION_VIEW, uri);

        ActivityController<AutomationUriActivity> controller =
                Robolectric.buildActivity(AutomationUriActivity.class, intent).create();
        try {
            AutomationUriActivity activity = controller.get();
            AutomationRequest request = AutomationRequest.fromUri(uri);
            assertNotNull(request);

            String message = activity.getConfirmationMessage(request);
            assertTrue(message, message.contains(activity.getString(R.string.clear_data)));
            assertTrue(message, message.contains("Alpha App"));
            assertTrue(message, message.contains("com.example.alpha"));
            assertTrue(message, message.contains(
                    activity.getString(R.string.automation_request_warning_clear_data_erases)));
        } finally {
            shadowOf(Looper.getMainLooper()).idle();
            controller.destroy();
        }
    }

    @Test
    public void profileLinkReplacingPackagesListsEveryReplacement() throws Exception {
        Uri uri = Uri.parse("am://profile/nightly/run?state=on"
                + "&packages=com.example.alpha,com.example.beta"
                + "&backup_flags=" + (BackupFlags.BACKUP_APK_FILES | BackupFlags.BACKUP_NO_SIGNATURE_CHECK));
        Intent intent = new Intent(Intent.ACTION_VIEW, uri);

        ActivityController<AutomationUriActivity> controller =
                Robolectric.buildActivity(AutomationUriActivity.class, intent).create();
        try {
            AutomationUriActivity activity = controller.get();
            AutomationRequest request = AutomationRequest.fromUri(uri);
            assertNotNull(request);

            String message = activity.getConfirmationMessage(request);
            assertTrue(message, message.contains("nightly"));
            assertTrue(message, message.contains("Alpha App"));
            assertTrue(message, message.contains("com.example.alpha"));
            assertTrue(message, message.contains("Beta App"));
            assertTrue(message, message.contains("com.example.beta"));
            assertTrue(message, message.contains(activity.getString(R.string.backup_apk_files)));
            assertFalse(message, message.contains(activity.getString(R.string.skip_signature_checks)));
        } finally {
            shadowOf(Looper.getMainLooper()).idle();
            controller.destroy();
        }
    }

    @Test
    public void profileLinkWithMiscClearDataAndOverrideOffStateShowsWarnings() throws Exception {
        Uri clearDataUri = Uri.parse("am://profile/nightly/run?state=on&profile_overrides="
                + Uri.encode("{\"misc\":[\"clear_data\"]}"));
        Intent clearIntent = new Intent(Intent.ACTION_VIEW, clearDataUri);
        ActivityController<AutomationUriActivity> clearController =
                Robolectric.buildActivity(AutomationUriActivity.class, clearIntent).create();
        try {
            AutomationUriActivity activity = clearController.get();
            AutomationRequest request = AutomationRequest.fromUri(clearDataUri);
            assertNotNull(request);
            String message = activity.getConfirmationMessage(request);
            assertTrue("misc: [\"clear_data\"] must show data-erasure warning: " + message,
                    message.contains(activity.getString(R.string.automation_request_warning_clear_data_erases)));
        } finally {
            shadowOf(Looper.getMainLooper()).idle();
            clearController.destroy();
        }

        Uri offRestoreUri = Uri.parse("am://profile/nightly/run?profile_overrides="
                + Uri.encode("{\"state\":\"off\",\"backup_data\":{\"flags\":66}}"));
        Intent offIntent = new Intent(Intent.ACTION_VIEW, offRestoreUri);
        ActivityController<AutomationUriActivity> offController =
                Robolectric.buildActivity(AutomationUriActivity.class, offIntent).create();
        try {
            AutomationUriActivity activity = offController.get();
            AutomationRequest request = AutomationRequest.fromUri(offRestoreUri);
            assertNotNull(request);
            String message = activity.getConfirmationMessage(request);
            assertTrue("Override state=off with backup_data must show data-replacement warning: " + message,
                    message.contains(activity.getString(R.string.automation_request_warning_profile_may_replace_data)));
        } finally {
            shadowOf(Looper.getMainLooper()).idle();
            offController.destroy();
        }
    }
}
