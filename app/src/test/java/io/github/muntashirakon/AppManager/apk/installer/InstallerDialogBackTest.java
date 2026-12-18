// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.installer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import android.view.View;
import android.widget.Button;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;

import java.util.concurrent.atomic.AtomicInteger;

import io.github.muntashirakon.AppManager.R;

/**
 * The installer's dialogs aren't cancelable, so Back did nothing on them (found on the S25 with the
 * Reinstall prompt). Back now does what their Cancel or Close button does while that button shows.
 */
@RunWith(RobolectricTestRunner.class)
public class InstallerDialogBackTest {
    private ActivityController<AppCompatActivity> mController;
    private final AtomicInteger mCancels = new AtomicInteger();

    @Before
    public void setUp() {
        mController = Robolectric.buildActivity(AppCompatActivity.class);
        mController.get().setTheme(R.style.AppTheme_V2);
        mController.setup();
    }

    @After
    public void tearDown() {
        mController.close();
    }

    private MaterialAlertDialogBuilder prompt() {
        return new MaterialAlertDialogBuilder(mController.get())
                .setTitle("Install?")
                .setCancelable(false)
                .setNegativeButton(R.string.cancel, (dialog, which) -> mCancels.incrementAndGet())
                .setPositiveButton(R.string.action_continue, null);
    }

    private static void back(AlertDialog dialog) {
        dialog.onBackPressed();
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void backOnAPlainNonCancelablePromptDoesNothing() {
        // Control: what every installer prompt did before
        AlertDialog dialog = prompt().show();

        back(dialog);

        assertEquals(0, mCancels.get());
        assertTrue(dialog.isShowing());
    }

    @Test
    public void backCancelsAnInstallerPrompt() {
        AlertDialog dialog = InstallerDialogHelper.pressNegativeOnBack(prompt().show());

        back(dialog);

        assertEquals(1, mCancels.get());
        assertFalse(dialog.isShowing());
    }

    @Test
    public void backDoesNothingWhileTheCancelButtonIsHidden() {
        // While an install runs the dialog hides its Cancel button
        AlertDialog dialog = InstallerDialogHelper.pressNegativeOnBack(prompt().show());
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setVisibility(View.GONE);

        back(dialog);

        assertEquals(0, mCancels.get());
        assertTrue(dialog.isShowing());
    }

    @Test
    public void backPressesTheInstallerDialogsCancelButton() {
        InstallerDialogFragment fragment = new InstallerDialogFragment();
        fragment.setCancelable(false);
        fragment.showNow(mController.get().getSupportFragmentManager(), InstallerDialogFragment.TAG);
        AlertDialog dialog = (AlertDialog) fragment.requireDialog();
        // What InstallerDialogHelper does for the Reinstall prompt
        Button cancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        cancel.setVisibility(View.VISIBLE);
        cancel.setText(R.string.cancel);
        cancel.setOnClickListener(v -> mCancels.incrementAndGet());

        back(dialog);

        assertEquals(1, mCancels.get());
    }
}
