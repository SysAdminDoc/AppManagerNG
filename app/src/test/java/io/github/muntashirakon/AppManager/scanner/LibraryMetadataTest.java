// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.scanner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.res.Resources;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import io.github.muntashirakon.AppManager.R;

/** Issue 82: libraries carry a vendor and a translated category, worked out from the shipped data. */
@RunWith(RobolectricTestRunner.class)
public class LibraryMetadataTest {
    @Test
    public void theVendorComesFromTheNamespaceTheAccountOrTheWebsite() {
        // Known namespaces name the company, whatever the website says.
        assertEquals("Square", LibraryMetadata.getVendor("com.squareup.okhttp3", "https://github.com/square/okhttp"));
        assertEquals("Google", LibraryMetadata.getVendor("com.google.firebase.analytics", ""));
        assertEquals("Google", LibraryMetadata.getVendor("com.google", null));
        assertEquals("Meta", LibraryMetadata.getVendor("com.facebook.soloader", null));
        assertEquals("ByteDance", LibraryMetadata.getVendor("com.ss.android.ugc.aweme", null));
        assertEquals("JetBrains", LibraryMetadata.getVendor("kotlinx.coroutines", null));
        // Otherwise the account that publishes it on a code host, with known accounts named.
        assertEquals("greenrobot", LibraryMetadata.getVendor("org.greenrobot.eventbus",
                "https://github.com/greenrobot/EventBus"));
        assertEquals("Google", LibraryMetadata.getVendor("org.example.sample", "https://github.com/google/sample"));
        assertEquals("bumptech", LibraryMetadata.getVendor("com.github.bumptech.glide", ""));
        assertEquals("bumptech", LibraryMetadata.getVendor(null, "https://bumptech.github.io/glide/"));
        // Otherwise the website's domain.
        assertEquals("generalmobi.com", LibraryMetadata.getVendor("com.reach.sdk", "http://www.generalmobi.com/"));
        assertEquals("agoop.co.jp", LibraryMetadata.getVendor("jp.co.agoop.networkreachability",
                "https://www.agoop.co.jp/"));
        assertEquals("Tencent", LibraryMetadata.getVendor(null, "https://cloud.tencent.com/product/x"));
        // Placeholder and package index sites say nothing about the maker.
        assertNull(LibraryMetadata.getVendor("org.example.lib", "https://there-is-no-website.com"));
        assertNull(LibraryMetadata.getVendor("javax.validation", "https://mvnrepository.com/artifact/javax"));
        assertNull(LibraryMetadata.getVendor(null, null));
    }

    @Test
    public void nearlyEveryShippedLibraryNamesAVendor() {
        Resources res = RuntimeEnvironment.getApplication().getResources();
        String[] signatures = res.getStringArray(R.array.lib_signatures);
        String[] websites = res.getStringArray(R.array.lib_website);
        assertEquals(signatures.length, websites.length);
        int named = 0;
        for (int i = 0; i < signatures.length; ++i) {
            if (LibraryMetadata.getVendor(signatures[i], websites[i]) != null) {
                ++named;
            }
        }
        assertTrue(named + " of " + signatures.length, named >= signatures.length * 95 / 100);
    }

    @Test
    public void everyShippedCategoryIsTranslatable() {
        Application app = RuntimeEnvironment.getApplication();
        Resources res = app.getResources();
        for (int array : new int[]{R.array.lib_types, R.array.lib_native_types}) {
            for (String type : res.getStringArray(array)) {
                assertNotEquals("No string for the library type " + type, 0, LibraryMetadata.getTypeLabelRes(type));
            }
        }
        assertEquals(res.getStringArray(R.array.lib_native_names).length,
                res.getStringArray(R.array.lib_native_types).length);
        assertEquals(app.getString(R.string.lib_type_ui_component), LibraryMetadata.getTypeLabel(app, "UI Component"));
        // A type that later data adds still shows, untranslated.
        assertEquals("Quantum", LibraryMetadata.getTypeLabel(app, "Quantum"));
        assertEquals("", LibraryMetadata.getTypeLabel(app, null));
    }

    @Test
    public void theSearchKeyHoldsEveryPartInLowerCase() {
        assertEquals("okhttp\nsquare\nutility\ncom.squareup.okhttp3",
                LibraryMetadata.buildSearchKey("OkHttp", "Square", null, "Utility", "", "com.squareup.okhttp3"));
    }
}
