// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.i18n;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.List;

import io.github.muntashirakon.AppManager.R;

@RunWith(RobolectricTestRunner.class)
public class AndroidSourceStringsTest {
    @Test
    public void theAppNameIsOfferedForTranslation() throws Exception {
        // Issue 31: app_name came from a Gradle resValue, so it never reached the language file keys.
        Context context = RuntimeEnvironment.getApplication();
        List<String> keys = new AndroidSourceStrings(context).keys();
        assertTrue(keys.contains("app_name"));
        assertFalse(keys.contains("_lang_tag"));
        assertNotNull(new AndroidSourceStrings(context).get("app_name"));
        // Debug builds keep their own launcher label beside the release build.
        assertEquals("AM-NG Debug", context.getString(R.string.app_name));
    }
}
