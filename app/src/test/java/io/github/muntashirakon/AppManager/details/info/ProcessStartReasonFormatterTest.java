// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static org.junit.Assert.assertEquals;

import android.app.ApplicationStartInfo;
import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ProcessStartReasonFormatterTest {
    private final Context mContext = ApplicationProvider.getApplicationContext();

    @Test
    public void mapsStandardStartReasonsAndTypesToResources() {
        assertEquals("Opened from the launcher",
                ProcessStartReasonFormatter.reasonLabel(mContext, ApplicationStartInfo.START_REASON_LAUNCHER));
        assertEquals("Scheduled job",
                ProcessStartReasonFormatter.reasonLabel(mContext, ApplicationStartInfo.START_REASON_JOB));
        assertEquals("Broadcast",
                ProcessStartReasonFormatter.reasonLabel(mContext, ApplicationStartInfo.START_REASON_BROADCAST));
        assertEquals("Push message",
                ProcessStartReasonFormatter.reasonLabel(mContext, ApplicationStartInfo.START_REASON_PUSH));
        assertEquals("Backup",
                ProcessStartReasonFormatter.reasonLabel(mContext, ApplicationStartInfo.START_REASON_BACKUP));
        assertEquals("Other (99)", ProcessStartReasonFormatter.reasonLabel(mContext, 99));
        assertEquals("Cold start",
                ProcessStartReasonFormatter.startTypeLabel(mContext, ApplicationStartInfo.START_TYPE_COLD));
        assertEquals("Warm start",
                ProcessStartReasonFormatter.startTypeLabel(mContext, ApplicationStartInfo.START_TYPE_WARM));
        assertEquals("Hot start",
                ProcessStartReasonFormatter.startTypeLabel(mContext, ApplicationStartInfo.START_TYPE_HOT));
        assertEquals("", ProcessStartReasonFormatter.startTypeLabel(mContext, ApplicationStartInfo.START_TYPE_UNSET));
    }

    @Test
    public void detailJoinsTypeForceStopAndProcessWithoutATime() {
        assertEquals("Cold start · After a force stop · com.example:remote",
                ProcessStartReasonFormatter.formatDetail(mContext, ApplicationStartInfo.START_TYPE_COLD,
                        true, "com.example:remote"));
        assertEquals("com.example", ProcessStartReasonFormatter.formatDetail(mContext,
                ApplicationStartInfo.START_TYPE_UNSET, false, "com.example"));
        assertEquals("", ProcessStartReasonFormatter.formatDetail(mContext,
                ApplicationStartInfo.START_TYPE_UNSET, false, null));
    }
}
