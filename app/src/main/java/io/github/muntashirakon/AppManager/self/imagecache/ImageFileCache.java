// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.self.imagecache;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.utils.DigestUtils;
import io.github.muntashirakon.AppManager.utils.FileUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.io.IoUtils;

class ImageFileCache {
    private static final long MAX_AGE_MS = 604_800_000L; // 7 days
    private static final long MAX_DISK_CACHE_BYTES = 32L * 1024L * 1024L; // 32 MiB
    private static final Pattern SAFE_NAME = Pattern.compile("[A-Za-z0-9._-]{1,200}");

    private final File mCacheDir;

    public ImageFileCache() {
        mCacheDir = new File(FileUtils.getCachePath(), "images");
        if (!mCacheDir.mkdirs() && !mCacheDir.isDirectory()) {
            throw new IllegalStateException("Could not create cache. Is this OS broken?");
        }
    }

    @NonNull
    private File ensureCacheDir() throws IOException {
        if (!mCacheDir.mkdirs() && !mCacheDir.isDirectory()) {
            throw new IOException("Could not create image cache dir: " + mCacheDir);
        }
        return mCacheDir;
    }

    private static long expiryCutoffMillis() {
        return System.currentTimeMillis() - MAX_AGE_MS;
    }

    public void putImage(@NonNull String name, @NonNull InputStream inputStream) throws IOException {
        File dir = ensureCacheDir();
        File iconFile = getImageFile(dir, name);
        File tmpFile = File.createTempFile("img_", ".tmp", dir);
        boolean moved = false;
        try {
            try (OutputStream os = new FileOutputStream(tmpFile)) {
                IoUtils.copy(inputStream, os);
            }
            moved = tmpFile.renameTo(iconFile);
            if (!moved) {
                try (FileInputStream in = new FileInputStream(tmpFile);
                     OutputStream out = new FileOutputStream(iconFile)) {
                    IoUtils.copy(in, out);
                }
            }
        } finally {
            if (!moved) {
                FileUtils.deleteSilently(tmpFile);
            }
        }
    }

    public void putImage(@NonNull String name, @NonNull Drawable drawable) throws IOException {
        putImage(name, UIUtils.getBitmapFromDrawable(drawable));
    }

    public void putImage(@NonNull String name, @NonNull Bitmap bitmap) throws IOException {
        File dir = ensureCacheDir();
        File iconFile = getImageFile(dir, name);
        File tmpFile = File.createTempFile("img_", ".tmp", dir);
        boolean moved = false;
        try {
            try (OutputStream os = new FileOutputStream(tmpFile)) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, os);
                os.flush();
            }
            moved = tmpFile.renameTo(iconFile);
            if (!moved) {
                try (FileInputStream in = new FileInputStream(tmpFile);
                     OutputStream out = new FileOutputStream(iconFile)) {
                    IoUtils.copy(in, out);
                }
            }
        } finally {
            if (!moved) {
                FileUtils.deleteSilently(tmpFile);
            }
        }
    }

    @Nullable
    public Bitmap getImage(@NonNull String name) {
        File iconFile = getImageFile(mCacheDir, name);
        if (iconFile.lastModified() >= expiryCutoffMillis()) {
            try (FileInputStream fis = new FileInputStream(iconFile)) {
                return BitmapFactory.decodeStream(fis);
            } catch (IOException e) {
                return null;
            }
        }
        return null;
    }

    @Nullable
    public Drawable getImageDrawable(@NonNull String name) {
        File iconFile = getImageFile(mCacheDir, name);
        if (iconFile.lastModified() >= expiryCutoffMillis()) {
            try (FileInputStream fis = new FileInputStream(iconFile)) {
                return Drawable.createFromStream(fis, name);
            } catch (IOException e) {
                return null;
            }
        }
        return null;
    }

    @VisibleForTesting
    @NonNull
    static File getImageFile(@NonNull File dir, @NonNull String name) {
        // A plain name (package names, most tags) stays as it is, so existing cache files keep
        // working. Anything else is hashed: a character swap like "/" or "+" to "_" would map two
        // names (two non-Latin share-target labels, two Base64 tags) to one file and one icon.
        String safeName;
        if (SAFE_NAME.matcher(name).matches() && !".".equals(name) && !"..".equals(name)) {
            safeName = name;
        } else {
            safeName = "img_" + DigestUtils.getHexDigest(DigestUtils.SHA_256,
                    name.getBytes(StandardCharsets.UTF_8));
        }
        return new File(dir, safeName + ".png");
    }

    public void clear() {
        File[] files = mCacheDir.listFiles();
        if (files == null) return;
        long cutoff = expiryCutoffMillis();
        int count = 0;
        long totalBytes = 0L;
        java.util.List<File> retained = new java.util.ArrayList<>(files.length);
        for (File f : files) {
            if (f.lastModified() < cutoff) {
                if (f.delete()) ++count;
            } else {
                totalBytes += f.length();
                retained.add(f);
            }
        }
        if (totalBytes > MAX_DISK_CACHE_BYTES) {
            retained.sort((a, b) -> Long.compare(a.lastModified(), b.lastModified()));
            for (File f : retained) {
                if (totalBytes <= MAX_DISK_CACHE_BYTES) break;
                long len = f.length();
                if (f.delete()) {
                    totalBytes -= len;
                    ++count;
                }
            }
        }
        Log.d("Cache", "Deleted %d images.", count);
    }
}
