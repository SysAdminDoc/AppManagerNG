// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.backup.adb;

import static io.github.muntashirakon.AppManager.backup.adb.BackupCategories.CAT_EXT;
import static io.github.muntashirakon.AppManager.backup.adb.BackupCategories.CAT_INT_CE;
import static io.github.muntashirakon.AppManager.backup.adb.BackupCategories.CAT_INT_DE;
import static io.github.muntashirakon.AppManager.backup.adb.BackupCategories.CAT_OBB;
import static io.github.muntashirakon.AppManager.backup.adb.BackupCategories.CAT_SRC;
import static io.github.muntashirakon.AppManager.backup.adb.BackupCategories.CAT_UNK;
import static io.github.muntashirakon.AppManager.utils.TarUtils.DEFAULT_SPLIT_SIZE;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.archivers.tar.TarArchiveEntry;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.archivers.tar.TarConstants;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.github.muntashirakon.AppManager.backup.BackupUtils;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.utils.ArchiveExtractionGuard;
import io.github.muntashirakon.AppManager.utils.ExUtils;
import io.github.muntashirakon.AppManager.utils.TarUtils;
import io.github.muntashirakon.io.IoUtils;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;
import io.github.muntashirakon.io.SplitOutputStream;

public class AndroidBackupExtractor implements AutoCloseable {
    public static final String TAG = AndroidBackupExtractor.class.getSimpleName();

    public static void toTar(@NonNull Path abSource, @NonNull Path tarDest, @Nullable char[] password)
            throws IOException {
        AndroidBackupHeader header = new AndroidBackupHeader(password);
        ArchiveExtractionGuard bombGuard = new ArchiveExtractionGuard(abSource.length());
        try (OutputStream os = tarDest.openOutputStream();
             InputStream realIs = header.read(abSource.openInputStream())) {
            bombGuard.onNewEntry();
            bombGuard.copy(realIs, os);
        } catch (Exception e) {
            ExUtils.rethrowAsIOException(e);
        }
    }

    /**
     * Verifies that an {@code .ab} file has a valid Android Backup header, is not truncated, and
     * (for unencrypted archives) contains at least one readable TAR entry belonging to
     * {@code expectedPackageName} (or any entry when {@code expectedPackageName} is {@code null}).
     */
    public static void verifyReadable(@NonNull Path abFile, @Nullable String expectedPackageName)
            throws IOException {
        String expectedPrefix = expectedPackageName != null
                ? Constants.APPS_PREFIX + expectedPackageName + Paths.PATH_SEPARATOR
                : null;
        AndroidBackupHeader header = new AndroidBackupHeader(null);
        try (InputStream rawIn = abFile.openInputStream()) {
            InputStream payload = header.openPayloadForVerification(rawIn);
            if (payload == null) {
                // Encrypted AES-256 archive: header and non-empty block-aligned payload verified.
                return;
            }
            byte[] buf = new byte[IoUtils.DEFAULT_BUFFER_SIZE];
            int matchingEntries = 0;
            final boolean[] sawZeroEof = {false};
            try (TarArchiveInputStream tis = new TarArchiveInputStream(payload) {
                @Override
                protected byte[] readRecord() throws IOException {
                    byte[] record = super.readRecord();
                    if (record != null && isEOFRecord(record)) {
                        sawZeroEof[0] = true;
                    }
                    return record;
                }
            }) {
                TarArchiveEntry entry;
                while ((entry = tis.getNextTarEntry()) != null) {
                    long entryRead = 0;
                    int n;
                    while ((n = tis.read(buf)) != -1) {
                        entryRead += n;
                    }
                    if (entryRead != entry.getSize()) {
                        throw new IOException("Truncated entry in ADB backup archive: " + entry.getName());
                    }
                    String normalized = Paths.normalize(entry.getName());
                    if (expectedPrefix == null) {
                        ++matchingEntries;
                    } else if (normalized != null && normalized.startsWith(expectedPrefix)) {
                        ++matchingEntries;
                    }
                }
                // Drain any trailing deflate/stream bytes so truncated zlib trailers fail here.
                while (payload.read(buf) != -1) {
                    // Drain
                }
            }
            if (!sawZeroEof[0]) {
                throw new IOException("Truncated ADB backup archive (missing TAR end-of-archive marker).");
            }
            if (matchingEntries == 0) {
                if (expectedPackageName != null) {
                    throw new IOException("ADB backup archive contains no entries for " + expectedPackageName + ".");
                }
                throw new IOException("ADB backup archive contains no entries.");
            }
        }
    }

    private final Path mWorkingDir;
    private final Map<Integer, List<TargetTarEntry>> mCategoryTargetEntriesMap = new HashMap<>();
    private final List<Path> mFilesToBeDeleted = new ArrayList<>();

    public AndroidBackupExtractor(@NonNull Path abFile, @NonNull Path temporaryDir, @NonNull String packageName) throws IOException {
        mWorkingDir = temporaryDir;
        String relativeDirInAb = Constants.APPS_PREFIX + packageName + Paths.PATH_SEPARATOR;
        String abFilename = Paths.trimPathExtension(abFile.getName());
        Path tarFile = temporaryDir.createNewFile(abFilename + ".tar", null);
        mFilesToBeDeleted.add(tarFile);
        Path dest = temporaryDir.createNewDirectory(abFilename);
        mFilesToBeDeleted.add(dest);
        toTar(abFile, tarFile, null);
        ArchiveExtractionGuard bombGuard = new ArchiveExtractionGuard(tarFile.length());
        try (InputStream fis = tarFile.openInputStream();
             TarArchiveInputStream tis = new TarArchiveInputStream(fis)) {
            String realDestPath = dest.getRealFilePath();
            int relDirSize = relativeDirInAb.length();
            TarArchiveEntry entry;
            while ((entry = tis.getNextTarEntry()) != null) {
                bombGuard.onNewEntry();
                String filename = Paths.normalize(entry.getName());
                // Early zip slip vulnerability check to avoid creating any files at all
                if (filename == null || filename.equals("..") || filename.startsWith("../")) {
                    throw new IOException("Zip slip vulnerability detected!" +
                            "\nExpected dest: " + new File(realDestPath, entry.getName()) +
                            "\nActual path: " + (filename != null ? new File(realDestPath, filename) : realDestPath));
                }
                if (!filename.startsWith(relativeDirInAb)) {
                    throw new IOException("Unsupported file in AB: " + filename);
                }
                // Remove apps/{packageName}/ part
                filename = filename.substring(relDirSize);
                if (filename.equals("..") || filename.startsWith("../")) {
                    throw new IOException("Zip slip vulnerability detected!" +
                            "\nExpected dest: " + new File(realDestPath, entry.getName()) +
                            "\nActual path: " + new File(realDestPath, filename));
                }
                if (entry.isSymbolicLink()) {
                    String linkName = entry.getLinkName();
                    if (!TarUtils.isSymlinkTargetContained(linkName, filename, realDestPath)) {
                        throw new IOException("Symlink traversal vulnerability detected!" +
                                "\nLink: " + new File(realDestPath, filename) +
                                "\nTarget: " + linkName);
                    }
                }
                // Validate existing parent path containment before creating any node so a
                // previously extracted symlink cannot redirect file creation outside dest.
                if (realDestPath != null) {
                    File destFile = new File(realDestPath);
                    File targetFile = new File(destFile, filename);
                    File ancestor = targetFile.getParentFile();
                    while (ancestor != null && !ancestor.exists()) {
                        ancestor = ancestor.getParentFile();
                    }
                    if (ancestor != null) {
                        String canonicalAncestor = ancestor.getCanonicalPath();
                        String canonicalDest = destFile.getCanonicalPath();
                        if (!TarUtils.isPathWithinRoot(canonicalAncestor, canonicalDest)) {
                            throw new IOException("Zip slip vulnerability detected!" +
                                    "\nExpected dest: " + targetFile +
                                    "\nActual path: " + canonicalAncestor);
                        }
                    }
                }
                Path file;
                if (entry.isDirectory()) {
                    file = dest.createDirectoriesIfRequired(filename);
                } else file = dest.createNewArbitraryFile(filename, null);
                // Check if the given entry is a link.
                if (entry.isSymbolicLink() && file.getFilePath() != null) {
                    String linkName = entry.getLinkName();
                    file.delete();
                    file.createNewSymbolicLink(linkName);
                } else {
                    // Zip slip vulnerability might still be present
                    String realFilePath = file.getRealFilePath();
                    if (realDestPath != null && realFilePath != null && !TarUtils.isPathWithinRoot(realFilePath, realDestPath)) {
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

                // Categorize and build TarArchiveEntry
                int category = getCategory(filename);
                if (category == CAT_UNK && filename.equals(Constants.BACKUP_MANIFEST_FILENAME)) {
                    // Ignore manifest file
                    continue;
                }
                TarArchiveEntry targetEntry = getTargetArchiveEntry(entry, filename);
                List<TargetTarEntry> targetTarEntries = mCategoryTargetEntriesMap.get(category);
                if (targetTarEntries == null) {
                    targetTarEntries = new ArrayList<>();
                    mCategoryTargetEntriesMap.put(category, targetTarEntries);
                }
                targetTarEntries.add(new TargetTarEntry(file, filename, category, targetEntry));
            }
        }
        // Validate UNK entries
        if (mCategoryTargetEntriesMap.get(CAT_UNK) != null) {
            Log.w(TAG, "Unknown entries: " + mCategoryTargetEntriesMap.get(CAT_UNK));
            throw new IOException("Unknown/unsupported entries detected.");
        }
    }

    @Override
    public void close() {
        for (Path file : mFilesToBeDeleted) {
            file.delete();
        }
    }

    @Nullable
    public Path[] getSourceFiles(@NonNull String extension, @TarUtils.TarType String tarType)
            throws IOException {
        return getFiles(CAT_SRC, 0, extension, tarType);
    }

    @Nullable
    public Path[] getInternalCeDataFiles(int dataIndex, @NonNull String extension,
                                         @TarUtils.TarType String tarType) throws IOException {
        return getFiles(CAT_INT_CE, dataIndex, extension, tarType);
    }

    @Nullable
    public Path[] getInternalDeDataFiles(int dataIndex, @NonNull String extension,
                                         @TarUtils.TarType String tarType) throws IOException {
        return getFiles(CAT_INT_DE, dataIndex, extension, tarType);
    }

    @Nullable
    public Path[] getExternalDataFiles(int dataIndex, @NonNull String extension,
                                       @TarUtils.TarType String tarType) throws IOException {
        return getFiles(CAT_EXT, dataIndex, extension, tarType);
    }

    @Nullable
    public Path[] getObbFiles(int dataIndex, @NonNull String extension,
                              @TarUtils.TarType String tarType) throws IOException {
        return getFiles(CAT_OBB, dataIndex, extension, tarType);
    }

    @Nullable
    public Path[] getFiles(int category,
                           int dataIndex,
                           @NonNull String extension,
                           @TarUtils.TarType String tarType) throws IOException {
        if (category >= CAT_UNK) {
            throw new IllegalArgumentException("Invalid category: " + category);
        }
        List<TargetTarEntry> targetTarEntries = mCategoryTargetEntriesMap.get(category);
        if (targetTarEntries == null) {
            return null;
        }
        String filePrefix = category == CAT_SRC ? BackupUtils.getSourceFilePrefix(extension) :
                BackupUtils.getDataFilePrefix(dataIndex, extension);
        try (SplitOutputStream sos = new SplitOutputStream(mWorkingDir, filePrefix, DEFAULT_SPLIT_SIZE);
             BufferedOutputStream bos = new BufferedOutputStream(sos);
             OutputStream os = TarUtils.createCompressedStream(bos, tarType)) {
            try (TarArchiveOutputStream tos = new TarArchiveOutputStream(os)) {
                tos.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
                tos.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX);
                for (TargetTarEntry entry : targetTarEntries) {
                    if (entry.targetEntry.isSymbolicLink()) {
                        // Add the link as is
                        tos.putArchiveEntry(entry.targetEntry);
                    } else {
                        tos.putArchiveEntry(entry.targetEntry);
                        if (!entry.targetEntry.isDirectory()) {
                            try (InputStream is = entry.sourceFile.openInputStream()) {
                                IoUtils.copy(is, tos);
                            }
                        }
                    }
                    tos.closeArchiveEntry();
                }
                tos.finish();
            } finally {
                os.close();
            }
            return Paths.getSortedPaths(sos.getFiles().toArray(new Path[0]));
        }
    }

    private int getCategory(@NonNull String filename) {
        String firstPart = filename.split(Paths.PATH_SEPARATOR, 2)[0];
        switch (firstPart) {
            case Constants.APK_TREE_TOKEN:
                return CAT_SRC;
            case Constants.OBB_TREE_TOKEN:
                return CAT_OBB;
            case Constants.MANAGED_EXTERNAL_TREE_TOKEN:
                return CAT_EXT;
            case Constants.ROOT_TREE_TOKEN:
            case Constants.FILES_TREE_TOKEN:
            case Constants.NO_BACKUP_TREE_TOKEN:
            case Constants.DATABASE_TREE_TOKEN:
            case Constants.SHAREDPREFS_TREE_TOKEN:
            case Constants.CACHE_TREE_TOKEN:
                return CAT_INT_CE;
            case Constants.DEVICE_ROOT_TREE_TOKEN:
            case Constants.DEVICE_FILES_TREE_TOKEN:
            case Constants.DEVICE_NO_BACKUP_TREE_TOKEN:
            case Constants.DEVICE_DATABASE_TREE_TOKEN:
            case Constants.DEVICE_SHAREDPREFS_TREE_TOKEN:
            case Constants.DEVICE_CACHE_TREE_TOKEN:
                return CAT_INT_DE;
            default:
                return CAT_UNK;
        }
    }

    @NonNull
    private TarArchiveEntry getTargetArchiveEntry(@NonNull TarArchiveEntry src, @NonNull String filename)
            throws IOException {
        String realFilename = getRealFilename(filename);
        if (src.isSymbolicLink()) {
            TarArchiveEntry dst = new TarArchiveEntry(realFilename, TarConstants.LF_SYMLINK);
            dst.setLinkName(src.getLinkName());
            return dst;
        }
        // Regular file/folder
        byte flag = src.isDirectory() ? TarConstants.LF_DIR : TarConstants.LF_NORMAL;
        TarArchiveEntry dst = new TarArchiveEntry(realFilename, flag);
        dst.setSize(src.getSize());
        dst.setMode(src.getMode());
        dst.setModTime(src.getModTime());
        dst.setUserId(src.getUserId());
        dst.setGroupId(src.getGroupId());
        dst.setUserName(src.getUserName());
        dst.setGroupName(src.getGroupName());
        return dst;
    }

    @NonNull
    private String getRealFilename(@NonNull String filename) throws IOException {
        String[] parts = filename.split(Paths.PATH_SEPARATOR, 2);
        if (parts.length != 2 || parts[0].isEmpty() || parts[1].isEmpty()) {
            throw new IOException("Malformed file in AB: " + filename);
        }
        String firstPart = parts[0];
        String secondPart = parts[1];
        switch (firstPart) {
            case Constants.FILES_TREE_TOKEN:
            case Constants.DEVICE_FILES_TREE_TOKEN:
                return "files/" + secondPart;
            case Constants.NO_BACKUP_TREE_TOKEN:
            case Constants.DEVICE_NO_BACKUP_TREE_TOKEN:
                return "no_backup/" + secondPart;
            case Constants.DATABASE_TREE_TOKEN:
            case Constants.DEVICE_DATABASE_TREE_TOKEN:
                return "databases/" + secondPart;
            case Constants.SHAREDPREFS_TREE_TOKEN:
            case Constants.DEVICE_SHAREDPREFS_TREE_TOKEN:
                return "shared_prefs/" + secondPart;
            case Constants.CACHE_TREE_TOKEN:
            case Constants.DEVICE_CACHE_TREE_TOKEN:
                return "caches/" + secondPart;
            default:
                return secondPart;
        }
    }

    private static class TargetTarEntry {
        @NonNull
        public final Path sourceFile;
        @NonNull
        public final String sourceFilename;
        public final int category;
        @NonNull
        public final TarArchiveEntry targetEntry;

        private TargetTarEntry(@NonNull Path sourceFile, @NonNull String sourceFilename,
                               int category, @NonNull TarArchiveEntry targetEntry) {
            this.sourceFile = sourceFile;
            this.sourceFilename = sourceFilename;
            this.category = category;
            this.targetEntry = targetEntry;
        }

        @NonNull
        @Override
        public String toString() {
            return sourceFilename;
        }
    }
}
