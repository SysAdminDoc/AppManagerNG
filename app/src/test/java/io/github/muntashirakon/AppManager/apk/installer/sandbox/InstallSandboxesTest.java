// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.installer.sandbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.os.UserHandleHidden;

import androidx.annotation.NonNull;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.self.SelfPermissions;

/**
 * Sandbox users for installs (#124): the shell commands, the user limit and the records.
 */
@RunWith(RobolectricTestRunner.class)
public class InstallSandboxesTest {
    private final List<String> mCommands = new ArrayList<>();
    private InstallSandboxes.Shell mOriginal;
    private String mUsers;
    private int mMaxUsers;
    private String mCreateOutput;
    private String mRemoveOutput;
    private String mInstallExistingOutput;
    private Context mContext;

    @Before
    public void setUp() {
        mContext = RuntimeEnvironment.getApplication();
        mOriginal = InstallSandboxes.sShell;
        mUsers = "Users:\n\tUserInfo{0:Owner:c13} running\n\tUserInfo{10:Work profile:1030} running\n";
        mMaxUsers = 4;
        mCreateOutput = "Success: created user id 11\n";
        mRemoveOutput = "Success: removed user\n";
        mInstallExistingOutput = "Package com.example.untrusted installed for user: 0\n";
        InstallSandboxes.sShell = command -> {
            String joined = String.join(" ", command);
            mCommands.add(joined);
            if (joined.equals("pm get-max-users")) {
                return new InstallSandboxes.ShellResult(0, "Maximum supported users: " + mMaxUsers + "\n");
            }
            if (joined.equals("pm list users")) {
                return new InstallSandboxes.ShellResult(0, mUsers);
            }
            if (joined.startsWith("pm create-user")) {
                return new InstallSandboxes.ShellResult(0, mCreateOutput);
            }
            if (joined.startsWith("pm remove-user")) {
                return new InstallSandboxes.ShellResult(0, mRemoveOutput);
            }
            if (joined.startsWith("pm install-existing")) {
                return new InstallSandboxes.ShellResult(0, mInstallExistingOutput);
            }
            return new InstallSandboxes.ShellResult(0, "");
        };
    }

    @After
    public void tearDown() {
        InstallSandboxes.sShell = mOriginal;
        InstallSandboxes.sPrivileges = SelfPermissions::isSystemOrRootOrShell;
        mContext.getSharedPreferences("install_sandboxes", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test
    public void withoutRootOrAdbTheSandboxIsUnavailableWithAReason() {
        InstallSandboxes.sPrivileges = () -> false;
        String reason = InstallSandboxes.getUnavailableReason(mContext);
        assertEquals(mContext.getString(R.string.install_sandbox_needs_privileges), reason);
        try {
            InstallSandboxes.createSandboxUser(mContext, "com.example.untrusted");
            fail("No user may be created without privileges");
        } catch (InstallSandboxes.SandboxException e) {
            assertEquals(reason, e.getMessage());
        }
        assertTrue(mCommands.isEmpty());
    }

    @Test
    public void outputParsingMatchesWhatPmPrints() {
        assertEquals(11, InstallSandboxes.parseCreatedUserId("Success: created user id 11"));
        assertEquals(-1, InstallSandboxes.parseCreatedUserId("Error: couldn't create User."));
        assertEquals(4, InstallSandboxes.parseMaxUsers("Maximum supported users: 4"));
        assertEquals(Arrays.asList(0, 10), InstallSandboxes.listUserIds(mUsers));
    }

    @Test
    @Config(sdk = 34)
    public void createsAnEphemeralUserBelowTheLimit() throws Exception {
        withPrivileges(() -> {
            int userId = InstallSandboxes.createSandboxUser(mContext, "com.example.untrusted");
            assertEquals(11, userId);
            assertTrue(mCommands.toString(), mCommands.contains("pm get-max-users"));
            assertTrue(mCommands.toString(),
                    mCommands.contains("pm create-user --ephemeral Sandbox com.example.untrusted"));
            return null;
        });
    }

    @Test
    public void refusesWhenTheDeviceHasNoRoomForAnotherUser() throws Exception {
        mUsers += "\tUserInfo{11:A:0}\n\tUserInfo{12:B:0}\n";
        withPrivileges(() -> {
            try {
                InstallSandboxes.createSandboxUser(mContext, "com.example.untrusted");
                fail("The limit must stop the create");
            } catch (InstallSandboxes.SandboxException e) {
                assertEquals("This device allows 4 users and has no room for another. Purge a sandbox or remove a "
                        + "user first.", e.getMessage());
            }
            for (String command : mCommands) {
                assertTrue(command, !command.startsWith("pm create-user"));
            }
            return null;
        });
    }

    @Test
    public void aOneUserDeviceSaysUserNotUsers() throws Exception {
        mMaxUsers = 1;
        withPrivileges(() -> {
            try {
                InstallSandboxes.createSandboxUser(mContext, "com.example.untrusted");
                fail("The limit must stop the create");
            } catch (InstallSandboxes.SandboxException e) {
                assertEquals("This device allows 1 user and has no room for another. Purge a sandbox or remove a "
                        + "user first.", e.getMessage());
            }
            return null;
        });
    }

    @Test
    public void promoteInstallsForTheCurrentUserThenRemovesTheSandbox() throws Exception {
        mUsers += "\tUserInfo{11:Sandbox:0}\n";
        InstallSandboxes.Sandbox sandbox = new InstallSandboxes.Sandbox(11, "com.example.untrusted", "Untrusted", 1);
        InstallSandboxes.record(mContext, sandbox);
        assertEquals(1, InstallSandboxes.list(mContext).size());

        InstallSandboxes.promote(mContext, sandbox);

        int install = mCommands.indexOf("pm install-existing --user " + UserHandleHidden.myUserId()
                + " com.example.untrusted");
        int remove = mCommands.indexOf("pm remove-user 11");
        assertTrue(mCommands.toString(), install >= 0 && remove > install);
        mUsers = "Users:\n\tUserInfo{0:Owner:c13} running\n";
        assertTrue(InstallSandboxes.list(mContext).isEmpty());
    }

    @Test
    public void aFailedPromoteKeepsTheSandbox() throws Exception {
        mUsers += "\tUserInfo{11:Sandbox:0}\n";
        mInstallExistingOutput = "Failure [not installed for 11]\n";
        InstallSandboxes.Sandbox sandbox = new InstallSandboxes.Sandbox(11, "com.example.untrusted", null, 1);
        InstallSandboxes.record(mContext, sandbox);
        try {
            InstallSandboxes.promote(mContext, sandbox);
            fail("A failed install-existing must not remove the sandbox");
        } catch (InstallSandboxes.SandboxException expected) {
            assertNotNull(expected.getMessage());
        }
        assertEquals(-1, mCommands.indexOf("pm remove-user 11"));
        assertEquals(1, InstallSandboxes.list(mContext).size());
    }

    @Test
    public void purgeRemovesTheUserAndTheRecordAndNeverTheCurrentUser() throws Exception {
        mUsers += "\tUserInfo{11:Sandbox:0}\n";
        InstallSandboxes.Sandbox sandbox = new InstallSandboxes.Sandbox(11, "com.example.untrusted", null, 1);
        InstallSandboxes.record(mContext, sandbox);
        InstallSandboxes.purge(mContext, sandbox);
        assertTrue(mCommands.contains("pm remove-user 11"));
        mUsers = "Users:\n\tUserInfo{0:Owner:c13} running\n";
        assertTrue(InstallSandboxes.list(mContext).isEmpty());

        try {
            InstallSandboxes.removeUser(mContext, UserHandleHidden.myUserId());
            fail("The current user is never a sandbox");
        } catch (InstallSandboxes.SandboxException expected) {
            assertNotNull(expected.getMessage());
        }
        assertEquals(-1, mCommands.indexOf("pm remove-user " + UserHandleHidden.myUserId()));
    }

    @Test
    @Config(sdk = 34)
    public void aSuccessfulInstallKeepsItsSandboxAndStartsIt() throws Exception {
        withPrivileges(() -> {
            try (InstallSandboxes.PendingSandbox pending = new InstallSandboxes.PendingSandbox(mContext)) {
                assertEquals(11, pending.create("Untrusted"));
                mUsers += "\tUserInfo{11:Sandbox Untrusted:0}\n";
                pending.keep("com.example.untrusted", "Untrusted");
            }
            return null;
        });
        assertTrue(mCommands.toString(), mCommands.contains("am start-user 11"));
        assertEquals(-1, mCommands.indexOf("pm remove-user 11"));
        List<InstallSandboxes.Sandbox> sandboxes = InstallSandboxes.list(mContext);
        assertEquals(1, sandboxes.size());
        assertEquals("com.example.untrusted", sandboxes.get(0).packageName);
    }

    @Test
    @Config(sdk = 34)
    public void aFailedInstallLeavesNoUserBehind() throws Exception {
        withPrivileges(() -> {
            try (InstallSandboxes.PendingSandbox pending = new InstallSandboxes.PendingSandbox(mContext)) {
                pending.create("Untrusted");
                // The install fails: keep() never runs
            }
            return null;
        });
        assertTrue(mCommands.toString(), mCommands.contains("pm remove-user 11"));
        assertEquals(-1, mCommands.indexOf("am start-user 11"));
        assertTrue(InstallSandboxes.list(mContext).isEmpty());
    }

    @Test
    public void recordsOfUsersThatAreGoneAreDropped() {
        InstallSandboxes.record(mContext, new InstallSandboxes.Sandbox(11, "a.b", null, 1));
        InstallSandboxes.record(mContext, new InstallSandboxes.Sandbox(10, "c.d", null, 2));
        List<InstallSandboxes.Sandbox> alive = InstallSandboxes.list(mContext);
        assertEquals(1, alive.size());
        assertEquals(10, alive.get(0).userId);
    }

    private interface Body {
        Void run() throws Exception;
    }

    private static void withPrivileges(@NonNull Body body) throws Exception {
        InstallSandboxes.sPrivileges = () -> true;
        try {
            body.run();
        } finally {
            InstallSandboxes.sPrivileges = () -> false;
        }
    }
}
