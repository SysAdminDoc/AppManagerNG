// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.scanner;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;

import io.github.muntashirakon.AppManager.StaticDataset;
import io.github.muntashirakon.AppManager.rules.compontents.ComponentUtils;
import io.github.muntashirakon.test.shadows.ShadowAhoCorasick;

/**
 * Issue 107: the tracker badge on a component row looked tappable but did nothing. It now opens the same tracker
 * details the Scanner shows, for that one component: the tracker, the database signature that matched and the
 * component's class name, all in selectable text.
 */
@RunWith(RobolectricTestRunner.class)
@Config(shadows = ShadowAhoCorasick.class)
public class TrackerInfoDialogComponentTest {
    @Test
    public void theDetailsNameTheTrackerTheSignatureAndTheComponent() {
        Context context = RuntimeEnvironment.getApplication();
        String signature = StaticDataset.getTrackerCodeSignatures()[0];
        String componentName = signature + "PushReceiver";
        String label = ComponentUtils.getTrackerLabel(componentName);
        assertNotNull(label);

        String message = TrackerInfoDialog.buildComponentMessage(context, componentName).toString();

        assertTrue(message, message.contains(label));
        // The signature has a line of its own, apart from the class name that contains it
        assertTrue(message, Arrays.asList(message.split("\n")).contains(signature));
        assertTrue(message, message.contains(componentName));
    }
}
