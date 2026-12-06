// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.rules.internet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.lang.reflect.Field;

import io.github.muntashirakon.AppManager.ipc.FakeLeftoverServer;
import io.github.muntashirakon.AppManager.rules.internet.InternetFirewall.Unavailable;
import io.github.muntashirakon.AppManager.settings.Ops;

/**
 * #61: in No-root the INTERNET switch looked usable (enabled, checked, not clickable) because the
 * firewall asked a server left over from ADB mode whether it may change network settings, and that
 * server said yes. The firewall only counts as reachable while a privileged mode is on.
 */
@RunWith(RobolectricTestRunner.class)
public class PlatformInternetFirewallModeTest {
    private boolean mRootBefore;

    @Before
    public void setUp() throws ReflectiveOperationException {
        mRootBefore = rootFlag().getBoolean(null);
    }

    @After
    public void tearDown() throws ReflectiveOperationException {
        rootFlag().setBoolean(null, mRootBefore);
    }

    @Test
    public void noRootWithALeftoverServerIsNotAPrivilegedMode() throws Exception {
        rootFlag().setBoolean(null, false);
        try (FakeLeftoverServer ignored = FakeLeftoverServer.bind(0)) {
            Unavailable unavailable = new PlatformInternetFirewall().check();

            assertNotNull("No-root reported the firewall as reachable", unavailable);
            assertEquals(Unavailable.NO_PRIVILEGED_MODE, unavailable.reason);
            // An app without a saved rule, as on the device: the switch shows allowed and is greyed out
            InternetAccess.Status status = new InternetAccess.Status(false, false, true, false, unavailable);
            assertFalse(status.canChange());
        }
    }

    @Test
    public void noRootWithoutAServerIsNotAPrivilegedMode() {
        Unavailable unavailable = new PlatformInternetFirewall().check();

        assertNotNull(unavailable);
        assertEquals(Unavailable.NO_PRIVILEGED_MODE, unavailable.reason);
    }

    @Test
    public void rootWithItsServerReachesTheFirewall() throws Exception {
        rootFlag().setBoolean(null, true);
        try (FakeLeftoverServer ignored = FakeLeftoverServer.bind(0)) {
            assertNull(new PlatformInternetFirewall().check());
        }
    }

    private static Field rootFlag() throws NoSuchFieldException {
        Field field = Ops.class.getDeclaredField("sIsRoot");
        field.setAccessible(true);
        return field;
    }
}
