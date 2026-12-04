// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.terminal;

import androidx.annotation.NonNull;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.muntashirakon.AppManager.logs.Log;

/**
 * Drops the tty warnings Android's shell prints when it starts on pipes instead of a terminal.
 *
 * <p>The terminal has no pseudo-terminal behind it, so an interactive mksh looks for a tty, finds none and says
 * "can't find tty fd" (and, with job control on, "won't have full job control") before its first prompt (#62).
 * Neither changes how the session works. Only those lines are dropped, and only before the shell's first other
 * output, so nothing a command prints later is touched.
 */
final class ShellStartupFilter {
    private static final String TAG = ShellStartupFilter.class.getSimpleName();

    // "sh: " or "/system/bin/sh: ", then one of the warnings mksh prints from tty_init() and j_change()
    private static final Pattern WARNING = Pattern.compile("\\S*sh: (?:can't find tty fd"
            + "|No controlling tty|warning: won't have full job control)[^\\n]*");

    private final StringBuilder mPending = new StringBuilder();
    private boolean mPassedStartup;

    /**
     * Returns what to show for this chunk of the shell's error stream. A partial line that could still turn into a
     * warning is held back until the rest of it arrives.
     */
    @NonNull
    synchronized String filter(@NonNull String chunk) {
        if (mPassedStartup) {
            return chunk;
        }
        mPending.append(chunk);
        StringBuilder out = new StringBuilder();
        int start = 0;
        int newline;
        while (!mPassedStartup && (newline = mPending.indexOf("\n", start)) >= 0) {
            String line = mPending.substring(start, newline);
            start = newline + 1;
            if (WARNING.matcher(line).matches()) {
                Log.d(TAG, "Dropped shell startup warning: %s", line);
            } else {
                out.append(line).append('\n');
                mPassedStartup = true;
            }
        }
        String rest = mPending.substring(start);
        mPending.setLength(0);
        if (mPassedStartup) {
            return out.append(rest).toString();
        }
        if (!rest.isEmpty()) {
            Matcher matcher = WARNING.matcher(rest);
            if (matcher.matches() || matcher.hitEnd()) {
                mPending.append(rest);
            } else {
                // The prompt, or anything else that can't be a warning
                out.append(rest);
                mPassedStartup = true;
            }
        }
        return out.toString();
    }
}
