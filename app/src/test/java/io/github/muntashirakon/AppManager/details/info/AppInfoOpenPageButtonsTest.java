// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.robolectric.Shadows.shadowOf;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.Collections;

import io.github.muntashirakon.AppManager.apk.parser.ManifestComponent;

/**
 * Issue 103: Health Connect's "Open permissions" showed for an app that asks for no health permissions, and "Open
 * provider settings" for an app that isn't a credential provider, and both failed when tapped. A button now shows only
 * when there's something to open and a page on the device that opens it.
 */
@RunWith(RobolectricTestRunner.class)
public class AppInfoOpenPageButtonsTest {
    private static final String HEALTH_ACTION = "android.health.connect.action.MANAGE_HEALTH_PERMISSIONS";
    private static final String CREDENTIAL_ACTION = "android.settings.CREDENTIAL_PROVIDER";
    private static final int U = Build.VERSION_CODES.UPSIDE_DOWN_CAKE;

    private Context mContext;

    @Before
    public void setUp() {
        mContext = RuntimeEnvironment.getApplication();
    }

    @Test
    public void anAppWithoutHealthPermissionsGetsNoButton() {
        registerPage(HEALTH_ACTION);

        assertNull(AppInfoPlatformDialogs.healthConnectPermissionsIntent(mContext,
                HealthConnectInfo.fromRaw(U, new String[]{"android.permission.CAMERA"}), "com.example"));
    }

    @Test
    public void healthPermissionsWithoutAPageGetNoButton() {
        assertNull(AppInfoPlatformDialogs.healthConnectPermissionsIntent(mContext, healthApp(), "com.example"));
    }

    @Test
    public void healthPermissionsWithAPageOpenThatApp() {
        registerPage(HEALTH_ACTION);

        Intent intent = AppInfoPlatformDialogs.healthConnectPermissionsIntent(mContext, healthApp(), "com.example");

        assertNotNull(intent);
        assertEquals(HEALTH_ACTION, intent.getAction());
        assertEquals("com.example", intent.getStringExtra(Intent.EXTRA_PACKAGE_NAME));
    }

    @Test
    public void anAppThatIsntAProviderGetsNoButton() {
        registerPage(CREDENTIAL_ACTION);

        assertNull(AppInfoPlatformDialogs.credentialProviderSettingsIntent(mContext,
                CredentialProviderManifestInfo.fromRawRecords(U, Collections.emptyList())));
    }

    @Test
    public void aProviderWithoutASettingsPageGetsNoButton() {
        assertNull(AppInfoPlatformDialogs.credentialProviderSettingsIntent(mContext, provider()));
    }

    @Test
    public void aProviderWithASettingsPageOpensIt() {
        registerPage(CREDENTIAL_ACTION);

        Intent intent = AppInfoPlatformDialogs.credentialProviderSettingsIntent(mContext, provider());

        assertNotNull(intent);
        assertEquals(CREDENTIAL_ACTION, intent.getAction());
    }

    private static HealthConnectInfo healthApp() {
        return HealthConnectInfo.fromRaw(U, new String[]{"android.permission.health.READ_STEPS"});
    }

    private static CredentialProviderManifestInfo provider() {
        return CredentialProviderManifestInfo.fromRawRecords(U, Collections.singletonList(
                CredentialProviderManifestInfo.ServiceRecord.fromRaw("com.example", ".Provider",
                        ManifestComponent.TYPE_SERVICE, Collections.singletonList(
                                CredentialProviderManifestInfo.SERVICE_INTERFACE),
                        CredentialProviderManifestInfo.BIND_PERMISSION)));
    }

    private void registerPage(String action) {
        ComponentName page = new ComponentName("com.android.settings", "com.android.settings.Page" + action.length());
        IntentFilter filter = new IntentFilter(action);
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        shadowOf(mContext.getPackageManager()).addActivityIfNotPresent(page);
        shadowOf(mContext.getPackageManager()).addIntentFilterForActivity(page, filter);
    }
}
