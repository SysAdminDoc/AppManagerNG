// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.fm.dialogs;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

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
}
