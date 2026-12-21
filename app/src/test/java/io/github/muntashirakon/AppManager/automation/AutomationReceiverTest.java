// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.automation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowNotificationManager;
import org.robolectric.shadows.ShadowPendingIntent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.batchops.BatchOpsService;

@RunWith(RobolectricTestRunner.class)
public class AutomationReceiverTest {
    private final AutomationReceiver mReceiver = new AutomationReceiver();

    @After
    public void tearDown() {
        AutomationReceiver.setForegroundServiceStarterForTesting(null);
    }

    @Test
    public void getUsersRejectsNegativeScalarUser() {
        Intent intent = new Intent().putExtra(AutomationIntents.EXTRA_USER, -1);

        assertThrows(IllegalArgumentException.class, () -> mReceiver.getUsers(intent, 1));
    }

    @Test
    public void getUsersRejectsNegativeListEntry() {
        Intent intent = new Intent().putIntegerArrayListExtra(AutomationIntents.EXTRA_USERS,
                new ArrayList<>(Arrays.asList(0, -1)));

        assertThrows(IllegalArgumentException.class, () -> mReceiver.getUsers(intent, 2));
    }

    @Test
    public void getUsersReplicatesSingleValidUser() {
        Intent intent = new Intent().putExtra(AutomationIntents.EXTRA_USERS, new int[]{10});

        assertEquals(Arrays.asList(10, 10), mReceiver.getUsers(intent, 2));
    }

    @Test
    public void refusedForegroundServiceStartPostsActionableNotificationToRunRequest() {
        Application app = ApplicationProvider.getApplicationContext();
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        ShadowNotificationManager shadowNm = Shadows.shadowOf(nm);
        nm.cancelAll();

        AutomationReceiver.setForegroundServiceStarterForTesting((ctx, serviceIntent) -> {
            throw new IllegalStateException("ForegroundServiceStartNotAllowedException simulated");
        });

        Intent automationIntent = new Intent(AutomationIntents.ACTION_BACKUP)
                .putExtra(AutomationIntents.EXTRA_PACKAGE, "com.example.demo");
        mReceiver.onReceive(app, automationIntent);

        List<Notification> posted = shadowNm.getAllNotifications();
        assertEquals("Refused background start must post one actionable notification", 1, posted.size());
        Notification notification = posted.get(0);
        CharSequence title = notification.extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = notification.extras.getCharSequence(Notification.EXTRA_TEXT);
        assertNotNull(title);
        assertNotNull(text);
        assertTrue("Title must name the target package: " + title, title.toString().contains("com.example.demo"));
        assertTrue("Body must explain background block and how to run: " + text,
                text.toString().contains("com.example.demo") && text.toString().contains("Tap to run"));
        assertNotNull("Notification must carry a content PendingIntent to start the service", notification.contentIntent);
        ShadowPendingIntent shadowPi = Shadows.shadowOf(notification.contentIntent);
        assertTrue("PendingIntent must start a foreground service", shadowPi.isForegroundService());
        assertEquals(BatchOpsService.class.getName(), shadowPi.getSavedIntent().getComponent().getClassName());
        assertNotNull("Notification must include a Run now action", notification.actions);
        assertEquals(1, notification.actions.length);
        assertEquals(app.getString(R.string.automation_run_now), notification.actions[0].title.toString());
    }
}
