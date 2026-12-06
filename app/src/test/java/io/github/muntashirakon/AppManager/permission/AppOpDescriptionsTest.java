// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.permission;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.compat.AppOpsManagerCompat;

/** Issue 31: every App Ops entry gets a translatable description, not only the ones tied to a permission. */
@RunWith(RobolectricTestRunner.class)
public class AppOpDescriptionsTest {
    @Test
    public void everyFrameworkOpHasADescription() {
        Context context = RuntimeEnvironment.getApplication();
        List<String> missing = new ArrayList<>();
        for (int op : AppOpsManagerCompat.getAllOps()) {
            String name = AppOpsManagerCompat.opToName(op);
            String upper = name.toUpperCase(Locale.ROOT);
            if (name.isEmpty() || upper.startsWith("DEPRECATED") || upper.endsWith("RESERVED_FOR_TESTING")
                    || name.matches("\\d+")) {
                // Placeholders the framework keeps so op numbers stay stable. Android 16 names its testing op
                // OP_RESERVED_FOR_TESTING and leaves one number without a name.
                continue;
            }
            String description = AppOpDescriptions.getDescription(context, name);
            if (description == null || description.trim().isEmpty()) {
                missing.add(name);
            }
        }
        assertTrue("No description for " + missing, missing.isEmpty());
    }

    @Test
    public void reportedOpsAreDescribed() {
        Context context = RuntimeEnvironment.getApplication();
        assertEquals(context.getString(R.string.app_op_desc_legacy_storage),
                AppOpDescriptions.getDescription(context, "LEGACY_STORAGE"));
        assertEquals(context.getString(R.string.app_op_desc_audio_alarm_volume),
                AppOpDescriptions.getDescription(context, "AUDIO_ALARM_VOLUME"));
        // Older Android versions misspell this op's name
        assertEquals(context.getString(R.string.app_op_desc_receive_emergency_broadcast),
                AppOpDescriptions.getDescription(context, "RECEIVE_EMERGECY_SMS"));
        assertNull(AppOpDescriptions.getDescription(context, "MIUI_UNKNOWN_OP"));
        assertNull(AppOpDescriptions.getDescription(context, null));
    }
}
