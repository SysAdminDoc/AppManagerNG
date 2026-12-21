// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.compat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import android.net.INetworkPolicyManager;
import android.net.NetworkPolicyManager;
import android.os.Process;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Proxy;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class NetworkPolicyManagerCompatTest {
    private static final int TEST_UID = Process.FIRST_APPLICATION_UID + 42;

    @After
    public void tearDown() {
        NetworkPolicyManagerCompat.setServiceForTesting(null);
    }

    @Test
    public void getUidPolicyOrDefaultReturnsFallbackOnSecurityException() {
        NetworkPolicyManagerCompat.setServiceForTesting(throwingService(true, true));

        assertEquals(NetworkPolicyManager.POLICY_NONE,
                NetworkPolicyManagerCompat.getUidPolicyOrDefault(TEST_UID, NetworkPolicyManager.POLICY_NONE));
    }

    @Test
    public void getUidPolicyOrDefaultReturnsPolicyWhenPermitted() {
        NetworkPolicyManagerCompat.setServiceForTesting(throwingService(false, false));

        assertEquals(NetworkPolicyManager.POLICY_REJECT_METERED_BACKGROUND,
                NetworkPolicyManagerCompat.getUidPolicyOrDefault(TEST_UID, NetworkPolicyManager.POLICY_NONE));
    }

    @Test
    public void setUidPolicySurfacesSecurityException() {
        NetworkPolicyManagerCompat.setServiceForTesting(throwingService(false, true));

        assertThrows(SecurityException.class, () -> NetworkPolicyManagerCompat.setUidPolicy(
                TEST_UID, NetworkPolicyManager.POLICY_REJECT_METERED_BACKGROUND));
    }

    public static INetworkPolicyManager throwingService(boolean failRead, boolean failWrite) {
        return (INetworkPolicyManager) Proxy.newProxyInstance(
                INetworkPolicyManager.class.getClassLoader(),
                new Class<?>[]{INetworkPolicyManager.class},
                (proxy, method, args) -> {
                    if ("getUidPolicy".equals(method.getName())) {
                        if (failRead) {
                            throw new SecurityException(
                                    "NetworkPolicy: Neither user nor current process has MANAGE_NETWORK_POLICY");
                        }
                        return NetworkPolicyManager.POLICY_REJECT_METERED_BACKGROUND;
                    }
                    if ("setUidPolicy".equals(method.getName())) {
                        if (failWrite) {
                            throw new SecurityException(
                                    "NetworkPolicy: Neither user nor current process has MANAGE_NETWORK_POLICY");
                        }
                        return null;
                    }
                    return null;
                });
    }
}
