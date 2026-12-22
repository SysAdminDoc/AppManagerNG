// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.logs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowLog;

import java.util.List;

@RunWith(RobolectricTestRunner.class)
public class LogPlainMessageTest {
    private static final String TAG = "LogPlainMessageTest";

    @Before
    public void setUp() {
        ShadowLog.clear();
    }

    @Test
    public void plainMessagesWithPercentSequencesLogVerbatimAtEveryLevel() {
        String msg = "Failed on content://authority/tree/primary%3ADownload/100% %s %d";
        Throwable tr = new IllegalStateException("boom %3A");

        Log.v(TAG, msg);
        Log.v(TAG, msg, tr);
        Log.d(TAG, msg);
        Log.d(TAG, msg, tr);
        Log.i(TAG, msg);
        Log.i(TAG, msg, tr);
        Log.w(TAG, msg);
        Log.w(TAG, msg, tr);
        Log.e(TAG, msg);
        Log.e(TAG, msg, tr);

        List<ShadowLog.LogItem> items = ShadowLog.getLogsForTag(TAG);
        assertEquals(10, items.size());

        int[] expectedLevels = {
                android.util.Log.VERBOSE, android.util.Log.VERBOSE,
                android.util.Log.DEBUG, android.util.Log.DEBUG,
                android.util.Log.INFO, android.util.Log.INFO,
                android.util.Log.WARN, android.util.Log.WARN,
                android.util.Log.ERROR, android.util.Log.ERROR
        };
        for (int i = 0; i < items.size(); ++i) {
            ShadowLog.LogItem item = items.get(i);
            assertEquals("Level mismatch at index " + i, expectedLevels[i], item.type);
            assertEquals("Message mismatch at index " + i, msg, item.msg);
            if ((i % 2) == 1) {
                assertSame("Throwable mismatch at index " + i, tr, item.throwable);
            }
        }
    }

    @Test
    public void formattedMessagesStillFormatArgsAndPreservePercentInArgs() {
        Throwable tr = new RuntimeException("io");
        Log.w(TAG, "Could not open %s (%d)", "primary%3Afoo", 7);
        Log.e(TAG, "Failed for %s", tr, "file%20name%3A1");

        List<ShadowLog.LogItem> items = ShadowLog.getLogsForTag(TAG);
        assertEquals(2, items.size());
        assertEquals(android.util.Log.WARN, items.get(0).type);
        assertEquals("Could not open primary%3Afoo (7)", items.get(0).msg);
        assertEquals(android.util.Log.ERROR, items.get(1).type);
        assertEquals("Failed for file%20name%3A1", items.get(1).msg);
        assertSame(tr, items.get(1).throwable);
    }

    @Test
    public void emptyVarargsArrayLogsFormatLiterallyWithoutThrowing() {
        String msg = "Literal path primary%3ADocuments";
        Log.w(TAG, msg, new Object[0]);

        List<ShadowLog.LogItem> items = ShadowLog.getLogsForTag(TAG);
        assertEquals(1, items.size());
        assertEquals(msg, items.get(0).msg);
    }
}
