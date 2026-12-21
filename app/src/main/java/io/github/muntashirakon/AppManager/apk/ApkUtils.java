// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk;

import static io.github.muntashirakon.AppManager.compat.PackageManagerCompat.MATCH_UNINSTALLED_PACKAGES;

import android.annotation.UserIdInt;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.RemoteException;
import android.os.UserHandleHidden;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;
import androidx.core.content.pm.PackageInfoCompat;

import com.android.apksig.apk.ApkFormatException;
import com.android.apksig.internal.zip.CentralDirectoryRecord;
import com.android.apksig.internal.zip.LocalFileRecord;
import com.android.apksig.internal.zip.ZipUtils;
import com.android.apksig.util.DataSource;
import com.android.apksig.util.DataSources;
import com.android.apksig.zip.ZipFormatException;
import com.reandroid.arsc.chunk.xml.ResXmlAttribute;
import com.reandroid.arsc.chunk.xml.ResXmlDocument;
import com.reandroid.arsc.chunk.xml.ResXmlElement;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

import io.github.muntashirakon.AppManager.StaticDataset;
import io.github.muntashirakon.AppManager.apk.installer.FileNameChecksum;
import io.github.muntashirakon.AppManager.apk.installer.InstallDependencyChecker;
import io.github.muntashirakon.AppManager.apk.parser.AndroidBinXmlDecoder;
import io.github.muntashirakon.AppManager.apk.splitapk.SplitApkExporter;
import io.github.muntashirakon.AppManager.backup.BackupItems;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.misc.OsEnvironment;
import io.github.muntashirakon.AppManager.utils.AppPref;
import io.github.muntashirakon.AppManager.utils.ContextUtils;
import io.github.muntashirakon.AppManager.utils.DateUtils;
import io.github.muntashirakon.AppManager.utils.ExportFilenameUtils;
import io.github.muntashirakon.AppManager.utils.FileUtils;
import io.github.muntashirakon.io.IoUtils;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;

public final class ApkUtils {
    public static final String TAG = ApkUtils.class.getSimpleName();

    public static final String EXT_APK = ".apk";
    public static final String EXT_APKS = ".apks";

    private static final Object sLock = new Object();
    private static final String MANIFEST_FILE = "AndroidManifest.xml";
    @VisibleForTesting
    static final int MAX_APK_STREAM_ENTRIES = 50_000;
    @VisibleForTesting
    static final int MAX_MANIFEST_SIZE_BYTES = 16 * 1024 * 1024;

    /**
     * The native code ABIs of the saved APKs, or "universal" (#44).
     */
    public static final String TOKEN_ABI = "%abi%";
    /**
     * The first 8 hex characters of the SHA-256 of the saved file (#44).
     */
    public static final String TOKEN_SHA256_SHORT = "%sha256_short%";

    // An APK with code for all four runs on any device, as one with none does
    private static final List<String> COMMON_ABIS = Arrays.asList("arm64-v8a", "armeabi-v7a", "x86", "x86_64");
    // The order ABIs appear in a name: 64-bit before 32-bit, ARM before x86
    private static final List<String> ABI_ORDER = Arrays.asList("arm64-v8a", "armeabi-v7a", "armeabi", "x86_64",
            "x86");

    @WorkerThread
    @NonNull
    public static Path getSharableApkFile(@NonNull Context ctx, @NonNull PackageInfo packageInfo) throws IOException {
        synchronized (sLock) {
            ApplicationInfo info = packageInfo.applicationInfo;
            boolean bundle = isSplitApk(info) || hasObbFiles(info.packageName, UserHandleHidden.getUserId(info.uid));
            Path cacheDir = Paths.get(FileUtils.getBestExternalPathWithRoot(
                    ContextUtils.getContext().getExternalCacheDirs()));
            return saveApk(ctx, packageInfo, cacheDir, bundle).path;
        }
    }

    /**
     * Backup the given apk (both root and no-root). This is similar to apk sharing feature except
     * that these are saved at /sdcard/AppManager/apks
     */
    @WorkerThread
    @NonNull
    public static SaveResult backupApk(@NonNull Context ctx, @NonNull String packageName, @UserIdInt int userId)
            throws IOException, PackageManager.NameNotFoundException, RemoteException {
        Path backupPath = BackupItems.getApkBackupDirectory();
        // Fetch package info
        PackageInfo packageInfo = PackageManagerCompat.getPackageInfo(packageName,
                MATCH_UNINSTALLED_PACKAGES | PackageManager.GET_SHARED_LIBRARY_FILES
                        | PackageManagerCompat.MATCH_STATIC_SHARED_AND_SDK_LIBRARIES, userId);
        boolean bundle = isSplitApk(packageInfo.applicationInfo) || hasObbFiles(packageName, userId);
        return saveApk(ctx, packageInfo, backupPath, bundle);
    }

    /**
     * Result of saving an APK or .apks bundle to a directory.
     */
    public static final class SaveResult {
        @NonNull
        public final Path path;
        /** {@code true} when an existing file with the same SHA-256 was kept instead of writing a duplicate. */
        public final boolean alreadySaved;

        SaveResult(@NonNull Path path, boolean alreadySaved) {
            this.path = path;
            this.alreadySaved = alreadySaved;
        }
    }

    /**
     * Saves the app's APK, or an .apks bundle of its split APKs and OBB files, in {@code dir} under
     * the name format from the settings.
     */
    @WorkerThread
    @NonNull
    private static SaveResult saveApk(@NonNull Context context, @NonNull PackageInfo packageInfo, @NonNull Path dir,
                                      boolean bundle) throws IOException {
        ApplicationInfo info = packageInfo.applicationInfo;
        String format = AppPref.getString(AppPref.PrefKey.PREF_SAVED_APK_FORMAT_STR);
        Integer minSdk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N ? info.minSdkVersion : null;
        String label = info.loadLabel(context.getPackageManager()).toString();
        String datetime = DateUtils.formatDateTime(context, System.currentTimeMillis());
        // Reading every APK's entries costs time, so only when the name needs it
        String abi = format.contains(TOKEN_ABI) ? abiTokenOf(info) : null;
        ApkNamer namer = sha256Short -> apkBaseName(format, label, packageInfo.packageName,
                packageInfo.versionName, PackageInfoCompat.getLongVersionCode(packageInfo), info.targetSdkVersion,
                minSdk, datetime, abi, sha256Short);
        Path plainSource = bundle ? null : Paths.get(info.publicSourceDir);
        String precomputedSha256 = null;
        if (plainSource != null) {
            try (InputStream in = plainSource.openInputStream()) {
                precomputedSha256 = FileNameChecksum.sha256Hex(in);
            }
        }
        return saveNamedResult(dir, format, namer, bundle ? EXT_APKS : EXT_APK, precomputedSha256, out -> {
            if (bundle) {
                SplitApkExporter.saveApks(packageInfo, out);
            } else {
                IoUtils.copy(plainSource, out);
            }
        });
    }

    /**
     * The name, without its extension, of a saved or shared APK: the format from the settings filled
     * in, with only what a file name can't hold taken out, so a Cyrillic or Chinese label stays as it
     * is (#44). Every APK export is named here: Save APK from the main list or App Info, Share APK and
     * Local Sync's Save to Downloads.
     *
     * @param abi         the {@link #TOKEN_ABI} value, {@code null} when the format doesn't use it
     * @param sha256Short the {@link #TOKEN_SHA256_SHORT} value, {@code null} when the format doesn't use it
     */
    @NonNull
    public static String apkBaseName(@NonNull String format,
                                     @NonNull String label,
                                     @NonNull String packageName,
                                     @Nullable String version,
                                     long versionCode,
                                     int targetSdk,
                                     @Nullable Integer minSdk,
                                     @NonNull String datetime,
                                     @Nullable String abi,
                                     @Nullable String sha256Short) {
        return ExportFilenameUtils.sanitizeUnicodeBaseName(formatApkFilename(format, label, packageName, version,
                versionCode, targetSdk, minSdk, datetime, abi, sha256Short), EXT_APKS, packageName);
    }

    @WorkerThread
    @NonNull
    private static String abiTokenOf(@NonNull ApplicationInfo info) {
        List<File> apks = new ArrayList<>();
        apks.add(new File(info.sourceDir));
        if (info.splitSourceDirs != null) {
            for (String split : info.splitSourceDirs) {
                apks.add(new File(split));
            }
        }
        return abiTokenOf(apks, info.packageName);
    }

    /**
     * The {@link #TOKEN_ABI} value for these APKs (base and splits), or "unknown" when they can't be read.
     */
    @WorkerThread
    @NonNull
    public static String abiTokenOf(@NonNull List<File> apks, @NonNull String packageName) {
        try {
            return abiToken(nativeAbisOf(apks));
        } catch (IOException e) {
            Log.w(TAG, "Could not read the native code of %s", e, packageName);
            return "unknown";
        }
    }

    interface ApkNamer {
        /**
         * @param sha256Short the checksum for {@link #TOKEN_SHA256_SHORT}, {@code null} when the
         *                    format doesn't use it
         * @return the file name without its extension
         */
        @NonNull
        String nameFor(@Nullable String sha256Short);
    }

    interface ApkWriter {
        void writeTo(@NonNull Path out) throws IOException;
    }

    private static final int MAX_NUMBERED_COPIES = 10_000;

    /**
     * Writes a file in {@code dir} and names it. An existing file under the target name is never
     * overwritten: if its SHA-256 matches the new file, the existing file is kept and nothing new
     * is written; otherwise a numbered copy ({@code name (2).apk}, etc.) is written alongside it.
     */
    @WorkerThread
    @NonNull
    @VisibleForTesting
    static Path saveNamed(@NonNull Path dir, @NonNull String format, @NonNull ApkNamer namer, @NonNull String ext,
                          @NonNull ApkWriter writer) throws IOException {
        return saveNamedResult(dir, format, namer, ext, null, writer).path;
    }

    @WorkerThread
    @NonNull
    @VisibleForTesting
    static SaveResult saveNamedResult(@NonNull Path dir, @NonNull String format, @NonNull ApkNamer namer,
                                      @NonNull String ext, @Nullable String precomputedSha256,
                                      @NonNull ApkWriter writer) throws IOException {
        boolean usesChecksum = format.contains(TOKEN_SHA256_SHORT);
        if (!usesChecksum) {
            String baseName = namer.nameFor(null);
            String primaryName = baseName + ext;
            Path existing = dir.findFileOrNull(primaryName);
            if (existing == null) {
                return new SaveResult(writeDirect(dir, primaryName, writer), false);
            }
            if (precomputedSha256 != null) {
                return resolveWithKnownHash(dir, baseName, ext, precomputedSha256, null, null, writer);
            }
            return stageAndResolve(dir, ext, sha256 -> baseName, writer);
        }
        if (precomputedSha256 != null) {
            String baseName = namer.nameFor(precomputedSha256.substring(0, 8));
            return resolveWithKnownHash(dir, baseName, ext, precomputedSha256, null, null, writer);
        }
        return stageAndResolve(dir, ext, sha256 -> namer.nameFor(sha256.substring(0, 8)), writer);
    }

    @WorkerThread
    @NonNull
    private static Path writeDirect(@NonNull Path dir, @NonNull String fileName, @NonNull ApkWriter writer)
            throws IOException {
        Path out = dir.createNewFile(fileName, null);
        boolean written = false;
        try {
            writer.writeTo(out);
            written = true;
            return out;
        } finally {
            if (!written) {
                out.delete();
            }
        }
    }

    @WorkerThread
    @NonNull
    private static SaveResult stageAndResolve(@NonNull Path dir, @NonNull String ext, @NonNull ApkNamer baseNamer,
                                              @NonNull ApkWriter writer) throws IOException {
        Path pending = dir.createNewFile(".pending-" + System.nanoTime() + ext, null);
        boolean[] renamed = {false};
        try {
            writer.writeTo(pending);
            String sha256 = sha256Of(pending);
            String baseName = baseNamer.nameFor(sha256);
            return resolveWithKnownHash(dir, baseName, ext, sha256, pending, renamed, writer);
        } finally {
            if (!renamed[0]) {
                pending.delete();
            }
        }
    }

    @WorkerThread
    @NonNull
    private static SaveResult resolveWithKnownHash(@NonNull Path dir, @NonNull String baseName, @NonNull String ext,
                                                   @NonNull String sha256, @Nullable Path staged,
                                                   @Nullable boolean[] stagedRenamed,
                                                   @NonNull ApkWriter writer) throws IOException {
        for (int copyIndex = 1; copyIndex <= MAX_NUMBERED_COPIES; ++copyIndex) {
            String candidateName = numberedFileName(baseName, ext, copyIndex);
            Path existing = dir.findFileOrNull(candidateName);
            if (existing == null) {
                if (staged == null) {
                    return new SaveResult(writeDirect(dir, candidateName, writer), false);
                }
                return new SaveResult(publishStaged(dir, staged, candidateName, stagedRenamed), false);
            }
            if (hasSameSha256(existing, sha256)) {
                return new SaveResult(existing, true);
            }
        }
        throw new IOException("Could not find a free filename for " + baseName + ext);
    }

    @NonNull
    private static String numberedFileName(@NonNull String baseName, @NonNull String ext, int copyIndex) {
        if (copyIndex <= 1) {
            return baseName + ext;
        }
        String suffix = " (" + copyIndex + ")" + ext;
        if (baseName.getBytes(java.nio.charset.StandardCharsets.UTF_8).length
                + suffix.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 255) {
            return baseName + suffix;
        }
        String trimmed = ExportFilenameUtils.sanitizeUnicodeBaseName(baseName, suffix, "apk");
        return trimmed + suffix;
    }

    @WorkerThread
    @NonNull
    private static Path publishStaged(@NonNull Path dir, @NonNull Path staged, @NonNull String targetName,
                                      @Nullable boolean[] stagedRenamed)
            throws IOException {
        if (staged.renameTo(targetName)) {
            if (stagedRenamed != null) {
                stagedRenamed[0] = true;
            }
            return dir.findFile(targetName);
        }
        // Some document providers can't rename
        Path out = dir.createNewFile(targetName, null);
        boolean copied = false;
        try {
            IoUtils.copy(staged, out);
            copied = true;
            return out;
        } finally {
            if (!copied) {
                out.delete();
            }
        }
    }

    @WorkerThread
    @NonNull
    private static String sha256Of(@NonNull Path file) throws IOException {
        try (InputStream in = file.openInputStream()) {
            return FileNameChecksum.sha256Hex(in);
        }
    }

    @WorkerThread
    private static boolean hasSameSha256(@NonNull Path existing, @NonNull String targetSha256) {
        try {
            return targetSha256.equalsIgnoreCase(sha256Of(existing));
        } catch (IOException e) {
            Log.w(TAG, "Could not hash existing APK %s", e, existing.getName());
            return false;
        }
    }

    /**
     * The ABIs joined with "+" in a fixed order, or "universal" for no native code or code for every
     * common ABI.
     */
    @NonNull
    static String abiToken(@NonNull Collection<String> abis) {
        if (abis.isEmpty() || abis.containsAll(COMMON_ABIS)) {
            return "universal";
        }
        List<String> sorted = new ArrayList<>(new TreeSet<>(abis));
        Collections.sort(sorted, (a, b) -> {
            int ia = ABI_ORDER.indexOf(a);
            int ib = ABI_ORDER.indexOf(b);
            if (ia >= 0 && ib >= 0) {
                return Integer.compare(ia, ib);
            }
            if (ia >= 0 || ib >= 0) {
                // Known ABIs first
                return ia >= 0 ? -1 : 1;
            }
            return a.compareTo(b);
        });
        return TextUtils.join("+", sorted);
    }

    /**
     * The ABIs with native code in any of the APKs, base and splits alike.
     */
    @WorkerThread
    @NonNull
    static Set<String> nativeAbisOf(@NonNull List<File> apks) throws IOException {
        Set<String> abis = new TreeSet<>();
        for (File apk : apks) {
            List<String> names = new ArrayList<>();
            try (ZipFile zip = new ZipFile(apk)) {
                Enumeration<? extends ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    names.add(entries.nextElement().getName());
                }
            }
            abis.addAll(InstallDependencyChecker.nativeAbisOf(names));
        }
        return abis;
    }

    @NonNull
    @VisibleForTesting
    static String formatApkFilename(@NonNull String format,
                                    @NonNull String label,
                                    @NonNull String packageName,
                                    @Nullable String version,
                                    long versionCode,
                                    int targetSdk,
                                    @Nullable Integer minSdk,
                                    @NonNull String datetime,
                                    @Nullable String abi,
                                    @Nullable String sha256Short) {
        String apkName = formatApkFilename(format, label, packageName, version, versionCode, targetSdk, minSdk,
                datetime);
        if (abi != null) {
            apkName = apkName.replace(TOKEN_ABI, abi);
        }
        if (sha256Short != null) {
            apkName = apkName.replace(TOKEN_SHA256_SHORT, sha256Short);
        }
        return apkName;
    }

    @NonNull
    @VisibleForTesting
    static String formatApkFilename(@NonNull String format,
                                    @NonNull String label,
                                    @NonNull String packageName,
                                    @Nullable String version,
                                    long versionCode,
                                    int targetSdk,
                                    @Nullable Integer minSdk,
                                    @NonNull String datetime) {
        String apkName = format
                .replace("%label%", label)
                .replace("%package_name%", packageName)
                .replace("%version%", version != null ? version : "")
                .replace("%version_code%", String.valueOf(versionCode))
                .replace("%target_sdk%", String.valueOf(targetSdk))
                .replace("%datetime%", datetime);
        if (minSdk != null) {
            return apkName.replace("%min_sdk%", String.valueOf(minSdk));
        }
        return apkName;
    }

    public static boolean isSplitApk(@NonNull ApplicationInfo info) {
        return info.splitPublicSourceDirs != null && info.splitPublicSourceDirs.length > 0;
    }

    @NonNull
    public static ByteBuffer getManifestFromApk(File apkFile) throws ApkFile.ApkFileException {
        try (RandomAccessFile in = new RandomAccessFile(apkFile, "r")) {
            DataSource apk = DataSources.asDataSource(in);
            com.android.apksig.apk.ApkUtils.ZipSections apkSections;
            try {
                apkSections = com.android.apksig.apk.ApkUtils.findZipSections(apk);
            } catch (ZipFormatException e) {
                throw new ApkFile.ApkFileException("Malformed APK: not a ZIP archive", e);
            }
            List<CentralDirectoryRecord> cdRecords;
            try {
                cdRecords = ZipUtils.parseZipCentralDirectory(apk, apkSections);
            } catch (ApkFormatException e) {
                throw new ApkFile.ApkFileException(e.getMessage(), e);
            }
            try {
                return getAndroidManifestFromApk(
                        cdRecords,
                        apk.slice(0, apkSections.getZipCentralDirectoryOffset()));
            } catch (ApkFormatException e) {
                throw new ApkFile.ApkFileException(e.getMessage(), e);
            } catch (ZipFormatException e) {
                throw new ApkFile.ApkFileException("Failed to read " + MANIFEST_FILE, e);
            }
        } catch (IOException e) {
            throw new ApkFile.ApkFileException(e.getMessage(), e);
        }
    }

    @NonNull
    public static ByteBuffer getManifestFromApk(InputStream apkInputStream) throws ApkFile.ApkFileException {
        try (ZipInputStream zipInputStream = new ZipInputStream(new BufferedInputStream(apkInputStream))) {
            ZipEntry zipEntry;
            int entryCount = 0;
            while ((zipEntry = zipInputStream.getNextEntry()) != null) {
                boolean shouldCloseEntry = true;
                try {
                    ++entryCount;
                    if (entryCount > MAX_APK_STREAM_ENTRIES) {
                        shouldCloseEntry = false;
                        throw new IOException("APK stream has too many entries.");
                    }
                    if (zipEntry.isDirectory() || !MANIFEST_FILE.equals(zipEntry.getName())) {
                        continue;
                    }
                    shouldCloseEntry = false;
                    return readManifestEntry(zipInputStream, zipEntry);
                } finally {
                    if (shouldCloseEntry) {
                        zipInputStream.closeEntry();
                    }
                }
            }
        } catch (IOException e) {
            throw new ApkFile.ApkFileException("Could not fetch AndroidManifest.xml from APK stream", e);
        }
        throw new ApkFile.ApkFileException("No AndroidManifest.xml found in APK stream.");
    }

    @NonNull
    private static ByteBuffer readManifestEntry(@NonNull ZipInputStream zipInputStream,
                                                @NonNull ZipEntry zipEntry) throws IOException {
        long declaredSize = zipEntry.getSize();
        if (declaredSize > MAX_MANIFEST_SIZE_BYTES) {
            throw new IOException(MANIFEST_FILE + " is too large.");
        }
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] buf = new byte[IoUtils.DEFAULT_BUFFER_SIZE];
        long totalBytes = 0;
        int n;
        while (-1 != (n = zipInputStream.read(buf))) {
            totalBytes += n;
            if (totalBytes > MAX_MANIFEST_SIZE_BYTES) {
                throw new IOException(MANIFEST_FILE + " is too large.");
            }
            buffer.write(buf, 0, n);
        }
        return ByteBuffer.wrap(buffer.toByteArray());
    }

    @NonNull
    public static HashMap<String, String> getManifestAttributes(@NonNull ByteBuffer manifestBytes)
            throws ApkFile.ApkFileException {
        try {
            HashMap<String, String> manifestAttrs = new HashMap<>();
            ResXmlDocument xmlBlock;
            try {
                // Bounds-checked first, so a hostile manifest can't exhaust memory or the stack
                xmlBlock = AndroidBinXmlDecoder.readDocument(AndroidBinXmlDecoder.toByteArray(manifestBytes));
            } catch (IOException e) {
                throw new ApkFile.ApkFileException(e);
            }
            xmlBlock.setPackageBlock(AndroidBinXmlDecoder.getFrameworkPackageBlock());
            ResXmlElement resManifestElement = xmlBlock.getDocumentElement();
            // manifest — getDocumentElement() can return null for a manifest with no root element;
            // guard it instead of relying on the broad RuntimeException catch to mask the NPE.
            if (resManifestElement == null || !"manifest".equals(resManifestElement.getName())) {
                throw new ApkFile.ApkFileException("No manifest found.");
            }
            Iterator<ResXmlAttribute> attrIt = resManifestElement.getAttributes();
            ResXmlAttribute attr;
            String attrName;
            while (attrIt.hasNext()) {
                attr = attrIt.next();
                attrName = attr.getName();
                if (TextUtils.isEmpty(attrName)) {
                    continue;
                }
                String attrValue = attr.getValueAsString();
                if (attrValue == null && ("versionCode".equals(attrName)
                        || "versionCodeMajor".equals(attrName)
                        || "android:versionCode".equals(attrName)
                        || "android:versionCodeMajor".equals(attrName))) {
                    // ARSC integer values do not have a string-pool representation. Preserve the
                    // unsigned manifest value so ApkFile can compare split version identities.
                    attrValue = String.valueOf(((long) attr.getData()) & 0xffffffffL);
                }
                manifestAttrs.put(attrName, attrValue);
            }
            // application
            ResXmlElement resApplicationElement = null;
            Iterator<ResXmlElement> resXmlElementIt = resManifestElement.getElements("application");
            if (resXmlElementIt.hasNext()) {
                resApplicationElement = resXmlElementIt.next();
            }
            if (resXmlElementIt.hasNext()) {
                throw new ApkFile.ApkFileException("\"manifest\" has duplicate \"application\" tags.");
            }
            if (resApplicationElement == null) {
                Log.w(TAG, "No application tag found while parsing APK.");
                return manifestAttrs;
            }
            attrIt = resApplicationElement.getAttributes();
            while (attrIt.hasNext()) {
                attr = attrIt.next();
                attrName = attr.getName();
                if (TextUtils.isEmpty(attrName)) {
                    continue;
                }
                if (manifestAttrs.containsKey(attrName)) {
                    Log.w(TAG, "Ignoring invalid attribute in the application tag: " + attrName);
                    continue;
                }
                manifestAttrs.put(attrName, attr.getValueAsString());
            }
            return manifestAttrs;
        } catch (ApkFile.ApkFileException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new ApkFile.ApkFileException("Malformed AndroidManifest.xml.", e);
        }
    }

    public static boolean hasObbFiles(@NonNull String packageName, @UserIdInt int userId) {
        try {
            return getObbDir(packageName, userId).listFiles().length > 0;
        } catch (FileNotFoundException e) {
            Log.w(TAG, e);
            return false;
        }
    }

    @NonNull
    public static Path getObbDir(@NonNull String packageName, @UserIdInt int userId) throws FileNotFoundException {
        // Get writable OBB directory
        Path obbDir = getWritableExternalDirectory(userId)
                .findFile("Android")
                .findFile("obb")
                .findFile(packageName);
        return Paths.get(obbDir.getUri());
    }

    @NonNull
    public static Path getOrCreateObbDir(@NonNull String packageName, @UserIdInt int userId) throws IOException {
        // Get writable OBB directory
        Path obbDir = getWritableExternalDirectory(userId)
                .findOrCreateDirectory("Android")
                .findOrCreateDirectory("obb")
                .findOrCreateDirectory(packageName);
        return Paths.get(obbDir.getUri());
    }

    @NonNull
    public static Path getWritableExternalDirectory(@UserIdInt int userId) throws FileNotFoundException {
        // Get the first writable external storage directory
        OsEnvironment.UserEnvironment userEnvironment = OsEnvironment.getUserEnvironment(userId);
        Path[] extDirs = userEnvironment.getExternalDirs();
        Path writableExtDir = null;
        for (Path extDir : extDirs) {
            if (extDir.canWrite() || Objects.requireNonNull(extDir.getFilePath()).startsWith("/storage/emulated")) {
                writableExtDir = extDir;
                break;
            }
        }
        if (writableExtDir == null) {
            throw new FileNotFoundException("Couldn't find any writable Obb dir");
        }
        return writableExtDir;
    }

    public static int getDensityFromName(@Nullable String densityName) {
        Integer density = StaticDataset.DENSITY_NAME_TO_DENSITY.get(densityName);
        if (density == null) {
            throw new IllegalArgumentException("Unknown density " + densityName);
        }
        return density;
    }

    @NonNull
    private static ByteBuffer getAndroidManifestFromApk(
            @NonNull List<CentralDirectoryRecord> cdRecords, @NonNull DataSource lhfSection)
            throws IOException, ApkFormatException, ZipFormatException {
        CentralDirectoryRecord androidManifestCdRecord = findCdRecord(cdRecords, MANIFEST_FILE);
        if (androidManifestCdRecord == null) {
            throw new ApkFormatException("Missing " + MANIFEST_FILE);
        }
        return ByteBuffer.wrap(LocalFileRecord.getUncompressedData(
                lhfSection, androidManifestCdRecord, lhfSection.size()));
    }

    @Nullable
    private static CentralDirectoryRecord findCdRecord(
            @NonNull List<CentralDirectoryRecord> cdRecords, @NonNull String name) {
        for (CentralDirectoryRecord cdRecord : cdRecords) {
            if (name.equals(cdRecord.getName())) {
                return cdRecord;
            }
        }
        return null;
    }
}
