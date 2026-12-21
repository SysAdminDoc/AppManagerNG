// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.runningapps;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Parcel;
import android.os.Process;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.View;
import android.widget.FrameLayout;

import androidx.appcompat.view.ContextThemeWrapper;
import androidx.appcompat.widget.PopupMenu;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.ipc.ps.ProcessEntry;
import io.github.muntashirakon.AppManager.ipc.ps.ProcessUsers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class RunningAppsAdapterTest {

    @Test
    public void processMetricsIncludePidAndPpid() {
        Context context = ApplicationProvider.getApplicationContext();
        ProcessItem item = createProcessItem(12345, 789, Process.FIRST_APPLICATION_UID + 10,
                "u:r:untrusted_app:s0:c110,c257", "com.example.app");

        String metrics = RunningAppsAdapter.formatProcessMetrics(context, item);
        assertTrue("Expected PID in metrics: " + metrics, metrics.contains("12345"));
        assertTrue("Expected PPID in metrics: " + metrics, metrics.contains("789"));
    }

    @Test
    public void selinuxContextShowsValueOrRestrictedPlaceholderAndLayoutIsVisible() {
        Context themed = new ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.AppTheme_V2);
        View row = LayoutInflater.from(themed).inflate(R.layout.item_running_app, new FrameLayout(themed), false);
        assertEquals(View.VISIBLE, row.findViewById(R.id.selinux_context).getVisibility());

        String rootContext = RunningAppsAdapter.formatSelinuxContext(themed, "u:r:untrusted_app:s0");
        assertTrue(rootContext.contains("u:r:untrusted_app:s0"));

        String restricted = RunningAppsAdapter.formatSelinuxContext(themed, null);
        assertEquals(themed.getString(R.string.running_apps_selinux_restricted), restricted);
        assertEquals(themed.getString(R.string.running_apps_selinux_restricted),
                RunningAppsAdapter.formatSelinuxContext(themed, "   "));
    }

    @Test
    public void overflowMenuInNoRootModeExposesSafeActionsForAppAndSystemRows() {
        Context themed = new ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.AppTheme_V2);
        PopupMenu appPopup = new PopupMenu(themed, new View(themed));
        appPopup.inflate(R.menu.activity_running_apps_popup_actions);
        Menu appMenu = appPopup.getMenu();

        ProcessItem appProcess = createProcessItem(4321, 1000, Process.FIRST_APPLICATION_UID + 5,
                null, "com.example.app");
        ApplicationInfo appInfo = new ApplicationInfo();
        appInfo.packageName = "com.example.app";
        appInfo.uid = appProcess.uid;

        int appVisible = RunningAppsAdapter.configureOverflowMenu(themed, null, appMenu, appProcess, appInfo, false);
        assertTrue(appVisible >= 2);
        assertTrue(appMenu.findItem(R.id.action_open_app_details).isVisible());
        assertTrue(appMenu.findItem(R.id.action_copy_pid).isVisible());
        assertFalse(appMenu.findItem(R.id.action_kill).isVisible());
        assertFalse(appMenu.findItem(R.id.action_force_stop).isVisible());

        // Copy PID copies the exact PID to clipboard
        appMenu.performIdentifierAction(R.id.action_copy_pid, 0);
        ClipboardManager clipboard = (ClipboardManager) themed.getSystemService(Context.CLIPBOARD_SERVICE);
        assertEquals("4321", clipboard.getPrimaryClip().getItemAt(0).getText().toString());

        // System/native row without ApplicationInfo still exposes Copy PID
        PopupMenu sysPopup = new PopupMenu(themed, new View(themed));
        sysPopup.inflate(R.menu.activity_running_apps_popup_actions);
        Menu sysMenu = sysPopup.getMenu();
        ProcessItem sysProcess = createProcessItem(99, 1, 0, "u:r:init:s0", "init");
        int sysVisible = RunningAppsAdapter.configureOverflowMenu(themed, null, sysMenu, sysProcess, null, false);
        assertTrue(sysVisible >= 1);
        assertFalse(sysMenu.findItem(R.id.action_open_app_details).isVisible());
        assertTrue(sysMenu.findItem(R.id.action_copy_pid).isVisible());
    }

    @Test
    public void overflowMenuInRootModeExposesKillAlongsideSafeActions() {
        android.app.Application application = ApplicationProvider.getApplicationContext();
        Context themed = new ContextThemeWrapper(application, R.style.AppTheme_V2);
        RunningAppsViewModel model = new RunningAppsViewModel(application);
        PopupMenu popup = new PopupMenu(themed, new View(themed));
        popup.inflate(R.menu.activity_running_apps_popup_actions);
        Menu menu = popup.getMenu();

        ProcessItem appProcess = createProcessItem(5432, 1000, Process.FIRST_APPLICATION_UID + 12,
                "u:r:untrusted_app:s0", "com.example.rootapp");
        ApplicationInfo appInfo = new ApplicationInfo();
        appInfo.packageName = "com.example.rootapp";
        appInfo.uid = appProcess.uid;

        int visible = RunningAppsAdapter.configureOverflowMenu(themed, model, menu, appProcess, appInfo, true);
        assertTrue(visible >= 3);
        assertTrue(menu.findItem(R.id.action_kill).isVisible());
        assertTrue(menu.findItem(R.id.action_open_app_details).isVisible());
        assertTrue(menu.findItem(R.id.action_copy_pid).isVisible());
    }

    private static ProcessItem createProcessItem(int pid, int ppid, int uid, String seLinux, String name) {
        Parcel userParcel = Parcel.obtain();
        ProcessUsers users;
        try {
            userParcel.writeInt(uid);
            userParcel.writeInt(uid);
            userParcel.writeInt(uid);
            userParcel.writeInt(uid);
            userParcel.writeInt(uid);
            userParcel.writeInt(uid);
            userParcel.writeInt(uid);
            userParcel.writeInt(uid);
            userParcel.setDataPosition(0);
            users = ProcessUsers.CREATOR.createFromParcel(userParcel);
        } finally {
            userParcel.recycle();
        }
        Parcel entryParcel = Parcel.obtain();
        ProcessEntry entry;
        try {
            entryParcel.writeInt(pid);
            entryParcel.writeInt(ppid);
            entryParcel.writeInt(0); // priority
            entryParcel.writeInt(0); // niceness
            entryParcel.writeLong(0L); // instructionPointer
            entryParcel.writeLong(4096L * 1024L); // virtualMemorySize
            entryParcel.writeLong(512L); // residentSetSize (pages)
            entryParcel.writeLong(64L); // sharedMemory
            entryParcel.writeInt(pid); // processGroupId
            entryParcel.writeInt(0); // majorPageFaults
            entryParcel.writeInt(0); // minorPageFaults
            entryParcel.writeInt(0); // realTimePriority
            entryParcel.writeInt(0); // schedulingPolicy
            entryParcel.writeInt(0); // cpu
            entryParcel.writeInt(1); // threadCount
            entryParcel.writeInt(0); // tty
            entryParcel.writeString(seLinux);
            entryParcel.writeString(name);
            entryParcel.writeParcelable(users, 0);
            entryParcel.writeLong(10L); // cpuTimeConsumed
            entryParcel.writeLong(0L); // cCpuTimeConsumed
            entryParcel.writeLong(100L); // elapsedTime
            entryParcel.writeString("S");
            entryParcel.writeString("");
            entryParcel.setDataPosition(0);
            entry = ProcessEntry.CREATOR.createFromParcel(entryParcel);
        } finally {
            entryParcel.recycle();
        }
        return new ProcessItem(entry);
    }
}
