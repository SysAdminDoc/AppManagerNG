// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.misc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

@RunWith(RobolectricTestRunner.class)
public class OidMapTest {
    @Test
    public void knownOidsHaveTranslatableDescriptions() {
        Context context = RuntimeEnvironment.getApplication();
        for (String oid : OidMap.getKnownOids()) {
            int description = OidMap.getDescriptionRes(oid);
            assertNotEquals("Missing description for " + oid, 0, description);
            assertFalse("Empty description for " + oid, context.getString(description).trim().isEmpty());
        }
        assertEquals(0, OidMap.getDescriptionRes("1.2.3.4.5"));
    }
}
