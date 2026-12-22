// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.net.Uri;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.j256.simplemagic.ContentType;
import io.github.muntashirakon.AppManager.apk.parser.AndroidBinXmlDecoder;
import io.github.muntashirakon.AppManager.fm.FmProvider;
import io.github.muntashirakon.io.IoUtils;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;
import io.github.muntashirakon.io.fs.VirtualFileSystem;
import io.github.rosemoe.sora.text.Content;

@RunWith(RobolectricTestRunner.class)
public class CodeEditorApkCompileSdkTest {
    private static final int ORIGINAL_APP_ID = 0x7f0902c2;
    /** Private framework dimen status_bar_height in API 35 (disputed across SDKs). */
    private static final int API35_STATUS_BAR_HEIGHT = 0x010502fb;
    private static final Pattern NAMED_STATUS_BAR_HEIGHT = Pattern.compile("@\\*?(android:)?dimen/status_bar_height");

    @Rule
    public TemporaryFolder mTemp = new TemporaryFolder();

    @Test(timeout = 15_000)
    public void layoutInsideApi35ApkDecodesPrivateFrameworkRefWhileStandaloneKeepsRawId() throws Exception {
        byte[] api35Manifest = readResource("xml/framework_ref_api35.bin.xml");
        byte[] layoutBytes = readResource("xml/test_layout.bin.xml");
        replaceIntLe(layoutBytes, ORIGINAL_APP_ID, API35_STATUS_BAR_HEIGHT);

        // 1. Standalone layout file keeps the no-metadata rules (disputed private ID stays hex)
        File standaloneFile = mTemp.newFile("standalone_layout.xml");
        try (FileOutputStream fos = new FileOutputStream(standaloneFile)) {
            fos.write(layoutBytes);
        }
        String standaloneDecoded = loadInEditor(Uri.fromFile(standaloneFile));
        assertTrue("Standalone layout must keep raw hex ID: " + standaloneDecoded,
                standaloneDecoded.contains("@0x010502fb"));
        assertFalse("Standalone layout must not guess private ref: " + standaloneDecoded,
                NAMED_STATUS_BAR_HEIGHT.matcher(standaloneDecoded).find());

        // 2. Same layout inside an APK with an API 35 manifest decodes with compile SDK 35
        File apkFile = mTemp.newFile("fixture_api35.apk");
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(apkFile))) {
            zos.putNextEntry(new ZipEntry("AndroidManifest.xml"));
            zos.write(api35Manifest);
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("res/layout/test_layout.xml"));
            zos.write(layoutBytes);
            zos.closeEntry();
        }

        Uri mountPoint = Uri.fromFile(apkFile);
        int vfsId = VirtualFileSystem.mount(mountPoint, Paths.get(apkFile), ContentType.ZIP.getMimeType());
        try {
            Uri vfsLayoutUri = VirtualFileSystem.getUri(vfsId, "/res/layout/test_layout.xml");
            Path vfsLayoutPath = Paths.get(vfsLayoutUri);
            assertEquals(35, CodeEditorViewModel.resolveApkCompileSdk(vfsLayoutPath));
            assertEquals(35, CodeEditorViewModel.resolveApkCompileSdk(
                    Paths.get(FmProvider.getContentUri(vfsLayoutPath))));
            assertEquals(AndroidBinXmlDecoder.UNKNOWN_COMPILE_SDK,
                    CodeEditorViewModel.resolveApkCompileSdk(Paths.get(standaloneFile)));

            String apkDecoded = loadInEditor(vfsLayoutUri);
            assertTrue("APK layout must decode status_bar_height using APK manifest compile SDK 35: " + apkDecoded,
                    NAMED_STATUS_BAR_HEIGHT.matcher(apkDecoded).find());
        } finally {
            VirtualFileSystem.unmount(vfsId);
        }
    }

    private static String loadInEditor(Uri uri) throws InterruptedException {
        Application app = ApplicationProvider.getApplicationContext();
        CodeEditorViewModel vm = new CodeEditorViewModel(app);
        vm.setOptions(new CodeEditorFragment.Options.Builder()
                .setUri(uri)
                .build());
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Content> observed = new AtomicReference<>();
        vm.getContentLiveData().observeForever(content -> {
            observed.set(content);
            latch.countDown();
        });
        vm.loadFileContentIfAvailable();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (latch.getCount() > 0 && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(10);
        }
        assertEquals("Timed out waiting for editor content", 0, latch.getCount());
        assertNotNull("Editor content should load", observed.get());
        return observed.get().toString();
    }

    private static byte[] readResource(String path) throws IOException {
        try (InputStream is = Objects.requireNonNull(
                CodeEditorApkCompileSdkTest.class.getClassLoader()).getResourceAsStream(path)) {
            assertNotNull("Missing test resource: " + path, is);
            return IoUtils.readFully(is, -1, true);
        }
    }

    private static void replaceIntLe(byte[] data, int from, int to) {
        ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int replaced = 0;
        for (int i = 0; i <= data.length - 4; ++i) {
            if (buf.getInt(i) == from) {
                buf.putInt(i, to);
                ++replaced;
            }
        }
        assertTrue("Expected at least one occurrence of 0x" + Integer.toHexString(from), replaced > 0);
    }
}
