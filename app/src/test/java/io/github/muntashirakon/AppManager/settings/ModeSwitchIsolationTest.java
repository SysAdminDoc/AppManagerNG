// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ServiceInfo;
import android.os.Binder;
import android.os.IBinder;
import android.os.Process;
import android.os.UserHandleHidden;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.muntashirakon.AppManager.BuildConfig;
import io.github.muntashirakon.AppManager.details.AppDetailsViewModel;
import io.github.muntashirakon.AppManager.ipc.AMService;
import io.github.muntashirakon.AppManager.ipc.RootServiceManager;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.server.common.ConfigParams;
import io.github.muntashirakon.AppManager.server.common.IRootServiceManager;
import io.github.muntashirakon.AppManager.server.common.ServerActions;
import io.github.muntashirakon.AppManager.servermanager.ServerConfig;
import io.github.muntashirakon.AppManager.servermanager.ServerStatusChangeReceiver;
import io.github.muntashirakon.AppManager.users.Users;

/**
 * Verifies #92 follow-up paths (a), (c), and (d):
 * (a) ServerStatusChangeReceiver ignores late SERVER_STARTED/CONNECTED broadcasts in No-root, Root, and Shizuku
 *     while allowing Auto and ADB setup;
 * (c) RootServiceManager drops its remote process on stop/reset so a fresh bind does not reuse a stale process;
 * (d) SelfPermissions and Users do not trust a leftover server when Ops is unprivileged, and
 *     serviceNeedsPrivilege checks only the app's own permission.
 */
@RunWith(RobolectricTestRunner.class)
public class ModeSwitchIsolationTest {

    private Context mContext;
    private String mOriginalMode;

    @Before
    public void setUp() throws Exception {
        mContext = ApplicationProvider.getApplicationContext();
        mOriginalMode = Ops.getMode();
        resetOpsFlags();
        Ops.setWorkingUid(Process.myUid());
    }

    @After
    public void tearDown() throws Exception {
        resetOpsFlags();
        Ops.setWorkingUid(Process.myUid());
        Ops.setMode(mOriginalMode);
    }

    @Test
    public void serverStatusReceiverPolicyRejectsNoRootRootShizukuAndAllowsAutoAndAdb() {
        assertFalse("No-root must reject SERVER_STARTED",
                ServerStatusChangeReceiver.shouldAcceptServerBroadcast(Ops.MODE_NO_ROOT, false, false, false));
        assertFalse("Root mode must reject ADB SERVER_STARTED",
                ServerStatusChangeReceiver.shouldAcceptServerBroadcast(Ops.MODE_ROOT, false, true, false));
        assertFalse("Shizuku mode must reject ADB SERVER_STARTED",
                ServerStatusChangeReceiver.shouldAcceptServerBroadcast(Ops.MODE_SHIZUKU, false, false, true));
        assertFalse("Auto mode after direct root won must reject stale ADB broadcast",
                ServerStatusChangeReceiver.shouldAcceptServerBroadcast(Ops.MODE_AUTO, false, true, false));
        assertFalse("Auto mode after Shizuku won must reject stale ADB broadcast",
                ServerStatusChangeReceiver.shouldAcceptServerBroadcast(Ops.MODE_AUTO, false, false, true));

        assertTrue("Auto mode before root/Shizuku must accept SERVER_STARTED",
                ServerStatusChangeReceiver.shouldAcceptServerBroadcast(Ops.MODE_AUTO, false, false, false));
        assertTrue("ADB Wi-Fi mode must accept SERVER_STARTED",
                ServerStatusChangeReceiver.shouldAcceptServerBroadcast(Ops.MODE_ADB_WIFI, false, false, false));
        assertTrue("ADB TCP mode must accept SERVER_STARTED",
                ServerStatusChangeReceiver.shouldAcceptServerBroadcast(Ops.MODE_ADB_OVER_TCP, false, false, false));
        assertTrue("Active ADB setup from No-root must accept SERVER_STARTED",
                ServerStatusChangeReceiver.shouldAcceptServerBroadcast(Ops.MODE_NO_ROOT, true, false, false));
    }

    @Test
    public void serverStatusReceiverIgnoresLateServerStartedInNoRootMode() throws Exception {
        Ops.setMode(Ops.MODE_NO_ROOT);
        Ops.setWorkingUid(Process.myUid());
        ServerConfig.init(mContext);

        Intent staleStarted = new Intent(ServerActions.ACTION_SERVER_STARTED)
                .putExtra(ConfigParams.PARAM_TOKEN, ServerConfig.getLocalToken())
                .putExtra(ConfigParams.PARAM_PATH, String.valueOf(ServerConfig.getLocalServerPort()))
                .putExtra(ConfigParams.PARAM_UID, String.valueOf(Ops.SHELL_UID));

        new ServerStatusChangeReceiver().onReceive(mContext, staleStarted);

        assertEquals("Late SERVER_STARTED in No-root must not raise working UID to shell",
                Process.myUid(), Ops.getWorkingUid());
    }

    @Test
    public void rootServiceManagerStopDropsStaleRemoteProcessSoNextBindLaunchesFreshProcess() throws Exception {
        RootServiceManager manager = newInstanceOfRootServiceManager();
        ComponentName cn = new ComponentName(BuildConfig.APPLICATION_ID, AMService.class.getName());
        Intent intent = new Intent().setComponent(cn);
        IBinder fakeServiceBinder = new Binder();
        boolean[] stopCalled = {false};

        IRootServiceManager fakeRemote = new IRootServiceManager.Stub() {
            @Override
            public void connect(IBinder client) {
            }

            @Override
            public void broadcast(int uid) {
            }

            @Override
            public IBinder bind(Intent i) {
                return fakeServiceBinder;
            }

            @Override
            public void unbind(ComponentName name) {
            }

            @Override
            public void stop(ComponentName name, int uid) {
                stopCalled[0] = true;
            }
        };

        Method onRemoteAnswered = RootServiceManager.class.getDeclaredMethod(
                "onRemoteAnswered", IRootServiceManager.class, boolean.class);
        onRemoteAnswered.setAccessible(true);
        onRemoteAnswered.invoke(manager, fakeRemote, false);

        ServiceConnection conn = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder service) {
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
            }
        };
        // First bind reuses fakeRemote
        manager.createBindTask(intent, Runnable::run, conn);
        // Stop the service -> must stop AND drop mRemote
        manager.createStopTask(intent);
        assertTrue("stop() must be sent to remote manager", stopCalled[0]);

        // Next bind MUST produce a fresh Shell.Task (mRemote is now null, not the old shell remote)
        assertNotNull("Next bind after stop must launch a fresh process instead of reusing stale mRemote",
                manager.createBindTask(intent, Runnable::run, conn));
    }

    @Test
    public void unprivilegedModeNeverReportsPrivilegedEvenWithNonAppWorkingUid() {
        Ops.setMode(Ops.MODE_NO_ROOT);
        Ops.setWorkingUid(Ops.SHELL_UID);

        assertFalse(Ops.isPrivileged());
        assertEquals("Users.getSelfOrRemoteUid must return myUid when Ops is not privileged",
                Process.myUid(), Users.getSelfOrRemoteUid());
        assertFalse(SelfPermissions.isSystemOrRootOrShell());
        assertFalse(SelfPermissions.isSystemOrRoot());
        assertFalse(SelfPermissions.isShell());
        assertFalse(SelfPermissions.isSystem());
    }

    @Test
    public void serviceNeedsPrivilegeChecksAppOwnPermissionEvenWhenWorkingUidIsRoot() throws Exception {
        setOpsFlag("sIsRoot", true);
        Ops.setWorkingUid(Ops.ROOT_UID);

        ServiceInfo privilegedPermService = new ServiceInfo();
        privilegedPermService.exported = true;
        privilegedPermService.permission = "android.permission.DUMP";

        Method method = AppDetailsViewModel.class.getDeclaredMethod(
                "serviceNeedsPrivilege", ServiceInfo.class, int.class);
        method.setAccessible(true);
        boolean needsPrivilege = (Boolean) method.invoke(null, privilegedPermService, UserHandleHidden.myUserId());

        assertTrue("Exported service guarded by a permission the app itself lacks must still report needsPrivilege=true",
                needsPrivilege);
    }

    private static RootServiceManager newInstanceOfRootServiceManager() throws Exception {
        java.lang.reflect.Constructor<RootServiceManager> ctor =
                RootServiceManager.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        return ctor.newInstance();
    }

    private static void resetOpsFlags() throws Exception {
        setOpsFlag("sDirectRoot", false);
        setOpsFlag("sIsAdb", false);
        setOpsFlag("sIsSystem", false);
        setOpsFlag("sIsRoot", false);
        setOpsFlag("sIsShizuku", false);
    }

    private static void setOpsFlag(String name, boolean value) throws Exception {
        Field field = Ops.class.getDeclaredField(name);
        field.setAccessible(true);
        field.setBoolean(null, value);
    }
}
