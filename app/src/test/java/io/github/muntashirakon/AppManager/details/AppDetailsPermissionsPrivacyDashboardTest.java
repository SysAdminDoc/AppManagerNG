// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;

import java.util.ArrayList;
import java.util.List;

import io.github.muntashirakon.AppManager.R;

@RunWith(RobolectricTestRunner.class)
public class AppDetailsPermissionsPrivacyDashboardTest {

    @Test
    @Config(sdk = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    public void api34LaunchesPrivacyDashboardWithoutPackageDataUri() {
        List<Intent> launched = new ArrayList<>();
        AppDetailsPermissionsFragment.launchPrivacyDashboard("com.example.app", launched::add);

        assertEquals(1, launched.size());
        Intent intent = launched.get(0);
        assertEquals("android.intent.action.REVIEW_PERMISSION_USAGE", intent.getAction());
        assertNull("ACTION_REVIEW_PERMISSION_USAGE must not carry a package: data URI", intent.getData());
        assertTrue((intent.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    public void api34FallbackToastReportsUnavailableRatherThanAndroid12Requirement() {
        Context context = ApplicationProvider.getApplicationContext();
        List<Intent> launched = new ArrayList<>();
        AppDetailsPermissionsFragment.launchPrivacyDashboard("com.example.app", intent -> {
            launched.add(intent);
            if ("android.intent.action.REVIEW_PERMISSION_USAGE".equals(intent.getAction())) {
                throw new ActivityNotFoundException("No Privacy Dashboard handler");
            }
        });

        assertEquals(2, launched.size());
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, launched.get(1).getAction());
        assertEquals("package:com.example.app", String.valueOf(launched.get(1).getData()));
        assertEquals(context.getString(R.string.privacy_dashboard_unavailable), ShadowToast.getTextOfLatestToast());
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.R)
    public void api30FallsBackToAppInfoWithAndroid12Hint() {
        Context context = ApplicationProvider.getApplicationContext();
        List<Intent> launched = new ArrayList<>();
        AppDetailsPermissionsFragment.launchPrivacyDashboard("com.example.app", launched::add);

        assertEquals(1, launched.size());
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, launched.get(0).getAction());
        assertEquals("package:com.example.app", String.valueOf(launched.get(0).getData()));
        assertEquals(context.getString(R.string.privacy_dashboard_fallback_hint), ShadowToast.getTextOfLatestToast());
    }
}
