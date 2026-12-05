// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.io.fs;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.archivers.tar.TarArchiveEntry;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;
import io.github.muntashirakon.io.Path;

/**
 * Archive formats told apart by their first bytes, never by the file name. ZIP and the tar family
 * can be browsed and extracted, a lone .gz or .bz2 file can be extracted. XZ, 7z and RAR are only
 * recognized: the app has no decoder for them.
 */
public enum ArchiveFormat {
    ZIP("application/zip"),
    TAR(ArchiveFormat.TAR_MIME),
    TAR_GZ(ArchiveFormat.TAR_MIME),
    TAR_BZ2(ArchiveFormat.TAR_MIME),
    GZIP("application/gzip"),
    BZIP2("application/x-bzip2"),
    XZ("application/x-xz"),
    SEVEN_Z("application/x-7z-compressed"),
    RAR("application/vnd.rar");

    /** The VFS type of a tar archive, plain or compressed. */
    public static final String TAR_MIME = "application/x-tar";

    private static final int TAR_MAGIC_OFFSET = 257;
    private static final int HEADER_BYTES = 512;

    @NonNull
    public final String mimeType;

    ArchiveFormat(@NonNull String mimeType) {
        this.mimeType = mimeType;
    }

    public boolean isTar() {
        return this == TAR || this == TAR_GZ || this == TAR_BZ2;
    }

    /** Whether its entries can be listed and opened one by one without extracting everything. */
    public boolean canBrowse() {
        return this == ZIP || isTar();
    }

    public boolean canExtract() {
        return canBrowse() || this == GZIP || this == BZIP2;
    }

    /**
     * The name a lone compressed file gets once decompressed: {@code notes.txt.gz} becomes
     * {@code notes.txt}, a name without the usual suffix gets {@code .out}.
     */
    @NonNull
    public static String decompressedName(@NonNull String archiveName) {
        String lower = archiveName.toLowerCase(Locale.ROOT);
        for (String suffix : new String[]{".gz", ".gzip", ".bz2", ".bzip2"}) {
            if (lower.endsWith(suffix) && lower.length() > suffix.length()) {
                return archiveName.substring(0, archiveName.length() - suffix.length());
            }
        }
        return archiveName + ".out";
    }

    /**
     * Whether a tar entry is a plain file or folder. The tar entry's own {@code isFile()} also says
     * yes for hard and symbolic links (any entry whose name lacks a trailing slash), and following
     * a link could read or write outside the archive's folder.
     */
    public static boolean isPlainTarEntry(@NonNull TarArchiveEntry entry) {
        if (entry.isSymbolicLink() || entry.isLink() || entry.isCharacterDevice()
                || entry.isBlockDevice() || entry.isFIFO()) {
            return false;
        }
        return entry.isDirectory() || entry.isFile();
    }

    @Nullable
    public static ArchiveFormat detect(@NonNull Path path) {
        if (path.isDirectory()) {
            return null;
        }
        byte[] head = new byte[HEADER_BYTES];
        int length;
        try (InputStream in = path.openInputStream()) {
            length = readFully(in, head);
        } catch (IOException | SecurityException e) {
            return null;
        }
        ArchiveFormat outer = detectOuter(head, length);
        if (outer != GZIP && outer != BZIP2) {
            return outer;
        }
        // A compressed stream: a tar inside makes it a tarball
        try (InputStream in = openCompressed(path.openInputStream(), outer)) {
            byte[] inner = new byte[HEADER_BYTES];
            int innerLength = readFully(in, inner);
            if (isTarHeader(inner, innerLength)) {
                return outer == GZIP ? TAR_GZ : TAR_BZ2;
            }
        } catch (IOException | SecurityException e) {
            return null;
        }
        return outer;
    }

    @Nullable
    static ArchiveFormat detectOuter(@NonNull byte[] head, int length) {
        if (length >= 4 && head[0] == 'P' && head[1] == 'K'
                && (head[2] == 3 || head[2] == 5 || head[2] == 7) && (head[3] == 4 || head[3] == 6 || head[3] == 8)) {
            return ZIP;
        }
        if (length >= 2 && (head[0] & 0xff) == 0x1f && (head[1] & 0xff) == 0x8b) {
            return GZIP;
        }
        if (length >= 3 && head[0] == 'B' && head[1] == 'Z' && head[2] == 'h') {
            return BZIP2;
        }
        if (length >= 6 && (head[0] & 0xff) == 0xfd && head[1] == '7' && head[2] == 'z' && head[3] == 'X'
                && head[4] == 'Z' && head[5] == 0) {
            return XZ;
        }
        if (length >= 6 && head[0] == '7' && head[1] == 'z' && (head[2] & 0xff) == 0xbc && (head[3] & 0xff) == 0xaf
                && head[4] == 0x27 && head[5] == 0x1c) {
            return SEVEN_Z;
        }
        if (length >= 6 && head[0] == 'R' && head[1] == 'a' && head[2] == 'r' && head[3] == '!'
                && head[4] == 0x1a && head[5] == 0x07) {
            return RAR;
        }
        if (isTarHeader(head, length)) {
            return TAR;
        }
        return null;
    }

    static boolean isTarHeader(@NonNull byte[] head, int length) {
        if (length < TAR_MAGIC_OFFSET + 5) {
            return false;
        }
        return head[TAR_MAGIC_OFFSET] == 'u' && head[TAR_MAGIC_OFFSET + 1] == 's'
                && head[TAR_MAGIC_OFFSET + 2] == 't' && head[TAR_MAGIC_OFFSET + 3] == 'a'
                && head[TAR_MAGIC_OFFSET + 4] == 'r';
    }

    /**
     * The archive's data with any outer compression taken off: the tar stream of a tarball, or the
     * single file inside a .gz or .bz2. The caller closes it.
     */
    @NonNull
    public InputStream openUncompressed(@NonNull Path path) throws IOException {
        InputStream in = path.openInputStream();
        try {
            switch (this) {
                case TAR:
                    return new BufferedInputStream(in);
                case TAR_GZ:
                case GZIP:
                    return openCompressed(in, GZIP);
                case TAR_BZ2:
                case BZIP2:
                    return openCompressed(in, BZIP2);
                default:
                    throw new IOException("No decoder for " + name());
            }
        } catch (IOException | RuntimeException e) {
            in.close();
            throw e;
        }
    }

    @NonNull
    private static InputStream openCompressed(@NonNull InputStream in, @NonNull ArchiveFormat compression)
            throws IOException {
        InputStream buffered = new BufferedInputStream(in);
        if (compression == GZIP) {
            return new GzipCompressorInputStream(buffered, true);
        }
        return new BZip2CompressorInputStream(buffered, true);
    }

    private static int readFully(@NonNull InputStream in, @NonNull byte[] buffer) throws IOException {
        int total = 0;
        while (total < buffer.length) {
            int read = in.read(buffer, total, buffer.length - total);
            if (read < 0) break;
            total += read;
        }
        return total;
    }
}
