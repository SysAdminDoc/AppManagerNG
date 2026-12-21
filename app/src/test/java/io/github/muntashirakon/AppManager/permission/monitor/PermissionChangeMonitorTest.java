// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.permission.monitor;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PermissionInfo;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowNotificationManager;
import org.robolectric.shadows.ShadowPackageManager;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.details.AppDetailsActivity;
import io.github.muntashirakon.AppManager.permission.watcher.WatchRule;
import io.github.muntashirakon.AppManager.permission.watcher.WatchRuleActionReceiver;

@RunWith(RobolectricTestRunner.class)
public class PermissionChangeMonitorTest {
    private static final String PKG = "com.example.app";
    private static final String CAMERA = "android.permission.CAMERA";
    private static final String LOCATION = "android.permission.ACCESS_FINE_LOCATION";

    @NonNull
    private static Set<String> set(String... values) {
        return new HashSet<>(Arrays.asList(values));
    }

    @Test
    public void anIgnoredPermissionDoesNotAlert() {
        assertEquals(new TreeSet<>(Collections.singletonList(LOCATION)),
                PermissionChangeMonitor.withoutIgnored(set(CAMERA, LOCATION), set(CAMERA, "android.permission.X")));
        assertEquals(set(CAMERA, LOCATION), PermissionChangeMonitor.withoutIgnored(set(CAMERA, LOCATION), set()));
        assertEquals(set(), PermissionChangeMonitor.withoutIgnored(set(CAMERA), set(CAMERA)));
    }

    @Test
    public void theAlertOffersAlwaysDenyAndAlwaysAllow() {
        Application app = RuntimeEnvironment.getApplication();
        Set<String> permissions = new TreeSet<>(Arrays.asList(CAMERA, LOCATION));

        Notification notification = PermissionChangeMonitor.buildNotification(app,
                new NotificationCompat.Builder(app, "test"), PKG, 10, "Title", "Body", permissions);

        assertEquals(2, notification.actions.length);
        assertEquals(app.getString(R.string.permission_watcher_always_deny), notification.actions[0].title.toString());
        assertEquals(app.getString(R.string.permission_watcher_always_allow),
                notification.actions[1].title.toString());
        checkAction(notification.actions[0], WatchRule.STATE_DENY);
        checkAction(notification.actions[1], WatchRule.STATE_ALLOW);
    }

    private static void checkAction(@NonNull Notification.Action action, int state) {
        Intent intent = shadowOf(action.actionIntent).getSavedIntent();
        assertEquals(WatchRuleActionReceiver.class.getName(), intent.getComponent().getClassName());
        assertEquals(PKG, intent.getStringExtra(WatchRuleActionReceiver.EXTRA_PACKAGE));
        assertEquals(10, intent.getIntExtra(WatchRuleActionReceiver.EXTRA_USER, -1));
        assertEquals(state, intent.getIntExtra(WatchRuleActionReceiver.EXTRA_STATE, -1));
        // Sorted, because the alert's set is a TreeSet.
        assertArrayEquals(new String[]{LOCATION, CAMERA},
                intent.getStringArrayExtra(WatchRuleActionReceiver.EXTRA_PERMISSIONS));
        assertEquals(PermissionChangeMonitor.notificationTag(PKG),
                intent.getStringExtra(WatchRuleActionReceiver.EXTRA_NOTIFICATION_TAG));
    }

    @Test
    public void updateWithSilentlyGrantedPermissionMarksFeedAndNotificationWithRevokeAction() {
        Application app = RuntimeEnvironment.getApplication();
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        ShadowNotificationManager shadowNm = shadowOf(nm);
        nm.cancelAll();

        // Seed a legacy-style snapshot (no grantedDangerousPermissions recorded) holding COARSE_LOCATION
        String coarse = "android.permission.ACCESS_COARSE_LOCATION";
        PermissionSnapshotStore store = new PermissionSnapshotStore(app);
        store.clear();
        store.put(PKG, new PermissionSnapshot(1, set(coarse)));
        new File(app.getFilesDir(), AppChangeFeedStore.FILE_NAME).delete();

        // Register dangerous permissions and an updated package where FINE_LOCATION arrived granted
        // (same location group) while CAMERA arrived ungranted.
        ShadowPackageManager spm = shadowOf(app.getPackageManager());
        registerDangerousPermission(spm, coarse);
        registerDangerousPermission(spm, LOCATION);
        registerDangerousPermission(spm, CAMERA);

        PackageInfo updated = new PackageInfo();
        updated.packageName = PKG;
        updated.setLongVersionCode(2);
        updated.applicationInfo = new ApplicationInfo();
        updated.applicationInfo.packageName = PKG;
        updated.applicationInfo.nonLocalizedLabel = "Demo App";
        updated.requestedPermissions = new String[]{coarse, LOCATION, CAMERA};
        updated.requestedPermissionsFlags = new int[]{
                PackageInfo.REQUESTED_PERMISSION_GRANTED,
                PackageInfo.REQUESTED_PERMISSION_GRANTED,
                0
        };
        spm.installPackage(updated);

        PermissionChangeDiff.Result diff = PermissionChangeMonitor.onPackageReplaced(app, PKG, true);

        assertNotNull(diff);
        assertEquals(set(LOCATION, CAMERA), diff.added);
        assertEquals(set(LOCATION), diff.addedAlreadyGranted);

        List<AppChangeFeedEntry> feed = new AppChangeFeedStore(app).readAll();
        AppChangeFeedEntry permEntry = null;
        for (AppChangeFeedEntry entry : feed) {
            if ("permissions".equals(entry.kind) && PKG.equals(entry.packageName)) {
                permEntry = entry;
                break;
            }
        }
        assertNotNull("Expected a permissions feed entry", permEntry);
        assertTrue("Feed entry must mark silently granted permission: " + permEntry.body,
                permEntry.body.contains("Granted without asking: ACCESS_FINE_LOCATION"));
        assertFalse("Ungranted CAMERA must not be listed as granted without asking: " + permEntry.body,
                permEntry.body.contains("Granted without asking: ACCESS_FINE_LOCATION, CAMERA")
                        || permEntry.body.contains("Granted without asking: CAMERA"));

        List<Notification> posted = shadowNm.getAllNotifications();
        assertEquals(1, posted.size());
        Notification notification = posted.get(0);
        CharSequence body = notification.extras.getCharSequence(Notification.EXTRA_TEXT);
        assertNotNull(body);
        assertTrue("Notification body must mark silently granted permission: " + body,
                body.toString().contains("Granted without asking: ACCESS_FINE_LOCATION"));
        assertEquals(3, notification.actions.length);
        assertEquals(app.getString(R.string.revoke), notification.actions[0].title.toString());
        // In unprivileged mode, Revoke opens AppDetailsActivity directly (no Android 12+ broadcast trampoline)
        assertTrue("Unprivileged Revoke action must be a direct activity PendingIntent",
                shadowOf(notification.actions[0].actionIntent).isActivity());
        Intent unprivRevokeIntent = shadowOf(notification.actions[0].actionIntent).getSavedIntent();
        assertEquals(AppDetailsActivity.class.getName(), unprivRevokeIntent.getComponent().getClassName());
    }

    @Test
    public void privilegedNotificationUsesDirectBroadcastRevokeForSilentlyGrantedPermissions() {
        Application app = RuntimeEnvironment.getApplication();
        Set<String> allAdded = new TreeSet<>(Arrays.asList(CAMERA, LOCATION));
        Set<String> silent = Collections.singleton(LOCATION);

        Notification notification = PermissionChangeMonitor.buildNotification(app,
                new NotificationCompat.Builder(app, "test"), PKG, 10, "Title", "Body",
                allAdded, silent, true);

        assertEquals(3, notification.actions.length);
        assertEquals(app.getString(R.string.revoke), notification.actions[0].title.toString());
        assertTrue("Privileged Revoke action must be a broadcast PendingIntent",
                shadowOf(notification.actions[0].actionIntent).isBroadcast());
        Intent revokeIntent = shadowOf(notification.actions[0].actionIntent).getSavedIntent();
        assertEquals(WatchRuleActionReceiver.ACTION_REVOKE_PERMISSIONS, revokeIntent.getAction());
        assertEquals(PKG, revokeIntent.getStringExtra(WatchRuleActionReceiver.EXTRA_PACKAGE));
        assertEquals(10, revokeIntent.getIntExtra(WatchRuleActionReceiver.EXTRA_USER, -1));
        assertArrayEquals(new String[]{LOCATION},
                revokeIntent.getStringArrayExtra(WatchRuleActionReceiver.EXTRA_PERMISSIONS));
    }

    private static void registerDangerousPermission(@NonNull ShadowPackageManager spm, @NonNull String name) {
        PermissionInfo info = new PermissionInfo();
        info.name = name;
        info.protectionLevel = PermissionInfo.PROTECTION_DANGEROUS;
        spm.addPermissionInfo(info);
    }
}
