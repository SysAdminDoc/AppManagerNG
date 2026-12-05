// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;

import android.content.pm.ApplicationInfo;
import android.content.pm.ComponentInfo;
import android.content.pm.PermissionInfo;
import android.content.pm.ServiceInfo;

import androidx.annotation.NonNull;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.ArrayList;
import java.util.List;

import io.github.muntashirakon.AppManager.details.struct.AppDetailsDefinedPermissionItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsServiceItem;

/**
 * Issue 98: with no search typed, a component or declared-permission tab was handed the very list the loader clears
 * and refills on its own thread. The tab diffs its rows against that list on the main thread, so a reload that
 * landed mid-diff ended in "IndexOutOfBoundsException: Index 32 out of bounds for length 0". The race itself can't
 * be timed in a test; what fixes it is that the tab gets a list of its own.
 */
@RunWith(RobolectricTestRunner.class)
public class AppDetailsListSnapshotTest {
    private AppDetailsViewModel mModel;

    @Before
    public void setUp() {
        mModel = new AppDetailsViewModel(RuntimeEnvironment.getApplication());
    }

    @After
    public void tearDown() {
        mModel.onCleared();
    }

    @Test
    public void aComponentTabKeepsItsRowsWhenTheLoaderClearsItsList() {
        List<AppDetailsItem<ComponentInfo>> loaderList = new ArrayList<>();
        loaderList.add(service("com.example.SyncService"));
        loaderList.add(service("com.example.AdService"));

        List<AppDetailsItem<ComponentInfo>> shown = mModel.filterAndSortComponents(loaderList);
        loaderList.clear();

        assertNotSame(loaderList, shown);
        assertEquals(2, shown.size());
    }

    @Test
    public void aDeclaredPermissionTabKeepsItsRowsWhenTheLoaderClearsItsList() {
        List<AppDetailsItem<PermissionInfo>> loaderList = new ArrayList<>();
        loaderList.add(permission("com.example.permission.B"));
        loaderList.add(permission("com.example.permission.A"));

        List<AppDetailsItem<PermissionInfo>> shown = mModel.filterAndSortPermissions(loaderList);
        loaderList.clear();

        assertNotSame(loaderList, shown);
        assertEquals(2, shown.size());
        assertEquals("com.example.permission.A", shown.get(0).name);
    }

    @NonNull
    private static AppDetailsServiceItem service(@NonNull String name) {
        ServiceInfo info = new ServiceInfo();
        info.name = name;
        info.packageName = "com.example";
        info.applicationInfo = new ApplicationInfo();
        return new AppDetailsServiceItem(info);
    }

    @NonNull
    private static AppDetailsDefinedPermissionItem permission(@NonNull String name) {
        PermissionInfo info = new PermissionInfo();
        info.name = name;
        return new AppDetailsDefinedPermissionItem(info, false);
    }
}
