// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.self.imagecache;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;

@RunWith(RobolectricTestRunner.class)
public class ImageFileCacheNameTest {
    private static final File DIR = new File("cache-dir");

    @Test
    public void aPlainNameKeepsItsFile() {
        assertEquals(new File(DIR, "com.example.app.png"), ImageFileCache.getImageFile(DIR, "com.example.app"));
    }

    @Test
    public void namesThatOnlyDifferInUnsafeCharactersGetDifferentFiles() {
        // Two share-target labels in one package, same length, non-Latin.
        assertNotEquals(ImageFileCache.getImageFile(DIR, "com.example_共有"),
                ImageFileCache.getImageFile(DIR, "com.example_送信"));
        // Base64 tags where only "+" and "/" differ.
        assertNotEquals(ImageFileCache.getImageFile(DIR, "ab+cd"), ImageFileCache.getImageFile(DIR, "ab/cd"));
    }

    @Test
    public void anUnsafeNameStaysInsideTheCacheFolder() {
        for (String name : new String[]{"../outside", "..", ".", "", "a/b"}) {
            File file = ImageFileCache.getImageFile(DIR, name);
            assertEquals(DIR, file.getParentFile());
            assertTrue(file.getName(), file.getName().startsWith("img_"));
        }
    }
}
