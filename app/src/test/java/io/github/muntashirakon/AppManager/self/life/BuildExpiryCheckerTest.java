// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.self.life;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.DialogInterface;
import android.os.Looper;
import android.widget.Button;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.FragmentActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.muntashirakon.AppManager.R;

@RunWith(RobolectricTestRunner.class)
public class BuildExpiryCheckerTest {
    private static final long BASE_BUILD_TIME = 1_750_000_000_000L;

    @Test
    public void getBuildTypeClassifiesSupportedVersions() {
        assertBuildType(BuildExpiryChecker.BUILD_TYPE_STABLE, "0.6.15");
        assertBuildType(BuildExpiryChecker.BUILD_TYPE_ALPHA, "0.6.15-alpha01");
        assertBuildType(BuildExpiryChecker.BUILD_TYPE_BETA, "0.6.15-beta1");
        assertBuildType(BuildExpiryChecker.BUILD_TYPE_RC, "0.6.15-rc1");
        assertBuildType(BuildExpiryChecker.BUILD_TYPE_RC, "0.6.15-RC12");
    }

    @Test
    public void getBuildTypeFallsBackForUnknownOrMalformedSuffixes() {
        assertBuildType(BuildExpiryChecker.BUILD_TYPE_STABLE, "0.6.15-DEBUG");
        assertBuildType(BuildExpiryChecker.BUILD_TYPE_STABLE, "0.6.15-pre");
        assertBuildType(BuildExpiryChecker.BUILD_TYPE_STABLE, "0.6.15-");
        assertBuildType(BuildExpiryChecker.BUILD_TYPE_STABLE, "0.6.15-a");
        assertBuildType(BuildExpiryChecker.BUILD_TYPE_STABLE, "0.6.15-alpha");
    }

    @Test
    public void debugBuildFlagTakesPrecedenceOverVersionSuffix() {
        assertEquals(BuildExpiryChecker.BUILD_TYPE_DEBUG,
                BuildExpiryChecker.getBuildType("0.6.15-DEBUG", true));
        assertEquals(BuildExpiryChecker.BUILD_TYPE_DEBUG,
                BuildExpiryChecker.getBuildType("0.6.15-rc1", true));
    }

    @Test
    public void clockBackwardsOrMissingBuildTimeIsTreatedAsNotExpired() {
        for (int buildType : allBuildTypes()) {
            assertEquals(Boolean.FALSE, BuildExpiryChecker.buildExpired(
                    buildType, BASE_BUILD_TIME - TimeUnit.DAYS.toMillis(30), BASE_BUILD_TIME));
            assertEquals(Boolean.FALSE, BuildExpiryChecker.buildExpired(
                    buildType, BASE_BUILD_TIME + TimeUnit.DAYS.toMillis(1000), 0L));
        }
    }

    @Test
    public void warningPeriodAndFarForwardClockPreserveExpiryStages() {
        long sixtyFiveDays = TimeUnit.DAYS.toMillis(65);
        long ninetyDays = TimeUnit.DAYS.toMillis(90);
        assertEquals(Boolean.FALSE, BuildExpiryChecker.buildExpired(
                BuildExpiryChecker.BUILD_TYPE_DEBUG, BASE_BUILD_TIME + TimeUnit.DAYS.toMillis(30), BASE_BUILD_TIME));
        assertNull(BuildExpiryChecker.buildExpired(
                BuildExpiryChecker.BUILD_TYPE_DEBUG, BASE_BUILD_TIME + sixtyFiveDays, BASE_BUILD_TIME));
        assertEquals(Boolean.TRUE, BuildExpiryChecker.buildExpired(
                BuildExpiryChecker.BUILD_TYPE_DEBUG, BASE_BUILD_TIME + ninetyDays, BASE_BUILD_TIME));

        assertEquals(Boolean.TRUE, BuildExpiryChecker.buildExpired(
                BuildExpiryChecker.BUILD_TYPE_STABLE, BASE_BUILD_TIME + TimeUnit.DAYS.toMillis(700), BASE_BUILD_TIME));
    }

    @Test
    public void updateUriPointsToReleasesForEveryBuildType() {
        for (int buildType : allBuildTypes()) {
            assertEquals("https://github.com/SysAdminDoc/AppManagerNG/releases/latest",
                    BuildExpiryChecker.getUpdateUri(buildType).toString());
        }
    }

    @Test
    public void everyBuildTypeDialogOffersWorkingContinueAction() {
        ActivityController<FragmentActivity> controller = Robolectric.buildActivity(FragmentActivity.class)
                .create()
                .start()
                .resume();
        FragmentActivity activity = controller.get();
        activity.setTheme(R.style.AppTheme_V2);
        try {
            for (int buildType : allBuildTypes()) {
                AtomicBoolean continued = new AtomicBoolean(false);
                AlertDialog dialog = BuildExpiryChecker.getBuildExpiredDialog(
                        activity, buildType, (d, which) -> continued.set(true));
                dialog.show();
                Button continueButton = dialog.getButton(DialogInterface.BUTTON_NEGATIVE);
                Button updateButton = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
                Button uninstallButton = dialog.getButton(DialogInterface.BUTTON_NEUTRAL);
                assertNotNull("Continue button missing for buildType=" + buildType, continueButton);
                assertNotNull("Update button missing for buildType=" + buildType, updateButton);
                assertNotNull("Uninstall button missing for buildType=" + buildType, uninstallButton);
                assertEquals(activity.getString(R.string.action_continue), continueButton.getText().toString());
                assertFalse(continued.get());
                continueButton.performClick();
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                assertTrue("Continue callback must fire for buildType=" + buildType, continued.get());
                dialog.dismiss();
            }
        } finally {
            controller.pause().stop().destroy();
        }
    }

    private static int[] allBuildTypes() {
        return new int[]{
                BuildExpiryChecker.BUILD_TYPE_DEBUG,
                BuildExpiryChecker.BUILD_TYPE_ALPHA,
                BuildExpiryChecker.BUILD_TYPE_BETA,
                BuildExpiryChecker.BUILD_TYPE_RC,
                BuildExpiryChecker.BUILD_TYPE_STABLE,
        };
    }

    private static void assertBuildType(int expected, String versionName) {
        assertEquals(expected, BuildExpiryChecker.getBuildType(versionName, false));
    }
}
