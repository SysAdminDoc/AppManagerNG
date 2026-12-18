// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.backup.dialog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class BackupNameCollisionPolicyTest {
    @Test
    public void detectsExactCollisionAndSuggestsUniqueSuffixedName() {
        List<String> existing = Arrays.asList("pre-update", "daily");
        assertTrue(BackupNameCollisionPolicy.hasCollision("pre-update", existing));
        assertFalse(BackupNameCollisionPolicy.hasCollision("fresh", existing));
        assertFalse(BackupNameCollisionPolicy.hasCollision("", existing));

        assertEquals("fresh", BackupNameCollisionPolicy.suggestUniqueName("fresh", existing, 1_700_000_000_000L));
        String unique = BackupNameCollisionPolicy.suggestUniqueName("pre-update", existing, 1_700_000_000_000L);
        assertNotEquals("pre-update", unique);
        assertTrue(unique.startsWith("pre-update-"));
        assertFalse(existing.contains(unique));

        List<String> withFirstStamp = Arrays.asList("pre-update", unique);
        String secondUnique = BackupNameCollisionPolicy.suggestUniqueName("pre-update", withFirstStamp, 1_700_000_000_000L);
        assertEquals(unique + "-2", secondUnique);
        assertFalse(BackupNameCollisionPolicy.hasCollision("fresh", Collections.emptyList()));
    }
}
