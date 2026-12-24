// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.sharedpref;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.xmlpull.v1.XmlPullParserException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import io.github.muntashirakon.io.Paths;

@RunWith(RobolectricTestRunner.class)
public class SharedPrefsLoadErrorTest {
    private Application mApp;
    private java.nio.file.Path mTempDir;

    @Before
    public void setUp() throws IOException {
        mApp = ApplicationProvider.getApplicationContext();
        mTempDir = Files.createTempDirectory("appmanagerng-shared-prefs-err");
    }

    @After
    public void tearDown() throws IOException {
        if (mTempDir == null) {
            return;
        }
        try (java.util.stream.Stream<java.nio.file.Path> paths = Files.walk(mTempDir)) {
            paths.sorted((a, b) -> b.compareTo(a))
                    .forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (IOException ignored) {
                        }
                    });
        }
    }

    @Test
    public void malformedXmlShowsLoadErrorDisablesEditAndLeavesFileUnchangedOnSave() throws Exception {
        byte[] original = "<map><string name=\"broken\">unterminated".getBytes(StandardCharsets.UTF_8);
        java.nio.file.Path file = mTempDir.resolve("broken.xml");
        Files.write(file, original);

        SharedPrefsViewModel vm = new SharedPrefsViewModel(mApp);
        vm.setSharedPrefsFile(Paths.get(file.toFile()));
        vm.loadSharedPrefsSync();
        shadowOf(Looper.getMainLooper()).idle();

        assertFalse("Editing/saving must be disabled when parse fails", vm.canEditAndSave());
        assertNotNull("Load error reason must be posted", vm.getLoadErrorLiveData().getValue());
        assertNull("Map LiveData must not receive an empty map on parse error",
                vm.getSharedPrefsMapLiveData().getValue());

        vm.add("new_key", "should_not_write");
        assertFalse(vm.isModified());
        assertFalse("writeSharedPrefs must refuse to overwrite unreadable file", vm.writeSharedPrefsSync());
        assertArrayEquals("Original bytes must remain untouched", original, Files.readAllBytes(file));
    }

    @Test
    public void badNumberValueIsCaughtAsParseErrorAndNeverOverwritesFile() throws Exception {
        byte[] original = "<map><int name=\"count\" value=\"not-a-number\" /></map>".getBytes(StandardCharsets.UTF_8);
        java.nio.file.Path file = mTempDir.resolve("bad_int.xml");
        Files.write(file, original);

        SharedPrefsViewModel vm = new SharedPrefsViewModel(mApp);
        vm.setSharedPrefsFile(Paths.get(file.toFile()));
        vm.loadSharedPrefsSync();
        shadowOf(Looper.getMainLooper()).idle();

        assertFalse(vm.canEditAndSave());
        String error = vm.getLoadErrorLiveData().getValue();
        assertNotNull(error);
        assertTrue(error, error.contains("count") || error.contains("not-a-number"));
        assertFalse(vm.writeSharedPrefsSync());
        assertArrayEquals(original, Files.readAllBytes(file));
    }

    @Test
    public void missingValueAttributeFailsInsteadOfSilentlyDroppingEntry() throws Exception {
        byte[] missingInt = "<map><int name=\"missing_val\" /></map>".getBytes(StandardCharsets.UTF_8);
        assertThrows(XmlPullParserException.class, () ->
                SharedPrefsUtil.readSharedPref(new ByteArrayInputStream(missingInt)));

        byte[] missingLong = "<map><long name=\"missing_long\" /></map>".getBytes(StandardCharsets.UTF_8);
        assertThrows(XmlPullParserException.class, () ->
                SharedPrefsUtil.readSharedPref(new ByteArrayInputStream(missingLong)));

        byte[] missingFloat = "<map><float name=\"missing_float\" /></map>".getBytes(StandardCharsets.UTF_8);
        assertThrows(XmlPullParserException.class, () ->
                SharedPrefsUtil.readSharedPref(new ByteArrayInputStream(missingFloat)));

        byte[] missingBool = "<map><boolean name=\"missing_bool\" /></map>".getBytes(StandardCharsets.UTF_8);
        assertThrows(XmlPullParserException.class, () ->
                SharedPrefsUtil.readSharedPref(new ByteArrayInputStream(missingBool)));

        byte[] invalidBool = "<map><boolean name=\"bad_bool\" value=\"maybe\" /></map>".getBytes(StandardCharsets.UTF_8);
        assertThrows(XmlPullParserException.class, () ->
                SharedPrefsUtil.readSharedPref(new ByteArrayInputStream(invalidBool)));

        byte[] unknownTag = "<map><double name=\"ratio\" value=\"1.5\" /></map>".getBytes(StandardCharsets.UTF_8);
        assertThrows(XmlPullParserException.class, () ->
                SharedPrefsUtil.readSharedPref(new ByteArrayInputStream(unknownTag)));

        byte[] unterminatedSet = "<map><set name=\"items\"><string>a</string>".getBytes(StandardCharsets.UTF_8);
        assertThrows(XmlPullParserException.class, () ->
                SharedPrefsUtil.readSharedPref(new ByteArrayInputStream(unterminatedSet)));
    }

    @Test
    public void validEmptyMapStillAllowsEditingAndSaving() throws Exception {
        byte[] original = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map />"
                .getBytes(StandardCharsets.UTF_8);
        java.nio.file.Path file = mTempDir.resolve("empty.xml");
        Files.write(file, original);

        SharedPrefsViewModel vm = new SharedPrefsViewModel(mApp);
        vm.setSharedPrefsFile(Paths.get(file.toFile()));
        vm.loadSharedPrefsSync();
        shadowOf(Looper.getMainLooper()).idle();

        assertTrue(vm.canEditAndSave());
        assertNull(vm.getLoadErrorLiveData().getValue());
        vm.add("hello", "world");
        assertTrue(vm.writeSharedPrefsSync());
        assertEquals("world", SharedPrefsUtil.readSharedPref(
                new ByteArrayInputStream(Files.readAllBytes(file))).get("hello"));
    }
}
