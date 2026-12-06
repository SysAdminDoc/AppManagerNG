// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.self;

import androidx.annotation.WorkerThread;

/**
 * One-time data moves run after an update. A task runs while its toVersion is above the version the app last ran as,
 * so a task's versions are AppManagerNG version codes. The tasks inherited from App Manager carried its version codes
 * (406 to 446), above every AppManagerNG one, so each update ran them again: the Internet feature was turned off and
 * the saved backup list cleared every time. They're gone; nothing from before AppManagerNG needs moving.
 */
public class Migrations {
    private static final Migration migration = new Migration();

    @WorkerThread
    public static void startMigration(long fromVersion) {
        migration.migrate(fromVersion);
    }
}
