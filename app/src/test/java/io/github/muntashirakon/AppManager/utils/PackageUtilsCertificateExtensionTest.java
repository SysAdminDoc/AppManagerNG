// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.utils;

import static org.junit.Assert.assertEquals;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import io.github.muntashirakon.AppManager.R;

@RunWith(RobolectricTestRunner.class)
public class PackageUtilsCertificateExtensionTest {
    @Test
    public void certificateExtensionLabelIncludesKnownDescription() {
        Context context = RuntimeEnvironment.getApplication();
        assertEquals("keyUsage (Restrictions on allowed cryptographic operations)",
                PackageUtils.getCertificateExtensionLabel(context, "2.5.29.15"));
        assertEquals("AuthorityInfoAccess (OCSP and issuer certificate access methods)",
                PackageUtils.getCertificateExtensionLabel(context, "1.3.6.1.5.5.7.1.1"));
        // Issue 31: the description is a string resource, so a language file can translate it.
        assertEquals("subjectKeyIdentifier (" + context.getString(R.string.oid_desc_subject_key_identifier) + ")",
                PackageUtils.getCertificateExtensionLabel(context, "2.5.29.14"));
    }

    @Test
    public void certificateExtensionLabelFallsBackToUnknownOid() {
        assertEquals("1.2.3.4.5",
                PackageUtils.getCertificateExtensionLabel(RuntimeEnvironment.getApplication(), "1.2.3.4.5"));
    }
}
