// SPDX-License-Identifier: Apache-2.0

package io.github.muntashirakon.AppManager.ipc;

import static io.github.muntashirakon.AppManager.ipc.RootService.CATEGORY_DAEMON_MODE;
import static io.github.muntashirakon.AppManager.server.common.ServerUtils.CMDLINE_START_DAEMON;
import static io.github.muntashirakon.AppManager.server.common.ServerUtils.CMDLINE_START_SERVICE;
import static io.github.muntashirakon.AppManager.server.common.ServerUtils.CMDLINE_STOP_SERVICE;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.os.Build;
import android.os.Bundle;
import android.os.Debug;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.ArrayMap;
import android.util.Log;
import android.util.Pair;

import androidx.annotation.NonNull;
import androidx.annotation.RestrictTo;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;

import com.topjohnwu.superuser.Shell;
import com.topjohnwu.superuser.ShellUtils;
import com.topjohnwu.superuser.internal.Utils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;

import io.github.muntashirakon.AppManager.BuildConfig;
import io.github.muntashirakon.AppManager.compat.ManifestCompat;
import io.github.muntashirakon.AppManager.server.common.IRootServiceManager;
import io.github.muntashirakon.AppManager.servermanager.AdbLaunchFiles;
import io.github.muntashirakon.AppManager.settings.Ops;
import io.github.muntashirakon.AppManager.utils.ContextUtils;
import io.github.muntashirakon.AppManager.utils.FileUtils;

/**
 * Runs in the non-root (client) process.
 * <p>
 * Starts the root process and manages connections with the remote process.
 */
// Copyright 2021 John "topjohnwu" Wu
@RestrictTo(RestrictTo.Scope.LIBRARY)
public class RootServiceManager implements Handler.Callback {
    static final String TAG = RootServiceManager.class.getSimpleName();
    static final String LOGGING_ENV = "AM_VERBOSE_LOGGING";
    static final String DEBUG_ENV = "AM_DEBUGGER";
    static final String CLASSPATH_ENV = "CLASSPATH";

    static final int MSG_STOP = 1;

    private static final String BUNDLE_BINDER_KEY = "binder";
    private static final String INTENT_BUNDLE_KEY = "extra.bundle";
    private static final String INTENT_DAEMON_KEY = "extra.daemon";
    private static final String RECEIVER_BROADCAST = BuildConfig.APPLICATION_ID + ".RECEIVER_BROADCAST";
    private static final String MAIN_JAR_NAME = "main.jar";
    private static final String API_27_DEBUG =
            "-Xrunjdwp:transport=dt_android_adb,suspend=n,server=y " +
                    "-Xcompiler-option --debuggable";
    private static final String API_28_DEBUG =
            "-XjdwpProvider:adbconnection -XjdwpOptions:suspend=n,server=y " +
                    "-Xcompiler-option --debuggable";
    private static final String JVMTI_ERROR = " \n" +
            "!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!\n" +
            "! Warning: JVMTI agent is enabled. Please enable the !\n" +
            "! 'Always install with package manager' option in    !\n" +
            "! Android Studio. For more details and information,  !\n" +
            "! check out RootService's Javadoc.                   !\n" +
            "!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!\n";

    private static final int REMOTE_EN_ROUTE = 1 << 0;
    private static final int DAEMON_EN_ROUTE = 1 << 1;
    private static final int RECEIVER_REGISTERED = 1 << 2;

    private static final String IPCMAIN_CLASSNAME = "io.github.muntashirakon.AppManager.server.RootServiceMain";

    private static RootServiceManager sInstance;

    public static RootServiceManager getInstance() {
        if (sInstance == null) {
            sInstance = new RootServiceManager();
        }
        return sInstance;
    }

    @SuppressLint("WrongConstant")
    static Intent getBroadcastIntent(IBinder binder, boolean isDaemon) {
        Bundle bundle = new Bundle();
        bundle.putBinder(BUNDLE_BINDER_KEY, binder);
        return new Intent(RECEIVER_BROADCAST)
                .setPackage(ContextUtils.rootContext.getPackageName())
                // Foreground: Android 14 and later hold a normal broadcast to an app in the
                // background for up to two minutes, and this process gives up after ten seconds
                .addFlags(HiddenAPIs.FLAG_RECEIVER_FROM_SHELL | Intent.FLAG_RECEIVER_FOREGROUND)
                .putExtra(INTENT_DAEMON_KEY, isDaemon)
                .putExtra(INTENT_BUNDLE_KEY, bundle);
    }

    private static void enforceMainThread() {
        if (!ShellUtils.onMainThread()) {
            throw new IllegalStateException("This method can only be called on the main thread");
        }
    }

    @NonNull
    private static ServiceKey parseIntent(Intent intent) {
        ComponentName name = intent.getComponent();
        if (name == null) {
            throw new IllegalArgumentException("The intent does not have a component set");
        }
        if (!name.getPackageName().equals(ContextUtils.getContext().getPackageName())) {
            throw new IllegalArgumentException("RootServices outside of the app are not supported");
        }
        return new ServiceKey(name, intent.hasCategory(CATEGORY_DAEMON_MODE));
    }

    /**
     * A launched process that hasn't answered by now never will: it quits ten seconds after it
     * broadcasts its binder, or it never started. The next bind launches a new one.
     */
    @VisibleForTesting
    static final long LAUNCH_ANSWER_TIMEOUT_MILLIS = 30_000;

    private RemoteProcess mRemote;
    private RemoteProcess mDaemon;

    private int mFlags = 0;
    private long mRemoteLaunchedAt;
    private long mDaemonLaunchedAt;

    // Receives service stop notifications from the remote processes
    private final Messenger mMessenger = new Messenger(new Handler(Looper.getMainLooper(), this));
    // One per connection, so a bind retried after a launch was lost doesn't connect twice
    private final Map<ServiceConnection, BindTask> mPendingTasks = new ArrayMap<>();
    private final Map<ServiceKey, RemoteServiceRecord> mServices = new ArrayMap<>();
    private final Map<ServiceConnection, ConnectionRecord> mConnections = new ArrayMap<>();

    @VisibleForTesting
    RootServiceManager() {
    }

    @SuppressLint("RestrictedApi")
    private Shell.Task startRootProcess(ComponentName name, String action) {
        Context context = ContextUtils.getContext();

        if ((mFlags & RECEIVER_REGISTERED) == 0) {
            // Register receiver to receive binder from root process
            IntentFilter filter = new IntentFilter(RECEIVER_BROADCAST);
            // Guard the receiver behind permission UPDATE_APP_OPS_STATS. This permission
            // is not obtainable by normal apps, making the receiver effectively non-exported,
            // but will allow any root/ADB/system process to send broadcast message.
            ContextCompat.registerReceiver(context, new ServiceReceiver(), filter,
                    ManifestCompat.permission.UPDATE_APP_OPS_STATS, null, ContextCompat.RECEIVER_EXPORTED);
            mFlags |= RECEIVER_REGISTERED;
        }

        return (stdin, stdout, stderr) -> {
            if (Utils.hasStartupAgents(context)) {
                Log.e(TAG, JVMTI_ERROR);
            }

            String classPath;
            String stagingCommand;
            try {
                // Root mode runs this through su, which can read the app's own cache. Every other
                // mode runs it through the local server, usually as the shell user, which can't.
                // Not hasRoot(): a rooted phone in ADB mode still launches through the shell, and
                // asking can put up a superuser prompt.
                if (Ops.isDirectRoot() || Ops.isSystem()) {
                    classPath = prepareMainJar(context).getAbsolutePath();
                    stagingCommand = "";
                } else {
                    // The shell user can't, so it copies main.jar out of the APK itself
                    classPath = AdbLaunchFiles.MAIN_JAR;
                    stagingCommand = AdbLaunchFiles.stageMainJarCommand(context);
                }
            } catch (IOException e) {
                throw new IllegalStateException("Could not stage main.jar.", e);
            }

            StringBuilder env = new StringBuilder();
            String params = getParams(env);

            String cmd = stagingCommand + getRunnerScript(env, classPath, name, action, params);
            Log.d(TAG, cmd);
            // Write command to stdin
            byte[] bytes = cmd.getBytes(StandardCharsets.UTF_8);
            stdin.write(bytes);
            stdin.write('\n');
            stdin.flush();
            // Since all output for the command is redirected to /dev/null and
            // the command runs in the background, we don't need to wait and
            // can just return.
        };
    }

    @NonNull
    private static File prepareMainJar(@NonNull Context context) throws IOException {
        File mainJar = getMainJarFile(context);
        File deCache = mainJar.getParentFile();
        if (deCache == null) {
            throw new IOException("Cache directory unavailable.");
        }
        File deStorageRoot = deCache.getParentFile();
        if (deStorageRoot != null) {
            FileUtils.chmod711(deStorageRoot);
        }
        FileUtils.chmod711(deCache);
        try (InputStream in = context.getResources().getAssets().open(MAIN_JAR_NAME);
             OutputStream out = new FileOutputStream(mainJar)) {
            copy(in, out);
        }
        FileUtils.chmod644(mainJar);
        return mainJar;
    }

    private static void copy(@NonNull InputStream in, @NonNull OutputStream out) throws IOException {
        byte[] buffer = new byte[8192];
        int len;
        while ((len = in.read(buffer)) != -1) {
            out.write(buffer, 0, len);
        }
    }

    @VisibleForTesting
    @NonNull
    static File getMainJarFile(@NonNull Context context) {
        return new File(ContextUtils.getDeContext(context).getCacheDir(), MAIN_JAR_NAME);
    }

    @SuppressLint("RestrictedApi")
    @NonNull
    private static String getParams(StringBuilder env) {
        String params = "";

        if (Utils.vLog()) {
            env.append(LOGGING_ENV + "=1 ");
        }

        // Only support debugging on SDK >= 27
        if (Build.VERSION.SDK_INT >= 27 && Debug.isDebuggerConnected()) {
            env.append(DEBUG_ENV + "=1 ");
            // Reference of the params to start jdwp:
            // https://developer.android.com/ndk/guides/wrap-script#debugging_when_using_wrapsh
            if (Build.VERSION.SDK_INT == 27) {
                params = API_27_DEBUG;
            } else {
                params = API_28_DEBUG;
            }
        }

        // Disable image dex2oat as it can be quite slow in some ROMs if triggered
        return params + " -Xnoimage-dex2oat";
    }

    @NonNull
    private String getRunnerScript(@NonNull StringBuilder env,
                                   @NonNull String classPath,
                                   @NonNull ComponentName serviceName,
                                   @NonNull String action,
                                   @NonNull String debugParams) {
        // We cannot readlink /proc/self/exe on old kernels
        @SuppressLint("RestrictedApi")
        String execFile = "/system/bin/app_process" + (Utils.isProcess64Bit() ? "64" : "32");
        env.append(CLASSPATH_ENV).append("=").append(classPath).append(" ");
        return (String.format(Locale.ROOT, "(%s %s %s /system/bin %s %s '%s' %d %s 2>&1)&",
                        env,                            // Environments
                        execFile,                       // Executable
                        debugParams,                    // Debug parameters
                        getNiceNameArg(action),         // Process name
                        IPCMAIN_CLASSNAME,              // Java command
                        serviceName.flattenToString(),  // args[0]
                        Process.myUid(),                // args[1]
                        action));                       // args[2]
    }

    @NonNull
    private String getNiceNameArg(@NonNull String action) {
        switch (action) {
            case CMDLINE_START_SERVICE:
                return String.format(Locale.ROOT, "--nice-name=%s:priv:%d",
                        BuildConfig.APPLICATION_ID, Process.myUid() / 100000);
            case CMDLINE_START_DAEMON:
                return "--nice-name=" + BuildConfig.APPLICATION_ID + ":priv:daemon";
            default:
                return "";
        }
    }

    // Returns null if binding is done synchronously, or else return key
    private ServiceKey bindInternal(Intent intent, Executor executor, ServiceConnection conn) {
        enforceMainThread();

        // Local cache
        ServiceKey key = parseIntent(intent);
        RemoteServiceRecord s = mServices.get(key);
        if (s != null) {
            mConnections.put(conn, new ConnectionRecord(s, executor));
            s.refCount++;
            IBinder binder = s.binder;
            executor.execute(() -> conn.onServiceConnected(key.getName(), binder));
            return null;
        }

        RemoteProcess p = key.isDaemon() ? mDaemon : mRemote;
        if (p == null)
            return key;

        try {
            IBinder binder = p.mgr.bind(intent);
            if (binder != null) {
                s = new RemoteServiceRecord(key, binder, p);
                mConnections.put(conn, new ConnectionRecord(s, executor));
                mServices.put(key, s);
                executor.execute(() -> conn.onServiceConnected(key.getName(), binder));
            } else if (Build.VERSION.SDK_INT >= 28) {
                executor.execute(() -> conn.onNullBinding(key.getName()));
            }
        } catch (RemoteException e) {
            Log.e(TAG, e.getMessage(), e);
            p.binderDied();
            return key;
        }

        return null;
    }

    public Shell.Task createBindTask(Intent intent, Executor executor, ServiceConnection conn) {
        ServiceKey key = bindInternal(intent, executor, conn);
        if (key == null) {
            return null;
        }
        // The binder comes back by broadcast, which a receiver holding its own broadcast in this
        // process would keep out until the launched process has given up
        HeldBroadcasts.releaseAll();
        mPendingTasks.put(conn, () -> bindInternal(intent, executor, conn) == null);
        boolean daemon = key.isDaemon();
        int mask = daemon ? DAEMON_EN_ROUTE : REMOTE_EN_ROUTE;
        long now = SystemClock.elapsedRealtime();
        long launchedAt = daemon ? mDaemonLaunchedAt : mRemoteLaunchedAt;
        if ((mFlags & mask) != 0 && now - launchedAt < LAUNCH_ANSWER_TIMEOUT_MILLIS) {
            // Launched already and can still answer
            return null;
        }
        mFlags |= mask;
        if (daemon) {
            mDaemonLaunchedAt = now;
        } else {
            mRemoteLaunchedAt = now;
        }
        String action = daemon ? CMDLINE_START_DAEMON : CMDLINE_START_SERVICE;
        return startRootProcess(key.getName(), action);
    }

    /**
     * A launched process has broadcast its binder: connect to it and run the binds waiting for it.
     */
    @VisibleForTesting
    void onRemoteAnswered(@NonNull IRootServiceManager mgr, boolean isDaemon) throws RemoteException {
        int enRouteFlag = isDaemon ? DAEMON_EN_ROUTE : REMOTE_EN_ROUTE;
        if ((mFlags & enRouteFlag) == 0 && mPendingTasks.isEmpty()) {
            Log.w(TAG, "Ignoring unexpected remote binder broadcast (no bind en route).");
            return;
        }
        mgr.connect(mMessenger.getBinder());
        RemoteProcess p = new RemoteProcess(mgr);
        if (isDaemon) {
            mDaemon = p;
            mFlags &= ~DAEMON_EN_ROUTE;
        } else {
            mRemote = p;
            mFlags &= ~REMOTE_EN_ROUTE;
        }
        for (ServiceConnection conn : new ArrayList<>(mPendingTasks.keySet())) {
            BindTask task = mPendingTasks.get(conn);
            if (task != null && task.run() && mPendingTasks.get(conn) == task) {
                mPendingTasks.remove(conn);
            }
        }
    }

    public void unbind(@NonNull ServiceConnection conn) {
        enforceMainThread();
        mPendingTasks.remove(conn);

        ConnectionRecord r = mConnections.remove(conn);
        if (r != null) {
            RemoteServiceRecord s = r.getService();
            s.refCount--;
            if (s.refCount == 0) {
                // Actually close the service
                mServices.remove(s.key);
                try {
                    s.host.mgr.unbind(s.key.getName());
                } catch (RemoteException e) {
                    Log.e(TAG, e.getMessage(), e);
                }
            }
        }
    }

    private void dropConnections(Predicate predicate) {
        Iterator<Map.Entry<ServiceConnection, ConnectionRecord>> it = mConnections.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<ServiceConnection, ConnectionRecord> e = it.next();
            ConnectionRecord r = e.getValue();
            if (predicate.eval(r.getService())) {
                r.disconnect(e.getKey());
                it.remove();
            }
        }
    }

    private void onServiceStopped(ServiceKey key) {
        RemoteServiceRecord s = mServices.remove(key);
        if (s != null)
            dropConnections(s::equals);
    }

    public Shell.Task createStopTask(Intent intent) {
        enforceMainThread();

        ServiceKey key = parseIntent(intent);
        RemoteProcess p = key.isDaemon() ? mDaemon : mRemote;
        if (p == null) {
            if (key.isDaemon()) {
                // Start a new root process to stop daemon
                return startRootProcess(key.getName(), CMDLINE_STOP_SERVICE);
            }
            return null;
        }

        try {
            p.mgr.stop(key.getName(), -1);
        } catch (RemoteException e) {
            Log.e(TAG, e.getMessage(), e);
        }

        onServiceStopped(key);
        if (!hasRemainingServicesForHost(p)) {
            mFlags &= ~(key.isDaemon() ? DAEMON_EN_ROUTE : REMOTE_EN_ROUTE);
            p.binderDied();
        }
        return null;
    }

    /**
     * Stops every hosted service and drops cached remote-process references so the next bind
     * launches a fresh process under the newly active mode instead of reusing a lingering one.
     */
    public void dropAllRemoteProcesses() {
        enforceMainThread();
        mPendingTasks.clear();
        mFlags &= ~(REMOTE_EN_ROUTE | DAEMON_EN_ROUTE);
        RemoteProcess remote = mRemote;
        RemoteProcess daemon = mDaemon;
        for (RemoteServiceRecord record : new ArrayList<>(mServices.values())) {
            try {
                record.host.mgr.stop(record.key.getName(), -1);
            } catch (RemoteException e) {
                Log.e(TAG, e.getMessage(), e);
            }
        }
        if (remote != null) {
            remote.binderDied();
        }
        if (daemon != null) {
            daemon.binderDied();
        }
        mServices.clear();
        mConnections.clear();
    }

    private boolean hasRemainingServicesForHost(@NonNull RemoteProcess host) {
        for (RemoteServiceRecord record : mServices.values()) {
            if (record.host == host) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean handleMessage(@NonNull Message msg) {
        if (msg.what == MSG_STOP) {
            onServiceStopped(new ServiceKey((ComponentName) msg.obj, msg.arg1 != 0));
        }
        return false;
    }

    private static class ServiceKey extends Pair<ComponentName, Boolean> {
        ServiceKey(ComponentName name, boolean isDaemon) {
            super(name, isDaemon);
        }

        ComponentName getName() {
            return first;
        }

        boolean isDaemon() {
            return second;
        }
    }

    private static class ConnectionRecord extends Pair<RemoteServiceRecord, Executor> {
        ConnectionRecord(RemoteServiceRecord s, Executor e) {
            super(s, e);
        }

        RemoteServiceRecord getService() {
            return first;
        }

        void disconnect(ServiceConnection conn) {
            second.execute(() -> conn.onServiceDisconnected(first.key.getName()));
        }
    }

    private class RemoteProcess extends BinderHolder {

        final IRootServiceManager mgr;

        RemoteProcess(IRootServiceManager s) throws RemoteException {
            super(s.asBinder());
            mgr = s;
        }

        @Override
        protected void onBinderDied() {
            if (mRemote == this)
                mRemote = null;
            if (mDaemon == this)
                mDaemon = null;

            Iterator<RemoteServiceRecord> sit = mServices.values().iterator();
            while (sit.hasNext()) {
                if (sit.next().host == this) {
                    sit.remove();
                }
            }
            dropConnections(s -> s.host == this);
        }
    }

    private static class RemoteServiceRecord {
        final ServiceKey key;
        final IBinder binder;
        final RemoteProcess host;
        int refCount = 1;

        RemoteServiceRecord(ServiceKey key, IBinder binder, RemoteProcess host) {
            this.key = key;
            this.binder = binder;
            this.host = host;
        }
    }

    private class ServiceReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            Bundle bundle = intent.getBundleExtra(INTENT_BUNDLE_KEY);
            if (bundle == null)
                return;
            IBinder binder = bundle.getBinder(BUNDLE_BINDER_KEY);
            if (binder == null)
                return;

            IRootServiceManager mgr = IRootServiceManager.Stub.asInterface(binder);
            try {
                onRemoteAnswered(mgr, intent.getBooleanExtra(INTENT_DAEMON_KEY, false));
            } catch (RemoteException e) {
                // Most likely a process that gave up before this arrived
                Log.e(TAG, e.getMessage(), e);
            }
        }
    }

    private interface BindTask {
        boolean run();
    }

    private interface Predicate {
        boolean eval(RemoteServiceRecord s);
    }
}
