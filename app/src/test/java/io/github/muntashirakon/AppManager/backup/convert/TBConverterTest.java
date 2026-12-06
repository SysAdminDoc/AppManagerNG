// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.backup.convert;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

import io.github.muntashirakon.AppManager.backup.BackupException;
import io.github.muntashirakon.AppManager.backup.BackupItems;
import io.github.muntashirakon.AppManager.backup.BackupUtils;
import io.github.muntashirakon.AppManager.backup.MetadataManager;
import io.github.muntashirakon.AppManager.backup.struct.BackupMetadataV5;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.utils.TarUtilsTest;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;
import io.github.muntashirakon.test.CachedAppContext;

@RunWith(RobolectricTestRunner.class)
public class TBConverterTest {
    private static final String PACKAGE_NAME_FULL = "dnsfilter.android";
    private static final String PACKAGE_NAME_APK_INT = "org.billthefarmer.editor";
    private static final String PACKAGE_NAME_INT = "ca.cmetcalfe.locationshare";
    private static final String PACKAGE_NAME_APK = "ademar.textlauncher";

    private final ClassLoader classLoader = getClass().getClassLoader();
    private File backupLocation;
    private String mPreviousVolume;

    @Test
    public void parseBackupTimeFromFilenameUsesTitaniumBackupTimestamp() throws Exception {
        long expected = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT)
                .parse("20210529-164214")
                .getTime();

        assertEquals(expected, TBConverter.parseBackupTimeFromFilename(
                "dnsfilter.android-20210529-164214.properties", 123L));
    }

    @Test
    public void parseBackupTimeFromFilenameFallsBackForInvalidFilename() {
        assertEquals(456L, TBConverter.parseBackupTimeFromFilename("dnsfilter.android.properties", 456L));
        assertEquals(789L, TBConverter.parseBackupTimeFromFilename(
                "dnsfilter.android-20210231-164214.properties", 789L));
    }

    @Test
    public void convertRejectsMalformedVersionCode() throws Exception {
        File propFile = File.createTempFile("bad.version-20210529-164214", ".properties");
        try {
            Properties prop = new Properties();
            prop.setProperty("app_label", "Bad Version");
            prop.setProperty("app_version_name", "1.0");
            prop.setProperty("app_version_code", "not-a-number");
            prop.setProperty("app_apk_md5", "deadbeef");
            prop.setProperty("app_apk_codec", "BZIP2");
            try (FileOutputStream os = new FileOutputStream(propFile)) {
                prop.store(os, null);
            }

            try {
                new TBConverter(Paths.get(propFile)).convert();
                fail("Expected BackupException");
            } catch (BackupException e) {
                assertEquals("Invalid Titanium Backup property app_version_code: not-a-number",
                        e.getMessage());
            }
        } finally {
            //noinspection ResultOfMethodCallIgnored
            propFile.delete();
        }
    }

    @Test
    public void convertToleratesCorruptIcon() throws Exception {
        File propFile = File.createTempFile("has.badicon-20210529-164214", ".properties");
        try {
            Properties prop = new Properties();
            prop.setProperty("app_label", "Icon App");
            prop.setProperty("app_version_name", "1.0");
            prop.setProperty("app_version_code", "42");
            prop.setProperty("app_apk_md5", "deadbeef");
            prop.setProperty("app_apk_codec", "BZIP2");
            // Malformed base64 — Base64.decode throws unchecked IllegalArgumentException.
            prop.setProperty("app_gui_icon", "!!!not-valid-base64!!!");
            try (FileOutputStream os = new FileOutputStream(propFile)) {
                prop.store(os, null);
            }

            try {
                new TBConverter(Paths.get(propFile)).convert();
            } catch (IllegalArgumentException e) {
                fail("A corrupt icon must not abort the whole import: " + e);
            } catch (BackupException expected) {
                // Acceptable: a later stage (e.g. missing APK payload in this fixture) can still
                // fail — the point is that the icon no longer throws before readPropFile returns.
            }
        } finally {
            //noinspection ResultOfMethodCallIgnored
            propFile.delete();
        }
    }

    @Before
    public void setUp() {
        // This test's own context and settings, so an earlier test's backup folder can't leak in
        CachedAppContext.forgetWithPrefs();
        mPreviousVolume = Prefs.Storage.getVolumePath().toString();
        Prefs.Storage.setVolumePath("file:///tmp");
        Paths.get("/tmp/AppManager").delete();
        assert classLoader != null;
        backupLocation = new File(classLoader.getResource(TBConverter.PATH_SUFFIX).getFile());
    }

    @After
    public void tearDown() {
        Paths.get("/tmp/AppManager").delete();
        Prefs.Storage.setVolumePath(mPreviousVolume);
        CachedAppContext.forgetWithPrefs();
    }

    @Test
    public void convertFullTest() throws BackupException, IOException {
        final List<String> internalStorage = Arrays.asList("code_cache/",
                "code_cache/com.android.opengl.shaders_cache");
        final List<String> externalStorage = Arrays.asList("files/",
                "files/PersonalDNSFilter/",
                "files/PersonalDNSFilter/dnsfilter.conf",
                "files/PersonalDNSFilter/additionalHosts.txt",
                "files/PersonalDNSFilter/VERSION.TXT",
                "files/PersonalDNSFilter/log/",
                "files/PersonalDNSFilter/log/trafficlog/",
                "files/PersonalDNSFilter/log/trafficlog/trafficlog_0.log",
                "files/PersonalDNSFilter/FILTERHOSTS.TXT.idx/",
                "files/PersonalDNSFilter/FILTERHOSTS.TXT.idx/IDX_VERSION",
                "files/PersonalDNSFilter/FILTERHOSTS.TXT.idx/idx0",
                "files/PersonalDNSFilter/FILTERHOSTS.TXT.idx/idx1",
                "files/PersonalDNSFilter/FILTERHOSTS.TXT.idx/idx2",
                "files/PersonalDNSFilter/FILTERHOSTS.TXT.idx/idx3",
                "files/PersonalDNSFilter/FILTERHOSTS.TXT.idx/idx4",
                "files/PersonalDNSFilter/FILTERHOSTS.TXT.idx/idx5",
                "files/PersonalDNSFilter/FILTERHOSTS.TXT.idx/idx6",
                "files/PersonalDNSFilter/FILTERHOSTS.TXT.idx/idx7",
                "files/PersonalDNSFilter/FILTERHOSTS.TXT.idx/idx8",
                "files/PersonalDNSFilter/FILTERHOSTS.TXT.idx/idx9",
                "files/PersonalDNSFilter/FILTERHOSTS.TXT.idx/idx10",
                "files/PersonalDNSFilter/FILTERHOSTS.TXT.idx/idx11",
                "files/PersonalDNSFilter/FILTERHOSTS.TXT.idx/idx12",
                "files/PersonalDNSFilter/FILTERHOSTS.TXT.idx/idx13",
                "files/PersonalDNSFilter/FILTERHOSTS.TXT.idx/idx14",
                "files/PersonalDNSFilter/FILTERHOSTS.TXT",
                "files/PersonalDNSFilter/FILTERHOSTS.TXT.DLD_CNT");
        Collections.sort(internalStorage);
        Collections.sort(externalStorage);
        Path propFile = Paths.get(new File(backupLocation, PACKAGE_NAME_FULL + "-20210529-164214.properties"));
        TBConverter tbConvert = new TBConverter(propFile);
        tbConvert.convert();
        Path newBackupLocation = Prefs.Storage.getAppManagerDirectory()
                .findFile(BackupItems.BACKUP_DIRECTORY)
                .listFiles()[0];
        BackupItems.BackupItem backupItem = BackupItems.findBackupItem(BackupUtils.getV5RelativeDir(newBackupLocation.getName()));
        // Verify source
        BackupMetadataV5 metadataV5 = backupItem.getMetadata();
        assertEquals(MetadataManager.getCurrentBackupMetaVersion(), metadataV5.info.version);
        assertEquals("TB", metadataV5.metadata.backupName);
        assertEquals(TBConverter.parseBackupTimeFromFilename(propFile.getName(), propFile.lastModified()),
                metadataV5.info.backupTime);
        assertEquals(Collections.singletonList("base.apk"), TarUtilsTest.getFileNamesGZip(
                Arrays.asList(backupItem.getSourceFiles())));
        List<String> files = TarUtilsTest.getFileNamesGZip(
                Arrays.asList(backupItem.getDataFiles(0)));
        Collections.sort(files);
        assertEquals(internalStorage, files);
        files = TarUtilsTest.getFileNamesGZip(
                Arrays.asList(backupItem.getDataFiles(1)));
        Collections.sort(files);
        assertEquals(externalStorage, files);
    }

    @Test
    public void convertApkInternalStorageTest() throws BackupException, IOException {
        final List<String> internalStorage = Arrays.asList("code_cache/",
                "code_cache/com.android.opengl.shaders_cache",
                "shared_prefs/",
                "shared_prefs/org.billthefarmer.editor_preferences.xml");
        Collections.sort(internalStorage);
        Path propFile = Paths.get(new File(backupLocation, PACKAGE_NAME_APK_INT + "-20210529-164210.properties"));
        TBConverter tbConvert = new TBConverter(propFile);
        tbConvert.convert();
        Path newBackupLocation = Prefs.Storage.getAppManagerDirectory()
                .findFile(BackupItems.BACKUP_DIRECTORY)
                .listFiles()[0];
        BackupItems.BackupItem backupItem = BackupItems.findBackupItem(BackupUtils.getV5RelativeDir(newBackupLocation.getName()));
        // Verify source
        BackupMetadataV5 metadataV5 = backupItem.getMetadata();
        assertEquals(MetadataManager.getCurrentBackupMetaVersion(), metadataV5.info.version);
        assertEquals("TB", metadataV5.metadata.backupName);
        assertEquals(Collections.singletonList("base.apk"), TarUtilsTest.getFileNamesGZip(
                Arrays.asList(backupItem.getSourceFiles())));
        List<String> files = TarUtilsTest.getFileNamesGZip(
                Arrays.asList(backupItem.getDataFiles(0)));
        Collections.sort(files);
        assertEquals(internalStorage, files);
        assertFalse(newBackupLocation.hasFile("data1.tar.gz.0"));
    }

    @Test
    public void convertInternalStorageOnlyTest() throws BackupException, IOException {
        final List<String> internalStorage = Arrays.asList("code_cache/",
                "code_cache/com.android.opengl.shaders_cache",
                "shared_prefs/",
                "shared_prefs/ca.cmetcalfe.locationshare_preferences.xml",
                "shared_prefs/_has_set_default_values.xml");
        Collections.sort(internalStorage);
        Path propFile = Paths.get(new File(backupLocation, PACKAGE_NAME_INT + "-20210529-164219.properties"));
        TBConverter tbConvert = new TBConverter(propFile);
        tbConvert.convert();
        Path newBackupLocation = Prefs.Storage.getAppManagerDirectory()
                .findFile(BackupItems.BACKUP_DIRECTORY)
                .listFiles()[0];
        BackupItems.BackupItem backupItem = BackupItems.findBackupItem(BackupUtils.getV5RelativeDir(newBackupLocation.getName()));
        // Verify source
        BackupMetadataV5 metadataV5 = backupItem.getMetadata();
        assertEquals(MetadataManager.getCurrentBackupMetaVersion(), metadataV5.info.version);
        assertEquals("TB", metadataV5.metadata.backupName);
        List<String> files = TarUtilsTest.getFileNamesGZip(
                Arrays.asList(backupItem.getDataFiles(0)));
        Collections.sort(files);
        assertEquals(internalStorage, files);
        assertFalse(newBackupLocation.hasFile("source.tar.gz.0"));
        assertFalse(newBackupLocation.hasFile("data1.tar.gz.0"));
    }

    @Test
    public void convertApkOnlyTest() throws BackupException, IOException {
        Path propFile = Paths.get(new File(backupLocation, PACKAGE_NAME_APK + "-20210530-111646.properties"));
        TBConverter tbConvert = new TBConverter(propFile);
        tbConvert.convert();
        Path newBackupLocation = Prefs.Storage.getAppManagerDirectory()
                .findFile(BackupItems.BACKUP_DIRECTORY)
                .listFiles()[0];
        BackupItems.BackupItem backupItem = BackupItems.findBackupItem(BackupUtils.getV5RelativeDir(newBackupLocation.getName()));
        // Verify source
        BackupMetadataV5 metadataV5 = backupItem.getMetadata();
        assertEquals(MetadataManager.getCurrentBackupMetaVersion(), metadataV5.info.version);
        assertEquals("TB", metadataV5.metadata.backupName);
        assertEquals(Collections.singletonList("base.apk"), TarUtilsTest.getFileNamesGZip(
                Arrays.asList(backupItem.getSourceFiles())));
        assertFalse(newBackupLocation.hasFile("data0.tar.gz.0"));
        assertFalse(newBackupLocation.hasFile("data1.tar.gz.0"));
    }
}
