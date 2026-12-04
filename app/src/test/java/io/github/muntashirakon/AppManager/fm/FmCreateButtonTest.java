// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.fm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import androidx.appcompat.app.AppCompatActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;

import java.time.Duration;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.widget.FloatingActionButtonGroup;

/**
 * The File Manager showed its create button only when {@code isShown()} said it wasn't shown. The group stays visible
 * while a hide animates and goes invisible when it ends, so a writable folder that loaded during a hide (a scroll, or
 * the read-only folder before it) never got the button back (#110).
 */
@RunWith(RobolectricTestRunner.class)
public class FmCreateButtonTest {
    private ActivityController<AppCompatActivity> mController;
    private FloatingActionButtonGroup mGroup;

    @Before
    public void setUp() {
        mController = Robolectric.buildActivity(AppCompatActivity.class);
        mController.get().setTheme(R.style.AppTheme_V2);
        mController.setup();
        AppCompatActivity activity = mController.get();
        FrameLayout root = new FrameLayout(activity);
        mGroup = new FloatingActionButtonGroup(activity);
        root.addView(mGroup, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));
        activity.setContentView(root);
        settle();
    }

    @After
    public void tearDown() {
        mController.pause().stop().destroy();
    }

    @Test
    public void aWritableFolderShownDuringAHideKeepsTheButton() {
        assertShown(true);

        mGroup.setShown(false);
        // Mid-animation the group still says it's shown, which is all the old check looked at
        assertTrue("the hide animates", mGroup.isShown());
        mGroup.setShown(true);
        settle();

        assertShown(true);
    }

    @Test
    public void theButtonEndsWhereItWasLastAsked() {
        mGroup.setShown(false);
        settle();
        assertShown(false);
        // Asking again changes nothing
        mGroup.setShown(false);
        settle();
        assertShown(false);

        mGroup.setShown(true);
        mGroup.setShown(false);
        settle();
        assertShown(false);

        mGroup.setShown(true);
        settle();
        assertShown(true);
        mGroup.setShown(true);
        settle();
        assertShown(true);
    }

    private void assertShown(boolean shown) {
        assertEquals(shown, mGroup.isShown());
        assertEquals(shown ? View.VISIBLE : View.INVISIBLE, mGroup.getVisibility());
        if (shown) {
            assertEquals(View.VISIBLE, mGroup.getMainFab().getVisibility());
        }
    }

    private static void settle() {
        // Long enough for any show or hide animation to end
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
    }
}
