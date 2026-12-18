// SPDX-License-Identifier: Apache-2.0

package org.openintents.openpgp;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class OpenPgpErrorUnitTest {
    @Test
    public void gettersSettersAndCopyConstructorPreserveState() {
        OpenPgpError original = new OpenPgpError(OpenPgpError.NO_OR_WRONG_PASSPHRASE, "bad passphrase");
        assertEquals(OpenPgpError.NO_OR_WRONG_PASSPHRASE, original.getErrorId());
        assertEquals("bad passphrase", original.getMessage());

        OpenPgpError copy = new OpenPgpError(original);
        assertEquals(original.getErrorId(), copy.getErrorId());
        assertEquals(original.getMessage(), copy.getMessage());

        copy.setErrorId(OpenPgpError.CLIENT_SIDE_ERROR);
        copy.setMessage("updated");
        assertEquals(OpenPgpError.CLIENT_SIDE_ERROR, copy.getErrorId());
        assertEquals("updated", copy.getMessage());
        assertEquals(0, copy.describeContents());
    }
}
