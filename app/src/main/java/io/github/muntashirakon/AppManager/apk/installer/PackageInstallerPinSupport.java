// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.installer;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import java.io.File;
import java.io.FileInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import io.github.muntashirakon.AppManager.apk.ApkFile;
import io.github.muntashirakon.AppManager.sync.lan.ApkSigners;
import io.github.muntashirakon.AppManager.apk.signing.Signer;
import io.github.muntashirakon.AppManager.apk.signing.SignerPinCheck;
import io.github.muntashirakon.AppManager.apk.signing.SignerPinStore;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.self.filecache.FileCache;
import io.github.muntashirakon.io.Path;

/**
 * Stateless APK signer-pinning, package-name parsing, and signed-copy streaming helpers extracted
 * from {@link PackageInstallerCompat}.
 */
final class PackageInstallerPinSupport {
    private static final String TAG = PackageInstallerCompat.TAG;

    /** One signer pin check: the SHA-256 of the checked APKs, or {@code null} when nothing is pinned. */
    interface PinCheck {
        @WorkerThread
        @Nullable
        String run() throws SignerPinCheck.Blocked;
    }

    private PackageInstallerPinSupport() {
    }

    @Nullable
    static File baseApkOf(@NonNull Path[] apkFiles) {
        Path base = apkFiles.length == 1 ? apkFiles[0] : null;
        for (Path apkFile : apkFiles) {
            if ("base.apk".equals(apkFile.getName())) {
                base = apkFile;
                break;
            }
        }
        return base != null ? base.getFile() : null;
    }

    @WorkerThread
    @Nullable
    static String declaredPackageOf(@NonNull Context context, @NonNull Path[] apkFiles) {
        PackageManager pm = context.getPackageManager();
        for (Path apkFile : apkFiles) {
            File file = apkFile.getFile();
            PackageInfo info = file != null ? pm.getPackageArchiveInfo(file.getAbsolutePath(), 0) : null;
            if (info == null) {
                info = parseCopyOf(pm, apkFile);
            }
            if (info != null) {
                return info.packageName;
            }
        }
        return null;
    }

    @WorkerThread
    @Nullable
    private static PackageInfo parseCopyOf(@NonNull PackageManager pm, @NonNull Path apkFile) {
        File copy = null;
        try {
            try (InputStream in = apkFile.openInputStream()) {
                copy = SignerPinCheck.privateCopyOf(in);
            } catch (IOException | SecurityException e) {
                Log.w(TAG, "Install: could not read %s for its package.", e, apkFile.getName());
                return null;
            }
            return pm.getPackageArchiveInfo(copy.getAbsolutePath(), 0);
        } finally {
            if (copy != null) {
                SignerPinCheck.deleteCopy(copy);
            }
        }
    }

    @NonNull
    static List<ApkFile.Entry> selectedEntriesOf(@NonNull ApkFile apkFile,
                                                 @NonNull List<String> selectedSplitIds) {
        List<ApkFile.Entry> selectedEntries = new ArrayList<>();
        for (ApkFile.Entry entry : apkFile.getEntries()) {
            if (selectedSplitIds.contains(entry.id)) {
                selectedEntries.add(entry);
            }
        }
        return selectedEntries;
    }

    @NonNull
    static List<SignerPinCheck.Source> pinSourcesOf(@NonNull List<ApkFile.Entry> entries,
                                                    boolean signApkFiles) {
        List<SignerPinCheck.Source> sources = new ArrayList<>(entries.size());
        for (ApkFile.Entry entry : entries) {
            sources.add(new SignerPinCheck.Source() {
                @NonNull
                @Override
                public String getName() {
                    return entry.getFileName();
                }

                @NonNull
                @Override
                public InputStream openInputStream() throws IOException {
                    return entry.getInputStream(signApkFiles);
                }
            });
        }
        return sources;
    }

    @NonNull
    static List<SignerPinCheck.Source> pinSourcesOf(@NonNull Path[] apkFiles, boolean signApkFiles) {
        List<SignerPinCheck.Source> sources = new ArrayList<>(apkFiles.length);
        for (Path apkFile : apkFiles) {
            sources.add(new SignerPinCheck.Source() {
                @NonNull
                @Override
                public String getName() {
                    return apkFile.getName();
                }

                @NonNull
                @Override
                public InputStream openInputStream() throws IOException {
                    return signApkFiles ? openSignedCopy(apkFile) : apkFile.openInputStream();
                }
            });
        }
        return sources;
    }

    @NonNull
    private static FileCache newFileCache() throws IOException {
        try {
            return new FileCache();
        } catch (IllegalStateException e) {
            throw new IOException("Could not create the file cache", e);
        }
    }

    @WorkerThread
    @NonNull
    static InputStream openSignedCopy(@NonNull Path apkFile) throws IOException {
        FileCache cache = newFileCache();
        boolean handedOver = false;
        try {
            File copy;
            try (InputStream in = apkFile.openInputStream()) {
                copy = cache.getCachedFile(in, "apk");
            }
            InputStream signed = new FilterInputStream(new FileInputStream(Signer.signCopy(copy, cache).apk)) {
                @Override
                public void close() throws IOException {
                    try {
                        super.close();
                    } finally {
                        cache.close();
                    }
                }
            };
            handedOver = true;
            return signed;
        } finally {
            if (!handedOver) {
                cache.close();
            }
        }
    }

    @WorkerThread
    @Nullable
    static String signerPinRefusal(@NonNull Context context, @NonNull ApkFile apkFile,
                                   @NonNull List<String> selectedSplitIds, boolean signApkFiles) {
        String packageName = Objects.requireNonNull(apkFile.getPackageName());
        List<ApkFile.Entry> entries = selectedEntriesOf(apkFile, selectedSplitIds);
        return signerPinRefusal(() -> checkPins(context, packageName, entries, signApkFiles));
    }

    @WorkerThread
    @Nullable
    static String signerPinRefusal(@NonNull Context context, @NonNull Path[] apkFiles,
                                   @NonNull String packageName, boolean signApkFiles) {
        return signerPinRefusal(() -> checkPins(context, packageName, apkFiles, signApkFiles));
    }

    @WorkerThread
    @Nullable
    static String checkPins(@NonNull Context context, @NonNull String packageName,
                            @NonNull List<ApkFile.Entry> entries, boolean signApkFiles)
            throws SignerPinCheck.Blocked {
        return SignerPinCheck.check(Collections.singletonList(packageName), pinSourcesOf(entries, signApkFiles),
                new SignerPinStore(context), ApkSigners.VERIFIED_FILE_READER);
    }

    @WorkerThread
    @Nullable
    static String checkPins(@NonNull Context context, @NonNull String packageName,
                            @NonNull Path[] apkFiles, boolean signApkFiles)
            throws SignerPinCheck.Blocked {
        return SignerPinCheck.check(packageName, () -> declaredPackageOf(context, apkFiles),
                pinSourcesOf(apkFiles, signApkFiles), new SignerPinStore(context), ApkSigners.VERIFIED_FILE_READER);
    }

    @WorkerThread
    @Nullable
    private static String signerPinRefusal(@NonNull PinCheck check) {
        try {
            check.run();
            return null;
        } catch (SignerPinCheck.Blocked e) {
            Log.w(TAG, "Install: %s", e.getMessage());
            return e.getMessage();
        }
    }
}
