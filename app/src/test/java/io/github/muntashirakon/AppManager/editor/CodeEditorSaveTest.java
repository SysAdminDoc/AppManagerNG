// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.editor;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.net.Uri;
import android.os.Looper;

import androidx.annotation.NonNull;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.File;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

import io.github.rosemoe.sora.text.Content;

/**
 * Save and exit used to leave before the save had run, so a failure was never seen and the text was
 * gone. The editor now closes only for a save that was written and read back.
 */
@RunWith(RobolectricTestRunner.class)
public class CodeEditorSaveTest {
    @Rule
    public final TemporaryFolder mTemp = new TemporaryFolder();

    @Test(timeout = 30_000)
    public void saveAndExitClosesOnlyAfterTheSaveReadsBack() throws Exception {
        File file = mTemp.newFile("notes.txt");
        Files.write(file.toPath(), "old\n".getBytes(StandardCharsets.UTF_8));
        CodeEditorViewModel model = modelFor(file);

        model.setExitAfterSave(true);
        CodeEditorViewModel.SaveResult result = save(model, "new text\n");

        assertTrue(result.success);
        assertArrayEquals("new text\n".getBytes(StandardCharsets.UTF_8), Files.readAllBytes(file.toPath()));
        assertTrue(model.consumeExitAfterSave(result.success));
        assertFalse("the request is used once", model.consumeExitAfterSave(true));
    }

    @Test(timeout = 30_000)
    public void aFailedSaveKeepsTheEditorOpenAndTheFileAsItWas() throws Exception {
        File directory = mTemp.newFolder("not-a-file.txt");
        CodeEditorViewModel model = modelFor(directory);

        model.setExitAfterSave(true);
        CodeEditorViewModel.SaveResult result = save(model, "new text\n");

        assertFalse(result.success);
        assertTrue(result.originalIntact);
        assertFalse(model.consumeExitAfterSave(result.success));
        assertTrue(directory.isDirectory());
    }

    @Test
    public void plainTextIsEncodedAsUtf8() throws Exception {
        assertArrayEquals("é\n".getBytes(StandardCharsets.UTF_8),
                CodeEditorViewModel.encode("é\n", CodeEditorViewModel.XML_TYPE_NONE));
    }

    @Test(timeout = 30_000)
    public void windows1251EditOfOneAsciiLetterChangesOnlyThatByte() throws Exception {
        Charset cp1251 = Charset.forName("windows-1251");
        byte[] original = "Привет a\r\nМир\r\n".getBytes(cp1251);
        File file = mTemp.newFile("cyrillic.txt");
        Files.write(file.toPath(), original);
        CodeEditorViewModel model = modelFor(file);

        // First open as default UTF-8 fails strict decode and blocks overwrite.
        Content initial = load(model);
        assertFalse(model.isDecodedCleanly());
        assertFalse(model.canWrite());

        // Reopen with Windows-1251 via Encoding choice.
        Content reopened = reopen(model, cp1251);
        assertTrue(model.isDecodedCleanly());
        assertEquals(cp1251, model.getCharset());
        assertEquals("Привет a\r\nМир\r\n", reopened.toString());

        String edited = reopened.toString().replace('a', 'b');
        CodeEditorViewModel.SaveResult result = save(model, edited);

        assertTrue(result.success);
        byte[] saved = Files.readAllBytes(file.toPath());
        assertEquals(original.length, saved.length);
        int changedBytes = 0;
        int changedIndex = -1;
        for (int i = 0; i < original.length; ++i) {
            if (original[i] != saved[i]) {
                ++changedBytes;
                changedIndex = i;
            }
        }
        assertEquals("Only the edited ASCII byte may change", 1, changedBytes);
        assertEquals((byte) 'a', original[changedIndex]);
        assertEquals((byte) 'b', saved[changedIndex]);
    }

    @Test(timeout = 30_000)
    public void invalidUtf8WithoutPickedEncodingRefusesOverwriteAndLeavesBytesIntact() throws Exception {
        byte[] original = "Привет мир\n".getBytes(Charset.forName("windows-1251"));
        File file = mTemp.newFile("raw_cp1251.txt");
        Files.write(file.toPath(), original);
        CodeEditorViewModel model = modelFor(file);

        load(model);

        assertFalse(model.isDecodedCleanly());
        assertFalse(model.canWrite());
        CodeEditorViewModel.SaveResult result = save(model, "anything");
        assertFalse(result.success);
        assertTrue(result.originalIntact);
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
    }

    @Test(timeout = 30_000)
    public void utf8AndUtf16BomsSurviveSave() throws Exception {
        byte[] utf8Bom = new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] utf8Body = "hello\n".getBytes(StandardCharsets.UTF_8);
        byte[] utf8WithBom = concat(utf8Bom, utf8Body);
        File utf8File = mTemp.newFile("utf8_bom.txt");
        Files.write(utf8File.toPath(), utf8WithBom);

        CodeEditorViewModel utf8Model = modelFor(utf8File);
        Content utf8Content = load(utf8Model);
        assertTrue(utf8Model.isDecodedCleanly());
        assertEquals("hello\n", utf8Content.toString());
        assertTrue(save(utf8Model, "hello!\n").success);
        assertArrayEquals(concat(utf8Bom, "hello!\n".getBytes(StandardCharsets.UTF_8)),
                Files.readAllBytes(utf8File.toPath()));

        byte[] utf16LeBom = new byte[]{(byte) 0xFF, (byte) 0xFE};
        byte[] utf16Body = "Привет a\n".getBytes(StandardCharsets.UTF_16LE);
        File utf16File = mTemp.newFile("utf16le_bom.txt");
        Files.write(utf16File.toPath(), concat(utf16LeBom, utf16Body));

        CodeEditorViewModel utf16Model = modelFor(utf16File);
        Content utf16Content = load(utf16Model);
        assertTrue(utf16Model.isDecodedCleanly());
        assertEquals(StandardCharsets.UTF_16LE, utf16Model.getCharset());
        assertEquals("Привет a\n", utf16Content.toString());
        assertTrue(save(utf16Model, "Привет b\n").success);
        assertArrayEquals(concat(utf16LeBom, "Привет b\n".getBytes(StandardCharsets.UTF_16LE)),
                Files.readAllBytes(utf16File.toPath()));
    }

    @Test(timeout = 30_000)
    public void unmappableCharacterInPickedEncodingFailsWithoutCorruptingFile() throws Exception {
        Charset cp1251 = Charset.forName("windows-1251");
        byte[] original = "Привет\n".getBytes(cp1251);
        File file = mTemp.newFile("strict_cp1251.txt");
        Files.write(file.toPath(), original);
        CodeEditorViewModel model = modelFor(file);

        reopen(model, cp1251);
        // Japanese kanji cannot be represented in Windows-1251.
        CodeEditorViewModel.SaveResult result = save(model, "Привет 日本語\n");
        assertFalse(result.success);
        assertTrue(result.originalIntact);
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
    }

    @Test(timeout = 30_000)
    public void saveAsPreservesCharsetAndBomForSubsequentSaves() throws Exception {
        byte[] bom = new byte[]{(byte) 0xFF, (byte) 0xFE};
        File originalFile = mTemp.newFile("orig.txt");
        Files.write(originalFile.toPath(), concat(bom, "hello".getBytes(StandardCharsets.UTF_16LE)));
        File copyFile = mTemp.newFile("copy.txt");

        CodeEditorViewModel model = modelFor(originalFile);
        load(model);
        assertEquals(StandardCharsets.UTF_16LE, model.getCharset());

        // Simulate Save As targeting a new URI while preserving the active encoding and BOM.
        model.setOptions(new CodeEditorFragment.Options.Builder().setUri(Uri.fromFile(copyFile)).build(), true);
        CodeEditorViewModel.SaveResult result = save(model, "world");

        assertTrue(result.success);
        assertEquals(StandardCharsets.UTF_16LE, model.getCharset());
        assertArrayEquals(concat(bom, "world".getBytes(StandardCharsets.UTF_16LE)),
                Files.readAllBytes(copyFile.toPath()));
    }

    @NonNull
    private static byte[] concat(@NonNull byte[] a, @NonNull byte[] b) {
        byte[] out = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    @NonNull
    private static Content load(@NonNull CodeEditorViewModel model) throws InterruptedException {
        List<Content> contents = new ArrayList<>();
        model.getContentLiveData().observeForever(contents::add);
        model.loadFileContentIfAvailable();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (contents.isEmpty() && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(10);
        }
        assertFalse("content should load", contents.isEmpty());
        return contents.get(contents.size() - 1);
    }

    @NonNull
    private static Content reopen(@NonNull CodeEditorViewModel model, @NonNull Charset charset)
            throws InterruptedException {
        List<Content> contents = new ArrayList<>();
        int baseline = model.getContentLiveData().getValue() != null ? 1 : 0;
        model.getContentLiveData().observeForever(contents::add);
        model.reopenWithCharset(charset);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (contents.size() <= baseline && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(10);
        }
        assertTrue("reopen should emit new content", contents.size() > baseline);
        return contents.get(contents.size() - 1);
    }

    @NonNull
    private static CodeEditorViewModel modelFor(@NonNull File file) {
        CodeEditorViewModel model = new CodeEditorViewModel(RuntimeEnvironment.getApplication());
        model.setOptions(new CodeEditorFragment.Options.Builder().setUri(Uri.fromFile(file)).build());
        return model;
    }

    @NonNull
    private static CodeEditorViewModel.SaveResult save(@NonNull CodeEditorViewModel model, @NonNull String text)
            throws InterruptedException {
        List<CodeEditorViewModel.SaveResult> results = new ArrayList<>();
        model.getSaveFileLiveData().observeForever(results::add);
        model.saveFile(new Content(text), null);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (results.isEmpty() && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(10);
        }
        assertEquals(1, results.size());
        return results.get(0);
    }
}
