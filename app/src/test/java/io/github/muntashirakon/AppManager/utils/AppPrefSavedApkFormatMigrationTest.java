// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.utils;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/**
 * #44: installs from before v0.10.0 stored the old default APK name format on first run, so the
 * new default never reached them. The old default moves to the new one once; anything else stays.
 */
@RunWith(RobolectricTestRunner.class)
public class AppPrefSavedApkFormatMigrationTest {
    private static final String KEY = "saved_apk_format";
    private static final String OLD_DEFAULT = "%label%_%version%";
    private static final String NEW_DEFAULT = "%label%_%abi%_%version%_%sha256_short%";
    private static final String MIGRATED_MARKER = "saved_apk_format_default_migrated";

    private Context mContext;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        preferences().edit().clear().commit();
    }

    @Test
    public void theOldDefaultMovesToTheNewDefault() {
        preferences().edit().putString(KEY, OLD_DEFAULT).commit();

        assertEquals(NEW_DEFAULT, AppPref.getNewInstance(mContext).get(KEY));
    }

    @Test
    public void aFormatTheUserSetStays() {
        String custom = "%label%_%version%_%min_sdk%";
        preferences().edit().putString(KEY, custom).commit();

        assertEquals(custom, AppPref.getNewInstance(mContext).get(KEY));
    }

    @Test
    public void aFreshInstallGetsTheNewDefault() {
        assertEquals(NEW_DEFAULT, AppPref.getNewInstance(mContext).get(KEY));
    }

    @Test
    public void theMoveHappensOnlyOnce() {
        preferences().edit().putString(KEY, OLD_DEFAULT).commit();
        AppPref.getNewInstance(mContext);
        // Picking the old format again after the move keeps it
        preferences().edit().putString(KEY, OLD_DEFAULT).commit();

        assertEquals(OLD_DEFAULT, AppPref.getNewInstance(mContext).get(KEY));
    }

    @Test
    public void anAlreadyMigratedStoreKeepsTheOldFormat() {
        preferences().edit().putString(KEY, OLD_DEFAULT).putBoolean(MIGRATED_MARKER, true).commit();

        assertEquals(OLD_DEFAULT, AppPref.getNewInstance(mContext).get(KEY));
    }

    private SharedPreferences preferences() {
        return mContext.getSharedPreferences("preferences", Context.MODE_PRIVATE);
    }
}
