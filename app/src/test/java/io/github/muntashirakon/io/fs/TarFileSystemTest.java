// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.io.fs;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.net.Uri;

import androidx.annotation.NonNull;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.GZIPOutputStream;

import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.archivers.tar.TarArchiveEntry;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.archivers.tar.TarConstants;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream;
import io.github.muntashirakon.io.IoUtils;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;

/**
 * Tarballs browse in the file manager without being extracted first (#121).
 */
@RunWith(RobolectricTestRunner.class)
public class TarFileSystemTest {
    private static final byte[] README = "hello from a tarball".getBytes(StandardCharsets.UTF_8);
    private static final byte[] APK = {'P', 'K', 3, 4, 1, 2, 3};

    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void formatsAreToldApartByTheirBytes() throws Exception {
        assertEquals(ArchiveFormat.TAR, ArchiveFormat.detect(Paths.get(tar("plain.bin", Compression.NONE))));
        assertEquals(ArchiveFormat.TAR_GZ, ArchiveFormat.detect(Paths.get(tar("gz.bin", Compression.GZIP))));
        assertEquals(ArchiveFormat.TAR_BZ2, ArchiveFormat.detect(Paths.get(tar("bz.bin", Compression.BZIP2))));
        assertEquals(ArchiveFormat.GZIP, ArchiveFormat.detect(Paths.get(write("notes.txt.gz", gzip(README)))));
        assertEquals(ArchiveFormat.SEVEN_Z, ArchiveFormat.detect(Paths.get(write("a.7z",
                new byte[]{'7', 'z', (byte) 0xbc, (byte) 0xaf, 0x27, 0x1c, 0, 4}))));
        assertEquals(ArchiveFormat.RAR, ArchiveFormat.detect(Paths.get(write("a.rar",
                new byte[]{'R', 'a', 'r', '!', 0x1a, 0x07, 1, 0}))));
        assertEquals(ArchiveFormat.XZ, ArchiveFormat.detect(Paths.get(write("a.xz",
                new byte[]{(byte) 0xfd, '7', 'z', 'X', 'Z', 0, 0}))));
        assertNull(ArchiveFormat.detect(Paths.get(write("a.txt", README))));
        assertEquals("notes.txt", ArchiveFormat.decompressedName("notes.txt.gz"));
        assertEquals("blob.out", ArchiveFormat.decompressedName("blob"));
    }

    @Test
    public void aGzippedTarballListsAndReadsItsFiles() throws Exception {
        browse(tar("backup.tar.gz", Compression.GZIP), "/tmp/tar-gz");
    }

    @Test
    public void aBzippedTarballListsAndReadsItsFiles() throws Exception {
        browse(tar("backup.tar.bz2", Compression.BZIP2), "/tmp/tar-bz2");
    }

    @Test
    public void aPlainTarListsAndReadsItsFiles() throws Exception {
        browse(tar("backup.tar", Compression.NONE), "/tmp/tar-plain");
    }

    private void browse(@NonNull File archive, @NonNull String mountPoint) throws Exception {
        int fsId = VirtualFileSystem.mount(Uri.fromFile(new File(mountPoint)), Paths.get(archive),
                TarFileSystem.TYPE);
        try {
            VirtualFileSystem fs = VirtualFileSystem.getFileSystem(fsId);
            Path root = Paths.get(java.util.Objects.requireNonNull(fs));
            assertEquals(java.util.Arrays.asList("app", "docs"), names(root));
            Path readme = root.findFile("docs").findFile("readme.txt");
            assertTrue(readme.isFile());
            assertEquals(README.length, readme.length());
            assertArrayEquals(README, read(readme));
            Path apk = root.findFile("app").findFile("base.apk");
            assertArrayEquals(APK, read(apk));
            // Read-only, and links never show up as files to open
            assertFalse(readme.canWrite());
            assertFalse(root.hasFile("link-to-passwd"));
        } finally {
            VirtualFileSystem.unmount(fsId);
        }
    }

    @NonNull
    private static List<String> names(@NonNull Path dir) {
        List<String> names = new ArrayList<>();
        for (Path child : dir.listFiles()) {
            names.add(child.getName());
        }
        Collections.sort(names);
        return names;
    }

    @NonNull
    private static byte[] read(@NonNull Path file) throws IOException {
        try (InputStream in = file.openInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            IoUtils.copy(in, out);
            return out.toByteArray();
        }
    }

    enum Compression {NONE, GZIP, BZIP2}

    @NonNull
    private File tar(@NonNull String name, @NonNull Compression compression) throws IOException {
        File file = temporaryFolder.newFile(name);
        try (OutputStream raw = new FileOutputStream(file)) {
            OutputStream out = compression == Compression.GZIP ? new GZIPOutputStream(raw)
                    : compression == Compression.BZIP2 ? new BZip2CompressorOutputStream(raw) : raw;
            TarArchiveOutputStream tar = new TarArchiveOutputStream(out);
            tar.putArchiveEntry(new TarArchiveEntry("docs/"));
            tar.closeArchiveEntry();
            putFile(tar, "docs/readme.txt", README);
            putFile(tar, "app/base.apk", APK);
            TarArchiveEntry link = new TarArchiveEntry("link-to-passwd", TarConstants.LF_SYMLINK);
            link.setLinkName("/etc/passwd");
            tar.putArchiveEntry(link);
            tar.closeArchiveEntry();
            tar.finish();
            tar.flush();
            if (out != raw) {
                out.close();
            }
        }
        return file;
    }

    private static void putFile(@NonNull TarArchiveOutputStream tar, @NonNull String name, @NonNull byte[] bytes)
            throws IOException {
        TarArchiveEntry entry = new TarArchiveEntry(name);
        entry.setSize(bytes.length);
        tar.putArchiveEntry(entry);
        tar.write(bytes);
        tar.closeArchiveEntry();
    }

    @NonNull
    private static byte[] gzip(@NonNull byte[] bytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
            gz.write(bytes);
        }
        return out.toByteArray();
    }

    @NonNull
    private File write(@NonNull String name, @NonNull byte[] bytes) throws IOException {
        File file = temporaryFolder.newFile(name);
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(bytes);
        }
        return file;
    }
}
