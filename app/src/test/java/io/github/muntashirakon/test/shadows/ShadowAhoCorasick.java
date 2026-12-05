// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.test.shadows;

import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

import java.util.ArrayList;
import java.util.List;

import io.github.muntashirakon.algo.AhoCorasick;

/**
 * AhoCorasick runs in AppManagerNG's native library, which host tests don't have. This one finds the same patterns
 * with plain substring checks, reported in pattern order, so the tracker lookups that use it can run in a test.
 */
@Implements(AhoCorasick.class)
public class ShadowAhoCorasick {
    private String[] mPatterns;

    @Implementation
    protected static void __staticInitializer__() {
    }

    @Implementation
    protected void __constructor__(String[] patterns) {
        mPatterns = patterns.clone();
    }

    @Implementation
    public int[] search(String text) {
        List<Integer> matches = new ArrayList<>();
        for (int i = 0; i < mPatterns.length; ++i) {
            if (mPatterns[i] != null && !mPatterns[i].isEmpty() && text.contains(mPatterns[i])) {
                matches.add(i);
            }
        }
        int[] result = new int[matches.size()];
        for (int i = 0; i < result.length; ++i) {
            result[i] = matches.get(i);
        }
        return result;
    }

    @Implementation
    public void close() {
    }
}
