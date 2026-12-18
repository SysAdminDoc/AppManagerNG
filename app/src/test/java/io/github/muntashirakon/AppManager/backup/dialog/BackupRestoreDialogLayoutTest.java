// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.backup.dialog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;

import androidx.appcompat.app.AppCompatActivity;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.util.Collections;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.types.UserPackagePair;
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

    @Test
    @Config(qualifiers = "w1280dp-h800dp-mdpi")
    public void aWideScreenGivesTheTwoColumnSheetRoomForBothColumns() {
        // A sheet is 640 dp wide by default; the 340 dp summary column left the options column squeezed (seen at
        // 912 dp on a phone: "Path exclusions" wrapped mid-word).
        assertEquals(880, shownSheetMaxWidth());
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-mdpi")
    public void aPhoneKeepsTheSheetsDefaultWidth() {
        assertNotEquals(880, shownSheetMaxWidth());
    }

    private static int shownSheetMaxWidth() {
        try (ActivityController<AppCompatActivity> controller = Robolectric.buildActivity(AppCompatActivity.class)) {
            controller.get().setTheme(R.style.AppTheme_V2);
            controller.setup();
            BackupRestoreDialogFragment fragment = BackupRestoreDialogFragment.getInstance(
                    Collections.singletonList(new UserPackagePair("com.example.app", 0)));
            fragment.show(controller.get().getSupportFragmentManager(), BackupRestoreDialogFragment.TAG);
            shadowOf(Looper.getMainLooper()).idle();
            return fragment.getBehavior().getMaxWidth();
        }
    }
}
