// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.utils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringDef;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.github.luben.zstd.ZstdInputStream;
import com.github.luben.zstd.ZstdOutputStream;

import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.archivers.tar.TarArchiveEntry;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.archivers.tar.TarConstants;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream;
import org.jetbrains.annotations.Contract;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.List;
import java.util.regex.Pattern;

import io.github.muntashirakon.io.IoUtils;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;
import io.github.muntashirakon.io.SplitInputStream;
import io.github.muntashirakon.io.SplitOutputStream;

public final class TarUtils {
    public static final long DEFAULT_SPLIT_SIZE = 1024 * 1024 * 1024;

    @StringDef(value = {
            TAR_GZIP,
            TAR_BZIP2,
            TAR_ZSTD,
    })
    @Retention(RetentionPolicy.SOURCE)
    public @interface TarType {
    }

    public static final String TAR_GZIP = "z";
    public static final String TAR_BZIP2 = "j";
    public static final String TAR_ZSTD = "s";

    /**
     * Create a tar file using the given compression method and split it into multiple files based
     * on the supplied split size.
     *
     * @param type           Compression type
     * @param source         Source directory/file
     * @param dest           Destination directory
     * @param destFilePrefix filename as a prefix (.0, .1, etc. are added at the end)
     * @param filters        A list of mutually exclusive regex filters
     * @param splitSize      Size of the split, {@link #DEFAULT_SPLIT_SIZE} will be used if null is supplied
     * @param exclude        A list of mutually exclusive regex patterns to be excluded
     * @param followLinks    Whether to follow the links
     * @return List of added files
     */
    @WorkerThread
    @NonNull
    public static List<Path> create(@NonNull @TarType String type, @NonNull Path source, @NonNull Path dest,
                                    @NonNull String destFilePrefix, @Nullable String[] filters,
                                    @Nullable Long splitSize, @Nullable String[] exclude, boolean followLinks)
            throws IOException {
        return create(type, source, dest, destFilePrefix, filters, splitSize, exclude, followLinks, false);
    }

    @WorkerThread
    @NonNull
    public static List<Path> createDurable(@NonNull @TarType String type, @NonNull Path source, @NonNull Path dest,
                                           @NonNull String destFilePrefix, @Nullable String[] filters,
                                           @Nullable Long splitSize, @Nullable String[] exclude, boolean followLinks)
            throws IOException {
        return create(type, source, dest, destFilePrefix, filters, splitSize, exclude, followLinks, true);
    }

    @WorkerThread
    @NonNull
    private static List<Path> create(@NonNull @TarType String type, @NonNull Path source, @NonNull Path dest,
                                     @NonNull String destFilePrefix, @Nullable String[] filters,
                                     @Nullable Long splitSize, @Nullable String[] exclude, boolean followLinks,
                                     boolean durableWrites)
            throws IOException {
        try (SplitOutputStream sos = new SplitOutputStream(dest, destFilePrefix,
                splitSize == null ? DEFAULT_SPLIT_SIZE : splitSize, durableWrites);
             BufferedOutputStream bos = new BufferedOutputStream(sos);
             OutputStream os = createCompressedStream(bos, type)) {
            try (TarArchiveOutputStream tos = new TarArchiveOutputStream(os)) {
                tos.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
                tos.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX);
                Path basePath = source.isDirectory() ? source : source.getParent();
                if (basePath == null) {
                    basePath = Paths.get("/");
                }
                List<Path> files = Paths.getAll(basePath, source, filters, exclude, followLinks);
                for (Path file : files) {
                    String relativePath = Paths.relativePath(file, basePath);
                    if (relativePath.isEmpty() || relativePath.equals("/")) continue;
                    // For links, check if followLinks is enabled
                    if (!followLinks && file.isSymbolicLink()) {
                        // A path can be symbolic link only if it's a file
                        // Add the link as is
                        TarArchiveEntry tarEntry = new TarArchiveEntry(relativePath, TarConstants.LF_SYMLINK);
                        tarEntry.setLinkName(file.getRealFilePath());
                        tos.putArchiveEntry(tarEntry);
                    } else {
                        TarArchiveEntry tarEntry = new TarArchiveEntry(file, relativePath);
                        tos.putArchiveEntry(tarEntry);
                        if (!file.isDirectory()) {
                            try (InputStream is = file.openInputStream()) {
                                IoUtils.copy(is, tos);
                            }
                        }
                    }
                    tos.closeArchiveEntry();
                }
                tos.finish();
            }
            // os is closed by tos and again as a resource above, which keeps the first error and adds the rest
            // as suppressed. A finally that closed it once more replaced that error with its own.
            return sos.getFiles();
        }
    }

    /**
     * Create a tar file using the given compression method and split it into multiple files based
     * on the supplied split size.
     *
     * @param type       Compression type
     * @param sources    Source files, sorted properly if there are multiple files.
     * @param dest       Destination directory
     * @param filters    A list of mutually exclusive regex filters
     * @param exclusions A list of mutually exclusive regex patterns to be excluded
     */
    @WorkerThread
    public static void extract(@NonNull @TarType String type, @NonNull Path[] sources, @NonNull Path dest,
                               @Nullable String[] filters, @Nullable String[] exclusions,
                               @Nullable String realDataAppPath)
            throws IOException {
        // Convert filters into patterns to reduce overheads
        Pattern[] filterPatterns;
        if (filters != null) {
            filterPatterns = new Pattern[filters.length];
            for (int i = 0; i < filters.length; ++i) {
                filterPatterns[i] = Pattern.compile(filters[i]);
            }
        } else filterPatterns = null;
        Pattern[] exclusionPatterns;
        if (exclusions != null) {
            exclusionPatterns = new Pattern[exclusions.length];
            for (int i = 0; i < exclusions.length; ++i) {
                exclusionPatterns[i] = Pattern.compile(exclusions[i]);
            }
        } else exclusionPatterns = null;
        // Guard against decompression bombs: a tampered/shared backup could decompress
        // to a disk-filling size or contain a pathological number of entries.
        long compressedSize = 0;
        for (Path source : sources) {
            compressedSize += source.length();
        }
        ArchiveExtractionGuard bombGuard = new ArchiveExtractionGuard(compressedSize);
        // Run extraction
        try (SplitInputStream sis = new SplitInputStream(sources);
             BufferedInputStream bis = new BufferedInputStream(sis);
             InputStream is = createDecompressedStream(bis, type)) {
            try (TarArchiveInputStream tis = new TarArchiveInputStream(is)) {
                String realDestPath = dest.getRealFilePath();
                TarArchiveEntry entry;
                while ((entry = tis.getNextEntry()) != null) {
                    bombGuard.onNewEntry();
                    String filename = Paths.normalize(entry.getName());
                    // Early zip slip vulnerability check to avoid creating any files at all
                    if (filename == null || filename.equals("..") || filename.startsWith("../")) {
                        throw new IOException("Zip slip vulnerability detected!" +
                                "\nExpected dest: " + new File(realDestPath, entry.getName()) +
                                "\nActual path: " + (filename != null ? new File(realDestPath, filename) : realDestPath));
                    }
                    if (entry.isSymbolicLink()) {
                        // Validate the link target before anything is created: a rejected entry
                        // must not leave a stray node behind in the extraction root.
                        String candidateLink = entry.getLinkName();
                        boolean dataAppCandidate = candidateLink.startsWith("/data/app/");
                        if (dataAppCandidate) {
                            candidateLink = getAbsolutePathToDataApp(candidateLink, realDataAppPath);
                        }
                        boolean allowed = dataAppCandidate
                                ? isDataAppSymlinkContained(candidateLink, realDataAppPath)
                                : isSymlinkTargetContained(candidateLink, filename, realDestPath);
                        if (!allowed) {
                            throw new IOException("Symlink traversal vulnerability detected!"
                                    + "\nLink: " + new File(realDestPath, filename)
                                    + "\nTarget: " + candidateLink);
                        }
                    }
                    Path file;
                    if (entry.isDirectory()) {
                        file = dest.createDirectoriesIfRequired(filename);
                    } else file = dest.createNewArbitraryFile(filename, null);
                    if (!entry.isDirectory() && (!Paths.isUnderFilter(file, dest, filterPatterns)
                            || Paths.willExclude(file, dest, exclusionPatterns))) {
                        // Unlike create, there's no efficient way to detect if a directory contains any filters.
                        // Therefore, directory can't be filtered during extraction
                        file.delete();
                        continue;
                    }
                    // Check if the given entry is a link.
                    if (entry.isSymbolicLink() && file.getFilePath() != null) {
                        if ((!Paths.isUnderFilter(file, dest, filterPatterns) || Paths.willExclude(file, dest, exclusionPatterns))) {
                            // Do not create this link even if it is a directory
                            continue;
                        }
                        String linkName = entry.getLinkName();
                        // There's no need to check if the linkName exists as it may be extracted
                        // after the link has been created
                        // Special check for /data/app
                        boolean dataAppLink = linkName.startsWith("/data/app/");
                        if (dataAppLink) {
                            linkName = getAbsolutePathToDataApp(linkName, realDataAppPath);
                        }
                        // Validate the symlink TARGET, not just the link node location.
                        // The regular-file branch below already rejects a link whose
                        // *name* escapes dest, but the target was created verbatim — so a
                        // tampered/shared backup restored as root/ADB could plant a
                        // symlink pointing into another app's sandbox (e.g.
                        // /data/data/com.bank/...), a sandbox-escape / redirection
                        // primitive. Reject any target resolving outside the extraction
                        // root, except the whitelisted real /data/app path.
                        boolean allowed = dataAppLink
                                ? isDataAppSymlinkContained(linkName, realDataAppPath)
                                : isSymlinkTargetContained(linkName, filename, realDestPath);
                        if (!allowed) {
                            throw new IOException("Symlink traversal vulnerability detected!" +
                                    "\nLink: " + file + "\nTarget: " + linkName);
                        }
                        file.delete();
                        if (!file.createNewSymbolicLink(linkName)) {
                            throw new IOException("Couldn't create symbolic link " + file + " pointing to " + linkName);
                        }
                        continue;  // links do not need permission fixes
                    } else {
                        // Zip slip vulnerability might still be present
                        String realFilePath = file.getRealFilePath();
                        if (realDestPath != null && realFilePath != null && !isPathWithinRoot(realFilePath, realDestPath)) {
                            throw new IOException("Zip slip vulnerability detected!" +
                                    "\nExpected dest: " + new File(realDestPath, entry.getName()) +
                                    "\nActual path: " + realFilePath);
                        }
                        if (!entry.isDirectory()) {
                            try (OutputStream os = file.openOutputStream()) {
                                bombGuard.copy(tis, os);
                            }
                        }
                    }
                    // Fix permissions
                    TarArchiveEntry finalEntry = entry;
                    ExUtils.exceptionAsIgnored(() -> Paths.setPermissions(file, finalEntry.getMode(),
                            finalEntry.getUserId(), finalEntry.getGroupId()));
                    // Restore timestamp
                    long modificationTime = entry.getModTime().getTime();
                    if (modificationTime > 0) { // Backward-compatibility
                        file.setLastModified(entry.getModTime().getTime());
                    }
                }
            } finally {
                is.close();
            }
        }
    }

    /**
     * Read every entry in a split tar archive without writing it anywhere. This is used by backup
     * verification to catch self-consistent but unrestorable archives, for example files truncated
     * before their checksum was recorded.
     */
    @WorkerThread
    public static void testReadable(@NonNull @TarType String type, @NonNull Path[] sources) throws IOException {
        byte[] buffer = new byte[IoUtils.DEFAULT_BUFFER_SIZE];
        try (SplitInputStream sis = new SplitInputStream(sources);
             BufferedInputStream bis = new BufferedInputStream(sis);
             InputStream is = createDecompressedStream(bis, type)) {
            try (TarArchiveInputStream tis = new TarArchiveInputStream(is)) {
                TarArchiveEntry entry;
                while ((entry = tis.getNextEntry()) != null) {
                    if (entry.isDirectory()) {
                        continue;
                    }
                    // Drain the entry body so truncation and decompressor errors surface here.
                    //noinspection StatementWithEmptyBody
                    while (tis.read(buffer) != -1) {
                    }
                }
            } finally {
                is.close();
            }
        }
    }

    @Contract("_, _ -> new")
    @NonNull
    public static InputStream createDecompressedStream(@NonNull InputStream compressedStream,
                                                        @NonNull @TarType String tarType)
            throws IOException {
        switch (tarType) {
            case TAR_GZIP:
                return new GzipCompressorInputStream(compressedStream, true);
            case TAR_BZIP2:
                return new BZip2CompressorInputStream(compressedStream, true);
            case TAR_ZSTD:
                try {
                    return new ZstdInputStream(compressedStream);
                } catch (LinkageError e) {
                    throw new IOException("Zstandard native library failed to load", e);
                }
            default:
                throw new IllegalArgumentException("Invalid compression type: " + tarType);
        }
    }

    @Contract("_, _ -> new")
    @NonNull
    public static OutputStream createCompressedStream(@NonNull OutputStream regularStream,
                                                       @NonNull @TarType String tarType)
            throws IOException {
        switch (tarType) {
            case TAR_GZIP:
                return new GzipCompressorOutputStream(regularStream);
            case TAR_BZIP2:
                return new BZip2CompressorOutputStream(regularStream);
            case TAR_ZSTD:
                try {
                    return new ZstdOutputStream(regularStream);
                } catch (LinkageError e) {
                    throw new IOException("Zstandard native library failed to load", e);
                }
            default:
                throw new IllegalArgumentException("Invalid compression type: " + tarType);
        }
    }

    /**
     * Whether a tar symlink entry's target stays within the extraction root.
     * Absolute targets must canonicalise under {@code realDestPath}; relative
     * targets are resolved against the link node's parent directory and must not
     * escape via {@code ..}. The {@code /data/app} shared-library case is handled
     * (and whitelisted) by the caller before this check.
     */
    public static boolean isSymlinkTargetContained(@NonNull String linkName,
                                                   @NonNull String entryName,
                                                   @Nullable String realDestPath) {
        if (linkName.isEmpty()) {
            return false;
        }
        if (linkName.startsWith(Paths.PATH_SEPARATOR)) {
            // Absolute target: must resolve under the destination root.
            if (realDestPath == null) {
                return false;
            }
            String normalized = Paths.normalize(linkName);
            if (normalized == null) {
                return false;
            }
            return normalized.equals(realDestPath)
                    || normalized.startsWith(realDestPath + Paths.PATH_SEPARATOR);
        }
        // Relative target: resolve against the link node's parent directory and
        // require the result not to climb above the (relative) extraction root.
        String parent = new File(entryName).getParent();
        String combined = (parent != null ? parent + Paths.PATH_SEPARATOR : "") + linkName;
        String normalized = Paths.normalize(combined);
        return normalized != null && !normalized.equals("..") && !normalized.startsWith("../");
    }

    /**
     * Checks whether {@code candidatePath} equals {@code rootPath} or resides strictly beneath it
     * (with a path separator boundary so sibling prefixes like {@code /dest_evil} are rejected).
     */
    public static boolean isPathWithinRoot(@NonNull String candidatePath, @NonNull String rootPath) {
        String normalizedCandidate = candidatePath.replace('\\', '/');
        String normalizedRoot = rootPath.replace('\\', '/');
        if (normalizedRoot.endsWith("/") && normalizedRoot.length() > 1) {
            normalizedRoot = normalizedRoot.substring(0, normalizedRoot.length() - 1);
        }
        return normalizedCandidate.equals(normalizedRoot)
                || normalizedCandidate.startsWith(normalizedRoot + "/");
    }

    /**
     * Verifies that a rewritten {@code /data/app/} symlink target resolves strictly inside
     * {@code realDataAppPath} with no {@code ..} escape segments.
     */
    @VisibleForTesting
    static boolean isDataAppSymlinkContained(@NonNull String resolvedLink, @Nullable String realDataAppPath) {
        if (realDataAppPath == null || resolvedLink.isEmpty() || !resolvedLink.startsWith(Paths.PATH_SEPARATOR)) {
            return false;
        }
        String normalizedLink = Paths.normalize(resolvedLink);
        String normalizedRoot = Paths.normalize(realDataAppPath);
        if (normalizedLink == null || normalizedRoot == null) {
            return false;
        }
        return isPathWithinRoot(normalizedLink, normalizedRoot);
    }

    @VisibleForTesting
    @NonNull
    static String getAbsolutePathToDataApp(@NonNull String brokenPath, @Nullable String realPath) {
        brokenPath = brokenPath.endsWith(Paths.PATH_SEPARATOR) ? brokenPath.substring(0, brokenPath.length() - 1) : brokenPath;
        if (realPath == null) return brokenPath;
        if ("/data/app".equals(brokenPath)) {
            return brokenPath;
        }
        String[] brokenPathParts = brokenPath.split(Paths.PATH_SEPARATOR);
        // The initial number of separators is 4, and the rests could be either part of the app path or
        // point to lib, oat or apk files
        // Index 4-1 = 3 is always a link to app
        if (brokenPathParts.length <= 4) {
            return realPath;
        }
        if ("lib".equals(brokenPathParts[4]) || "oat".equals(brokenPathParts[4]) || brokenPathParts[4].endsWith(".apk")) {
            StringBuilder sb = new StringBuilder(realPath);
            for (int i = 4; i < brokenPathParts.length; ++i) {
                sb.append(Paths.PATH_SEPARATOR).append(brokenPathParts[i]);
            }
            return sb.toString();
        }
        // Index 5-1 = 4 is also a part of the app
        if (brokenPathParts.length == 5) {
            return realPath;
        }
        // Index 6-1 = 5 and later are currently not a part of the app
        StringBuilder sb = new StringBuilder(realPath);
        for (int i = 5; i < brokenPathParts.length; ++i) {
            sb.append(Paths.PATH_SEPARATOR).append(brokenPathParts[i]);
        }
        return sb.toString();
    }
}
