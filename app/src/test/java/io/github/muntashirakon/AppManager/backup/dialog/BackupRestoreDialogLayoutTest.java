// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.backup.dialog;

import static org.junit.Assert.assertNotNull;

import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.databinding.FragmentDialogBackupBinding;
import io.github.muntashirakon.AppManager.databinding.FragmentDialogRestoreMultipleBinding;
import io.github.muntashirakon.AppManager.databinding.FragmentDialogRestoreSingleBinding;

/**
 * The backup and restore dialogs fill the summary card through {@code binding.summaryCard} without a
 * null check, so every layout variant must give the card's include the same id. The wide-screen
 * variants once lacked it, which crashed these dialogs on tablets, unfolded foldables and DeX.
 */
@RunWith(RobolectricTestRunner.class)
public class BackupRestoreDialogLayoutTest {
    private static LayoutInflater inflater() {
        Context context = new ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.AppTheme_V2);
        return LayoutInflater.from(context);
    }

    private static void assertSummaryCards() {
        LayoutInflater inflater = inflater();
        assertNotNull(FragmentDialogBackupBinding.inflate(inflater).summaryCard);
        assertNotNull(FragmentDialogRestoreMultipleBinding.inflate(inflater).summaryCard);
        assertNotNull(FragmentDialogRestoreSingleBinding.inflate(inflater).summaryCard);
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    public void phoneLayoutsHaveTheSummaryCard() {
        assertSummaryCards();
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    public void wideLayoutsHaveTheSummaryCard() {
        assertSummaryCards();
    }
}
