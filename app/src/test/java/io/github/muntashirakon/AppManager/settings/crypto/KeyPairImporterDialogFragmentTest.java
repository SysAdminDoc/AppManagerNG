// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.settings.crypto;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.Looper;
import android.widget.Button;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.FragmentActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowContentResolver;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.crypto.ks.KeyPair;
import io.github.muntashirakon.AppManager.crypto.ks.KeyStoreImportPolicy;
import io.github.muntashirakon.AppManager.crypto.ks.KeyStoreUtils;

@RunWith(RobolectricTestRunner.class)
public class KeyPairImporterDialogFragmentTest {
    @Test(timeout = 15_000)
    public void pkcs8ImportRunsOffMainThreadAndDeliversSelectedKeyPair() throws Exception {
        FragmentActivity activity = Robolectric.buildActivity(FragmentActivity.class).setup().get();
        activity.setTheme(R.style.AppTheme_V2);
        Context appContext = activity.getApplicationContext();

        KeyPair generated = KeyStoreUtils.generateRSAKeyPair("CN=WorkerTest", 2048,
                System.currentTimeMillis() + 86_400_000L);
        CountDownLatch readStarted = new CountDownLatch(1);
        CountDownLatch releaseRead = new CountDownLatch(1);
        AtomicBoolean readOnMainThread = new AtomicBoolean(true);

        InputStream blockingKeyStream = new ByteArrayInputStream(generated.getPrivateKey().getEncoded()) {
            private boolean mBlocked;

            @Override
            public int read(byte[] b, int off, int len) {
                if (!mBlocked) {
                    mBlocked = true;
                    readOnMainThread.set(Looper.myLooper() == Looper.getMainLooper());
                    readStarted.countDown();
                    try {
                        releaseRead.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                return super.read(b, off, len);
            }
        };

        Uri keyUri = Uri.parse("content://io.github.muntashirakon.test/slow.pk8");
        Uri certUri = Uri.parse("content://io.github.muntashirakon.test/slow.pem");
        ShadowContentResolver shadowCr = Shadows.shadowOf(appContext.getContentResolver());
        shadowCr.registerInputStream(keyUri, blockingKeyStream);
        shadowCr.registerInputStream(certUri, new ByteArrayInputStream(generated.getCertificate().getEncoded()));

        KeyPairImporterDialogFragment fragment = new KeyPairImporterDialogFragment();
        Bundle args = new Bundle();
        args.putString(KeyPairImporterDialogFragment.EXTRA_ALIAS, "test_alias");
        fragment.setArguments(args);

        CountDownLatch callbackPosted = new CountDownLatch(1);
        AtomicReference<KeyPair> selected = new AtomicReference<>();
        AtomicBoolean callbackOnMainThread = new AtomicBoolean(false);
        fragment.setOnKeySelectedListener(keyPair -> {
            callbackOnMainThread.set(Looper.myLooper() == Looper.getMainLooper());
            selected.set(keyPair);
            callbackPosted.countDown();
        });

        fragment.showNow(activity.getSupportFragmentManager(), KeyPairImporterDialogFragment.TAG);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        fragment.selectPk8ForTesting(keyUri, certUri);

        AlertDialog dialog = (AlertDialog) fragment.getDialog();
        assertNotNull(dialog);
        Button okButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        assertNotNull(okButton);

        // Must return immediately while the worker stream is still blocked on releaseRead
        okButton.performClick();
        assertFalse("OK button should be disabled while background import is running", okButton.isEnabled());
        assertTrue("Worker should begin reading the PKCS #8 stream", readStarted.await(5, TimeUnit.SECONDS));
        assertFalse("PKCS #8 read must not happen on the main thread", readOnMainThread.get());
        assertNull("Callback must not fire before the background read completes", selected.get());

        releaseRead.countDown();

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (callbackPosted.getCount() > 0 && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(10);
        }

        assertTrue("Callback should be posted to the main thread after worker finishes",
                callbackPosted.getCount() == 0);
        assertTrue("Callback should run on the main thread", callbackOnMainThread.get());
        assertNotNull("Imported key pair should be delivered", selected.get());
        assertArrayEquals(generated.getPrivateKey().getEncoded(), selected.get().getPrivateKey().getEncoded());
        assertFalse("Dialog should be dismissed after import completes", dialog.isShowing());
    }

    @Test(timeout = 15_000)
    public void oversizedPkcs8FileDeliversNullWithoutBlockingMainThread() throws Exception {
        FragmentActivity activity = Robolectric.buildActivity(FragmentActivity.class).setup().get();
        activity.setTheme(R.style.AppTheme_V2);
        Context appContext = activity.getApplicationContext();

        Uri keyUri = Uri.parse("content://io.github.muntashirakon.test/oversized.pk8");
        Uri certUri = Uri.parse("content://io.github.muntashirakon.test/oversized.pem");
        ShadowContentResolver shadowCr = Shadows.shadowOf(appContext.getContentResolver());
        shadowCr.registerInputStream(keyUri, new ByteArrayInputStream(
                new byte[KeyStoreImportPolicy.MAX_PKCS8_KEY_BYTES + 128]));
        shadowCr.registerInputStream(certUri, new ByteArrayInputStream(new byte[16]));

        KeyPairImporterDialogFragment fragment = new KeyPairImporterDialogFragment();
        Bundle args = new Bundle();
        args.putString(KeyPairImporterDialogFragment.EXTRA_ALIAS, "test_alias");
        fragment.setArguments(args);

        CountDownLatch callbackPosted = new CountDownLatch(1);
        AtomicReference<KeyPair> selected = new AtomicReference<>();
        fragment.setOnKeySelectedListener(keyPair -> {
            selected.set(keyPair);
            callbackPosted.countDown();
        });

        fragment.showNow(activity.getSupportFragmentManager(), KeyPairImporterDialogFragment.TAG);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        fragment.selectPk8ForTesting(keyUri, certUri);

        AlertDialog dialog = (AlertDialog) fragment.getDialog();
        assertNotNull(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (callbackPosted.getCount() > 0 && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(10);
        }

        assertTrue("Callback should complete", callbackPosted.getCount() == 0);
        assertNull("Oversized PKCS #8 key must fail and deliver null", selected.get());
        assertFalse("Dialog should dismiss after failure", dialog.isShowing());
    }
}
