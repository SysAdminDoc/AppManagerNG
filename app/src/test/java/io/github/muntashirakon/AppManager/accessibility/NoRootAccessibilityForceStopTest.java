// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.accessibility;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

/**
 * Issue #126: leaving Settings after tapping No-root Force Stop must cancel pending Settings
 * automation immediately so queued polls cannot click AppManagerNG's own Force Stop button in a loop.
 */
@RunWith(RobolectricTestRunner.class)
public class NoRootAccessibilityForceStopTest {
    private static final String SETTINGS_PACKAGE = "com.android.settings";

    private Application mApp;
    private NoRootAccessibilityService mService;
    private AccessibilityMultiplexer mMultiplexer;

    @Before
    public void setUp() {
        mApp = ApplicationProvider.getApplicationContext();
        mMultiplexer = AccessibilityMultiplexer.getInstance();
        mMultiplexer.clearFlags();
        mService = Robolectric.buildService(NoRootAccessibilityService.class).create().get();
    }

    @After
    public void tearDown() {
        mMultiplexer.clearFlags();
    }

    @Test
    public void leavingSettingsCancelsForceStopAutomation() {
        mMultiplexer.enableForceStop(true);

        AccessibilityEvent enteredSettings = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        enteredSettings.setPackageName(SETTINGS_PACKAGE);
        enteredSettings.setClassName("com.android.settings.applications.InstalledAppDetailsTop");
        mService.onAccessibilityEvent(enteredSettings);
        assertTrue(mMultiplexer.isForceStopEnabled());

        AccessibilityEvent returnedToApp = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        returnedToApp.setPackageName(mApp.getPackageName());
        returnedToApp.setClassName("io.github.muntashirakon.AppManager.details.AppDetailsActivity");
        mService.onAccessibilityEvent(returnedToApp);

        assertFalse("Leaving Settings must turn off force-stop automation so App Info cannot re-trigger Settings",
                mMultiplexer.isForceStopEnabled());
        assertFalse(mMultiplexer.hasPendingSettingsOperation());
    }

    @Test
    public void isSettingsWindowAcceptsOnlySettingsNodes() {
        assertFalse(NoRootAccessibilityService.isSettingsWindow(null));

        AccessibilityNodeInfo settingsNode = AccessibilityNodeInfo.obtain();
        settingsNode.setPackageName(SETTINGS_PACKAGE);
        assertTrue(NoRootAccessibilityService.isSettingsWindow(settingsNode));
        settingsNode.recycle();

        AccessibilityNodeInfo ownAppNode = AccessibilityNodeInfo.obtain();
        ownAppNode.setPackageName(mApp.getPackageName());
        assertFalse(NoRootAccessibilityService.isSettingsWindow(ownAppNode));
        ownAppNode.recycle();
    }
}
