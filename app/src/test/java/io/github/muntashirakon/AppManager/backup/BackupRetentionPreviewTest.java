// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.backup;

import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Arrays;

import io.github.muntashirakon.AppManager.db.entity.Backup;

@RunWith(RobolectricTestRunner.class)
public class BackupRetentionPreviewTest {
    @Test
    public void formatPrunePlanMessageListsEveryBackupCountAndTotalSize() {
        Context context = ApplicationProvider.getApplicationContext();
        Backup first = new Backup();
        first.packageName = "com.example.alpha";
        first.label = "Alpha";
        first.backupName = "auto-1";
        first.userId = 0;

        Backup second = new Backup();
        second.packageName = "com.example.beta";
        second.label = "Beta";
        second.backupName = "auto-2";
        second.userId = 10;

        BackupRetentionPolicy.PrunePlan plan = new BackupRetentionPolicy.PrunePlan(
                Arrays.asList(
                        new BackupRetentionPolicy.PruneEntry(first, 2 * 1024L * 1024L),
                        new BackupRetentionPolicy.PruneEntry(second, 512L * 1024L)),
                2 * 1024L * 1024L + 512L * 1024L,
                false);

        String message = BackupRetentionPolicy.formatPrunePlanMessage(context, plan);

        assertTrue(message, message.contains("2"));
        assertTrue(message, message.contains("Alpha"));
        assertTrue(message, message.contains("com.example.alpha"));
        assertTrue(message, message.contains("auto-1"));
        assertTrue(message, message.contains("Beta"));
        assertTrue(message, message.contains("com.example.beta"));
        assertTrue(message, message.contains("auto-2"));
        assertTrue(message, message.contains("User 10"));
    }

    @Test
    public void formatPruneResultMessageReportsPartialAndTotalFailures() {
        Context context = ApplicationProvider.getApplicationContext();

        String allFailed = BackupRetentionPolicy.formatPruneResultMessage(
                context, new BackupRetentionPolicy.PruneResult(0, 3, 0L));
        assertTrue(allFailed, allFailed.contains("3") && allFailed.toLowerCase().contains("fail"));

        String partial = BackupRetentionPolicy.formatPruneResultMessage(
                context, new BackupRetentionPolicy.PruneResult(2, 1, 1024L));
        assertTrue(partial, partial.contains("2") && partial.contains("1") && partial.toLowerCase().contains("fail"));
    }
}
