// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.io;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class IoUtilsUnitTest {
    @Test
    public void copyTransfersFullStream() throws IOException {
        byte[] payload = "AppManagerNG libcore:io verification payload".getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        long copied = IoUtils.copy(new ByteArrayInputStream(payload), out);
        assertEquals(payload.length, copied);
        assertArrayEquals(payload, out.toByteArray());
    }

    @Test
    public void charSequenceInputStreamReadsUtf8() throws IOException {
        String text = "hello-libcore-io";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (CharSequenceInputStream in = new CharSequenceInputStream(text, StandardCharsets.UTF_8)) {
            IoUtils.copy(in, out);
        }
        assertEquals(text, new String(out.toByteArray(), StandardCharsets.UTF_8));
    }

    @Test
    public void uidGidPairEqualityAndHashCode() {
        UidGidPair a = new UidGidPair(1000, 2000);
        UidGidPair b = new UidGidPair(1000, 2000);
        UidGidPair c = new UidGidPair(1000, 3000);
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, c);
    }
}
