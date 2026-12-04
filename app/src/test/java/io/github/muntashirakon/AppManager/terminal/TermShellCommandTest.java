// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Arrays;
import java.util.List;

/**
 * The terminal runs the shell on pipes, with no terminal device behind it. An interactive mksh looks for a tty
 * anyway, and every session opened with "sh: can't find tty fd: No such device or address" and "sh: warning: won't
 * have full job control" (#62). Job control is switched off, and the tty warning mksh prints regardless is dropped
 * before the first prompt; anything the shell says after that reaches the screen untouched.
 */
@RunWith(RobolectricTestRunner.class)
public class TermShellCommandTest {
    @Test
    public void theShellStartsInteractiveWithJobControlOff() {
        List<String> command = Arrays.asList(TermActivity.SHELL_COMMAND);

        assertEquals("sh", command.get(0));
        assertTrue("prompts and reads commands like a terminal", command.contains("-i"));
        assertTrue("job control off", command.contains("+m"));
        assertFalse(command.contains("-m"));
        // Options only, so the shell still reads its commands from the terminal's input
        for (String arg : command.subList(1, command.size())) {
            assertTrue(arg, arg.startsWith("-") || arg.startsWith("+"));
        }
    }

    @Test
    public void theTtyWarningsFromTheReportNeverReachTheScreen() {
        ShellStartupFilter filter = new ShellStartupFilter();

        // As the report quoted them, then the prompt
        assertEquals("", filter.filter("sh: can't find tty fd: No such device or address\n"));
        assertEquals("", filter.filter("sh: warning: won't have full job control\n"));
        assertEquals("raptor:/ $ ", filter.filter("raptor:/ $ "));
    }

    @Test
    public void aWarningSplitAcrossReadsIsStillDropped() {
        ShellStartupFilter filter = new ShellStartupFilter();

        assertEquals("", filter.filter("/system/bin/sh: can't fi"));
        assertEquals("", filter.filter("nd tty fd: No such device or address\n"));
        assertEquals("raptor:/ $ ", filter.filter("raptor:/ $ "));
    }

    @Test
    public void everythingAfterStartupPassesThrough() {
        ShellStartupFilter filter = new ShellStartupFilter();

        assertEquals("raptor:/ $ ", filter.filter("raptor:/ $ "));
        // A command the user ran later may print the same words; that output is theirs
        assertEquals("sh: can't find tty fd: No such device or address\n",
                filter.filter("sh: can't find tty fd: No such device or address\n"));
        assertEquals("ls: /x: No such file or directory\n", filter.filter("ls: /x: No such file or directory\n"));
    }

    @Test
    public void startupErrorsThatArentTtyWarningsStayVisible() {
        ShellStartupFilter filter = new ShellStartupFilter();

        assertEquals("sh: /data/local/tmp/init.sh: Permission denied\n",
                filter.filter("sh: /data/local/tmp/init.sh: Permission denied\n"));
    }
}
