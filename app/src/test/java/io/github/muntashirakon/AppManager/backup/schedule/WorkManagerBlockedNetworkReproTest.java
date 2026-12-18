// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.backup.schedule;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowNetworkCapabilities;
import org.robolectric.shadows.ShadowNetworkInfo;

/**
 * Verifies that on Android 15 and later, even when the default network reports validated internet
 * capabilities while the system blocks the network for this app (the condition behind WorkManager
 * 2.10.5's b/465016918, fixed upstream in WorkManager 2.11.1+ after lifting minSdk to 23),
 * {@link AutoBackupWorker#hasUsableNetwork(Context, int)} still treats the network as unusable
 * for network-constrained backups.
 */
@RunWith(RobolectricTestRunner.class)
public class WorkManagerBlockedNetworkReproTest {
    private final Context mContext = ApplicationProvider.getApplicationContext();
    private final ConnectivityManager mCm = mContext.getSystemService(ConnectivityManager.class);

    @Test
    @Config(sdk = 35)
    public void aBlockedNetworkRemainsUnusableEvenWithValidatedCapabilities() {
        shadowOf(mCm).setActiveNetworkInfo(blocked());
        Network network = mCm.getActiveNetwork();
        assertNotNull(network);
        shadowOf(mCm).setNetworkCapabilities(network, validatedInternet());

        assertFalse("the app is still blocked", mCm.getActiveNetworkInfo().isConnected());
        assertFalse("connected backup must not treat a blocked network as usable",
                AutoBackupWorker.hasUsableNetwork(mContext, AutoBackupScheduler.NETWORK_CONNECTED));
        assertFalse("unmetered backup must not treat a blocked network as usable",
                AutoBackupWorker.hasUsableNetwork(mContext, AutoBackupScheduler.NETWORK_UNMETERED));
        assertTrue("unconstrained backup may still run when network is blocked",
                AutoBackupWorker.hasUsableNetwork(mContext, AutoBackupScheduler.NETWORK_NOT_REQUIRED));
    }

    @SuppressWarnings("deprecation")
    @NonNull
    static NetworkInfo blocked() {
        return ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.BLOCKED, ConnectivityManager.TYPE_WIFI,
                0, true, NetworkInfo.State.DISCONNECTED);
    }

    @NonNull
    static NetworkCapabilities validatedInternet() {
        NetworkCapabilities capabilities = ShadowNetworkCapabilities.newInstance();
        shadowOf(capabilities).addTransportType(NetworkCapabilities.TRANSPORT_WIFI);
        shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
        return capabilities;
    }
}
