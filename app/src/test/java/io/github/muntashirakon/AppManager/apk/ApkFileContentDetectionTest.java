// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import io.github.muntashirakon.io.IoUtils;
import io.github.muntashirakon.test.TestApks;

/**
 * Packages open by what they hold, not by what a sharing app calls them (#119, #120). Download
 * managers hand out content URIs with no name, no size, a wrong type or a one-way stream; chat apps
 * rename an .apk to .apk.1; builds come zipped.
 */
@RunWith(RobolectricTestRunner.class)
public class ApkFileContentDetectionTest {
    private static final String AUTHORITY = "test.downloads.provider";
    private static final String APK_MIME = "application/vnd.android.package-archive";
    private static final String OCTET = "application/octet-stream";
    private static final String FIXTURE_PACKAGE = "io.github.muntashirakon.AppManager";

    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    private final List<ApkFile> mOpened = new ArrayList<>();

    @Before
    public void setUp() {
        DownloadProvider.sServed.clear();
        Robolectric.setupContentProvider(DownloadProvider.class, AUTHORITY);
    }

    @After
    public void tearDown() {
        for (ApkFile apkFile : mOpened) {
            apkFile.close();
        }
        DownloadProvider.sServed.clear();
    }

    @Test
    public void aUriWithNoNameNoSizeAndNoTypeOpensByContent() throws Throwable {
        Uri uri = serve("1", apk("com.example.nameless"), null, null, null, false);
        assertEquals("com.example.nameless", open(uri, null).getPackageName());
    }

    @Test
    public void aUriNamedWithoutApkAndTypedWronglyOpensByContent() throws Throwable {
        Uri uri = serve("2", apk("com.example.wrongtype"), "download_8812", 0L, "text/plain", false);
        assertEquals("com.example.wrongtype", open(uri, "text/plain").getPackageName());
    }

    @Test
    public void anApkRenamedByAChatAppOpens() throws Throwable {
        Uri dotOne = serve("3", apk("com.example.chat.one"), "app.apk.1", null, OCTET, false);
        Uri plus = serve("4", apk("com.example.chat.plus"), "app.apk+", null, OCTET, false);
        assertEquals("com.example.chat.one", open(dotOne, OCTET).getPackageName());
        assertEquals("com.example.chat.plus", open(plus, OCTET).getPackageName());
    }

    @Test
    public void aStreamOnlyProviderWithAOneTimeReadStillOpens() throws Throwable {
        Uri uri = serve("5", apk("com.example.stream"), "stream.apk", null, APK_MIME, true);
        ApkFile apkFile = open(uri, APK_MIME);
        assertEquals("com.example.stream", apkFile.getPackageName());
        // Everything after the open reads the private copy, never the provider again
        assertEquals(1, DownloadProvider.opens("5"));
        assertTrue(apkFile.getBaseEntry().getFile(false).isFile());
    }

    @Test
    public void aZipHoldingOneApkOpensAsAPackage() throws Throwable {
        Map<String, byte[]> entries = new HashMap<>();
        entries.put("build/outputs/app-release.apk", apk("com.example.zipped"));
        entries.put("README.txt", "build output".getBytes());
        Uri uri = serve("6", zip(entries), "artifact.zip", null, "application/zip", false);
        assertEquals("com.example.zipped", open(uri, "application/zip").getPackageName());
    }

    @Test
    public void aZipHoldingSplitApksAndObbOpensAsABundle() throws Throwable {
        Map<String, byte[]> entries = unzipFixture();
        entries.put("Android/obb/" + FIXTURE_PACKAGE + "/main.1.obb", new byte[]{1, 2, 3});
        Uri uri = serve("7", zip(entries), "AppManager.zip", null, "application/zip", false);
        ApkFile apkFile = open(uri, "application/zip");
        assertEquals(FIXTURE_PACKAGE, apkFile.getPackageName());
        assertTrue(apkFile.isSplit());
        assertTrue(apkFile.hasObb());
    }

    @Test
    public void aBundleNamedAndTypedAsAnApkOpensAsABundle() throws Throwable {
        Uri uri = serve("8", zip(unzipFixture()), "AppManager.apk", null, APK_MIME, false);
        ApkFile apkFile = open(uri, APK_MIME);
        assertEquals(FIXTURE_PACKAGE, apkFile.getPackageName());
        assertTrue(apkFile.isSplit());
    }

    @Test
    public void aZipWithNoPackageInsideSaysSo() throws Exception {
        Map<String, byte[]> entries = new HashMap<>();
        entries.put("photos/cat.jpg", new byte[]{(byte) 0xff, (byte) 0xd8, 0});
        Uri uri = serve("9", zip(entries), "photos.zip", null, "application/zip", false);
        Context context = RuntimeEnvironment.getApplication();
        int messageId = context.getResources().getIdentifier("installer_no_package_in_archive", "string",
                context.getPackageName());
        assertNotEquals("The no-package message is missing", 0, messageId);
        try {
            open(uri, "application/zip");
            fail("A zip with no package must not open");
        } catch (ApkFile.ApkFileException e) {
            assertEquals(context.getString(messageId), e.getMessage());
        }
    }

    @Test
    public void aFileThatIsNotAnArchiveSaysItIsNotAPackage() throws Exception {
        Uri uri = serve("10", "just some text".getBytes(), "notes.apk", null, APK_MIME, false);
        Context context = RuntimeEnvironment.getApplication();
        int messageId = context.getResources().getIdentifier("installer_not_a_package", "string",
                context.getPackageName());
        assertNotEquals("The not-a-package message is missing", 0, messageId);
        try {
            open(uri, APK_MIME);
            fail("Plain text must not open as a package");
        } catch (ApkFile.ApkFileException e) {
            assertEquals(context.getString(messageId), e.getMessage());
        }
    }

    @NonNull
    private ApkFile open(@NonNull Uri uri, @Nullable String mimeType) throws ApkFile.ApkFileException {
        int key = ApkFile.createInstance(uri, mimeType);
        ApkFile apkFile = ApkFile.getInstance(key);
        assertNotNull(apkFile);
        mOpened.add(apkFile);
        return apkFile;
    }

    @NonNull
    private byte[] apk(@NonNull String packageName) throws IOException {
        File file = TestApks.unsigned(temporaryFolder.newFile(packageName + ".apk"), packageName, 21, 36);
        return Files.readAllBytes(file.toPath());
    }

    @NonNull
    private static byte[] zip(@NonNull Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    @NonNull
    private static Map<String, byte[]> unzipFixture() throws IOException {
        Map<String, byte[]> entries = new HashMap<>();
        ClassLoader classLoader = ApkFileContentDetectionTest.class.getClassLoader();
        assertNotNull(classLoader);
        try (InputStream in = classLoader.getResourceAsStream("AppManager_v2.5.22.apks");
             java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                IoUtils.copy(zip, out);
                entries.put(entry.getName(), out.toByteArray());
            }
        }
        return entries;
    }

    @NonNull
    private Uri serve(@NonNull String id, @NonNull byte[] content, @Nullable String displayName,
                      @Nullable Long size, @Nullable String mimeType, boolean streamOnly) throws IOException {
        File file = temporaryFolder.newFile("served-" + id);
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(content);
        }
        DownloadProvider.sServed.put(id, new Served(file, displayName, size, mimeType, streamOnly));
        return Uri.parse("content://" + AUTHORITY + "/files/" + id);
    }

    private static final class Served {
        final File file;
        @Nullable
        final String displayName;
        @Nullable
        final Long size;
        @Nullable
        final String mimeType;
        final boolean streamOnly;
        int opens;

        Served(@NonNull File file, @Nullable String displayName, @Nullable Long size, @Nullable String mimeType,
               boolean streamOnly) {
            this.file = file;
            this.displayName = displayName;
            this.size = size;
            this.mimeType = mimeType;
            this.streamOnly = streamOnly;
        }
    }

    /**
     * Behaves like a download manager's FileProvider: it reports only the columns it has, may
     * report a wrong type, and a stream-only file gives no whole-file descriptor and serves a
     * single read.
     */
    public static class DownloadProvider extends ContentProvider {
        static final Map<String, Served> sServed = new HashMap<>();

        static int opens(@NonNull String id) {
            Served served = sServed.get(id);
            return served != null ? served.opens : 0;
        }

        @Override
        public boolean onCreate() {
            return true;
        }

        @Nullable
        @Override
        public Cursor query(@NonNull Uri uri, @Nullable String[] projection, @Nullable String selection,
                            @Nullable String[] selectionArgs, @Nullable String sortOrder) {
            Served served = sServed.get(uri.getLastPathSegment());
            if (served == null) return null;
            List<String> columns = new ArrayList<>();
            List<Object> values = new ArrayList<>();
            String[] wanted = projection != null ? projection
                    : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
            for (String column : wanted) {
                if (OpenableColumns.DISPLAY_NAME.equals(column) && served.displayName != null) {
                    columns.add(column);
                    values.add(served.displayName);
                } else if (OpenableColumns.SIZE.equals(column) && served.size != null) {
                    columns.add(column);
                    values.add(served.size);
                }
            }
            MatrixCursor cursor = new MatrixCursor(columns.toArray(new String[0]));
            if (!columns.isEmpty()) {
                cursor.addRow(values.toArray());
            }
            return cursor;
        }

        @Nullable
        @Override
        public String getType(@NonNull Uri uri) {
            Served served = sServed.get(uri.getLastPathSegment());
            return served != null ? served.mimeType : null;
        }

        @Nullable
        @Override
        public ParcelFileDescriptor openFile(@NonNull Uri uri, @NonNull String mode) throws FileNotFoundException {
            Served served = sServed.get(uri.getLastPathSegment());
            if (served == null) throw new FileNotFoundException(uri.toString());
            if (served.streamOnly && served.opens > 0) {
                throw new FileNotFoundException("Read grant already used: " + uri);
            }
            ++served.opens;
            return ParcelFileDescriptor.open(served.file, ParcelFileDescriptor.MODE_READ_ONLY);
        }

        @Nullable
        @Override
        public AssetFileDescriptor openAssetFile(@NonNull Uri uri, @NonNull String mode) throws FileNotFoundException {
            Served served = sServed.get(uri.getLastPathSegment());
            if (served != null && served.streamOnly) {
                // A part of a file, so openFileDescriptor refuses it while openInputStream reads it
                return new AssetFileDescriptor(openFile(uri, mode), 0, served.file.length());
            }
            return super.openAssetFile(uri, mode);
        }

        @Nullable
        @Override
        public Uri insert(@NonNull Uri uri, @Nullable ContentValues values) {
            return null;
        }

        @Override
        public int delete(@NonNull Uri uri, @Nullable String selection, @Nullable String[] selectionArgs) {
            return 0;
        }

        @Override
        public int update(@NonNull Uri uri, @Nullable ContentValues values, @Nullable String selection,
                          @Nullable String[] selectionArgs) {
            return 0;
        }
    }
}
