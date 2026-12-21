// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.crypto.ks;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.ContentResolver;
import android.content.Context;
import android.content.ContextWrapper;
import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowContentResolver;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(RobolectricTestRunner.class)
public class Pkcs8KeyPairImportTest {
    @Test
    public void validPkcs8KeyAndCertificateLoadAsKeyPair() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        KeyPair generated = KeyStoreUtils.generateRSAKeyPair("CN=Test", 2048,
                System.currentTimeMillis() + 86_400_000L);
        Uri keyUri = Uri.parse("content://io.github.muntashirakon.test/valid.pk8");
        Uri certUri = Uri.parse("content://io.github.muntashirakon.test/valid.pem");
        ShadowContentResolver shadowCr = Shadows.shadowOf(context.getContentResolver());
        shadowCr.registerInputStream(keyUri, new ByteArrayInputStream(generated.getPrivateKey().getEncoded()));
        shadowCr.registerInputStream(certUri, new ByteArrayInputStream(generated.getCertificate().getEncoded()));

        KeyPair loaded = KeyStoreUtils.getKeyPair(context, keyUri, certUri);

        assertNotNull(loaded);
        assertArrayEquals(generated.getPrivateKey().getEncoded(), loaded.getPrivateKey().getEncoded());
        assertArrayEquals(generated.getCertificate().getEncoded(), loaded.getCertificate().getEncoded());
    }

    @Test
    public void oversizedPkcs8KeyIsRejectedBeforeReadingWholeStream() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        Uri keyUri = Uri.parse("content://io.github.muntashirakon.test/huge.pk8");
        Uri certUri = Uri.parse("content://io.github.muntashirakon.test/unused.pem");
        AtomicInteger bytesRead = new AtomicInteger();
        InputStream hugeStream = new CountingConstantStream(KeyStoreImportPolicy.MAX_PKCS8_KEY_BYTES * 4, bytesRead);
        ShadowContentResolver shadowCr = Shadows.shadowOf(context.getContentResolver());
        shadowCr.registerInputStream(keyUri, hugeStream);
        shadowCr.registerInputStream(certUri, new ByteArrayInputStream(new byte[0]));

        try {
            KeyStoreUtils.getKeyPair(context, keyUri, certUri);
            fail("Oversized PKCS #8 key must be rejected");
        } catch (KeyStoreImportPolicy.RejectedKeyStoreException e) {
            assertEquals(KeyStoreImportPolicy.Rejection.TOO_LARGE, e.reason);
            assertTrue("Read must stop once the ceiling is crossed, read=" + bytesRead.get(),
                    bytesRead.get() <= KeyStoreImportPolicy.MAX_PKCS8_KEY_BYTES + 1);
        }
    }

    @Test
    public void oversizedCertificateIsRejectedBeforeReadingWholeStream() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        KeyPair generated = KeyStoreUtils.generateRSAKeyPair("CN=Test", 2048,
                System.currentTimeMillis() + 86_400_000L);
        Uri keyUri = Uri.parse("content://io.github.muntashirakon.test/small.pk8");
        Uri certUri = Uri.parse("content://io.github.muntashirakon.test/huge.pem");
        AtomicInteger bytesRead = new AtomicInteger();
        InputStream hugeCert = new CountingConstantStream(KeyStoreImportPolicy.MAX_CERT_BYTES * 4, bytesRead);
        ShadowContentResolver shadowCr = Shadows.shadowOf(context.getContentResolver());
        shadowCr.registerInputStream(keyUri, new ByteArrayInputStream(generated.getPrivateKey().getEncoded()));
        shadowCr.registerInputStream(certUri, hugeCert);

        try {
            KeyStoreUtils.getKeyPair(context, keyUri, certUri);
            fail("Oversized certificate must be rejected");
        } catch (KeyStoreImportPolicy.RejectedKeyStoreException e) {
            assertEquals(KeyStoreImportPolicy.Rejection.TOO_LARGE, e.reason);
            assertTrue("Read must stop once the ceiling is crossed, read=" + bytesRead.get(),
                    bytesRead.get() <= KeyStoreImportPolicy.MAX_CERT_BYTES + 1);
        }
    }

    @Test(expected = FileNotFoundException.class)
    public void missingKeyStreamThrowsFileNotFound() throws Exception {
        Context base = ApplicationProvider.getApplicationContext();
        Uri missingUri = Uri.parse("file:///nonexistent-pkcs8-key-" + System.nanoTime() + ".pk8");
        Uri certUri = Uri.parse("file:///nonexistent-pkcs8-cert-" + System.nanoTime() + ".pem");

        KeyStoreUtils.getKeyPair(base, missingUri, certUri);
    }

    private static final class CountingConstantStream extends InputStream {
        private int mRemaining;
        private final AtomicInteger mReadCount;

        CountingConstantStream(int totalBytes, AtomicInteger readCount) {
            mRemaining = totalBytes;
            mReadCount = readCount;
        }

        @Override
        public int read() throws IOException {
            if (mRemaining <= 0) return -1;
            mRemaining--;
            mReadCount.incrementAndGet();
            return 0x41;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (mRemaining <= 0) return -1;
            int count = Math.min(len, mRemaining);
            for (int i = 0; i < count; i++) {
                b[off + i] = 0x41;
            }
            mRemaining -= count;
            mReadCount.addAndGet(count);
            return count;
        }
    }
}
