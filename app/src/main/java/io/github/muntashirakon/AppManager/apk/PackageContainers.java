// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.Enumeration;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.utils.ContextUtils;
import io.github.muntashirakon.AppManager.utils.FileUtils;
import io.github.muntashirakon.io.IoUtils;
import io.github.muntashirakon.io.Paths;

/**
 * Works out what kind of package a file holds from its contents (#119, #120). Names and MIME types
 * from other apps are only hints: download managers send none or wrong ones, chat apps rename
 * {@code app.apk} to {@code app.apk.1}, and builds arrive zipped.
 */
public final class PackageContainers {
    /** A single APK: a ZIP with AndroidManifest.xml at its root. */
    public static final String APK = "apk";
    /** Split APKs, OBB files or both inside a ZIP (.apks, .zip and the like). */
    public static final String APKS = "apks";
    /** An .xapk: APKs plus a manifest.json. */
    public static final String XAPK = "xapk";

    private static final String XAPK_MANIFEST = "manifest.json";
    // Extensions some apps append to an .apk: WeChat and QQ add .1, .2 and so on, some stores +
    private static final Pattern RENAMED_APK = Pattern.compile(".*\\.apk(\\.\\d+|\\+)$", Pattern.CASE_INSENSITIVE);

    private PackageContainers() {
    }

    /**
     * The container a MIME type suggests, or {@code null} when it says nothing useful. Only a hint:
     * {@link #detect} decides.
     */
    @Nullable
    public static String fromMimeType(@Nullable String mimeType) {
        if (mimeType == null) {
            return null;
        }
        switch (mimeType) {
            case "application/x-apks":
                return APKS;
            case "application/xapk-package-archive":
                return XAPK;
            case "application/vnd.apkm":
                return "apkm";
            case "application/vnd.android.package-archive":
                return APK;
            default:
                return null;
        }
    }

    /**
     * Whether a file by this name is worth offering to install or inspect: package names, renamed
     * APKs, app bundles and plain .zip archives. Opening it still checks what's inside.
     */
    public static boolean mayHoldPackage(@Nullable String name) {
        if (name == null) {
            return false;
        }
        if (fromName(name) != null) {
            return true;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".zip") || lower.endsWith(".aab");
    }

    /**
     * The container a file name suggests, {@code app.apk.1} and {@code app.apk+} included, or
     * {@code null}. Only a hint: {@link #detect} decides.
     */
    @Nullable
    public static String fromName(@Nullable String name) {
        if (name == null) {
            return null;
        }
        int dot = name.lastIndexOf('.');
        if (dot >= 0) {
            String extension = name.substring(dot + 1).toLowerCase(Locale.ROOT);
            if (ApkFile.SUPPORTED_EXTENSIONS.contains(extension)) {
                return extension;
            }
        }
        return RENAMED_APK.matcher(name).matches() ? APK : null;
    }

    /**
     * What the file holds, whatever it's called.
     *
     * @param hint what the name or MIME type said, used only to keep an .xapk an .xapk
     * @throws ApkFile.ApkFileException with a message for the user when it's no package, an
     *                                  archive with no package inside, or an app bundle
     */
    @NonNull
    public static String detect(@NonNull File file, @Nullable String hint) throws ApkFile.ApkFileException {
        ZipFile zipFile;
        try {
            if (!FileUtils.isZip(Paths.get(file))) {
                throw notAPackage();
            }
            zipFile = new ZipFile(file);
        } catch (IOException e) {
            throw notAPackage(e);
        }
        try {
            if (zipFile.getEntry("AndroidManifest.xml") != null) {
                return APK;
            }
            boolean hasApk = false;
            boolean hasObb = false;
            boolean hasXapkManifest = false;
            boolean isAppBundle = false;
            int count = 0;
            Enumeration<? extends ZipEntry> entries = zipFile.entries();
            while (entries.hasMoreElements()) {
                if (++count > ApkFile.MAX_BUNDLE_ZIP_ENTRIES) {
                    throw new ApkFile.ApkFileException("The archive has too many entries.");
                }
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) continue;
                String name = entry.getName();
                String fileName = FileUtils.getFilenameFromZipEntry(entry).toLowerCase(Locale.ROOT);
                if (fileName.endsWith(".apk")) {
                    hasApk = true;
                } else if (fileName.endsWith(".obb")) {
                    hasObb = true;
                } else if (name.equals(XAPK_MANIFEST)) {
                    hasXapkManifest = true;
                } else if (name.equals("BundleConfig.pb") || name.endsWith("/manifest/AndroidManifest.xml")) {
                    // An .aab: protobuf resources and manifests that only aapt2 turns into an APK
                    isAppBundle = true;
                }
            }
            if (hasApk) {
                return hasXapkManifest || XAPK.equals(hint) ? XAPK : APKS;
            }
            if (isAppBundle) {
                throw new ApkFile.ApkFileException(ContextUtils.getContext().getString(R.string.installer_aab_needs_conversion));
            }
            if (hasObb) {
                throw new ApkFile.ApkFileException(ContextUtils.getContext().getString(R.string.installer_obb_without_apk));
            }
            throw new ApkFile.ApkFileException(ContextUtils.getContext().getString(R.string.installer_no_package_in_archive));
        } finally {
            IoUtils.closeQuietly(zipFile);
        }
    }

    @NonNull
    private static ApkFile.ApkFileException notAPackage() {
        return new ApkFile.ApkFileException(ContextUtils.getContext().getString(R.string.installer_not_a_package));
    }

    @NonNull
    private static ApkFile.ApkFileException notAPackage(@NonNull Throwable cause) {
        return new ApkFile.ApkFileException(ContextUtils.getContext().getString(R.string.installer_not_a_package), cause);
    }
}
