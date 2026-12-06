// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk;

import static io.github.muntashirakon.AppManager.apk.ApkUtils.getDensityFromName;
import static io.github.muntashirakon.AppManager.apk.ApkUtils.getManifestAttributes;
import static io.github.muntashirakon.AppManager.apk.ApkUtils.getManifestFromApk;
import static io.github.muntashirakon.AppManager.utils.UIUtils.getSmallerText;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.text.style.ForegroundColorSpan;
import android.util.DisplayMetrics;
import android.util.SparseIntArray;

import androidx.annotation.AnyThread;
import androidx.annotation.GuardedBy;
import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;
import androidx.collection.SparseArrayCompat;

import aosp.libcore.util.HexEncoding;

import com.google.android.material.color.MaterialColors;

import org.json.JSONException;

import java.io.File;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.StaticDataset;
import io.github.muntashirakon.AppManager.apk.signing.Signer;
import io.github.muntashirakon.AppManager.apk.splitapk.ApksMetadata;
import io.github.muntashirakon.AppManager.apk.splitapk.SplitLabelResolver;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.misc.VMRuntime;
import io.github.muntashirakon.AppManager.self.filecache.FileCache;
import io.github.muntashirakon.AppManager.utils.ArrayUtils;
import io.github.muntashirakon.AppManager.utils.ContextUtils;
import io.github.muntashirakon.AppManager.utils.DigestUtils;
import io.github.muntashirakon.AppManager.utils.FileUtils;
import io.github.muntashirakon.AppManager.utils.LangUtils;
import io.github.muntashirakon.io.IoUtils;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;
import io.github.muntashirakon.unapkm.api.UnApkm;
import io.github.muntashirakon.util.LocalizedString;

public final class ApkFile implements AutoCloseable {
    public static final String TAG = "ApkFile";

    private static final String ATTR_IS_FEATURE_SPLIT = "android:isFeatureSplit";
    private static final String ATTR_IS_SPLIT_REQUIRED = "android:isSplitRequired";
    private static final String ATTR_ISOLATED_SPLIT = "android:isolatedSplits";
    private static final String ATTR_CONFIG_FOR_SPLIT = "configForSplit";
    private static final String ATTR_SPLIT = "split";
    private static final String ATTR_PACKAGE = "package";
    private static final String ATTR_VERSION_CODE = "versionCode";
    private static final String ATTR_VERSION_CODE_MAJOR = "versionCodeMajor";
    private static final String CONFIG_PREFIX = "config.";

    private static final String UN_APKM_PKG = "io.github.muntashirakon.unapkm";
    /** The most entries a bundle zip may hold, here and when its container type is detected. */
    static final int MAX_BUNDLE_ZIP_ENTRIES = 50_000;
    @VisibleForTesting
    static final int MAX_BUNDLE_METADATA_BYTES = 1024 * 1024;
    @VisibleForTesting
    static final long MAX_IDSIG_BYTES = 64L * 1024 * 1024;

    // There's hardly any chance of using multiple instances of ApkFile but still kept for convenience.
    // Held only for map updates, never while a package opens: close() runs on the main thread, and an
    // APKM opens through a service bound on the main thread, so opening under it can deadlock.
    private static final SparseArrayCompat<ApkFile> sApkFiles = new SparseArrayCompat<>(3);
    private static final SparseIntArray sInstanceCount = new SparseIntArray(3);
    // Keys handed to an instance still opening, so no other instance takes one
    @GuardedBy("sApkFiles")
    private static final Set<Integer> sReservedKeys = new HashSet<>();
    // Runs at the start of every open from a URI; lets a test hold an open part way through
    @VisibleForTesting
    @Nullable
    static volatile Runnable sOpeningHook;

    @AnyThread
    @Nullable
    static ApkFile getInstance(int sparseArrayKey) {
        synchronized (sApkFiles) {
            ApkFile apkFile = sApkFiles.get(sparseArrayKey);
            if (apkFile == null) {
                return null;
            }
            synchronized (sInstanceCount) {
                // Increment the number of active instances
                sInstanceCount.put(sparseArrayKey, sInstanceCount.get(sparseArrayKey) + 1);
            }
            return apkFile;
        }
    }

    @AnyThread
    static int createInstance(Uri apkUri, @Nullable String mimeType) throws ApkFileException {
        return register(apkUri, mimeType, false);
    }

    /**
     * Opens a package only to show it, such as a file manager thumbnail. A {@code file://} package is
     * read where it lies, with no private copy and no payload digest, so the result is never something
     * to review or install from. Close it when done.
     */
    @AnyThread
    @NonNull
    public static ApkFile openForPreview(@NonNull Uri apkUri, @Nullable String mimeType) throws ApkFileException {
        // Nobody else knows the new key, so nothing can close it between the two calls
        return Objects.requireNonNull(getInstance(register(apkUri, mimeType, true)));
    }

    @AnyThread
    private static int register(@NonNull Uri apkUri, @Nullable String mimeType, boolean preview)
            throws ApkFileException {
        int key = reserveKey();
        ApkFile apkFile;
        try {
            apkFile = open(apkUri, mimeType, key, preview);
        } catch (Throwable th) {
            releaseKey(key);
            throw th;
        }
        publish(key, apkFile);
        return key;
    }

    @NonNull
    private static ApkFile open(@NonNull Uri apkUri, @Nullable String mimeType, int key, boolean preview)
            throws ApkFileException {
        // A constructor that throws leaves no instance to close, so whatever it staged goes here
        FileCache fileCache = FileCache.newPrivateSessionCache();
        try {
            Runnable hook = sOpeningHook;
            if (hook != null) {
                hook.run();
            }
            return new ApkFile(apkUri, mimeType, key, preview, fileCache);
        } catch (Throwable th) {
            IoUtils.closeQuietly(fileCache);
            throw th;
        }
    }

    @AnyThread
    static int createInstance(ApplicationInfo info) throws ApkFileException {
        int key = reserveKey();
        ApkFile apkFile;
        try {
            apkFile = new ApkFile(info, key);
        } catch (Throwable th) {
            releaseKey(key);
            throw th;
        }
        publish(key, apkFile);
        return key;
    }

    private static int reserveKey() {
        synchronized (sApkFiles) {
            int key;
            do {
                key = ThreadLocalRandom.current().nextInt();
            } while (sApkFiles.containsKey(key) || sReservedKeys.contains(key));
            sReservedKeys.add(key);
            return key;
        }
    }

    private static void releaseKey(int key) {
        synchronized (sApkFiles) {
            sReservedKeys.remove(key);
        }
    }

    private static void publish(int key, @NonNull ApkFile apkFile) {
        synchronized (sApkFiles) {
            sReservedKeys.remove(key);
            sApkFiles.put(key, apkFile);
        }
    }

    @IntDef(value = {
            APK_BASE,
            APK_SPLIT_FEATURE,
            APK_SPLIT_ABI,
            APK_SPLIT_DENSITY,
            APK_SPLIT_LOCALE,
            APK_SPLIT_UNKNOWN,
            APK_SPLIT,
    })
    @Retention(RetentionPolicy.SOURCE)
    public @interface ApkType {
    }

    public static final int APK_BASE = 0;
    public static final int APK_SPLIT_FEATURE = 1;
    public static final int APK_SPLIT_ABI = 2;
    public static final int APK_SPLIT_DENSITY = 3;
    public static final int APK_SPLIT_LOCALE = 4;
    public static final int APK_SPLIT_UNKNOWN = 5;
    /**
     * Generic split type. For internal uses only, never returned by {@link Entry#type}.
     */
    public static final int APK_SPLIT = 6;

    /** Stable provenance labels for the container that supplied an APK set. */
    public static final String CONTAINER_APK = "apk";
    public static final String CONTAINER_APKS = "apks";
    public static final String CONTAINER_APKM_ENCRYPTED = "apkm-encrypted";
    public static final String CONTAINER_APKM_DRM_FREE = "apkm-drm-free";
    public static final String CONTAINER_XAPK = "xapk";
    public static final String CONTAINER_INSTALLED_APK_SET = "installed-apk-set";

    public static final List<String> SUPPORTED_EXTENSIONS = Collections.unmodifiableList(
            Arrays.asList("apk", "apkm", "apks", "xapk"));

    private final int mSparseArrayKey;
    @NonNull
    private final List<Entry> mEntries = new ArrayList<>();
    private Entry mBaseEntry;
    @Nullable
    private File mIdsigFile;
    @Nullable
    private ApksMetadata mApksMetadata;
    @NonNull
    private final String mPackageName;
    @NonNull
    private final String mContainerType;
    @NonNull
    private final List<ZipEntry> mObbFiles = new ArrayList<>();
    // Internal storage: every file read or installed from here must stay the bytes that were reviewed
    @NonNull
    private final FileCache mFileCache;
    @NonNull
    private final File mCacheFilePath;
    // SHA-256 and size of mCacheFilePath, the private copy every later read comes from. Null for an
    // installed app's own APKs, which only the system can write.
    @Nullable
    private String mPayloadSha256;
    private long mPayloadSize = -1;
    @Nullable
    private ZipFile mZipFile;
    private boolean mClosed;

    private ApkFile(@NonNull Uri apkUri, @Nullable String mimeType, int sparseArrayKey, boolean preview,
                    @NonNull FileCache fileCache) throws ApkFileException {
        mSparseArrayKey = sparseArrayKey;
        mFileCache = fileCache;
        Context context = ContextUtils.getContext();
        Path apkSource = Paths.get(apkUri);
        // What the sender says the file is, which is only a hint: download managers send no type or
        // a wrong one, chat apps rename app.apk to app.apk.1, and builds arrive zipped. The bytes
        // decide (#119, #120).
        if (mimeType == null) mimeType = apkSource.getType();
        String hint = PackageContainers.fromMimeType(mimeType);
        if (hint == null) hint = PackageContainers.fromName(getNameHint(apkSource));
        boolean encryptedApkm = false;
        boolean drmFreeApkm = false;
        if ("apkm".equals(hint)) {
            try {
                // DRM-free APKM is a ZIP bundle, but retain its provenance instead of silently
                // presenting it as a normal APKS container.
                drmFreeApkm = FileUtils.isZip(apkSource);
                encryptedApkm = !drmFreeApkm;
            } catch (IOException | SecurityException e) {
                throw new ApkFileException(e);
            }
        }
        @NonNull String extension;
        // Cache the file or use file descriptor for non-APKM files
        if (encryptedApkm) {
            // Convert to APKS
            extension = "apkm";
            try {
                mCacheFilePath = mFileCache.createCachedFile("apks");
                try (ParcelFileDescriptor inputFD = FileUtils.getFdFromUri(context, apkUri, "r");
                     OutputStream outputStream = new FileOutputStream(mCacheFilePath)) {
                    UnApkm unApkm = new UnApkm(context, UN_APKM_PKG);
                    unApkm.decryptFile(inputFD, outputStream);
                }
            } catch (IOException | RemoteException e) {
                throw new ApkFileException(e);
            }
        } else {
            File inPlaceFile = preview ? getLocalFile(apkUri) : getPrivateLocalFile(context, apkUri);
            if (inPlaceFile != null) {
                // Already in storage no other app can write to, or only being looked at
                mCacheFilePath = inPlaceFile;
            } else {
                // A provider or a shared-storage file can change between reads, so read it once
                // into a private copy. Review, signer checks and the install all read that copy.
                mCacheFilePath = stagePrivateCopy(apkSource, hint != null && !drmFreeApkm ? hint : "apks");
            }
            try {
                extension = PackageContainers.detect(mCacheFilePath, hint);
            } catch (ApkFileException e) {
                IoUtils.closeQuietly(mFileCache);
                throw e;
            }
            // A single APK sold as an APKM is just an APK
            drmFreeApkm &= !extension.equals(PackageContainers.APK);
        }
        mContainerType = getContainerTypeForExtension(extension, drmFreeApkm);
        if (mPayloadSha256 == null && !preview) {
            recordPayloadDigest(mCacheFilePath);
        }
        String packageName = null;
        // Check for splits
        if (extension.equals("apk")) {
            // Get manifest attributes
            ByteBuffer manifest = getManifestFromApk(mCacheFilePath);
            HashMap<String, String> manifestAttrs = getManifestAttributes(manifest);
            packageName = getRequiredPackageName(manifestAttrs, "base.apk");
            getVersionIdentity(manifestAttrs, "base.apk");
            mBaseEntry = new Entry(mCacheFilePath, manifest, manifestAttrs);
            mEntries.add(mBaseEntry);
        } else {
            try {
                mZipFile = new ZipFile(mCacheFilePath);
            } catch (IOException e) {
                throw new ApkFileException(e);
            }
            // Any failure while parsing a (possibly malformed) bundle must not leak the open
            // ZipFile / file descriptor: this instance is only registered after the constructor
            // returns, so close() would never run to release the native handles.
            try {
                Enumeration<? extends ZipEntry> zipEntries = mZipFile.entries();
                Set<String> splitNames = new HashSet<>();
                List<BundleManifest> bundleManifests = new ArrayList<>();
                int entryCount = 0;
                while (zipEntries.hasMoreElements()) {
                    assertReasonableBundleEntryCount(++entryCount);
                    ZipEntry zipEntry = zipEntries.nextElement();
                    if (zipEntry.isDirectory()) continue;
                    String fileName = FileUtils.getFilenameFromZipEntry(zipEntry);
                    if (fileName.endsWith(".apk")) { // APK is more likely to match
                        ByteBuffer manifest;
                        HashMap<String, String> manifestAttrs;
                        try (InputStream zipInputStream = mZipFile.getInputStream(zipEntry)) {
                            // Get manifest attributes
                            manifest = getManifestFromApk(zipInputStream);
                            manifestAttrs = getManifestAttributes(manifest);
                        } catch (IOException | ApkFileException e) {
                            // Say which file in the bundle is damaged (#122)
                            throw new ApkFileException(context.getString(R.string.installer_split_unreadable,
                                    fileName), e);
                        }
                        String apkPackageName = getRequiredPackageName(manifestAttrs, fileName);
                        String versionIdentity = getVersionIdentity(manifestAttrs, fileName);
                        bundleManifests.add(new BundleManifest(fileName, apkPackageName, versionIdentity,
                                !manifestAttrs.containsKey(ATTR_SPLIT)));
                        if (manifestAttrs.containsKey("split")) {
                            recordSplitName(manifestAttrs, splitNames, fileName);
                            Entry entry = new Entry(fileName, zipEntry, APK_SPLIT, manifest, manifestAttrs);
                            mEntries.add(entry);
                        } else {
                            if (mBaseEntry != null) {
                                throw new ApkFileException("Duplicate base apk found.");
                            }
                            mBaseEntry = new Entry(fileName, zipEntry, APK_BASE, manifest, manifestAttrs);
                            mEntries.add(mBaseEntry);
                            packageName = apkPackageName;
                        }
                    } else if (fileName.equals(ApksMetadata.META_FILE)) {
                        try (InputStream metaIs = mZipFile.getInputStream(zipEntry)) {
                            String jsonString = readBoundedUtf8Entry(metaIs, zipEntry, MAX_BUNDLE_METADATA_BYTES,
                                    ApksMetadata.META_FILE);
                            mApksMetadata = new ApksMetadata();
                            mApksMetadata.readMetadata(jsonString);
                        } catch (IOException | JSONException e) {
                            mApksMetadata = null;
                            Log.w(TAG, "The contents of info.json in the bundle is invalid", e);
                        }
                    } else if (fileName.endsWith(".obb")) {
                        mObbFiles.add(zipEntry);
                    } else if (fileName.endsWith(".idsig")) {
                        try (InputStream idsigIs = mZipFile.getInputStream(zipEntry)) {
                            mIdsigFile = cacheBoundedEntry(idsigIs, zipEntry, "idsig", MAX_IDSIG_BYTES);
                        } catch (IOException e) {
                            throw new ApkFileException(e);
                        }
                    }
                }
                if (mBaseEntry == null) throw new ApkFileException("No base apk found.");
                validateBundleManifests(bundleManifests);
                // Sort the entries based on type and rank
                Collections.sort(mEntries, (o1, o2) -> {
                    Integer int1 = o1.type;
                    int int2 = o2.type;
                    int typeCmp;
                    if ((typeCmp = int1.compareTo(int2)) != 0) return typeCmp;
                    int1 = o1.rank;
                    int2 = o2.rank;
                    return int1.compareTo(int2);
                });
            } catch (Throwable th) {
                IoUtils.closeQuietly(mZipFile);
                IoUtils.closeQuietly(mFileCache);
                throw th;
            }
        }
        if (packageName == null) throw new ApkFileException("Package name not found.");
        mPackageName = packageName;
    }

    /**
     * The file behind a {@code file://} URI when it sits in this app's own data directory, which no
     * other app can write to, or {@code null} for anything that has to be staged first.
     */
    @VisibleForTesting
    @Nullable
    static File getPrivateLocalFile(@NonNull Context context, @NonNull Uri uri) {
        String path = uri.getPath();
        if (!"file".equals(uri.getScheme()) || path == null) {
            return null;
        }
        try {
            File file = new File(path).getCanonicalFile();
            File dataDir = new File(context.getApplicationInfo().dataDir).getCanonicalFile();
            for (File parent = file.getParentFile(); parent != null; parent = parent.getParentFile()) {
                if (parent.equals(dataDir)) {
                    return file.isFile() ? file : null;
                }
            }
        } catch (IOException | SecurityException ignore) {
        }
        return null;
    }

    /** The file's name, or {@code null} when the provider won't say, as after a revoked grant. */
    @Nullable
    private static String getNameHint(@NonNull Path source) {
        try {
            return source.getName();
        } catch (SecurityException e) {
            Log.w(TAG, "No name for %s", e, source.getUri());
            return null;
        }
    }

    @Nullable
    private static File getLocalFile(@NonNull Uri uri) {
        String path = uri.getPath();
        if (!"file".equals(uri.getScheme()) || path == null) {
            return null;
        }
        File file = new File(path);
        return file.isFile() ? file : null;
    }

    /**
     * Copies the source into this instance's private cache in one read and records the SHA-256 and
     * size of exactly the bytes written.
     */
    @NonNull
    private File stagePrivateCopy(@NonNull Path source, @NonNull String extension) throws ApkFileException {
        File staged = null;
        try {
            staged = mFileCache.createCachedFile(extension);
            long needed = source.length();
            File stagingDir = staged.getParentFile();
            if (stagingDir != null && !FileCache.makeRoom(stagingDir, needed)) {
                mFileCache.delete(staged);
                throw new ApkFileException("Not enough free space to stage the package ("
                        + Formatter.formatShortFileSize(ContextUtils.getContext(), needed) + " needed).");
            }
            MessageDigest digest = MessageDigest.getInstance(DigestUtils.SHA_256);
            long size;
            try (InputStream in = source.openInputStream();
                 OutputStream out = new DigestOutputStream(new FileOutputStream(staged), digest)) {
                size = IoUtils.copy(in, out);
            }
            mPayloadSha256 = HexEncoding.encodeToString(digest.digest(), false /* lowercase */);
            mPayloadSize = size;
            return staged;
        } catch (IOException | SecurityException | NoSuchAlgorithmException e) {
            mFileCache.delete(staged);
            throw new ApkFileException("Could not cache the input file.", e);
        }
    }

    private void recordPayloadDigest(@NonNull File file) throws ApkFileException {
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance(DigestUtils.SHA_256);
            byte[] buffer = new byte[64 * 1024];
            long size = 0;
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
                size += read;
            }
            mPayloadSha256 = HexEncoding.encodeToString(digest.digest(), false /* lowercase */);
            mPayloadSize = size;
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new ApkFileException("Could not read the package file.", e);
        }
    }

    @VisibleForTesting
    @NonNull
    static String getContainerTypeForExtension(@NonNull String extension, boolean drmFreeApkm) {
        if (drmFreeApkm) return CONTAINER_APKM_DRM_FREE;
        if ("apkm".equals(extension)) {
            return CONTAINER_APKM_ENCRYPTED;
        }
        if ("apks".equals(extension)) return CONTAINER_APKS;
        if ("xapk".equals(extension)) return CONTAINER_XAPK;
        return CONTAINER_APK;
    }

    @NonNull
    private static String getRequiredPackageName(@NonNull HashMap<String, String> manifestAttrs,
                                                 @NonNull String fileName) throws ApkFileException {
        String packageName = manifestAttrs.get(ATTR_PACKAGE);
        if (packageName == null || packageName.isEmpty()) {
            throw new ApkFileException("Package name missing from " + fileName + ".");
        }
        return packageName;
    }

    @NonNull
    @VisibleForTesting
    static String getVersionIdentity(@NonNull HashMap<String, String> manifestAttrs,
                                     @NonNull String fileName) throws ApkFileException {
        String versionCode = getVersionAttribute(manifestAttrs, ATTR_VERSION_CODE);
        if (versionCode == null || versionCode.isEmpty()) {
            throw new ApkFileException("Version code missing from " + fileName + ".");
        }
        String versionCodeMajor = getVersionAttribute(manifestAttrs, ATTR_VERSION_CODE_MAJOR);
        if (versionCodeMajor == null || versionCodeMajor.isEmpty()) versionCodeMajor = "0";
        try {
            long major = Long.parseLong(versionCodeMajor);
            long code = Long.parseLong(versionCode);
            if (major < 0 || code < 0) throw new NumberFormatException("negative version code");
            return major + ":" + code;
        } catch (NumberFormatException e) {
            throw new ApkFileException("Invalid version code in " + fileName + ".", e);
        }
    }

    @Nullable
    private static String getVersionAttribute(@NonNull HashMap<String, String> manifestAttrs,
                                              @NonNull String name) {
        String value = manifestAttrs.get(name);
        if (value == null) value = manifestAttrs.get("android:" + name);
        return value;
    }

    private static void validateBundleManifests(@NonNull List<BundleManifest> bundleManifests)
            throws ApkFileException {
        BundleManifest base = null;
        for (BundleManifest manifest : bundleManifests) {
            if (manifest.base) {
                if (base != null) throw new ApkFileException("Duplicate base apk found.");
                base = manifest;
            }
        }
        if (base == null) throw new ApkFileException("No base apk found.");
        for (BundleManifest manifest : bundleManifests) {
            if (!base.packageName.equals(manifest.packageName)) {
                throw new ApkFileException("Package identity mismatch in " + manifest.fileName + ".");
            }
            if (!base.versionIdentity.equals(manifest.versionIdentity)) {
                throw new ApkFileException("Version identity mismatch in " + manifest.fileName + ".");
            }
        }
    }

    @VisibleForTesting
    static void validateManifestIdentity(@NonNull HashMap<String, String> baseManifestAttrs,
                                         @NonNull HashMap<String, String> candidateManifestAttrs,
                                         @NonNull String fileName) throws ApkFileException {
        String basePackage = getRequiredPackageName(baseManifestAttrs, "base.apk");
        String candidatePackage = getRequiredPackageName(candidateManifestAttrs, fileName);
        if (!basePackage.equals(candidatePackage)) {
            throw new ApkFileException("Package identity mismatch in " + fileName + ".");
        }
        String baseVersion = getVersionIdentity(baseManifestAttrs, "base.apk");
        String candidateVersion = getVersionIdentity(candidateManifestAttrs, fileName);
        if (!baseVersion.equals(candidateVersion)) {
            throw new ApkFileException("Version identity mismatch in " + fileName + ".");
        }
    }

    private static final class BundleManifest {
        @NonNull
        final String fileName;
        @NonNull
        final String packageName;
        @NonNull
        final String versionIdentity;
        final boolean base;

        private BundleManifest(@NonNull String fileName, @NonNull String packageName,
                               @NonNull String versionIdentity, boolean base) {
            this.fileName = fileName;
            this.packageName = packageName;
            this.versionIdentity = versionIdentity;
            this.base = base;
        }
    }

    @VisibleForTesting
    static void recordSplitName(@NonNull HashMap<String, String> manifestAttrs,
                                @NonNull Set<String> splitNames,
                                @NonNull String fileName) throws ApkFileException {
        String splitName = manifestAttrs.get(ATTR_SPLIT);
        if (splitName == null || splitName.isEmpty()) {
            throw new ApkFileException("Split name is empty in " + fileName + ".");
        }
        if (!splitNames.add(splitName)) {
            throw new ApkFileException("Duplicate split apk found: " + splitName);
        }
    }

    @VisibleForTesting
    static void assertReasonableBundleEntryCount(int entryCount) throws ApkFileException {
        if (entryCount > MAX_BUNDLE_ZIP_ENTRIES) {
            throw new ApkFileException("APK bundle archive has too many entries.");
        }
    }

    @VisibleForTesting
    @NonNull
    static String readBoundedUtf8Entry(@NonNull InputStream inputStream,
                                       @NonNull ZipEntry zipEntry,
                                       int maxBytes,
                                       @NonNull String label) throws IOException {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        copyBoundedEntry(inputStream, outputStream, zipEntry, maxBytes, label);
        return new String(outputStream.toByteArray(), StandardCharsets.UTF_8);
    }

    @NonNull
    private File cacheBoundedEntry(@NonNull InputStream inputStream,
                                   @NonNull ZipEntry zipEntry,
                                   @NonNull String extension,
                                   long maxBytes) throws IOException {
        File tempFile = mFileCache.createCachedFile(extension);
        try (OutputStream outputStream = new FileOutputStream(tempFile)) {
            copyBoundedEntry(inputStream, outputStream, zipEntry, maxBytes, zipEntry.getName());
            return tempFile;
        } catch (IOException | RuntimeException e) {
            mFileCache.delete(tempFile);
            throw e;
        }
    }

    @VisibleForTesting
    static long copyBoundedEntry(@NonNull InputStream inputStream,
                                 @NonNull OutputStream outputStream,
                                 @NonNull ZipEntry zipEntry,
                                 long maxBytes,
                                 @NonNull String label) throws IOException {
        long declaredSize = zipEntry.getSize();
        if (declaredSize > maxBytes) {
            throw new IOException(label + " is too large.");
        }
        byte[] buffer = new byte[IoUtils.DEFAULT_BUFFER_SIZE];
        long totalBytes = 0;
        int read;
        while ((read = inputStream.read(buffer)) != -1) {
            totalBytes += read;
            if (totalBytes > maxBytes) {
                throw new IOException(label + " is too large.");
            }
            outputStream.write(buffer, 0, read);
        }
        return totalBytes;
    }

    private ApkFile(@NonNull ApplicationInfo info, int sparseArrayKey) throws ApkFileException {
        mSparseArrayKey = sparseArrayKey;
        mFileCache = FileCache.newPrivateSessionCache();
        mPackageName = info.packageName;
        mContainerType = CONTAINER_INSTALLED_APK_SET;
        mCacheFilePath = new File(info.publicSourceDir);
        File sourceDir = mCacheFilePath.getParentFile();
        if (sourceDir == null || "/data/app".equals(sourceDir.getAbsolutePath())) {
            // Old file structure (storing APK files at /data/app)
            mEntries.add(mBaseEntry = new Entry(mCacheFilePath, getManifestFromApk(mCacheFilePath), null));
        } else {
            File[] apks = sourceDir.listFiles((dir, name) -> name.endsWith(".apk"));
            if (apks == null) {
                // Directory might be inaccessible
                Log.w(TAG, "No apk files found in %s. Using default.", sourceDir);
                List<File> allApks = new ArrayList<>();
                allApks.add(mCacheFilePath);
                String[] splits = info.splitPublicSourceDirs;
                if (splits != null) {
                    for (String split : splits) {
                        if (split != null) {
                            allApks.add(new File(split));
                        }
                    }
                }
                apks = allApks.toArray(new File[0]);
            }
            String fileName;
            for (File apk : apks) {
                fileName = Paths.getLastPathSegment(apk.getAbsolutePath());
                // Get manifest attributes
                ByteBuffer manifest = getManifestFromApk(apk);
                HashMap<String, String> manifestAttrs = getManifestAttributes(manifest);
                if (manifestAttrs.containsKey("split")) {
                    Entry entry = new Entry(fileName, apk, APK_SPLIT, manifest, manifestAttrs);
                    mEntries.add(entry);
                } else {
                    // Could be a base entry, check package name
                    if (!manifestAttrs.containsKey(ATTR_PACKAGE)) {
                        throw new IllegalArgumentException("Manifest doesn't contain any package name.");
                    }
                    String newPackageName = manifestAttrs.get(ATTR_PACKAGE);
                    // The file at publicSourceDir is the base APK whatever it declares: a renamed package
                    // (original-package) stays installed under its old name, which its APK doesn't carry
                    if (mPackageName.equals(newPackageName)
                            || apk.getAbsolutePath().equals(mCacheFilePath.getAbsolutePath())) {
                        if (mBaseEntry != null) {
                            throw new RuntimeException("Duplicate base apk found.");
                        }
                        mBaseEntry = new Entry(fileName, apk, APK_BASE, manifest, manifestAttrs);
                        mEntries.add(mBaseEntry);
                    } // else continue;
                }
            }
            if (mBaseEntry == null) throw new ApkFileException("No base apk found.");
            // Sort the entries based on type
            Collections.sort(mEntries, (o1, o2) -> {
                Integer int1 = o1.type;
                int int2 = o2.type;
                int typeCmp;
                if ((typeCmp = int1.compareTo(int2)) != 0) return typeCmp;
                int1 = o1.rank;
                int2 = o2.rank;
                return int1.compareTo(int2);
            });
        }
    }

    public Entry getBaseEntry() {
        return mBaseEntry;
    }

    @NonNull
    public List<Entry> getEntries() {
        return mEntries;
    }

    @Nullable
    public File getIdsigFile() {
        if (mIdsigFile != null) {
            return mIdsigFile;
        }
        return null;
    }

    @Nullable
    public ApksMetadata getApksMetadata() {
        return mApksMetadata;
    }

    @NonNull
    public String getPackageName() {
        return mPackageName;
    }

    /**
     * SHA-256 of the private package file that review and install both read, or {@code null} for an
     * installed app's own APKs.
     */
    @Nullable
    public String getPayloadSha256() {
        return mPayloadSha256;
    }

    public long getPayloadSize() {
        return mPayloadSize;
    }

    /**
     * Return the stable provenance label for the input container.
     */
    @NonNull
    public String getContainerType() {
        return mContainerType;
    }

    public boolean isSplit() {
        return mEntries.size() > 1;
    }

    public boolean hasObb() {
        return !mObbFiles.isEmpty();
    }

    /**
     * Total number of bytes the bundled expansion files occupy once extracted, {@code 0} when the
     * bundle carries none, or {@code -1} when at least one entry does not declare its uncompressed
     * size (a storage preflight has to treat that as unknown rather than as zero).
     */
    public long getObbSize() {
        long total = 0;
        for (ZipEntry obbEntry : mObbFiles) {
            long size = obbEntry.getSize();
            if (size < 0) {
                return -1;
            }
            total += size;
        }
        return total;
    }

    @WorkerThread
    public void extractObb(Path writableObbDir) throws IOException {
        if (!hasObb() || mZipFile == null) return;
        for (ZipEntry obbEntry : mObbFiles) {
            String fileName = FileUtils.getFilenameFromZipEntry(obbEntry);
            Path obbDir = writableObbDir.findOrCreateFile(fileName, null);
            // Extract obb file to the destination directory
            try (InputStream zipInputStream = mZipFile.getInputStream(obbEntry);
                 OutputStream outputStream = obbDir.openOutputStream()) {
                IoUtils.copy(zipInputStream, outputStream);
            }
        }
    }

    public boolean isClosed() {
        return mClosed;
    }

    /**
     * Takes one more reference to this open instance, released by one more {@link #close()}. Lets a
     * holder outside the creator (a queued install) keep the reviewed package alive after the screen
     * that opened it moves on. Returns {@code false} once the instance is closed.
     */
    @AnyThread
    public boolean acquire() {
        synchronized (sApkFiles) {
            if (mClosed || sApkFiles.get(mSparseArrayKey) != this) {
                return false;
            }
            synchronized (sInstanceCount) {
                sInstanceCount.put(mSparseArrayKey, sInstanceCount.get(mSparseArrayKey) + 1);
            }
            return true;
        }
    }

    @Override
    public void close() {
        // Same lock order as getInstance() and acquire(), so neither hands out an instance mid-close.
        // The count belongs to the registered instance only: a constructor that threw never got its key.
        synchronized (sApkFiles) {
            if (sApkFiles.get(mSparseArrayKey) == this) {
                synchronized (sInstanceCount) {
                    if (sInstanceCount.get(mSparseArrayKey) > 1) {
                        // This isn't the only instance, do not close yet
                        sInstanceCount.put(mSparseArrayKey, sInstanceCount.get(mSparseArrayKey) - 1);
                        return;
                    }
                    // Only this instance remained
                    sInstanceCount.delete(mSparseArrayKey);
                }
                sApkFiles.remove(mSparseArrayKey);
            }
            mClosed = true;
        }
        for (Entry entry : mEntries) {
            entry.close();
        }
        IoUtils.closeQuietly(mZipFile);
        IoUtils.closeQuietly(mFileCache);
        FileUtils.deleteSilently(mIdsigFile);
        // Ensure that entries are not accessible if accidentally accessed
        mEntries.clear();
        mBaseEntry = null;
        mObbFiles.clear();
    }

    @Override
    protected void finalize() {
        if (!mClosed) {
            close();
        }
    }

    public class Entry implements AutoCloseable, LocalizedString {
        /**
         * Unique identifier capable of persisting across new instances. This is usually the file path (relative or
         * absolute).
         */
        public final String id;
        /**
         * Name of the file, for split apk, name of the split instead
         */
        @NonNull
        public final String name;
        /**
         * Type of the APK (base or split). One of {@link #APK_BASE}, {@link #APK_SPLIT_FEATURE},
         * {@link #APK_SPLIT_ABI}, {@link #APK_SPLIT_DENSITY}, {@link #APK_SPLIT_LOCALE},  {@link #APK_SPLIT_UNKNOWN}.
         */
        @ApkType
        public final int type;
        /**
         * The entire manifest file as {@link ByteBuffer}.
         */
        @NonNull
        public final ByteBuffer manifest;

        @Nullable
        private String mSplitSuffix;
        @Nullable
        private String mForFeature = null;
        @Nullable
        private File mCachedFile;
        @Nullable
        private ZipEntry mZipEntry;
        @Nullable
        private File mSource;
        @Nullable
        private File mSignedFile;
        @Nullable
        private File mIdsigFile;
        private final boolean mRequired;
        private final boolean mIsolated;

        /**
         * Rank for a certain {@link #type} to create a priority list. This is applicable for
         * {@link #APK_SPLIT_ABI}, {@link #APK_SPLIT_DENSITY} and {@link #APK_SPLIT_LOCALE}.
         * Smallest rank number denotes highest rank.
         */
        public int rank = Integer.MAX_VALUE;

        Entry(@NonNull File source, @NonNull ByteBuffer manifest, @Nullable HashMap<String, String> manifestAttrs) {
            this("base-apk", "Base.apk", APK_BASE, manifest, manifestAttrs);
            mSource = Objects.requireNonNull(source);
        }

        Entry(@NonNull String name,
              @NonNull ZipEntry zipEntry,
              @ApkType int type,
              @NonNull ByteBuffer manifest,
              @Nullable HashMap<String, String> manifestAttrs) {
            this(Objects.requireNonNull(zipEntry).getName(), name, type, manifest, manifestAttrs);
            mZipEntry = Objects.requireNonNull(zipEntry);
        }

        Entry(@NonNull String name,
              @NonNull File source,
              @ApkType int type,
              @NonNull ByteBuffer manifest,
              @Nullable HashMap<String, String> manifestAttrs) {
            this(Objects.requireNonNull(source).getAbsolutePath(), name, type, manifest, manifestAttrs);
            mSource = source;
        }

        private Entry(@NonNull String id,
                      @NonNull String name,
                      @ApkType int type,
                      @NonNull ByteBuffer manifest,
                      @Nullable HashMap<String, String> manifestAttrs) {
            Objects.requireNonNull(name);
            Objects.requireNonNull(manifest);
            this.id = id;
            this.manifest = manifest;
            if (type == APK_BASE) {
                this.name = name;
                mRequired = true;
                mIsolated = false;
                this.type = APK_BASE;
            } else if (type == APK_SPLIT) {
                Objects.requireNonNull(manifestAttrs);
                String splitName = manifestAttrs.get(ATTR_SPLIT);
                if (splitName == null) throw new RuntimeException("Split name is empty.");
                this.name = splitName;
                // Check if required
                if (manifestAttrs.containsKey(ATTR_IS_SPLIT_REQUIRED)) {
                    String value = manifestAttrs.get(ATTR_IS_SPLIT_REQUIRED);
                    mRequired = value != null && Boolean.parseBoolean(value);
                } else mRequired = false;
                // Check if isolated
                if (manifestAttrs.containsKey(ATTR_ISOLATED_SPLIT)) {
                    String value = manifestAttrs.get(ATTR_ISOLATED_SPLIT);
                    mIsolated = value != null && Boolean.parseBoolean(value);
                } else mIsolated = false;
                // Infer types
                if (manifestAttrs.containsKey(ATTR_IS_FEATURE_SPLIT)) {
                    this.type = APK_SPLIT_FEATURE;
                } else {
                    if (manifestAttrs.containsKey(ATTR_CONFIG_FOR_SPLIT)) {
                        mForFeature = manifestAttrs.get(ATTR_CONFIG_FOR_SPLIT);
                        if (TextUtils.isEmpty(mForFeature)) mForFeature = null;
                    }
                    int configPartIndex = this.name.lastIndexOf(CONFIG_PREFIX);
                    if (configPartIndex == -1 || (configPartIndex != 0 && this.name.charAt(configPartIndex - 1) != '.')) {
                        this.type = APK_SPLIT_UNKNOWN;
                        return;
                    }
                    mSplitSuffix = this.name.substring(configPartIndex + (CONFIG_PREFIX.length()));
                    if (StaticDataset.ALL_ABIS.containsKey(mSplitSuffix)) {
                        // This split is an ABI
                        this.type = APK_SPLIT_ABI;
                        String abi = StaticDataset.ALL_ABIS.get(mSplitSuffix);
                        int index = ArrayUtils.indexOf(Build.SUPPORTED_ABIS, Objects.requireNonNull(abi));
                        if (index != -1) {
                            this.rank = index;
                            if (mForFeature == null) {
                                // Increment rank for base APK
                                this.rank -= 1000;
                            }
                        }
                    } else if (StaticDataset.DENSITY_NAME_TO_DENSITY.containsKey(mSplitSuffix)) {
                        // This split is for Screen Density
                        this.type = APK_SPLIT_DENSITY;
                        this.rank = Math.abs(StaticDataset.DEVICE_DENSITY - getDensityFromName(mSplitSuffix));
                        if (mForFeature == null) {
                            // Increment rank for base APK
                            this.rank -= 1000;
                        }
                    } else if (LangUtils.isValidLocale(mSplitSuffix)) {
                        // This split is for Locale
                        this.type = APK_SPLIT_LOCALE;
                        Integer rank = StaticDataset.LOCALE_RANKING.get(mSplitSuffix);
                        if (rank != null) {
                            this.rank = rank;
                            if (mForFeature == null) {
                                // Increment rank for base APK
                                this.rank -= 1000;
                            }
                        }
                    } else this.type = APK_SPLIT_UNKNOWN;
                }
            } else {
                this.name = name;
                this.type = APK_SPLIT_UNKNOWN;
                mRequired = mIsolated = false;
            }
        }

        /**
         * Get filename of the entry. This does not necessarily exist as a real file.
         */
        @NonNull
        public String getFileName() {
            if (Paths.exists(mCachedFile)) return mCachedFile.getName();
            if (mZipEntry != null) return FileUtils.getFilenameFromZipEntry(mZipEntry);
            if (Paths.exists(mSource)) return mSource.getName();
            else throw new RuntimeException("Neither zipEntry nor source is defined.");
        }

        /**
         * Get size of the entry.
         */
        public long getFileSize() {
            if (Paths.exists(mCachedFile)) return mCachedFile.length();
            if (mZipEntry != null) return mZipEntry.getSize();
            if (Paths.exists(mSource)) {
                long length = mSource.length();
                return length > 0 ? length : -1;
            }
            else throw new RuntimeException("Neither zipEntry nor source is defined.");
        }

        /**
         * Get size of the entry or {@code -1} if unavailable
         */
        @WorkerThread
        public long getFileSize(boolean signed) {
            try {
                return signed ? getSignedFile().length() : getFileSize();
            } catch (IOException e) {
                return -1;
            } catch (RuntimeException e) {
                return -1;
            }
        }

        @WorkerThread
        public File getFile(boolean signed) throws IOException {
            return signed ? getSignedFile() : getRealCachedFile();
        }

        @WorkerThread
        public InputStream getInputStream(boolean signed) throws IOException {
            return signed ? getSignedInputStream() : getRealInputStream();
        }

        /**
         * Get signed APK file.
         *
         * @throws IOException If the APK cannot be signed or cached.
         */
        private File getSignedFile() throws IOException {
            File realFile = getRealCachedFile();
            if (Paths.exists(mSignedFile)) return mSignedFile;
            // Only a copy that was signed and verified is kept, so a failed attempt isn't reused
            Signer.SignedApk signed = Signer.signCopy(realFile, mFileCache);
            mSignedFile = signed.apk;
            mIdsigFile = signed.idsig;
            return mSignedFile;
        }

        /**
         * Same as {@link #getSignedFile()} except that it returns an {@link InputStream}.
         *
         * @throws IOException If the APK cannot be signed or cached.
         */
        private InputStream getSignedInputStream() throws IOException {
            return new FileInputStream(getSignedFile());
        }

        /**
         * Get the APK file source if it has a physical location.
         *
         * @return Absolute path to the APK file.
         */
        @Nullable
        public String getApkSource() {
            return mSource == null ? null : mSource.getAbsolutePath();
        }

        /**
         * Close this entry i.e. delete the cached files. Called automatically if {@link ApkFile#close()} is called.
         */
        @Override
        public void close() {
            FileUtils.deleteSilently(mCachedFile);
            FileUtils.deleteSilently(mIdsigFile);
            FileUtils.deleteSilently(mSignedFile);
            if (isAppCacheFile(mSource)) {
                FileUtils.deleteSilently(mSource);
            }
        }

        private boolean isAppCacheFile(@Nullable File file) {
            if (file == null) return false;
            try {
                String sourcePath = file.getCanonicalPath();
                String cachePath = FileUtils.getCachePath().getCanonicalPath();
                return sourcePath.equals(cachePath) || sourcePath.startsWith(cachePath + File.separator);
            } catch (IOException e) {
                return false;
            }
        }

        /**
         * Get input stream of the entry. It does not sign the APK based on user preferences. It also does not cache
         * the APK file, but tries to reuse existing cache file.
         *
         * @throws IOException If I/O error occurs.
         */
        @NonNull
        private InputStream getRealInputStream() throws IOException {
            if (Paths.exists(mSource)) return new FileInputStream(mSource);
            if (Paths.exists(mCachedFile)) return new FileInputStream(mCachedFile);
            if (mZipEntry != null) return Objects.requireNonNull(mZipFile).getInputStream(mZipEntry);
            else throw new IOException("Neither zipEntry nor source is defined.");
        }

        /**
         * Get a readable file of the entry, cached if necessary. It does not sign the APK based on user preferences.
         *
         * @throws IOException If an I/O error occurs while caching the APK.
         */
        @WorkerThread
        private File getRealCachedFile() throws IOException {
            if (mSource != null && mSource.canRead() && !mSource.getAbsolutePath().startsWith("/proc/self")) {
                return mSource;
            }
            if (mCachedFile != null) {
                if (mCachedFile.canRead()) {
                    return mCachedFile;
                } else FileUtils.deleteSilently(mCachedFile);
            }
            try (InputStream is = getRealInputStream()) {
                mCachedFile = mFileCache.getCachedFile(is, "apk");
                return Objects.requireNonNull(mCachedFile);
            }
        }

        /**
         * Whether the entry is a required entry i.e. it must be installed along with the base APK.
         */
        public boolean isRequired() {
            return mRequired;
        }

        /**
         * Whether the entry is an isolated entry.
         */
        public boolean isIsolated() {
            return mIsolated;
        }

        /**
         * Get ABI if the split is an ABI split.
         *
         * @return One of {@link VMRuntime#ABI_ARMEABI_V7A}, {@link VMRuntime#ABI_ARM64_V8A}, {@link VMRuntime#ABI_X86},
         * {@link VMRuntime#ABI_X86_64}.
         * @throws RuntimeException     If split is not an ABI split.
         * @throws NullPointerException If the ABI is not valid.
         */
        @NonNull
        public String getAbi() {
            if (type == APK_SPLIT_ABI) {
                return Objects.requireNonNull(StaticDataset.ALL_ABIS.get(mSplitSuffix));
            }
            throw new RuntimeException("Attempt to fetch ABI for invalid apk");
        }

        /**
         * Get density if the split is a density split.
         *
         * @return One of {@link DisplayMetrics#DENSITY_LOW}, {@link DisplayMetrics#DENSITY_MEDIUM},
         * {@link DisplayMetrics#DENSITY_TV}, {@link DisplayMetrics#DENSITY_HIGH}, {@link DisplayMetrics#DENSITY_XHIGH},
         * {@link DisplayMetrics#DENSITY_XXHIGH}, {@link DisplayMetrics#DENSITY_XXXHIGH}.
         * @throws RuntimeException If split is not a density split, or the density is not valid.
         */
        public int getDensity() {
            if (type == APK_SPLIT_DENSITY) {
                return getDensityFromName(mSplitSuffix);
            }
            throw new RuntimeException("Attempt to fetch Density for invalid apk");
        }

        /**
         * Get locale if the split is a locale split. Each locale can belong to multiple regions.
         *
         * @throws RuntimeException     If the split is not a locale split.
         * @throws NullPointerException If the locale is not valid.
         */
        @NonNull
        public Locale getLocale() {
            if (type == APK_SPLIT_LOCALE) {
                return new Locale.Builder().setLanguageTag(Objects.requireNonNull(mSplitSuffix)).build();
            }
            throw new RuntimeException("Attempt to fetch Locale for invalid apk");
        }

        @Nullable
        public String getFeature() {
            if (type == APK_SPLIT_FEATURE) {
                return name;
            }
            return mForFeature;
        }

        public boolean isForFeature() {
            return mForFeature != null;
        }

        /**
         * Whether the split supported by this platform
         */
        public boolean supported() {
            if (type == APK_SPLIT_ABI) {
                // Not all ABIs are supported by all platforms.
                // This can be deduced by checking the rank of the ABI.
                return rank != Integer.MAX_VALUE;
            }
            return true;
        }

        @Override
        @NonNull
        public CharSequence toLocalizedString(@NonNull Context context) {
            CharSequence localizedString = toShortLocalizedString(context);
            SpannableStringBuilder builder = new SpannableStringBuilder()
                    .append(context.getString(R.string.size)).append(LangUtils.getSeparatorString())
                    .append(Formatter.formatFileSize(context, getFileSize()));
            if (isRequired()) {
                builder.append(", ").append(context.getString(R.string.required));
            }
            if (isIsolated()) {
                builder.append(", ").append(context.getString(R.string.isolated));
            }
            if (!supported()) {
                builder.append(", ");
                int start = builder.length();
                builder.append(context.getString(R.string.unsupported_split_apk));
                builder.setSpan(new ForegroundColorSpan(MaterialColors.getColor(context, androidx.appcompat.R.attr.colorError, "null")),
                        start, builder.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            return new SpannableStringBuilder(localizedString).append("\n").append(getSmallerText(builder));
        }

        public CharSequence toShortLocalizedString(Context context) {
            switch (type) {
                case ApkFile.APK_BASE:
                    return context.getString(R.string.base_apk);
                case ApkFile.APK_SPLIT_DENSITY: {
                    String label = SplitLabelResolver.getDensityLabel(mSplitSuffix);
                    if (mForFeature != null) {
                        return context.getString(R.string.density_split_for_feature, label, getDensity(), mForFeature);
                    } else {
                        return context.getString(R.string.density_split_for_base_apk, label, getDensity());
                    }
                }
                case ApkFile.APK_SPLIT_ABI: {
                    String label = SplitLabelResolver.getAbiLabel(getAbi());
                    if (mForFeature != null) {
                        return context.getString(R.string.abi_split_for_feature, label, mForFeature);
                    } else {
                        return context.getString(R.string.abi_split_for_base_apk, label);
                    }
                }
                case ApkFile.APK_SPLIT_LOCALE:
                    if (mForFeature != null) {
                        return context.getString(R.string.locale_split_for_feature, getLocale().getDisplayLanguage(), mForFeature);
                    } else {
                        return context.getString(R.string.locale_split_for_base_apk, getLocale().getDisplayLanguage());
                    }
                case ApkFile.APK_SPLIT_FEATURE:
                    return context.getString(R.string.split_feature_name, name);
                case ApkFile.APK_SPLIT_UNKNOWN:
                case ApkFile.APK_SPLIT:
                    if (mForFeature != null) {
                        return context.getString(R.string.unknown_split_for_feature, name, mForFeature);
                    } else {
                        return context.getString(R.string.unknown_split_for_base_apk, name);
                    }
                default:
                    throw new RuntimeException("Invalid split type.");
            }
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o instanceof String) return name.equals(o);
            if (!(o instanceof Entry)) return false;
            Entry entry = (Entry) o;
            return name.equals(entry.name);
        }

        @Override
        public int hashCode() {
            return Objects.hash(name);
        }
    }

    public static class ApkFileException extends Throwable {
        public ApkFileException(@Nullable String message) {
            super(message);
        }

        public ApkFileException(@Nullable String message, Throwable throwable) {
            super(message, throwable);
        }

        public ApkFileException(Throwable throwable) {
            super(throwable);
        }
    }
}
