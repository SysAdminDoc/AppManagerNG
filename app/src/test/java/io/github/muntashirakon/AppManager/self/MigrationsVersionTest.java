// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.self;

import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.lang.reflect.Field;
import java.util.List;

import io.github.muntashirakon.AppManager.BuildConfig;

/**
 * A migration runs on every update until the app's version code passes its toVersion, so a task numbered above this
 * build would run again each time. The tasks inherited from App Manager (406 to 446) did, turning the Internet feature
 * off and clearing the backup list on every AppManagerNG update.
 */
@RunWith(RobolectricTestRunner.class)
public class MigrationsVersionTest {
    @Test
    public void noTaskIsNumberedPastThisBuild() throws ReflectiveOperationException {
        // The list startMigration runs, read the way it's kept
        Field migrationField = Migrations.class.getDeclaredField("migration");
        migrationField.setAccessible(true);
        Field tasksField = Migration.class.getDeclaredField("mMigrationTasks");
        tasksField.setAccessible(true);
        List<?> tasks = (List<?>) tasksField.get(migrationField.get(null));

        for (Object item : tasks) {
            MigrationTask task = (MigrationTask) item;
            assertTrue("a task moving data to version " + task.toVersion + " runs on every update",
                    task.toVersion <= BuildConfig.VERSION_CODE);
            assertTrue(task.fromVersion < task.toVersion);
        }
    }
}
