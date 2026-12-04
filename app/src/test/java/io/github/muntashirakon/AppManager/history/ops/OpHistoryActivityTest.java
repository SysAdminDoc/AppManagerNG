// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.history.ops;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.net.Uri;
import android.os.Parcel;

import androidx.core.content.IntentCompat;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import io.github.muntashirakon.AppManager.fm.FmProvider;

@RunWith(RobolectricTestRunner.class)
public class OpHistoryActivityTest {
    @Test
    public void buildHistoryShareIntentUsesPlainTextSubjectAndBody() throws Exception {
        Intent intent = OpHistoryActivity.buildHistoryShareIntent("Operation history", "body\nline");

        assertEquals(Intent.ACTION_SEND, intent.getAction());
        assertEquals("text/plain", intent.getType());
        assertEquals("Operation history", intent.getStringExtra(Intent.EXTRA_SUBJECT));
        assertEquals("body\nline", intent.getStringExtra(Intent.EXTRA_TEXT));
        assertNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri.class));
    }

    @Test
    public void buildHistoryShareIntentRejectsEmptyBody() {
        assertThrows(IllegalArgumentException.class,
                () -> OpHistoryActivity.buildHistoryShareIntent("Operation history", ""));
    }

    /**
     * Android hands the share sheet the whole intent in one binder call of about 1 MB, and the chooser
     * copies the text into its clip data too, so a long history ended in TransactionTooLargeException
     * and the "Error" toast (#94). A long summary now goes as a text file.
     */
    @Test
    public void longHistoryIsSharedAsAFileSmallEnoughForTheShareSheet() throws Exception {
        StringBuilder builder = new StringBuilder();
        while (builder.length() < 600_000) {
            builder.append("Uninstall com.example.app for user 0: success, 2 packages, root mode\n");
        }
        String body = builder.toString();

        Intent intent = OpHistoryActivity.buildHistoryShareIntent("Operation history", body);

        Parcel parcel = Parcel.obtain();
        try {
            intent.writeToParcel(parcel, 0);
            assertTrue("parcel is " + parcel.dataSize() + " bytes", parcel.dataSize() < 64 * 1024);
        } finally {
            parcel.recycle();
        }
        assertEquals("text/plain", intent.getType());
        assertEquals("Operation history", intent.getStringExtra(Intent.EXTRA_SUBJECT));
        Uri stream = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri.class);
        assertNotNull(stream);
        assertEquals(FmProvider.AUTHORITY, stream.getAuthority());
        assertTrue((intent.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
        assertNotNull(intent.getClipData());
        assertEquals(stream, intent.getClipData().getItemAt(0).getUri());
        File file = new File(FmProvider.unwrap(stream).getPath());
        assertTrue(file.getName(), file.getName().endsWith(".txt"));
        assertEquals(body, new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
    }
}
