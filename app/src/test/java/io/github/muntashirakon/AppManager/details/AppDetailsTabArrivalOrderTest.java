// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Application;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.FeatureInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PermissionInfo;
import android.os.Bundle;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModelProvider;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowPackageManager;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsActivityItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsDefinedPermissionItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsFeatureItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsItem;
import io.github.muntashirakon.AppManager.settings.Ops;

/**
 * Verifies that the Components, Other, and Permissions tabs apply LiveData lists synchronously on
 * the main thread in exact arrival order without bouncing through a background thread.
 */
@RunWith(RobolectricTestRunner.class)
public class AppDetailsTabArrivalOrderTest {
    private static final String TEST_PACKAGE = "com.example.arrival";

    private Application mApp;
    private ActivityController<AppDetailsActivity> mController;
    private AppDetailsActivity mActivity;
    private AppDetailsViewModel mViewModel;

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
        ai.nonLocalizedLabel = "Arrival App";
        ai.flags = ApplicationInfo.FLAG_INSTALLED;
        ai.enabled = true;
        ai.uid = 10123;
        ai.sourceDir = "/data/app/" + TEST_PACKAGE + "/base.apk";
        ai.publicSourceDir = ai.sourceDir;
        pi.applicationInfo = ai;
        pm.installPackage(pi);

        mController = Robolectric.buildActivity(AppDetailsActivity.class,
                AppDetailsActivity.getIntent(mApp, TEST_PACKAGE, 0)).create().start().resume();
        mActivity = mController.get();
        mViewModel = new ViewModelProvider(mActivity).get(AppDetailsViewModel.class);
        // Wait for the initial setPackage() load to settle so it doesn't race with our assertions.
        long deadline = System.currentTimeMillis() + 5_000;
        while (!Boolean.TRUE.equals(mViewModel.isPackageChanged().getValue())
                && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        mViewModel.setPackageInfoForTesting(pi);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @After
    public void tearDown() {
        if (mController != null) {
            mController.pause().stop().destroy();
        }
        Ops.setAuthenticated(mApp, false);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void componentsTabAppliesBackToBackListsInArrivalOrder() {
        AppDetailsComponentsFragment fragment = attachFragment(
                new AppDetailsComponentsFragment(), AppDetailsFragment.ACTIVITIES);
        MutableLiveData<List<AppDetailsItem<?>>> liveData =
                (MutableLiveData<List<AppDetailsItem<?>>>) mViewModel.get(AppDetailsFragment.ACTIVITIES);
        assertNotNull(liveData);

        List<AppDetailsItem<?>> first = Collections.singletonList(activityItem("com.example.arrival.OldActivity"));
        List<AppDetailsItem<?>> second = Arrays.asList(
                activityItem("com.example.arrival.NewActivityA"),
                activityItem("com.example.arrival.NewActivityB"));

        liveData.setValue(first);
        liveData.setValue(second);

        // Immediately visible synchronously on main thread — second list wins with no background race.
        List<AppDetailsItem<?>> shown = fragment.getDisplayedItemsForTesting();
        assertEquals(2, shown.size());
        assertEquals("com.example.arrival.NewActivityA", shown.get(0).name);
        assertEquals("com.example.arrival.NewActivityB", shown.get(1).name);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void otherTabAppliesBackToBackListsInArrivalOrder() {
        AppDetailsOtherFragment fragment = attachFragment(
                new AppDetailsOtherFragment(), AppDetailsFragment.FEATURES);
        MutableLiveData<List<AppDetailsItem<?>>> liveData =
                (MutableLiveData<List<AppDetailsItem<?>>>) mViewModel.get(AppDetailsFragment.FEATURES);
        assertNotNull(liveData);

        List<AppDetailsItem<?>> first = Collections.singletonList(featureItem("android.hardware.old"));
        List<AppDetailsItem<?>> second = Arrays.asList(
                featureItem("android.hardware.camera"),
                featureItem("android.hardware.bluetooth"));

        liveData.setValue(first);
        liveData.setValue(second);

        List<AppDetailsItem<?>> shown = fragment.getDisplayedItemsForTesting();
        assertEquals(2, shown.size());
        assertEquals("android.hardware.camera", ((FeatureInfo) shown.get(0).item).name);
        assertEquals("android.hardware.bluetooth", ((FeatureInfo) shown.get(1).item).name);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void permissionsTabAppliesBackToBackListsInArrivalOrder() {
        AppDetailsPermissionsFragment fragment = attachFragment(
                new AppDetailsPermissionsFragment(), AppDetailsFragment.PERMISSIONS);
        MutableLiveData<List<AppDetailsItem<?>>> liveData =
                (MutableLiveData<List<AppDetailsItem<?>>>) mViewModel.get(AppDetailsFragment.PERMISSIONS);
        assertNotNull(liveData);

        List<AppDetailsItem<?>> first = Collections.singletonList(definedPermItem("com.example.arrival.OLD_PERM"));
        List<AppDetailsItem<?>> second = Arrays.asList(
                definedPermItem("com.example.arrival.NEW_PERM_1"),
                definedPermItem("com.example.arrival.NEW_PERM_2"));

        liveData.setValue(first);
        liveData.setValue(second);

        List<AppDetailsItem<?>> shown = fragment.getDisplayedItemsForTesting();
        assertEquals(2, shown.size());
        assertEquals("com.example.arrival.NEW_PERM_1", shown.get(0).name);
        assertEquals("com.example.arrival.NEW_PERM_2", shown.get(1).name);
    }

    @Test
    public void permissionsTabHidesEmptyAlertWhenNoHelpStringApplies() {
        AppDetailsPermissionsFragment fragment = attachFragment(
                new AppDetailsPermissionsFragment(), AppDetailsFragment.PERMISSIONS);
        android.view.View alertView = fragment.requireView().findViewById(R.id.alert_text);
        assertNotNull(alertView);
        assertEquals("Empty alert banner must stay GONE when no help text or warning applies",
                android.view.View.GONE, alertView.getVisibility());
    }

    @NonNull
    private <T extends Fragment> T attachFragment(@NonNull T fragment, int property) {
        Bundle args = new Bundle();
        args.putInt(AppDetailsFragment.ARG_TYPE, property);
        fragment.setArguments(args);
        mActivity.getSupportFragmentManager()
                .beginTransaction()
                .add(android.R.id.content, fragment)
                .commitNow();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        return fragment;
    }

    private static AppDetailsActivityItem activityItem(@NonNull String name) {
        ActivityInfo info = new ActivityInfo();
        info.packageName = TEST_PACKAGE;
        info.name = name;
        info.enabled = true;
        info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = TEST_PACKAGE;
        info.applicationInfo.enabled = true;
        return new AppDetailsActivityItem(info);
    }

    private static AppDetailsFeatureItem featureItem(@NonNull String name) {
        FeatureInfo info = new FeatureInfo();
        info.name = name;
        return new AppDetailsFeatureItem(info, true);
    }

    private static AppDetailsDefinedPermissionItem definedPermItem(@NonNull String name) {
        PermissionInfo info = new PermissionInfo();
        info.packageName = TEST_PACKAGE;
        info.name = name;
        return new AppDetailsDefinedPermissionItem(info, false);
    }
}
