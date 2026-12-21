// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import io.github.muntashirakon.AppManager.R;

@RunWith(RobolectricTestRunner.class)
public class ExitHistoryDiagnosticsTest {
    @Test
    public void recognizesAndroid17MemoryLimiterDescriptions() {
        assertTrue(ExitHistoryDiagnostics.isMemoryLimiterDescription(
                "MemoryLimiter:AnonSwap anon_rss=512M swap=256M"));
        assertFalse(ExitHistoryDiagnostics.isMemoryLimiterDescription("low memory"));
        assertFalse(ExitHistoryDiagnostics.isMemoryLimiterDescription(null));
    }

    @Test
    public void recognizesAndroid17Qpr2ReasonMemoryLimiterWithOrWithoutDescription() {
        Context context = RuntimeEnvironment.getApplication();
        assertTrue(ExitHistoryDiagnostics.isMemoryLimiterExit(17, null));
        assertTrue(ExitHistoryDiagnostics.isMemoryLimiterExit(17, ""));
        assertTrue(ExitHistoryDiagnostics.isMemoryLimiterExit(10, "MemoryLimiter:AnonSwap"));
        assertFalse(ExitHistoryDiagnostics.isMemoryLimiterExit(10, "low memory"));
        assertFalse(ExitHistoryDiagnostics.isMemoryLimiterExit(16, null));
        assertEquals(context.getString(R.string.exit_reason_memory_limiter),
                AppInfoFragment.getExitReasonLabel(context, 17));
    }

    @Test
    public void bracketedExitDetailsAreTranslated() {
        // Issue 31: the samples from the report
        Context context = RuntimeEnvironment.getApplication();
        assertEquals(context.getString(R.string.exit_subreason_remove_task),
                ExitHistoryDiagnostics.localizeDescription(context, "[REMOVE TASK] remove task"));
        assertEquals(context.getString(R.string.exit_subreason_with_details,
                        context.getString(R.string.exit_subreason_unknown), "cached idle & background restricted"),
                ExitHistoryDiagnostics.localizeDescription(context,
                        "[UNKNOWN] cached idle & background restricted"));
        assertEquals(context.getString(R.string.exit_subreason_with_details,
                        context.getString(R.string.exit_subreason_force_stop), "stop com.example due to from pid 1234"),
                ExitHistoryDiagnostics.localizeDescription(context,
                        "[FORCE STOP] stop com.example due to from pid 1234"));
        // Some versions keep an underscore in the tag
        assertNotEquals(0, ExitHistoryDiagnostics.getSubreasonLabel("SYSTEM UPDATE_DONE"));
    }

    @Test
    public void otherDescriptionsAreKept() {
        Context context = RuntimeEnvironment.getApplication();
        assertEquals("low memory", ExitHistoryDiagnostics.localizeDescription(context, "low memory"));
        assertEquals("[VENDOR THING] text", ExitHistoryDiagnostics.localizeDescription(context, "[VENDOR THING] text"));
        assertNull(ExitHistoryDiagnostics.localizeDescription(context, null));
    }
}
