// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.os.Process;
import android.os.RemoteException;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

import java.io.IOException;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

import io.github.muntashirakon.AppManager.adb.AdbUtils;
import io.github.muntashirakon.AppManager.ipc.LocalServices;
import io.github.muntashirakon.AppManager.ipc.RootService;
import io.github.muntashirakon.AppManager.runner.RunnerUtils;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.server.common.ConfigParams;
import io.github.muntashirakon.AppManager.server.common.ServerActions;
import io.github.muntashirakon.AppManager.servermanager.LocalServer;
import io.github.muntashirakon.AppManager.servermanager.ServerConfig;
import io.github.muntashirakon.AppManager.servermanager.ServerStatusChangeReceiver;
import io.github.muntashirakon.AppManager.shizuku.ShizukuBridge;
import io.github.muntashirakon.AppManager.users.Users;
import io.github.muntashirakon.adb.AdbPairingRequiredException;

@RunWith(RobolectricTestRunner.class)
@Config(shadows = {
        OpsModeSwitchTeardownTest.FakeRunnerUtils.class,
        OpsModeSwitchTeardownTest.FakeShizukuBridge.class,
        OpsModeSwitchTeardownTest.FakeLocalServer.class,
        OpsModeSwitchTeardownTest.FakeLocalServices.class,
        OpsModeSwitchTeardownTest.FakeRootService.class,
        OpsModeSwitchTeardownTest.FakeUsers.class,
        OpsModeSwitchTeardownTest.FakeAdbUtils.class,
        OpsModeSwitchTeardownTest.FakeSelfPermissions.class,
})
public class OpsModeSwitchTeardownTest {
    static final List<String> sEvents = new ArrayList<>();
    static boolean sServicesAlive;
    static boolean sShizukuAlive;
    static boolean sNonShizukuAlive;
    static int sBoundUid = Process.myUid();
    static final Queue<Integer> sNextBindUids = new ArrayDeque<>();
    static boolean sServerHeld;
    static boolean sRestartThrowsIo;
    static boolean sRestartThrowsPairing;
    static boolean sRestartRequiresAdbMode;
    static boolean sShizukuSupportsUserService;
    static boolean sShizukuHasPermission;
    static boolean sAdbdRunning;
    static boolean sHasRoot;
    static boolean sWifiConnected;
    static SelfPermissions.ShellAccessState sShellAccessState = SelfPermissions.ShellAccessState.FULL;

    private final Context mContext = ApplicationProvider.getApplicationContext();

    @Before
    public void setUp() throws Exception {
        resetState();
        ServerConfig.init(mContext);
    }

    @After
    public void tearDown() throws Exception {
        resetState();
    }

    private void resetState() throws Exception {
        sEvents.clear();
        sServicesAlive = false;
        sShizukuAlive = false;
        sNonShizukuAlive = false;
        sBoundUid = Process.myUid();
        sNextBindUids.clear();
        sServerHeld = false;
        sRestartThrowsIo = false;
        sRestartThrowsPairing = false;
        sRestartRequiresAdbMode = false;
        sShizukuSupportsUserService = false;
        sShizukuHasPermission = false;
        sAdbdRunning = true;
        sHasRoot = false;
        sWifiConnected = true;
        sShellAccessState = SelfPermissions.ShellAccessState.FULL;
        setOpsFlag("sDirectRoot", false);
        setOpsFlag("sPendingSwitchFromRoot", false);
        setOpsFlag("sIsRoot", false);
        setOpsFlag("sIsAdb", false);
        setOpsFlag("sIsShizuku", false);
        setOpsFlag("sIsSystem", false);
        Ops.setWorkingUid(Process.myUid());
        Ops.setMode(Ops.MODE_NO_ROOT);
        ServerStatusChangeReceiver.allowPendingServerStart();
    }

    @Test
    public void switchingRootToAdbTearsDownRootPrivAndRequiresShellUid() throws Exception {
        setOpsFlag("sDirectRoot", true);
        setOpsFlag("sIsRoot", true);
        sServicesAlive = true;
        sNonShizukuAlive = true;
        sBoundUid = Ops.ROOT_UID;
        sNextBindUids.add(Ops.SHELL_UID);

        int status = Ops.init(mContext, true, Ops.MODE_ADB_OVER_TCP);

        assertEquals(Ops.STATUS_SUCCESS, status);
        assertTrue("Must stop old Root services before rebinding ADB: " + sEvents,
                sEvents.contains("LocalServices.stopServices"));
        assertTrue("Must terminate lingering root :priv process: " + sEvents,
                sEvents.contains("RootService.terminateLingeringPrivProcessAsRoot"));
        assertEquals(Ops.SHELL_UID, LocalServices.getBoundUid());
        assertTrue(Ops.isAdb());
        assertFalse(Ops.isDirectRoot());
        assertFalse(Ops.isShizuku());
    }

    @Test
    public void switchingRootToAdbFailsAndTearsDownIfRootPrivPersists() throws Exception {
        setOpsFlag("sDirectRoot", true);
        setOpsFlag("sIsRoot", true);
        sServicesAlive = true;
        sNonShizukuAlive = true;
        sBoundUid = Ops.ROOT_UID;
        // Both initial bind and retry still answer as UID 0 (lingering root :priv).
        sNextBindUids.add(Ops.ROOT_UID);
        sNextBindUids.add(Ops.ROOT_UID);

        int status = Ops.init(mContext, true, Ops.MODE_ADB_OVER_TCP);

        assertEquals(Ops.STATUS_FAILURE, status);
        assertFalse("Must not leave any service bound on failed Root->ADB switch", LocalServices.alive());
        assertNoPrivilegedFlags();
        assertEquals(Process.myUid(), Ops.getWorkingUid());
    }

    @Test
    public void switchingAdbToShizukuWithoutPermissionTearsDownAdbAndClearsFlags() throws Exception {
        setOpsFlag("sIsAdb", true);
        sServicesAlive = true;
        sNonShizukuAlive = true;
        sServerHeld = true;
        sBoundUid = Ops.SHELL_UID;
        sShizukuSupportsUserService = true;
        sShizukuHasPermission = false;

        int status = Ops.init(mContext, true, Ops.MODE_SHIZUKU);

        assertEquals(Ops.STATUS_SHIZUKU_PERMISSION_REQUIRED, status);
        assertFalse("Old ADB services must not stay bound", LocalServices.alive());
        assertFalse("Old LocalServer must be closed", sServerHeld);
        assertNoPrivilegedFlags();
        assertEquals(Process.myUid(), Ops.getWorkingUid());
    }

    @Test
    public void incompleteAdbShellTearsDownServicesAndServer() throws Exception {
        sNextBindUids.add(Ops.SHELL_UID);
        sShellAccessState = SelfPermissions.ShellAccessState.INCOMPLETE;

        int status = Ops.init(mContext, true, Ops.MODE_ADB_OVER_TCP);

        assertEquals(Ops.STATUS_FAILURE_ADB_NEED_MORE_PERMS, status);
        assertFalse(LocalServices.alive());
        assertFalse(sServerHeld);
        assertNoPrivilegedFlags();
        assertEquals(Process.myUid(), Ops.getWorkingUid());
    }

    @Test
    public void shizukuToWirelessDebuggingClearsShizukuFlagSoLocalServerCanStart() throws Exception {
        setOpsFlag("sIsShizuku", true);
        setOpsFlag("sIsAdb", true);
        sServicesAlive = true;
        sShizukuAlive = true;
        sBoundUid = Ops.SHELL_UID;
        sRestartRequiresAdbMode = true;
        sNextBindUids.add(Ops.SHELL_UID);

        int status = Ops.autoConnectWirelessDebugging(mContext);

        assertEquals(Ops.STATUS_SUCCESS, status);
        assertTrue("Ops.isAdb() must be true (not Shizuku) after wireless ADB connects", Ops.isAdb());
        assertFalse(Ops.isShizuku());
        assertEquals(Ops.SHELL_UID, LocalServices.getBoundUid());
    }

    @Test
    public void shizukuToWirelessDebuggingRestoresShizukuOnPairingOrConnectFailure() throws Exception {
        setOpsFlag("sIsShizuku", true);
        setOpsFlag("sIsAdb", true);
        sServicesAlive = true;
        sShizukuAlive = true;
        sBoundUid = Ops.SHELL_UID;
        Ops.setWorkingUid(Ops.SHELL_UID);
        sRestartThrowsPairing = true;

        int status = Ops.autoConnectWirelessDebugging(mContext);

        assertEquals(Ops.STATUS_ADB_PAIRING_REQUIRED, status);
        assertTrue("Shizuku flag must be restored when Wireless debugging fails", Ops.isShizuku());
        assertTrue("Shizuku services must remain bound", LocalServices.alive());
        assertEquals(Ops.SHELL_UID, Ops.getWorkingUid());
    }

    @Test
    public void lateServerStartedBroadcastFromCanceledStartIsIgnored() {
        Ops.setMode(Ops.MODE_ADB_OVER_TCP);
        Ops.setWorkingUid(Process.myUid());
        ServerStatusChangeReceiver.cancelPendingServerStart();

        Intent started = new Intent(ServerActions.ACTION_SERVER_STARTED)
                .putExtra(ConfigParams.PARAM_TOKEN, ServerConfig.getLocalToken())
                .putExtra(ConfigParams.PARAM_PATH, String.valueOf(ServerConfig.getLocalServerPort()))
                .putExtra(ConfigParams.PARAM_UID, String.valueOf(Ops.SHELL_UID));
        new ServerStatusChangeReceiver().onReceive(mContext, started);

        assertEquals("Canceled start broadcast must not update working UID",
                Process.myUid(), Ops.getWorkingUid());
        assertFalse(ServerStatusChangeReceiver.shouldAcceptServerBroadcast(
                Ops.MODE_ADB_OVER_TCP, false, false, false, true));
    }

    @Test
    public void staleServerStoppedAndDisconnectedDoNotClobberRootOrShizukuWorkingUid() throws Exception {
        setOpsFlag("sIsShizuku", true);
        Ops.setMode(Ops.MODE_SHIZUKU);
        Ops.setWorkingUid(Ops.SHELL_UID);

        Intent stopped = new Intent(ServerActions.ACTION_SERVER_STOPPED)
                .putExtra(ConfigParams.PARAM_TOKEN, ServerConfig.getLocalToken())
                .putExtra(ConfigParams.PARAM_PATH, String.valueOf(ServerConfig.getLocalServerPort()))
                .putExtra(ConfigParams.PARAM_UID, String.valueOf(Ops.SHELL_UID));
        new ServerStatusChangeReceiver().onReceive(mContext, stopped);
        assertEquals("Stale ADB stop broadcast must not overwrite Shizuku UID",
                Ops.SHELL_UID, Ops.getWorkingUid());

        setOpsFlag("sIsShizuku", false);
        setOpsFlag("sDirectRoot", true);
        Ops.setMode(Ops.MODE_ROOT);
        Ops.setWorkingUid(Ops.ROOT_UID);

        Intent disconnected = new Intent(ServerActions.ACTION_SERVER_DISCONNECTED)
                .putExtra(ConfigParams.PARAM_TOKEN, ServerConfig.getLocalToken())
                .putExtra(ConfigParams.PARAM_PATH, String.valueOf(ServerConfig.getLocalServerPort()))
                .putExtra(ConfigParams.PARAM_UID, String.valueOf(Ops.SHELL_UID));
        new ServerStatusChangeReceiver().onReceive(mContext, disconnected);
        assertEquals("Stale ADB disconnect broadcast must not overwrite Root UID",
                Ops.ROOT_UID, Ops.getWorkingUid());
    }

    @Test
    public void serverStartCancelledRejectsBroadcastEvenWhileActiveAdbIsTrue() {
        assertFalse("Cancelled start must reject broadcast even during teardown while activeAdb is still true",
                ServerStatusChangeReceiver.shouldAcceptServerBroadcast(
                        Ops.MODE_ADB_OVER_TCP, true, false, false, true));
    }

    @Test
    public void modeRootFailsAndTearsDownWhenRetryStillBindsShellUid() throws Exception {
        sHasRoot = true;
        sServicesAlive = true;
        sNonShizukuAlive = true;
        sBoundUid = Ops.SHELL_UID;
        sNextBindUids.add(Ops.SHELL_UID);
        sNextBindUids.add(Ops.SHELL_UID);

        int status = Ops.init(mContext, true, Ops.MODE_ROOT);

        assertEquals(Ops.STATUS_FAILURE, status);
        assertNoPrivilegedFlags();
        assertFalse("Services must be stopped when root bind only reaches shell UID", LocalServices.alive());
    }

    @Test
    public void rootToWirelessDebuggingAfterPairingStillRequiresShellUid() throws Exception {
        setOpsFlag("sDirectRoot", true);
        setOpsFlag("sIsRoot", true);
        sServicesAlive = true;
        sNonShizukuAlive = true;
        sBoundUid = Ops.ROOT_UID;
        sRestartThrowsPairing = true;

        int autoStatus = Ops.autoConnectWirelessDebugging(mContext);
        assertEquals(Ops.STATUS_ADB_PAIRING_REQUIRED, autoStatus);
        assertTrue("Root :priv cleanup must have run during pairing transition",
                sEvents.contains("RootService.terminateLingeringPrivProcessAsRoot"));

        // Now pairing finished and connectAdb runs; if a lingering root service still answers, it must fail.
        sRestartThrowsPairing = false;
        sNextBindUids.add(Ops.ROOT_UID);
        sNextBindUids.add(Ops.ROOT_UID);

        int connectStatus = Ops.connectAdb(mContext, 37123, Ops.STATUS_FAILURE);
        assertEquals(Ops.STATUS_FAILURE, connectStatus);
        assertNoPrivilegedFlags();
    }

    @Test
    public void shizukuToWirelessDebuggingWithWifiOffRestoresShizuku() throws Exception {
        setOpsFlag("sIsShizuku", true);
        sServicesAlive = true;
        sShizukuAlive = true;
        sBoundUid = Ops.SHELL_UID;
        sShizukuSupportsUserService = true;
        sShizukuHasPermission = true;
        sWifiConnected = false;

        int status = Ops.init(mContext, true, Ops.MODE_ADB_WIFI);

        assertEquals(Ops.STATUS_FAILURE, status);
        assertTrue("Active Shizuku must stay/restore when Wireless debugging fails with Wi-Fi off",
                Ops.isShizuku());
        assertTrue(LocalServices.alive());
    }

    private static void setOpsFlag(@NonNull String name, boolean value) throws ReflectiveOperationException {
        Field field = Ops.class.getDeclaredField(name);
        field.setAccessible(true);
        field.setBoolean(null, value);
    }

    private static void assertNoPrivilegedFlags() {
        assertFalse(Ops.isDirectRoot());
        assertFalse(Ops.isPrivileged());
        assertFalse(Ops.isAdb());
        assertFalse(Ops.isShizuku());
        assertFalse(Ops.isSystem());
    }

    @Implements(RunnerUtils.class)
    public static class FakeRunnerUtils {
        @Implementation
        protected static Boolean isAppGrantedRoot() {
            return sHasRoot;
        }
    }

    @Implements(ShizukuBridge.class)
    public static class FakeShizukuBridge {
        @Implementation
        protected static boolean isUsable() {
            return sShizukuSupportsUserService && sShizukuHasPermission;
        }

        @Implementation
        protected static boolean supportsUserService() {
            return sShizukuSupportsUserService;
        }

        @Implementation
        protected static boolean hasPermission() {
            return sShizukuHasPermission;
        }
    }

    @Implements(LocalServer.class)
    public static class FakeLocalServer {
        @Implementation
        protected static void restart() throws IOException, AdbPairingRequiredException {
            sEvents.add("LocalServer.restart adb=" + Ops.isAdb() + " shizuku=" + Ops.isShizuku());
            if (sRestartRequiresAdbMode && !Ops.isAdb()) {
                throw new IOException("Could not create session");
            }
            if (sRestartThrowsPairing) {
                throw new AdbPairingRequiredException("Pairing required");
            }
            if (sRestartThrowsIo) {
                throw new IOException("Simulated ADB restart failure");
            }
            sServerHeld = true;
        }

        @Implementation
        protected static boolean alive(Context context) {
            return sServerHeld;
        }

        @Implementation
        protected static void closeIfConnected() {
            sEvents.add("LocalServer.closeIfConnected");
            sServerHeld = false;
        }
    }

    @Implements(LocalServices.class)
    public static class FakeLocalServices {
        @Implementation
        protected static boolean alive() {
            return sServicesAlive;
        }

        @Implementation
        protected static boolean isShizukuAlive() {
            return sShizukuAlive;
        }

        @Implementation
        protected static boolean isNonShizukuAlive() {
            return sNonShizukuAlive;
        }

        @Implementation
        protected static int getBoundUid() {
            return sServicesAlive ? sBoundUid : Process.myUid();
        }

        @Implementation
        protected static void stopServices() {
            sEvents.add("LocalServices.stopServices");
            sServicesAlive = false;
            sShizukuAlive = false;
            sNonShizukuAlive = false;
            sBoundUid = Process.myUid();
            Ops.setWorkingUid(Process.myUid());
        }

        @Implementation
        protected static void bindServices() throws RemoteException {
            sEvents.add("LocalServices.bindServices");
            Integer nextUid = sNextBindUids.poll();
            if (nextUid == null) {
                throw new RemoteException("No bind UID configured");
            }
            sServicesAlive = true;
            sShizukuAlive = Ops.isShizuku();
            sNonShizukuAlive = !Ops.isShizuku();
            sBoundUid = nextUid;
            Ops.setWorkingUid(nextUid);
        }

        @Implementation
        protected static void bindServicesIfNotAlready() throws RemoteException {
            if (!sServicesAlive) {
                bindServices();
            }
        }
    }

    @Implements(RootService.class)
    public static class FakeRootService {
        @Implementation
        protected static void terminateLingeringPrivProcessAsRoot() {
            terminateLingeringPrivProcessAsRoot(false);
        }

        @Implementation
        protected static void terminateLingeringPrivProcessAsRoot(boolean forceRootShell) {
            if (!forceRootShell && !Ops.isDirectRoot()) {
                return;
            }
            sEvents.add("RootService.terminateLingeringPrivProcessAsRoot");
        }
    }

    @Implements(Users.class)
    public static class FakeUsers {
        @Implementation
        protected static int getSelfOrRemoteUid() {
            return sServicesAlive ? sBoundUid : Process.myUid();
        }
    }

    @Implements(AdbUtils.class)
    public static class FakeAdbUtils {
        @Implementation
        protected static boolean isAdbdRunning() {
            return sAdbdRunning;
        }

        @Implementation
        protected static boolean isWifiConnected(@NonNull Context context) {
            return sWifiConnected;
        }

        @Implementation
        protected static int getAdbPortOrDefault() {
            return ServerConfig.DEFAULT_ADB_PORT;
        }
    }

    @Implements(SelfPermissions.class)
    public static class FakeSelfPermissions {
        @Implementation
        protected static SelfPermissions.ShellAccessState evaluateShellAccess() {
            return sShellAccessState;
        }

        @Implementation
        protected static void init() {
        }
    }
}
