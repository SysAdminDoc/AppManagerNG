// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.parser;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.net.Uri;

import androidx.annotation.NonNull;

import com.reandroid.arsc.chunk.xml.AndroidManifestBlock;
import com.reandroid.arsc.chunk.xml.ResXmlDocument;
import com.reandroid.arsc.io.BlockReader;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CoderMalfunctionError;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import io.github.muntashirakon.AppManager.apk.ApkFile;
import io.github.muntashirakon.AppManager.apk.ApkUtils;
import io.github.muntashirakon.io.IoUtils;

/**
 * A string pool decode that goes wrong must fail the file, never the app (#122). ARSCLib keeps one
 * shared CharsetDecoder per encoding; Android's ICU decoder is not thread-safe, and two packages
 * read at once (file manager thumbnails) threw CoderMalfunctionError, an Error no catch saw.
 */
@RunWith(RobolectricTestRunner.class)
public class ArscLibDecodeSafetyTest {
    private static final String CRASH_MESSAGE = "newPosition > limit: (22 > 12)";

    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    @After
    public void restoreFactory() {
        AndroidBinXmlDecoder.sDocumentFactory = ResXmlDocument::new;
    }

    @Test
    public void aDecoderMalfunctionIsAnUnreadableManifestNotACrash() throws Exception {
        byte[] manifest = manifest("com.example.decoder");
        AndroidBinXmlDecoder.sDocumentFactory = MalfunctioningDocument::new;
        try {
            ApkUtils.getManifestAttributes(ByteBuffer.wrap(manifest));
            fail("A broken decoder must not produce manifest attributes");
        } catch (ApkFile.ApkFileException expected) {
            assertNotNull(expected.getMessage());
        }
    }

    @Test
    public void aBundleWithAnUnreadableSplitFailsNamingThatSplit() throws Exception {
        File bundle = copyFixture(temporaryFolder.newFile("AppManager.apks"));
        AtomicInteger documents = new AtomicInteger();
        // The first manifest reads fine, every later one breaks the way #122's split did
        AndroidBinXmlDecoder.sDocumentFactory = () -> documents.getAndIncrement() == 0
                ? new ResXmlDocument() : new MalfunctioningDocument();
        try {
            ApkFile apkFile = ApkFile.openForPreview(Uri.fromFile(bundle), "application/x-apks");
            apkFile.close();
            fail("A bundle with an unreadable split must not open");
        } catch (ApkFile.ApkFileException expected) {
            String message = String.valueOf(expected.getMessage());
            assertTrue(message, message.contains(".apk"));
        }
    }

    @Test
    public void manifestsReadOnManyThreadsAtOnceAllDecodeCorrectly() throws Exception {
        int threads = 8;
        int rounds = 300;
        List<byte[]> manifests = new ArrayList<>();
        List<String> packages = new ArrayList<>();
        for (int i = 0; i < threads; ++i) {
            StringBuilder name = new StringBuilder("com.example.t").append(i);
            for (int j = 0; j < i * 3; ++j) {
                name.append(".segment").append(j);
            }
            packages.add(name.toString());
            manifests.add(manifest(name.toString()));
        }
        // Load the framework table once up front so every thread races on manifest strings only
        ApkUtils.getManifestAttributes(ByteBuffer.wrap(manifests.get(0)));
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        for (int i = 0; i < threads; ++i) {
            final int index = i;
            Thread thread = new Thread(() -> {
                try {
                    start.await();
                    for (int r = 0; r < rounds && failure.get() == null; ++r) {
                        HashMap<String, String> attrs = ApkUtils.getManifestAttributes(
                                ByteBuffer.wrap(manifests.get(index)));
                        String packageName = attrs.get("package");
                        if (!packages.get(index).equals(packageName)) {
                            throw new AssertionError("Thread " + index + " read " + packageName);
                        }
                    }
                } catch (Throwable th) {
                    failure.compareAndSet(null, th);
                } finally {
                    done.countDown();
                }
            });
            thread.start();
        }
        start.countDown();
        assertTrue("Parsing threads did not finish", done.await(5, TimeUnit.MINUTES));
        Throwable th = failure.get();
        if (th != null) {
            throw new AssertionError("Concurrent manifest read failed: " + th, th);
        }
    }

    @Test
    public void corruptStringLengthsFailTheFileWithAnException() throws Exception {
        byte[] manifest = manifest("com.example.corrupt.strings");
        // Smash every byte of the string pool's data area in turn; whatever the length prefixes
        // say, the outcome is a parsed manifest or an ApkFileException, never an Error
        int poolStart = 8;
        int poolHeaderSize = readShort(manifest, poolStart + 2);
        int stringsStart = poolStart + readInt(manifest, poolStart + 20);
        int poolEnd = poolStart + readInt(manifest, poolStart + 4);
        assertTrue(poolHeaderSize > 0 && stringsStart < poolEnd);
        for (int at = stringsStart; at < Math.min(poolEnd, stringsStart + 64); ++at) {
            for (int value : new int[]{0x7f, 0xff, 0x80, 0x00}) {
                byte[] broken = manifest.clone();
                broken[at] = (byte) value;
                try {
                    ApkUtils.getManifestAttributes(ByteBuffer.wrap(broken));
                } catch (ApkFile.ApkFileException ignore) {
                    // A clean rejection is fine
                }
            }
        }
    }

    @NonNull
    private static byte[] manifest(@NonNull String packageName) {
        AndroidManifestBlock manifest = new AndroidManifestBlock();
        manifest.setPackageName(packageName);
        manifest.setVersionCode(7);
        manifest.setVersionName("7.0 " + packageName);
        manifest.setMinSdkVersion(21);
        manifest.setTargetSdkVersion(36);
        manifest.refreshFull();
        return manifest.getBytes();
    }

    private static int readShort(byte[] b, int at) {
        return (b[at] & 0xff) | (b[at + 1] & 0xff) << 8;
    }

    private static int readInt(byte[] b, int at) {
        return (b[at] & 0xff) | (b[at + 1] & 0xff) << 8 | (b[at + 2] & 0xff) << 16 | (b[at + 3] & 0xff) << 24;
    }

    @NonNull
    private static File copyFixture(@NonNull File out) throws Exception {
        ClassLoader classLoader = ArscLibDecodeSafetyTest.class.getClassLoader();
        assertNotNull(classLoader);
        try (InputStream in = classLoader.getResourceAsStream("AppManager_v2.5.22.apks");
             OutputStream os = new FileOutputStream(out)) {
            assertNotNull(in);
            IoUtils.copy(in, os);
        }
        assertEquals(true, out.length() > 0);
        return out;
    }

    /** Fails the way Android's ICU decoder did when two threads shared it. */
    private static final class MalfunctioningDocument extends ResXmlDocument {
        @Override
        public void onReadBytes(BlockReader reader) {
            throw new CoderMalfunctionError(new IllegalArgumentException(CRASH_MESSAGE));
        }
    }
}
