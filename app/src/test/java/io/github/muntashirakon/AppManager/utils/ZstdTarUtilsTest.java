// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.utils;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public class ZstdTarUtilsTest {
    @Test
    public void proguardRulesKeepZstdJniForReleaseBuilds() throws IOException {
        Path appDir = findAppProjectDir();
        String rules = new String(Files.readAllBytes(appDir.resolve("proguard-rules.pro")), StandardCharsets.UTF_8);
        assertTrue("proguard-rules.pro must keep com.github.luben.zstd.** for JNI bindings (#132)",
                rules.contains("-keep class com.github.luben.zstd.** { *; }"));
    }

    @Test
    public void zstdStreamsRoundTripWhenNativeLibraryLoads() throws IOException {
        byte[] payload = "AppManagerNG zstd backup verification payload".getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (OutputStream out = TarUtils.createCompressedStream(compressed, TarUtils.TAR_ZSTD)) {
            out.write(payload);
        } catch (IOException e) {
            if (e.getCause() instanceof LinkageError) {
                // Host JVM without matching native library still converts LinkageError into IOException cleanly.
                return;
            }
            throw e;
        }
        ByteArrayOutputStream restored = new ByteArrayOutputStream();
        try (InputStream in = TarUtils.createDecompressedStream(
                new ByteArrayInputStream(compressed.toByteArray()), TarUtils.TAR_ZSTD)) {
            byte[] buf = new byte[1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                restored.write(buf, 0, n);
            }
        }
        assertArrayEquals(payload, restored.toByteArray());
    }

    private static Path findAppProjectDir() {
        Path cursor = Paths.get("").toAbsolutePath();
        while (cursor != null) {
            if (Files.exists(cursor.resolve("proguard-rules.pro"))) {
                return cursor;
            }
            Path appDir = cursor.resolve("app");
            if (Files.exists(appDir.resolve("proguard-rules.pro"))) {
                return appDir;
            }
            cursor = cursor.getParent();
        }
        throw new IllegalStateException("Unable to locate app directory");
    }
}
