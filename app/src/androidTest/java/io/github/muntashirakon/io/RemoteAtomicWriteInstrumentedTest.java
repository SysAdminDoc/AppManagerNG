// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.io;

import static org.junit.Assert.assertArrayEquals;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Random;

@RunWith(AndroidJUnit4.class)
public class RemoteAtomicWriteInstrumentedTest {
    @Test
    public void fileSystemServicePublishesCompleteFileUsingNativeIo() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        File base = File.createTempFile("remote-atomic-", ".xml", context.getCacheDir());
        // Use the production service in-process and app-owned files so this test can also run
        // on an unrooted device. The remote channel still uses the real FIFO and file syscalls.
        AtomicExtendedFile file = new AtomicExtendedFile(
                FileSystemManager.getRemote(NIOFactory.createFsService()).getFile(base.getAbsolutePath()));
        byte[] original = {1, 2, 3};
        byte[] replacement = new byte[200_000];
        new Random(1).nextBytes(replacement);
        try {
            file.write(output -> output.write(original));
            file.write(output -> {
                output.write(replacement);
                assertArrayEquals(original, readFile(base));
            });
            assertArrayEquals(replacement, readFile(base));
        } finally {
            file.delete();
        }
    }

    private static byte[] readFile(File file) throws IOException {
        try (FileInputStream stream = new FileInputStream(file)) {
            return IoUtils.readFully(stream, -1, true);
        }
    }
}
