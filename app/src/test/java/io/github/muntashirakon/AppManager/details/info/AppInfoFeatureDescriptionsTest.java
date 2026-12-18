// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.Collections;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.uri.GrantUriUtils;
import io.github.muntashirakon.AppManager.utils.LangUtils;

/**
 * Issue 31: the SAF, Health Connect and SDK Runtime sections explain what the feature is, the way the SSAID dialog
 * does, and the SAF grant type is a translatable word instead of the English "Tree" or "Document".
 */
@RunWith(RobolectricTestRunner.class)
public class AppInfoFeatureDescriptionsTest {
    @Test
    public void sdkRuntimeDialogExplainsTheFeatureInEveryState() {
        Context context = RuntimeEnvironment.getApplication();
        String intro = context.getString(R.string.sdk_sandbox_info) + "\n\n";

        assertEquals(intro + context.getString(R.string.sdk_sandbox_dialog_unsupported, 33),
                AppInfoPlatformDialogs.buildSdkSandboxMessage(context, SdkSandboxInfo.unsupported(33)));
        assertEquals(intro + context.getString(R.string.sdk_sandbox_dialog_none),
                AppInfoPlatformDialogs.buildSdkSandboxMessage(context,
                        SdkSandboxInfo.fromRaw(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, Collections.emptyList())));
        String declared = AppInfoPlatformDialogs.buildSdkSandboxMessage(context,
                SdkSandboxInfo.fromRaw(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, Collections.singletonList(
                        SdkSandboxInfo.SdkLibrary.fromRaw("com.example.ads", 42, null))));
        assertTrue(declared, declared.startsWith(intro + context.getString(R.string.sdk_sandbox_dialog_header)));
        assertTrue(declared, declared.contains("\n  - com.example.ads v42"));
    }

    @Test
    public void healthConnectDialogExplainsTheFeatureInEveryState() {
        Context context = RuntimeEnvironment.getApplication();
        String intro = context.getString(R.string.health_connect_info) + "\n\n";

        assertEquals(intro + context.getString(R.string.health_connect_dialog_unsupported, 33),
                AppInfoPlatformDialogs.buildHealthConnectMessage(context, HealthConnectInfo.unsupported(33)));
        assertEquals(intro + context.getString(R.string.health_connect_dialog_none),
                AppInfoPlatformDialogs.buildHealthConnectMessage(context,
                        HealthConnectInfo.fromRaw(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, new String[0])));
        String requested = AppInfoPlatformDialogs.buildHealthConnectMessage(context,
                HealthConnectInfo.fromRaw(Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                        new String[]{"android.permission.health.READ_STEPS"}));
        assertTrue(requested, requested.startsWith(intro
                + context.getString(R.string.health_connect_dialog_header, 1, 0)));
    }

    @Test
    public void safGrantTypeIsTranslatable() {
        Context context = RuntimeEnvironment.getApplication();
        String type = context.getString(R.string.type) + LangUtils.getSeparatorString();
        String tree = GrantUriUtils.toLocalisedString(context, Uri.parse(
                "content://com.android.externalstorage.documents/tree/primary%3ADownload")).toString();
        assertTrue(tree, tree.endsWith(type + context.getString(R.string.saf_type_tree)));
        String document = GrantUriUtils.toLocalisedString(context, Uri.parse(
                "content://com.android.providers.media.documents/document/image%3A12")).toString();
        assertTrue(document, document.endsWith(type + context.getString(R.string.saf_type_document)));
        assertTrue(context.getString(R.string.saf_info).length() > 0);
    }
}
