// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.fm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import androidx.annotation.NonNull;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.GZIPOutputStream;

import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.archivers.tar.TarArchiveEntry;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.archivers.tar.TarConstants;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream;
import io.github.muntashirakon.io.IoUtils;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;

/**
 * Tarballs and lone .gz/.bz2 files extract through the same checks as ZIP (#121).
 */
@RunWith(RobolectricTestRunner.class)
public class FmArchiveUtilsTarTest {
    private java.nio.file.Path mTempDir;
    private Path mRoot;

    @Before
    public void setUp() throws IOException {
        mTempDir = Files.createTempDirectory("appmanagerng-fm-tar");
        mRoot = Paths.get(mTempDir.toFile());
    }

    @After
    public void tearDown() {
        if (mRoot != null) {
            mRoot.delete();
        }
    }

    @Test
    public void aTarGzExtractsItsTree() throws Exception {
        Path archive = write("source.tar.gz", gzip(tar(false, false)));
        Path destination = mRoot.createNewDirectory("out");

        assertTrue(FmArchiveUtils.isSupportedArchive(archive));
        FmArchiveUtils.extractArchive(archive, destination, name -> FmArchiveUtils.ConflictAction.REPLACE, null);

        assertEquals("top", read(destination.findFile("top.txt")));
        assertEquals("nested", read(destination.findFile("dir/inner.txt")));
    }

    @Test
    public void aTarBz2Extracts() throws Exception {
        Path archive = write("source.tbz2", bzip2(tar(false, false)));
        Path destination = mRoot.createNewDirectory("out");

        FmArchiveUtils.extractArchive(archive, destination, name -> FmArchiveUtils.ConflictAction.REPLACE, null);

        assertEquals("nested", read(destination.findFile("dir/inner.txt")));
    }

    @Test
    public void aLinkInATarIsSkippedNotFollowed() throws Exception {
        Path archive = write("links.tar", tar(true, false));
        Path destination = mRoot.createNewDirectory("out");

        FmArchiveUtils.extractArchive(archive, destination, name -> FmArchiveUtils.ConflictAction.REPLACE, null);

        assertEquals("top", read(destination.findFile("top.txt")));
        assertFalse("A symlink entry must never be created", destination.hasFile("escape"));
    }

    @Test
    public void aTarEntryClimbingOutOfTheFolderFails() throws Exception {
        Path archive = write("evil.tar", tar(false, true));
        Path destination = mRoot.createNewDirectory("out");

        try {
            FmArchiveUtils.extractArchive(archive, destination, name -> FmArchiveUtils.ConflictAction.REPLACE, null);
            fail("A ../ entry must not extract");
        } catch (IOException expected) {
        }
        assertFalse(mRoot.hasFile("evil.txt"));
    }

    @Test
    public void aLoneGzipFileDecompressesUnderItsOwnName() throws Exception {
        Path archive = write("notes.txt.gz", gzip("plain notes".getBytes(StandardCharsets.UTF_8)));
        Path destination = mRoot.createNewDirectory("out");

        FmArchiveUtils.extractArchive(archive, destination, name -> FmArchiveUtils.ConflictAction.REPLACE, null);

        assertEquals("plain notes", read(destination.findFile("notes.txt")));
    }

    @Test
    public void plainFilesAreNotArchives() throws Exception {
        Path text = write("notes.txt", "just text".getBytes(StandardCharsets.UTF_8));

        assertFalse(FmArchiveUtils.isSupportedArchive(text));
    }

    @NonNull
    private static byte[] tar(boolean withSymlink, boolean withTraversal) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (TarArchiveOutputStream tar = new TarArchiveOutputStream(bytes)) {
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
            putFile(tar, "top.txt", "top");
            tar.putArchiveEntry(new TarArchiveEntry("dir/"));
            tar.closeArchiveEntry();
            putFile(tar, "dir/inner.txt", "nested");
            if (withSymlink) {
                TarArchiveEntry link = new TarArchiveEntry("escape", TarConstants.LF_SYMLINK);
                link.setLinkName("/data/system");
                tar.putArchiveEntry(link);
                tar.closeArchiveEntry();
            }
            if (withTraversal) {
                putFile(tar, "../evil.txt", "evil");
            }
        }
        return bytes.toByteArray();
    }

    private static void putFile(@NonNull TarArchiveOutputStream tar, @NonNull String name, @NonNull String text)
            throws IOException {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        TarArchiveEntry entry = new TarArchiveEntry(name);
        entry.setSize(data.length);
        tar.putArchiveEntry(entry);
        tar.write(data);
        tar.closeArchiveEntry();
    }

    @NonNull
    private static byte[] gzip(@NonNull byte[] data) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(bytes)) {
            out.write(data);
        }
        return bytes.toByteArray();
    }

    @NonNull
    private static byte[] bzip2(@NonNull byte[] data) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (BZip2CompressorOutputStream out = new BZip2CompressorOutputStream(bytes)) {
            out.write(data);
        }
        return bytes.toByteArray();
    }

    @NonNull
    private Path write(@NonNull String name, @NonNull byte[] data) throws IOException {
        Path file = mRoot.createNewFile(name, null);
        try (OutputStream out = file.openOutputStream()) {
            out.write(data);
        }
        return file;
    }

    @NonNull
    private static String read(@NonNull Path file) throws IOException {
        try (InputStream in = file.openInputStream()) {
            return new String(IoUtils.readFully(in, -1, true), StandardCharsets.UTF_8);
        }
    }
}
