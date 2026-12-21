// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Bundle;
import android.os.Parcel;

import androidx.test.core.app.ApplicationProvider;
import androidx.viewpager2.widget.ViewPager2;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowPackageManager;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.settings.Ops;

/**
 * Issue #126: AppDetailsActivity must survive background process kill by restoring its target
 * package and selected tab from saved state (or falling back to the launch intent if saved state
 * is empty/corrupt) rather than getting stuck on an empty "..." screen.
 */
@RunWith(RobolectricTestRunner.class)
public class AppDetailsActivityRestoreTest {
    private static final String TEST_PACKAGE = "com.example.restored";

    private Application mApp;

    @Before
    public void setUp() {
        mApp = ApplicationProvider.getApplicationContext();
        Ops.setAuthenticated(mApp, true);
        ShadowPackageManager pm = Shadows.shadowOf(mApp.getPackageManager());
        PackageInfo pi = new PackageInfo();
        pi.packageName = TEST_PACKAGE;
        pi.versionName = "1.0";
        ApplicationInfo ai = new ApplicationInfo();
        ai.packageName = TEST_PACKAGE;
        ai.name = "Restored App";
        ai.nonLocalizedLabel = "Restored App";
        ai.flags = ApplicationInfo.FLAG_INSTALLED;
        pi.applicationInfo = ai;
        pm.installPackage(pi);
    }

    @After
    public void tearDown() {
        Ops.setAuthenticated(mApp, false);
    }

    @Test
    public void savedStateRoundTripPreservesPackageUserAndSelectedTab() {
        AppDetailsActivity.SavedState original = new AppDetailsActivity.SavedState();
        Parcel out = Parcel.obtain();
        try {
            // Write via public Parcelable contract
            out.writeInt(1); // mBackToMainPage = true
            out.writeString(TEST_PACKAGE);
            out.writeParcelable(null, 0);
            out.writeString("application/vnd.android.package-archive");
            out.writeInt(10);
            out.writeInt(AppDetailsFragment.SERVICES);
            out.setDataPosition(0);

            AppDetailsActivity.SavedState restored = AppDetailsActivity.SavedState.CREATOR.createFromParcel(out);
            Parcel reserialized = Parcel.obtain();
            try {
                restored.writeToParcel(reserialized, 0);
                reserialized.setDataPosition(0);
                AppDetailsActivity.SavedState roundTripped = AppDetailsActivity.SavedState.CREATOR
                        .createFromParcel(reserialized);
                assertNotNull(original);
                assertNotNull(roundTripped);

                Bundle state = new Bundle();
                state.putParcelable("ss", roundTripped);
                Intent emptyIntent = new Intent(mApp, AppDetailsActivity.class);
                ActivityController<AppDetailsActivity> controller = Robolectric
                        .buildActivity(AppDetailsActivity.class, emptyIntent)
                        .create(state)
                        .start()
                        .resume();
                AppDetailsActivity activity = controller.get();
                assertFalse("Valid saved state should not finish immediately", activity.isFinishing());
                ViewPager2 pager = activity.findViewById(R.id.pager);
                assertNotNull(pager);
                assertEquals(AppDetailsFragment.SERVICES, pager.getCurrentItem());
                controller.pause().stop().destroy();
            } finally {
                reserialized.recycle();
            }
        } finally {
            out.recycle();
        }
    }

    @Test
    public void emptySavedStateFallsBackToLaunchIntentInsteadOfFinishingOrStalling() {
        Bundle corruptState = new Bundle();
        corruptState.putParcelable("ss", new AppDetailsActivity.SavedState());
        Intent launchIntent = AppDetailsActivity.getIntent(mApp, TEST_PACKAGE, 0);

        ActivityController<AppDetailsActivity> controller = Robolectric
                .buildActivity(AppDetailsActivity.class, launchIntent)
                .create(corruptState)
                .start()
                .resume();
        AppDetailsActivity activity = controller.get();
        assertFalse("Empty SavedState must fall back to launch intent", activity.isFinishing());
        ViewPager2 pager = activity.findViewById(R.id.pager);
        assertNotNull(pager);
        controller.pause().stop().destroy();
    }

    @Test
    public void savedStateWithoutSelectedTabFieldReadsAsZeroForBackwardsCompatibility() {
        Parcel legacyParcel = Parcel.obtain();
        try {
            legacyParcel.writeInt(0); // mBackToMainPage = false
            legacyParcel.writeString(TEST_PACKAGE);
            legacyParcel.writeParcelable(null, 0);
            legacyParcel.writeString(null);
            legacyParcel.writeInt(0);
            legacyParcel.setDataPosition(0);

            AppDetailsActivity.SavedState restored = AppDetailsActivity.SavedState.CREATOR
                    .createFromParcel(legacyParcel);
            assertNotNull(restored);
            Bundle state = new Bundle();
            state.putParcelable("ss", restored);
            ActivityController<AppDetailsActivity> controller = Robolectric
                    .buildActivity(AppDetailsActivity.class, new Intent(mApp, AppDetailsActivity.class))
                    .create(state);
            AppDetailsActivity activity = controller.get();
            assertFalse(activity.isFinishing());
            ViewPager2 pager = activity.findViewById(R.id.pager);
            assertNotNull(pager);
            assertEquals(0, pager.getCurrentItem());
            controller.destroy();
        } finally {
            legacyParcel.recycle();
        }
    }

    @Test
    public void missingPackageInBothSavedStateAndIntentExitsCleanly() {
        Bundle emptyState = new Bundle();
        ActivityController<AppDetailsActivity> controller = Robolectric
                .buildActivity(AppDetailsActivity.class, new Intent(mApp, AppDetailsActivity.class))
                .create(emptyState);
        assertTrue(controller.get().isFinishing());
        controller.destroy();
    }
}
