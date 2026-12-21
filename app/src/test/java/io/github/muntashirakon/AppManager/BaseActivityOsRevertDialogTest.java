// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.AppOpsManager;
import android.os.Bundle;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;

import io.github.muntashirakon.AppManager.revert.OsRevertMonitor;
import io.github.muntashirakon.AppManager.settings.Ops;

/**
 * Issue #126: the "OS reverted your change" details dialog must keep its message text selectable
 * so users can copy the reverted package, permission, or AppOp name.
 */
@RunWith(RobolectricTestRunner.class)
public class BaseActivityOsRevertDialogTest {
    public static class TestBaseActivity extends BaseActivity {
        @Override
        protected void onAuthenticated(@Nullable Bundle savedInstanceState) {
            setTheme(R.style.AppTheme_V2);
        }
    }

    @Before
    public void setUp() {
        Ops.setAuthenticated(RuntimeEnvironment.getApplication(), true);
    }

    @After
    public void tearDown() {
        Ops.setAuthenticated(RuntimeEnvironment.getApplication(), false);
    }

    @Test
    public void osRevertDetailsDialogMessageIsSelectable() {
        ActivityController<TestBaseActivity> controller = Robolectric
                .buildActivity(TestBaseActivity.class)
                .create()
                .start()
                .resume();
        TestBaseActivity activity = controller.get();
        OsRevertMonitor.RevertEvent event = OsRevertMonitor.buildAppOpRevertEvent(
                activity, "com.example.app", 0, AppOpsManager.MODE_IGNORED, AppOpsManager.MODE_ALLOWED);

        AlertDialog dialog = activity.showOsRevertDetails(event);
        TextView messageView = dialog.findViewById(android.R.id.message);

        assertNotNull(messageView);
        assertTrue("OS revert details message must be selectable for copying (#126)",
                messageView.isTextSelectable());
        dialog.dismiss();
        controller.pause().stop().destroy();
    }
}
