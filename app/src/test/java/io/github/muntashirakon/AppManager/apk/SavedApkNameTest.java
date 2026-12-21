// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowToast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import io.github.muntashirakon.AppManager.apk.installer.FileNameChecksum;
import io.github.muntashirakon.AppManager.utils.AppPref;
import io.github.muntashirakon.AppManager.utils.DigestUtils;
import io.github.muntashirakon.io.IoUtils;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;
import io.github.muntashirakon.test.CachedAppContext;

/**
 * Saved APKs can be named with their native code ABIs and the start of their SHA-256 (#44). The
 * checksum is of the very bytes saved under that name, so the installer can check it later.
 */
@RunWith(RobolectricTestRunner.class)
public class SavedApkNameTest {
    @Rule
    public TemporaryFolder mTemp = new TemporaryFolder();

    @Test
    public void theAbiTokenNamesTheNativeCodeOrSaysUniversal() {
        assertEquals("universal", ApkUtils.abiToken(Collections.<String>emptyList()));
        assertEquals("arm64-v8a", ApkUtils.abiToken(Collections.singletonList("arm64-v8a")));
        assertEquals("arm64-v8a+armeabi-v7a", ApkUtils.abiToken(Arrays.asList("armeabi-v7a", "arm64-v8a")));
        assertEquals("x86_64+x86", ApkUtils.abiToken(Arrays.asList("x86", "x86_64")));
        assertEquals("arm64-v8a+armeabi-v7a+armeabi",
                ApkUtils.abiToken(Arrays.asList("armeabi", "armeabi-v7a", "arm64-v8a")));
        assertEquals("arm64-v8a+riscv64", ApkUtils.abiToken(Arrays.asList("riscv64", "arm64-v8a")));
        // Every common ABI is as good as none: it runs anywhere
        assertEquals("universal", ApkUtils.abiToken(Arrays.asList("x86", "arm64-v8a", "x86_64", "armeabi-v7a")));
        assertEquals("universal",
                ApkUtils.abiToken(Arrays.asList("x86", "arm64-v8a", "x86_64", "armeabi-v7a", "armeabi")));
    }

    @Test
    public void theAbisComeFromTheBaseApkAndItsAbiSplits() throws IOException {
        File base = zip("base.apk", "AndroidManifest.xml", "classes.dex", "lib/arm64-v8a/libfoo.so");
        File abiSplit = zip("split_config.x86_64.apk", "AndroidManifest.xml", "lib/x86_64/libfoo.so");
        File densitySplit = zip("split_config.xxhdpi.apk", "AndroidManifest.xml", "res/drawable-xxhdpi/a.png");

        assertEquals("arm64-v8a+x86_64",
                ApkUtils.abiToken(ApkUtils.nativeAbisOf(Arrays.asList(base, abiSplit, densitySplit))));
        assertEquals("universal",
                ApkUtils.abiToken(ApkUtils.nativeAbisOf(Collections.singletonList(zip("plain.apk", "classes.dex")))));
    }

    @Test
    public void theNewTokensFillInAndOldFormatsStayTheSame() {
        assertEquals("Example_1.0_arm64-v8a_0f3a9c7b",
                ApkUtils.formatApkFilename("%label%_%version%_%abi%_%sha256_short%", "Example", "com.example",
                        "1.0", 1, 35, 23, "2026-11-21", "arm64-v8a", "0f3a9c7b"));
        assertEquals("Example_1.0",
                ApkUtils.formatApkFilename("%label%_%version%", "Example", "com.example", "1.0", 1, 35, 23,
                        "2026-11-21", "arm64-v8a", "0f3a9c7b"));
        assertEquals(ApkUtils.formatApkFilename("%label%_%version%", "Example", "com.example", "1.0", 1, 35, 23,
                        "2026-11-21"),
                ApkUtils.formatApkFilename("%label%_%version%", "Example", "com.example", "1.0", 1, 35, 23,
                        "2026-11-21", "arm64-v8a", "0f3a9c7b"));
    }

    @Test
    public void theShortChecksumIsOfTheBytesSavedUnderThatName() throws IOException {
        Path dir = Paths.get(mTemp.newFolder("apks"));
        byte[] first = "first build".getBytes(StandardCharsets.UTF_8);
        String sha = DigestUtils.getHexDigest(DigestUtils.SHA_256, first);

        Path saved = save(dir, "%label%_%sha256_short%", first);

        assertEquals("Example_" + sha.substring(0, 8) + ".apk", saved.getName());
        assertArrayEquals(first, read(saved));
        assertEquals("Nothing else is left in the folder", 1, dir.listFiles().length);
        try (InputStream in = saved.openInputStream()) {
            assertEquals(FileNameChecksum.Verdict.MATCHES, FileNameChecksum.check(saved.getName(), in));
        }

        Path second = save(dir, "%label%_%sha256_short%", "second build".getBytes(StandardCharsets.UTF_8));
        assertNotEquals(saved.getName(), second.getName());
        assertEquals(2, dir.listFiles().length);
    }

    @Test
    public void sameNameWithDifferentBytesKeepsOldFileAndWritesNumberedCopy() throws IOException {
        Path dir = Paths.get(mTemp.newFolder("apks"));
        byte[] first = "version one".getBytes(StandardCharsets.UTF_8);
        byte[] second = "version two".getBytes(StandardCharsets.UTF_8);
        byte[] third = "version three".getBytes(StandardCharsets.UTF_8);

        ApkUtils.SaveResult r1 = saveResult(dir, "%label%", null, first);
        ApkUtils.SaveResult r2 = saveResult(dir, "%label%", null, second);
        ApkUtils.SaveResult r3 = saveResult(dir, "%label%", null, third);

        assertFalse(r1.alreadySaved);
        assertFalse(r2.alreadySaved);
        assertFalse(r3.alreadySaved);
        assertEquals("Example.apk", r1.path.getName());
        assertEquals("Example (2).apk", r2.path.getName());
        assertEquals("Example (3).apk", r3.path.getName());
        assertArrayEquals(first, read(dir.findFile("Example.apk")));
        assertArrayEquals(second, read(dir.findFile("Example (2).apk")));
        assertArrayEquals(third, read(dir.findFile("Example (3).apk")));
        assertEquals(3, dir.listFiles().length);
    }

    @Test
    public void sameNameWithSameSha256KeepsExistingFileWithoutWritingDuplicate() throws IOException {
        Path dir = Paths.get(mTemp.newFolder("apks"));
        byte[] payload = "identical apk bytes".getBytes(StandardCharsets.UTF_8);
        String sha = DigestUtils.getHexDigest(DigestUtils.SHA_256, payload);

        ApkUtils.SaveResult initial = saveResult(dir, "%label%", null, payload);
        assertFalse(initial.alreadySaved);
        assertEquals("Example.apk", initial.path.getName());

        // Precomputed SHA-256 (plain APK path) skips writing altogether
        AtomicBoolean writerCalled = new AtomicBoolean(false);
        ApkUtils.SaveResult duplicatePrecomputed = ApkUtils.saveNamedResult(dir, "%label%", s -> "Example",
                ApkUtils.EXT_APK, sha, out -> writerCalled.set(true));
        assertTrue(duplicatePrecomputed.alreadySaved);
        assertFalse("Writer must not be called when precomputed SHA-256 matches existing file", writerCalled.get());
        assertEquals("Example.apk", duplicatePrecomputed.path.getName());
        assertEquals(1, dir.listFiles().length);

        // Unprecomputed path (e.g. .apks bundle) also detects matching SHA-256 and leaves existing untouched
        ApkUtils.SaveResult duplicateBundle = saveResult(dir, "%label%", null, payload);
        assertTrue(duplicateBundle.alreadySaved);
        assertEquals("Example.apk", duplicateBundle.path.getName());
        assertArrayEquals(payload, read(dir.findFile("Example.apk")));
        assertEquals(1, dir.listFiles().length);
    }

    @Test
    public void checksumFormatPreservesCollidingDifferentFileWithNumberedCopyAndDedupsIdentical() throws IOException {
        Path dir = Paths.get(mTemp.newFolder("apks"));
        byte[] first = "first build".getBytes(StandardCharsets.UTF_8);
        String sha = DigestUtils.getHexDigest(DigestUtils.SHA_256, first);
        byte[] stale = "stale".getBytes(StandardCharsets.UTF_8);
        try (OutputStream out = dir.createNewFile("Example_" + sha.substring(0, 8) + ".apk", null)
                .openOutputStream()) {
            out.write(stale);
        }

        ApkUtils.SaveResult numbered = saveResult(dir, "%label%_%sha256_short%", null, first);
        assertFalse(numbered.alreadySaved);
        assertEquals("Example_" + sha.substring(0, 8) + " (2).apk", numbered.path.getName());
        assertArrayEquals(stale, read(dir.findFile("Example_" + sha.substring(0, 8) + ".apk")));
        assertArrayEquals(first, read(numbered.path));
        assertEquals(2, dir.listFiles().length);

        // Saving the same bytes again matches the numbered copy and does not create (3)
        ApkUtils.SaveResult deduped = saveResult(dir, "%label%_%sha256_short%", sha, first);
        assertTrue(deduped.alreadySaved);
        assertEquals("Example_" + sha.substring(0, 8) + " (2).apk", deduped.path.getName());
        assertEquals(2, dir.listFiles().length);
    }

    @Test
    public void withoutTheChecksumTokenTheFileIsWrittenUnderItsName() throws IOException {
        Path dir = Paths.get(mTemp.newFolder("apks"));
        List<String> writtenTo = new ArrayList<>();
        byte[] bytes = "plain".getBytes(StandardCharsets.UTF_8);

        Path saved = ApkUtils.saveNamed(dir, "%label%", sha -> "Example", ApkUtils.EXT_APK, out -> {
            writtenTo.add(out.getName());
            try (OutputStream os = out.openOutputStream()) {
                os.write(bytes);
            }
        });

        assertEquals("Example.apk", saved.getName());
        assertEquals(Collections.singletonList("Example.apk"), writtenTo);
        assertArrayEquals(bytes, read(saved));
    }

    @Test
    public void theDefaultFormatHasTheAbiAndChecksum() {
        // Fresh settings, so a format another test left can't stand in for the default
        CachedAppContext.forgetWithPrefs();
        try {
            assertEquals("%label%_%abi%_%version%_%sha256_short%",
                    AppPref.getString(AppPref.PrefKey.PREF_SAVED_APK_FORMAT_STR));
        } finally {
            CachedAppContext.forgetWithPrefs();
        }
    }

    @Test
    public void aCyrillicLabelStaysInTheName() throws Exception {
        // Was "_1.2.3_0f3a9c7b" trimmed to "1.2.3_0f3a9c7b": the label was taken out letter by letter
        String maps = new String(new int[]{0x041A, 0x0430, 0x0440, 0x0442, 0x044B}, 0, 5);
        assertEquals(maps + "_universal_1.2.3_0f3a9c7b",
                baseName("%label%_%abi%_%version%_%sha256_short%", maps));
        String chinese = new String(new int[]{0x5730, 0x56FE}, 0, 2);
        assertEquals(chinese + "_1.2.3", baseName("%label%_%version%", chinese));
    }

    @Test
    public void onlyWhatAFileSystemRefusesIsTakenOut() throws Exception {
        assertEquals("A_B_C_D_E_F_G_H_I", baseName("%label%", "A/B\\C:D*E?F\"G<H>I"));
        assertEquals("Price $5 (beta) & more", baseName("%label%", "Price $5 (beta) & more"));
        // A run of refused characters is one underscore; dots and spaces at the ends go
        assertEquals("Evil_App", baseName("%label%", " ../..:Evil*/App?. "));
        // Control characters and the marks that flip text direction, which can make "gpj.exe" show as "exe.jpg"
        String flipped = "photo" + new String(new int[]{0x202E}, 0, 1) + "gpj";
        assertEquals("photo_gpj", baseName("%label%", flipped));
        assertEquals("a_b", baseName("%label%", "a" + (char) 7 + "b"));
        // Nothing left of the label: the package name
        assertEquals("com.example", baseName("%label%", "///"));
        assertEquals("CON_file", baseName("%label%", "CON"));
    }

    @Test
    public void aLongUnicodeNameIsCutBetweenTwoLetters() throws Exception {
        int[] codePoints = new int[200];
        Arrays.fill(codePoints, 0x0416);
        String name = baseName("%label%", new String(codePoints, 0, codePoints.length));
        int bytes = name.getBytes(StandardCharsets.UTF_8).length;
        assertEquals("Two bytes a letter, cut between two of them", 0, bytes % 2);
        assertEquals(bytes / 2, name.length());
        assertTrue(bytes + ApkUtils.EXT_APKS.length() <= 255);
        assertTrue(bytes > 200);
    }

    /**
     * {@code ApkUtils.apkBaseName}, which names every saved and shared APK.
     */
    @NonNull
    private static String baseName(@NonNull String format, @NonNull String label) throws Exception {
        Method method = ApkUtils.class.getMethod("apkBaseName", String.class, String.class, String.class,
                String.class, long.class, int.class, Integer.class, String.class, String.class, String.class);
        return (String) method.invoke(null, format, label, "com.example", "1.2.3", 1L, 35, 23, "2026-12-05",
                "universal", "0f3a9c7b");
    }

    @NonNull
    private static Path save(@NonNull Path dir, @NonNull String format, @NonNull byte[] bytes) throws IOException {
        return saveResult(dir, format, null, bytes).path;
    }

    @NonNull
    private static ApkUtils.SaveResult saveResult(@NonNull Path dir, @NonNull String format,
                                                  @androidx.annotation.Nullable String precomputedSha256,
                                                  @NonNull byte[] bytes) throws IOException {
        return ApkUtils.saveNamedResult(dir, format, sha -> ApkUtils.formatApkFilename(format, "Example", "com.example",
                "1.0", 1, 35, 23, "2026-11-21", "universal", sha), ApkUtils.EXT_APK, precomputedSha256, out -> {
            try (OutputStream os = out.openOutputStream()) {
                os.write(bytes);
            }
        });
    }

    @NonNull
    private static byte[] read(@NonNull Path path) throws IOException {
        try (InputStream in = path.openInputStream()) {
            return IoUtils.readFully(in, -1, true);
        }
    }

    @NonNull
    private File zip(@NonNull String name, @NonNull String... entries) throws IOException {
        File file = new File(mTemp.newFolder(), name);
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            for (String entry : entries) {
                zip.putNextEntry(new ZipEntry(entry));
                zip.write(1);
                zip.closeEntry();
            }
        }
        return file;
    }
}
