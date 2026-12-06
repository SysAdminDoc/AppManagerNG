// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import io.github.muntashirakon.AppManager.R;

/**
 * A failed uninstall says which app it was. The Hungarian string was empty, so the snackbar and toast showed
 * nothing at all there.
 */
@RunWith(RobolectricTestRunner.class)
public class UninstallFailedMessageTest {
    private static final String LABEL = "Example Notes";

    @Test
    public void namesTheApp() {
        assertNamesTheApp();
    }

    @Test
    @Config(qualifiers = "hu")
    public void namesTheAppInHungarian() {
        assertNamesTheApp();
    }

    private static void assertNamesTheApp() {
        Context context = ApplicationProvider.getApplicationContext();
        String message = context.getString(R.string.failed_to_uninstall, LABEL);
        assertTrue("\"" + message + "\" doesn't name the app", message.contains(LABEL));
        assertTrue("\"" + message + "\" says nothing else", message.length() > LABEL.length() + 2);
    }
}
