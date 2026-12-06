// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.self.filecache;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import io.github.muntashirakon.io.IoUtils;
import io.github.muntashirakon.test.CachedAppContext;

/**
 * Android may clear the app's cache folder while the app runs (Settings, low storage). A cache made
 * before that still has to hand out files afterwards; it used to fail every later file with "No such
 * file or directory" until the app was restarted. In the tests the same thing happened when one test
 * deleted the folder another one's cache pointed to.
 */
@RunWith(RobolectricTestRunner.class)
public class FileCacheMissingFolderTest {
    private FileCache mCache;

    @Before
    public void setUp() {
        // Our own application context, so the cache folder isn't one an earlier test left behind.
        CachedAppContext.forget();
        mCache = new FileCache();
    }

    @After
    public void tearDown() {
        mCache.close();
        CachedAppContext.forget();
    }

    @Test
    public void aClearedCacheFolderIsMadeAgain() throws IOException {
        File first = mCache.createCachedFile("tmp");
        File folder = first.getParentFile();
        clear(folder);
        assertFalse(folder.exists());

        File second = mCache.createCachedFile("tmp");
        assertTrue(second.isFile());

        clear(folder);
        byte[] bytes = "cached".getBytes(StandardCharsets.UTF_8);
        File third = mCache.getCachedFile(bytes, "bin");
        try (InputStream is = new FileInputStream(third)) {
            assertArrayEquals(bytes, IoUtils.readFully(is, -1, true));
        }
    }

    private static void clear(File folder) {
        File[] children = folder.listFiles();
        if (children != null) {
            for (File child : children) {
                assertTrue(child.delete());
            }
        }
        assertTrue(folder.delete());
    }
}
