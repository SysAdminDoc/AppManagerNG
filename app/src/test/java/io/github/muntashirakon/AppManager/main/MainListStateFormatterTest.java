// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.main;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.pm.ApplicationInfo;
import android.os.Build;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.utils.OwnSuspensionStore;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
public class MainListStateFormatterTest {

    private Application mApp;

    @Before
    public void setUp() {
        mApp = ApplicationProvider.getApplicationContext();
        OwnSuspensionStore.clearForTesting(mApp);
    }

    @After
    public void tearDown() {
        OwnSuspensionStore.clearForTesting(mApp);
    }

    @Test
    public void suspendedByAnotherAppShowsPausedByAnotherAppLabel() {
        ApplicationItem item = new ApplicationItem();
        item.packageName = "com.example.external";
        item.isInstalled = true;
        item.flags = ApplicationInfo.FLAG_SUSPENDED;
        item.userIds = new int[]{0};

        assertEquals(R.string.paused_by_another_app, MainListStateFormatter.stateLabel(item));
    }

    @Test
    public void suspendedByAppManagerShowsSuspendedLabel() {
        OwnSuspensionStore.recordSuspended(mApp, "com.example.own", 0);
        ApplicationItem item = new ApplicationItem();
        item.packageName = "com.example.own";
        item.isInstalled = true;
        item.flags = ApplicationInfo.FLAG_SUSPENDED;
        item.userIds = new int[]{0};

        assertEquals(R.string.suspended, MainListStateFormatter.stateLabel(item));
    }
}
