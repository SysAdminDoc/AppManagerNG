// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.installer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import io.github.muntashirakon.AppManager.R;

@RunWith(RobolectricTestRunner.class)
public class InstallerStatusMessagesTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @Test
    public void deprecatedSdkDetailIsTranslatedAndExplainsTheWorkaround() {
        // Issue 31: the message Android 14+ sends back, as installStatusToString() builds it
        String raw = "INSTALL_FAILED_DEPRECATED_SDK_VERSION: App package must target at least SDK version 23, "
                + "but found 22";
        String translated = "INSTALL_FAILED_DEPRECATED_SDK_VERSION: "
                + context.getString(R.string.installer_status_deprecated_sdk, "23", "22");
        assertEquals(translated, InstallerStatusMessages.localize(context, raw));
        assertEquals(context.getString(R.string.installer_hint_low_target_sdk),
                InstallerStatusMessages.getWorkaroundHint(context, raw));
        assertEquals(translated + "\n\n" + context.getString(R.string.installer_hint_low_target_sdk),
                InstallerStatusMessages.describe(context, raw));
    }

    @Test
    public void commonFrameworkDetailsAreTranslated() {
        assertEquals("INSTALL_FAILED_MISSING_SPLIT: "
                        + context.getString(R.string.installer_status_missing_split, "com.example.app"),
                InstallerStatusMessages.localize(context, "INSTALL_FAILED_MISSING_SPLIT: Missing split for com.example.app"));
        assertEquals("INSTALL_FAILED_OLDER_SDK: " + context.getString(R.string.installer_status_older_sdk, "34", "33"),
                InstallerStatusMessages.localize(context,
                        "INSTALL_FAILED_OLDER_SDK: Requires newer sdk version #34 (current version is #33)"));
        assertEquals("INSTALL_FAILED_VERSION_DOWNGRADE: "
                        + context.getString(R.string.installer_status_version_downgrade, "10", "12"),
                InstallerStatusMessages.localize(context,
                        "INSTALL_FAILED_VERSION_DOWNGRADE: Update version code 10 is older than current 12"));
        String signatures = context.getString(R.string.installer_status_signatures_mismatch, "com.example.app");
        // Android 9 and later
        assertEquals("INSTALL_FAILED_UPDATE_INCOMPATIBLE: " + signatures,
                InstallerStatusMessages.localize(context, "INSTALL_FAILED_UPDATE_INCOMPATIBLE: Existing package "
                        + "com.example.app signatures do not match newer version; ignoring!"));
        // Android 8 and earlier
        assertEquals("INSTALL_FAILED_UPDATE_INCOMPATIBLE: " + signatures,
                InstallerStatusMessages.localize(context, "INSTALL_FAILED_UPDATE_INCOMPATIBLE: Package "
                        + "com.example.app signatures do not match the previously installed version; ignoring!"));
        assertEquals("INSTALL_FAILED_CONFLICTING_PROVIDER: " + context.getString(
                        R.string.installer_status_conflicting_provider, "com.example.files", "com.example.app",
                        "com.other"),
                InstallerStatusMessages.localize(context, "INSTALL_FAILED_CONFLICTING_PROVIDER: Can't install "
                        + "because provider name com.example.files (in package com.example.app) is already used by "
                        + "com.other"));
        assertEquals("INSTALL_FAILED_NO_MATCHING_ABIS: "
                        + context.getString(R.string.installer_status_no_matching_abis),
                InstallerStatusMessages.localize(context,
                        "INSTALL_FAILED_NO_MATCHING_ABIS: Failed to extract native libraries, res=-113"));
    }

    @Test
    public void unknownDetailsStayAsTheyAre() {
        String raw = "INSTALL_FAILED_INTERNAL_ERROR: Something vendor specific";
        assertEquals(raw, InstallerStatusMessages.localize(context, raw));
        assertEquals(raw, InstallerStatusMessages.describe(context, raw));
        assertNull(InstallerStatusMessages.getWorkaroundHint(context, raw));
        assertNull(InstallerStatusMessages.describe(context, null));
    }
}
