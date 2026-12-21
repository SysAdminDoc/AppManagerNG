// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.compat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import android.net.INetworkPolicyManager;
import android.net.NetworkPolicyManager;
import android.os.IBinder;
import android.os.Process;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

import java.lang.reflect.Proxy;

import io.github.muntashirakon.AppManager.ipc.ProxyBinder;
import io.github.muntashirakon.AppManager.ipc.ServiceNotFoundException;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, shadows = NetworkPolicyManagerCompatTest.MissingNetPolicyProxyBinderShadow.class)
public class NetworkPolicyManagerCompatTest {
    private static final int TEST_UID = Process.FIRST_APPLICATION_UID + 42;

    @After
    public void tearDown() {
        NetworkPolicyManagerCompat.setServiceForTesting(null);
        MissingNetPolicyProxyBinderShadow.sThrowServiceNotFound = false;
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

    @Test
    public void missingNetPolicyServiceDegradesGracefullyWithoutServiceNotFoundCrash() {
        NetworkPolicyManagerCompat.setServiceForTesting(null);
        MissingNetPolicyProxyBinderShadow.sThrowServiceNotFound = true;

        assertEquals(NetworkPolicyManager.POLICY_NONE,
                NetworkPolicyManagerCompat.getUidPolicyOrDefault(TEST_UID, NetworkPolicyManager.POLICY_NONE));
        assertThrows(SecurityException.class, () -> NetworkPolicyManagerCompat.getUidPolicy(TEST_UID));
        assertThrows(SecurityException.class, () -> NetworkPolicyManagerCompat.setUidPolicy(
                TEST_UID, NetworkPolicyManager.POLICY_REJECT_METERED_BACKGROUND));
    }

    @Implements(ProxyBinder.class)
    public static class MissingNetPolicyProxyBinderShadow {
        static boolean sThrowServiceNotFound;

        @Implementation
        protected static IBinder getService(String serviceName) throws ServiceNotFoundException {
            if (sThrowServiceNotFound && "netpolicy".equals(serviceName)) {
                throw new ServiceNotFoundException("Service couldn't be found: " + serviceName);
            }
            return null;
        }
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
