// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.fm.dialogs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.security.Security;
import java.util.Arrays;
import java.util.List;

import io.github.muntashirakon.AppManager.R;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ChecksumsDialogFragmentTest {

    @Test
    public void isUnreliableAlgorithmLabel_flagsCrc32Md5Sha1() {
        assertTrue(ChecksumsDialogFragment.isUnreliableAlgorithmLabel("CRC32 (insecure)"));
        assertTrue(ChecksumsDialogFragment.isUnreliableAlgorithmLabel("MD5 (unreliable)"));
        assertTrue(ChecksumsDialogFragment.isUnreliableAlgorithmLabel("SHA-1 (unreliable)"));
        assertTrue(ChecksumsDialogFragment.isUnreliableAlgorithmLabel("MD5"));
        assertTrue(ChecksumsDialogFragment.isUnreliableAlgorithmLabel("SHA-1"));
    }

    @Test
    public void isUnreliableAlgorithmLabel_acceptsModernDigests() {
        assertFalse(ChecksumsDialogFragment.isUnreliableAlgorithmLabel("SHA-256"));
        assertFalse(ChecksumsDialogFragment.isUnreliableAlgorithmLabel("SHA-512"));
        assertFalse(ChecksumsDialogFragment.isUnreliableAlgorithmLabel("SHA3-256"));
        assertFalse(ChecksumsDialogFragment.isUnreliableAlgorithmLabel("SHA3-512"));
    }

    @Test
    public void filterAlgorithms_dropsOidsHarakaAndCaseDuplicates() {
        List<String> filtered = ChecksumsDialogFragment.filterAlgorithms(Arrays.asList(
                "SHA-256",
                "sha-256",
                "OID.2.16.840.1.101.3.4.2.1",
                "2.16.840.1.101.3.4.2.1",
                "HARAKA-256",
                "Haraka-512",
                "BLAKE2B-256",
                ""
        ));

        assertEquals(Arrays.asList("BLAKE2B-256", "SHA-256"), filtered);
    }

    @Test
    public void getAlgorithms_fromBouncyCastleExcludesOidsAndHaraka() {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
        List<String> algorithms = ChecksumsDialogFragment.getAlgorithms();
        assertFalse(algorithms.isEmpty());
        assertTrue(algorithms.contains("SHA-256"));
        for (String algo : algorithms) {
            assertTrue("Unexpected unsupported algorithm: " + algo,
                    ChecksumsDialogFragment.isSupportedMessageDigestAlgorithm(algo));
        }
    }

    @Test
    public void buildClipboardVerificationMessage_coversMatchUnreliableMismatchAndNoHash() {
        Context context = ApplicationProvider.getApplicationContext();

        assertEquals(context.getString(R.string.checksum_clipboard_no_valid_hash),
                ChecksumsDialogFragment.buildClipboardVerificationMessage(context, null, null));
        assertEquals(context.getString(R.string.checksum_clipboard_no_valid_hash),
                ChecksumsDialogFragment.buildClipboardVerificationMessage(context, "   ", null));
        assertEquals(context.getString(R.string.checksum_verified_with_algorithm, "SHA-256"),
                ChecksumsDialogFragment.buildClipboardVerificationMessage(context, "deadbeef", "SHA-256"));
        assertEquals(context.getString(R.string.checksum_verified_with_unreliable_algorithm, "MD5 (unreliable)"),
                ChecksumsDialogFragment.buildClipboardVerificationMessage(context, "deadbeef", "MD5 (unreliable)"));
        assertEquals(context.getString(R.string.not_verified),
                ChecksumsDialogFragment.buildClipboardVerificationMessage(context, "deadbeef", null));
    }
}
