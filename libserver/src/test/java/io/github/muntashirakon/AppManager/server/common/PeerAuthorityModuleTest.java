// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.server.common;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class PeerAuthorityModuleTest {
    @Test
    public void appIdOfStripsUserRangeAndRejectsNegative() {
        assertEquals(10123, PeerAuthority.appIdOf(10123));
        assertEquals(10123, PeerAuthority.appIdOf(1010123));
        assertEquals(0, PeerAuthority.appIdOf(0));
        assertEquals(PeerAuthority.UID_UNKNOWN, PeerAuthority.appIdOf(-1));
    }

    @Test
    public void findPeerUidSkipsNonLoopbackAndOwnerlessRows() {
        List<String> rows = Arrays.asList(
                "  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode",
                "   0: 0100007F:C001 0501A8C0:1F90 01 00000000:00000000 00:00000000 00000000 10999 0 1 1",
                "   1: 0100007F:C001 0100007F:1F90 06 00000000:00000000 00:00000000 00000000 10888 0 2 1",
                "   2: 0100007F:C001 0100007F:1F90 07 00000000:00000000 00:00000000 00000000 10777 0 3 1",
                "   3: 0100007F:C001 0100007F:1F90 05 00000000:00000000 00:00000000 00000000 10123 0 4 1");
        // TIME_WAIT (06) and CLOSE (07) rows have no owner; a half-closed peer (FIN_WAIT2, 05) still counts.
        assertEquals(10123, PeerAuthority.findPeerUid(rows, 0xC001, 0x1F90));
    }

    @Test
    public void constantTimeEqualsRejectsEmptyNullAndMismatches() {
        assertTrue(DataTransmission.constantTimeEquals("abcdef", "abcdef"));
        assertFalse(DataTransmission.constantTimeEquals("abcdef", "abcdeg"));
        assertFalse(DataTransmission.constantTimeEquals("abcdef", "abc"));
        assertFalse(DataTransmission.constantTimeEquals("abcdef", ""));
        assertFalse(DataTransmission.constantTimeEquals("abcdef", null));
        assertFalse(DataTransmission.constantTimeEquals("", ""));
    }
}
