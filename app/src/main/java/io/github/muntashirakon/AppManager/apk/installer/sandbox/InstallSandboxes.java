// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.installer.sandbox;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.UserHandleHidden;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.runner.Runner;
import io.github.muntashirakon.AppManager.self.SelfPermissions;

/**
 * Isolated install targets (#124): one new secondary user per sandboxed app, made through the
 * privileged shell. A secondary user has its own app data, storage, accounts and package
 * visibility, so the app can't see the owner's apps or files. Promoting installs the same package
 * for the current user and removes the sandbox; purging removes the user with everything in it.
 */
public final class InstallSandboxes {
    public static final String TAG = InstallSandboxes.class.getSimpleName();

    /**
     * The installer's user choice that means "a new sandbox user". It's no real user ID: the
     * install service swaps it for the user it creates.
     */
    public static final int NEW_SANDBOX_USER = -1000;

    private static final String PREFS = "install_sandboxes";
    private static final String KEY_SANDBOXES = "sandboxes";
    private static final Pattern CREATED_USER = Pattern.compile("created user id (\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern MAX_USERS = Pattern.compile("Maximum supported users:\\s*(\\d+)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern USER_LINE = Pattern.compile("UserInfo\\{(\\d+):");
    private static final Pattern INSTALLED_FOR_USER = Pattern.compile("^Package (\\S+) installed for user",
            Pattern.CASE_INSENSITIVE | Pattern.MULTILINE);

    public interface Shell {
        /** Runs a command as the privileged user and returns its exit code and output. */
        @NonNull
        ShellResult run(@NonNull String... command);
    }

    public static final class ShellResult {
        public final int exitCode;
        @NonNull
        public final String output;

        public ShellResult(int exitCode, @NonNull String output) {
            this.exitCode = exitCode;
            this.output = output;
        }
    }

    /** A failure the user can read and act on. */
    public static class SandboxException extends Exception {
        public SandboxException(@NonNull String message) {
            super(message);
        }
    }

    public static final class Sandbox {
        public final int userId;
        @NonNull
        public final String packageName;
        @Nullable
        public final String label;
        public final long createdAt;

        public Sandbox(int userId, @NonNull String packageName, @Nullable String label, long createdAt) {
            this.userId = userId;
            this.packageName = packageName;
            this.label = label;
            this.createdAt = createdAt;
        }
    }

    /**
     * The sandbox user made for one install. Closing it removes the user unless {@link #keep} ran,
     * so a failed or cancelled install never leaves an empty user behind.
     */
    public static final class PendingSandbox implements AutoCloseable {
        @NonNull
        private final Context mContext;
        private int mUserId = -1;

        public PendingSandbox(@NonNull Context context) {
            mContext = context;
        }

        /** Creates the sandbox user; see {@link #createSandboxUser}. */
        @WorkerThread
        public synchronized int create(@NonNull String name) throws SandboxException {
            mUserId = createSandboxUser(mContext, name);
            return mUserId;
        }

        /**
         * Keeps the sandbox after a successful install: records it for the Sandboxes screen and
         * starts the user in the background. Does nothing when no sandbox was made.
         */
        @WorkerThread
        public synchronized void keep(@NonNull String packageName, @Nullable String label) {
            if (mUserId < 0) {
                return;
            }
            record(mContext, new Sandbox(mUserId, packageName, label, System.currentTimeMillis()));
            startInBackground(mUserId);
            mUserId = -1;
        }

        @WorkerThread
        @Override
        public synchronized void close() {
            if (mUserId < 0) {
                return;
            }
            try {
                removeUser(mContext, mUserId);
            } catch (SandboxException e) {
                Log.w(TAG, "Could not remove the unused sandbox user %d", e, mUserId);
            }
            mUserId = -1;
        }
    }

    @VisibleForTesting
    interface Privileges {
        boolean canCreateUsers();
    }

    @VisibleForTesting
    static volatile Privileges sPrivileges = SelfPermissions::isSystemOrRootOrShell;

    @VisibleForTesting
    static volatile Shell sShell = command -> {
        Runner.Result result = Runner.runCommand(command);
        return new ShellResult(result.getExitCode(), result.getOutput());
    };

    private InstallSandboxes() {
    }

    /**
     * Why a sandbox can't be made in the current mode, or {@code null} when it can. Creating users
     * takes the shell's or root's CREATE_USERS permission; an app on its own never has it.
     */
    @Nullable
    public static String getUnavailableReason(@NonNull Context context) {
        if (!sPrivileges.canCreateUsers()) {
            return context.getString(R.string.install_sandbox_needs_privileges);
        }
        return null;
    }

    /**
     * Creates the user a sandboxed install goes into. An ephemeral user (Android 7.0 and later) is
     * removed by the system when it stops or the device restarts.
     *
     * @return the new user's ID
     */
    @WorkerThread
    public static int createSandboxUser(@NonNull Context context, @NonNull String name) throws SandboxException {
        String reason = getUnavailableReason(context);
        if (reason != null) {
            throw new SandboxException(reason);
        }
        int max = parseMaxUsers(sShell.run("pm", "get-max-users").output);
        int current = countUsers(sShell.run("pm", "list", "users").output);
        if (max > 0 && current >= max) {
            throw new SandboxException(context.getResources().getQuantityString(R.plurals.install_sandbox_user_limit,
                    max, max));
        }
        String userName = "Sandbox " + name;
        ShellResult result = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                ? sShell.run("pm", "create-user", "--ephemeral", userName)
                : sShell.run("pm", "create-user", userName);
        int userId = parseCreatedUserId(result.output);
        if (userId < 0) {
            throw new SandboxException(context.getString(R.string.install_sandbox_create_failed,
                    result.output.trim()));
        }
        return userId;
    }

    /**
     * Starts the sandbox user in the background so its apps can run without switching to it.
     * Failing here only means the app runs once the user is started some other way.
     */
    @WorkerThread
    public static boolean startInBackground(int userId) {
        ShellResult result = sShell.run("am", "start-user", String.valueOf(userId));
        boolean started = result.exitCode == 0 && !result.output.toLowerCase(Locale.ROOT).contains("error");
        if (!started) {
            Log.w(TAG, "Could not start sandbox user %d: %s", userId, result.output);
        }
        return started;
    }

    /** Installs the sandboxed package for the current user too, then removes the sandbox. */
    @WorkerThread
    public static void promote(@NonNull Context context, @NonNull Sandbox sandbox) throws SandboxException {
        ShellResult result = sShell.run("pm", "install-existing", "--user",
                String.valueOf(UserHandleHidden.myUserId()), sandbox.packageName);
        // Only "Package <name> installed for user: <id>" means success. A failure such as
        // "Failure [not installed for 11]" also holds the word "installed", and treating it as a
        // success would purge the sandbox and the only copy of the app's data.
        Matcher installed = INSTALLED_FOR_USER.matcher(result.output);
        boolean promoted = false;
        while (installed.find()) {
            if (sandbox.packageName.equals(installed.group(1))) {
                promoted = true;
                break;
            }
        }
        if (result.exitCode != 0 || !promoted) {
            throw new SandboxException(context.getString(R.string.install_sandbox_promote_failed,
                    result.output.trim()));
        }
        purge(context, sandbox);
    }

    /** Removes the sandbox user and everything in it. */
    @WorkerThread
    public static void purge(@NonNull Context context, @NonNull Sandbox sandbox) throws SandboxException {
        removeUser(context, sandbox.userId);
        remove(context, sandbox.userId);
    }

    @WorkerThread
    public static void removeUser(@NonNull Context context, int userId) throws SandboxException {
        if (userId == UserHandleHidden.myUserId() || userId <= 0) {
            throw new SandboxException(context.getString(R.string.install_sandbox_remove_failed,
                    String.valueOf(userId)));
        }
        ShellResult result = sShell.run("pm", "remove-user", String.valueOf(userId));
        if (result.exitCode != 0 || !result.output.toLowerCase(Locale.ROOT).contains("success")) {
            // Already gone (an ephemeral user after a restart) counts as removed
            if (!userExists(userId)) {
                return;
            }
            throw new SandboxException(context.getString(R.string.install_sandbox_remove_failed,
                    result.output.trim()));
        }
    }

    @WorkerThread
    static boolean userExists(int userId) {
        return listUserIds(sShell.run("pm", "list", "users").output).contains(userId);
    }

    /** Sandboxes on record whose user still exists; records of users that are gone are dropped. */
    @WorkerThread
    @NonNull
    public static List<Sandbox> list(@NonNull Context context) {
        List<Sandbox> recorded = readAll(context);
        if (recorded.isEmpty()) {
            return recorded;
        }
        List<Integer> userIds = listUserIds(sShell.run("pm", "list", "users").output);
        if (userIds.isEmpty()) {
            // The shell didn't answer: keep the records rather than forget sandboxes that exist
            return recorded;
        }
        List<Sandbox> alive = new ArrayList<>();
        for (Sandbox sandbox : recorded) {
            if (userIds.contains(sandbox.userId)) {
                alive.add(sandbox);
            }
        }
        if (alive.size() != recorded.size()) {
            writeAll(context, alive);
        }
        return alive;
    }

    public static synchronized void record(@NonNull Context context, @NonNull Sandbox sandbox) {
        List<Sandbox> all = readAll(context);
        all.add(sandbox);
        writeAll(context, all);
    }

    static synchronized void remove(@NonNull Context context, int userId) {
        List<Sandbox> all = readAll(context);
        List<Sandbox> kept = new ArrayList<>();
        for (Sandbox sandbox : all) {
            if (sandbox.userId != userId) {
                kept.add(sandbox);
            }
        }
        writeAll(context, kept);
    }

    @NonNull
    private static synchronized List<Sandbox> readAll(@NonNull Context context) {
        String json = prefs(context).getString(KEY_SANDBOXES, "[]");
        List<Sandbox> sandboxes = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); ++i) {
                JSONObject object = array.getJSONObject(i);
                sandboxes.add(new Sandbox(object.getInt("user_id"), object.getString("package"),
                        object.optString("label", null), object.optLong("created", 0)));
            }
        } catch (JSONException e) {
            Log.w(TAG, "Unreadable sandbox records, starting over", e);
        }
        return sandboxes;
    }

    private static synchronized void writeAll(@NonNull Context context, @NonNull List<Sandbox> sandboxes) {
        JSONArray array = new JSONArray();
        try {
            for (Sandbox sandbox : sandboxes) {
                JSONObject object = new JSONObject();
                object.put("user_id", sandbox.userId);
                object.put("package", sandbox.packageName);
                if (sandbox.label != null) object.put("label", sandbox.label);
                object.put("created", sandbox.createdAt);
                array.put(object);
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        prefs(context).edit().putString(KEY_SANDBOXES, array.toString()).apply();
    }

    @NonNull
    private static SharedPreferences prefs(@NonNull Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    @VisibleForTesting
    static int parseCreatedUserId(@NonNull String output) {
        Matcher matcher = CREATED_USER.matcher(output);
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : -1;
    }

    @VisibleForTesting
    static int parseMaxUsers(@NonNull String output) {
        Matcher matcher = MAX_USERS.matcher(output);
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : -1;
    }

    @VisibleForTesting
    static int countUsers(@NonNull String output) {
        return listUserIds(output).size();
    }

    @NonNull
    @VisibleForTesting
    static List<Integer> listUserIds(@NonNull String output) {
        List<Integer> ids = new ArrayList<>();
        Matcher matcher = USER_LINE.matcher(output);
        while (matcher.find()) {
            ids.add(Integer.parseInt(matcher.group(1)));
        }
        return Collections.unmodifiableList(ids);
    }
}
