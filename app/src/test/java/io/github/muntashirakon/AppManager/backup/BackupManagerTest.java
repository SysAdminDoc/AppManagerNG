// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.backup;

import static org.junit.Assert.*;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.LooperMode;

import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

import io.github.muntashirakon.AppManager.BuildConfig;
import io.github.muntashirakon.AppManager.apk.signing.SignerPin;
import io.github.muntashirakon.AppManager.apk.signing.SignerPinStore;
import io.github.muntashirakon.AppManager.backup.struct.BackupMetadataV5;
import io.github.muntashirakon.AppManager.backup.struct.BackupOpOptions;
import io.github.muntashirakon.AppManager.backup.struct.DeleteOpOptions;
import io.github.muntashirakon.AppManager.backup.struct.RestoreOpOptions;
import io.github.muntashirakon.AppManager.batchops.BatchOpsManager;
import io.github.muntashirakon.AppManager.batchops.struct.BatchBackupOptions;
import io.github.muntashirakon.AppManager.db.utils.AppDb;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.utils.ContextUtils;
import io.github.muntashirakon.AppManager.utils.DigestUtils;
import io.github.muntashirakon.AppManager.utils.RoboUtils;
import io.github.muntashirakon.AppManager.utils.TarUtils;
import io.github.muntashirakon.test.CachedAppContext;
import io.github.muntashirakon.test.shadows.ShadowPackageManagerCompat;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.INSTRUMENTATION_TEST)
public class BackupManagerTest {
    private static final int DATA_EXTRAS_AND_RULES = BackupFlags.BACKUP_INT_DATA | BackupFlags.BACKUP_EXT_DATA
            | BackupFlags.BACKUP_EXTRAS | BackupFlags.BACKUP_RULES;

    private final ClassLoader classLoader = getClass().getClassLoader();
    private Path rscBackupPath;
    private Path tmpBackupPath;
    private int mDefaultMetaVersion;
    private String mPreviousVolume;

    @Before
    public void setUp() {
        // This test's own context and settings: the folders tearDown empties are then this test's, never
        // those of a context an earlier test left behind (whose cache other tests still use).
        CachedAppContext.forgetWithPrefs();
        assert classLoader != null;
        mDefaultMetaVersion = MetadataManager.getCurrentBackupMetaVersion();
        rscBackupPath = Paths.get(classLoader.getResource("backups/v4").getFile());
        tmpBackupPath = Paths.get(RoboUtils.getTestBaseDir());
        mPreviousVolume = Prefs.Storage.getVolumePath().toString();
        ShadowPackageManagerCompat.resetClearApplicationUserDataCalls();
        ShadowPackageManagerCompat.resetPackageInfo();
    }

    @After
    public void tearDown() {
        BackupOp.setPostWriteBackupHook(null);
        RestoreOp.setDirectoryCommandHook(null);
        MetadataManager.setCurrentBackupMetaVersion(mDefaultMetaVersion);
        ShadowPackageManagerCompat.resetClearApplicationUserDataCalls();
        ShadowPackageManagerCompat.resetPackageInfo();
        for (Path path : tmpBackupPath.listFiles()) {
            path.delete();
        }
        Prefs.Storage.setVolumePath(mPreviousVolume);
        CachedAppContext.forgetWithPrefs();
    }

    @Test
    public void testBackupV5Default() throws BackupException, IOException {
        MetadataManager.setCurrentBackupMetaVersion(5);
        // First run restore
        testRestoreV4Default();
        // Do backup
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        BackupManager bm = new BackupManager();
        BackupOpOptions options = new BackupOpOptions("dnsfilter.android", 0, 1110, null, true);
        bm.backup(options, null);
        Path[] backupPaths = Prefs.Storage.getAppManagerDirectory().findFile(BackupItems.BACKUP_DIRECTORY).listFiles();
        assertEquals(1, backupPaths.length);
        Path backupPath = backupPaths[0];
        String backupUuid = backupPath.getName();
        assertTrue(BackupUtils.isUuid(backupUuid));
        BackupItems.BackupItem backupItem = BackupItems.findBackupItem(BackupUtils.getV5RelativeDir(backupUuid));
        assertEquals(1, backupItem.getSourceFiles().length);
        assertEquals(1, backupItem.getDataFiles(0).length);
        assertEquals(1, backupItem.getDataFiles(1).length);
        assertTrue(backupItem.getIconFile().exists());
        assertTrue(backupItem.isV5AndUp());
        assertTrue(backupItem.getMetadataV5File(false).exists());
        assertTrue(backupItem.getInfoFile().exists());
        BackupMetadataV5 metadata = backupItem.getMetadata();
        assertNull(metadata.metadata.backupName);
        assertEquals(0, metadata.info.userId);
        assertEquals(MetadataManager.getCurrentBackupMetaVersion(), metadata.info.version);
        assertTrue(metadata.isBaseBackup());
        assertEquals("dnsfilter.android", metadata.metadata.packageName);
        assertEquals(2, metadata.metadata.dataDirs.length);
        assertEquals(BuildConfig.APPLICATION_ID, metadata.metadata.installer);
        assertFalse(metadata.metadata.isSplitApk);
        assertTrue(metadata.metadata.isVerified());
        assertEquals(0, metadata.metadata.verificationFailedFiles);
        bm.verify(BackupUtils.getV5RelativeDir(backupUuid));
    }

    @Test
    public void testBackupV5Custom() throws BackupException, IOException {
        MetadataManager.setCurrentBackupMetaVersion(5);
        // First run restore
        testRestoreV4Default();
        // Do backup
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        BackupManager bm = new BackupManager();
        BackupOpOptions options = new BackupOpOptions("dnsfilter.android", 0, 1110 | BackupFlags.BACKUP_MULTIPLE, "test_backup", false);
        bm.backup(options, null);
        Path[] backupPaths = Prefs.Storage.getAppManagerDirectory().findFile(BackupItems.BACKUP_DIRECTORY).listFiles();
        assertEquals(1, backupPaths.length);
        Path backupPath = backupPaths[0];
        String backupUuid = backupPath.getName();
        assertTrue(BackupUtils.isUuid(backupUuid));
        BackupItems.BackupItem backupItem = BackupItems.findBackupItem(BackupUtils.getV5RelativeDir(backupUuid));
        assertEquals(1, backupItem.getSourceFiles().length);
        assertEquals(1, backupItem.getDataFiles(0).length);
        assertEquals(1, backupItem.getDataFiles(1).length);
        assertTrue(backupItem.getIconFile().exists());
        assertTrue(backupItem.isV5AndUp());
        assertTrue(backupItem.getMetadataV5File(false).exists());
        assertTrue(backupItem.getInfoFile().exists());
        BackupMetadataV5 metadata = backupItem.getMetadata();
        assertEquals("test_backup", metadata.metadata.backupName);
        assertEquals(0, metadata.info.userId);
        assertEquals(MetadataManager.getCurrentBackupMetaVersion(), metadata.info.version);
        assertFalse(metadata.isBaseBackup());
        assertEquals("dnsfilter.android", metadata.metadata.packageName);
        assertEquals(2, metadata.metadata.dataDirs.length);
        assertEquals(BuildConfig.APPLICATION_ID, metadata.metadata.installer);
        assertFalse(metadata.metadata.isSplitApk);
        assertTrue(metadata.metadata.isVerified());
        assertEquals(0, metadata.metadata.verificationFailedFiles);
        bm.verify(BackupUtils.getV5RelativeDir(backupUuid));
    }

    @Test
    public void testBackupV5RejectsTruncatedArchiveBeforePublish() throws BackupException, IOException {
        MetadataManager.setCurrentBackupMetaVersion(5);
        testRestoreV4Default();
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        BackupOp.setPostWriteBackupHook(backupItem -> {
            Path[] dataFiles = backupItem.getDataFiles(0);
            assertTrue(dataFiles.length > 0);
            writeBytes(dataFiles[0], new byte[]{0x1f});
        });
        BackupManager bm = new BackupManager();
        BackupOpOptions options = new BackupOpOptions("dnsfilter.android", 0, 1110, null, true);

        BackupException exception = assertThrows(BackupException.class, () -> bm.backup(options, null));

        assertTrue(exception.getMessage().contains("Backup verification failed before publishing."));
        assertEquals(0, Prefs.Storage.getAppManagerDirectory()
                .findFile(BackupItems.BACKUP_DIRECTORY)
                .listFiles(Path::isDirectory).length);
    }

    @Test
    public void testVerifyRejectsSelfConsistentTruncatedTarArchive() throws Exception {
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        String backupUuid = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
        Path backupPath = Prefs.Storage.getAppManagerDirectory()
                .findOrCreateDirectory(BackupItems.BACKUP_DIRECTORY)
                .findOrCreateDirectory(backupUuid);
        Path sourceDir = tmpBackupPath.createNewDirectory("verify-source");
        writeString(sourceDir.createNewFile("base.apk", null), "payload");
        Path archive = TarUtils.create(TarUtils.TAR_GZIP, sourceDir, backupPath,
                BackupUtils.getSourceFilePrefix(BackupManager.getExt(TarUtils.TAR_GZIP)),
                null, null, null, false).get(0);
        byte[] archiveBytes = archive.getContentAsBinary();
        assertTrue(archiveBytes.length > 1);
        writeBytes(archive, new byte[]{archiveBytes[0]});
        Path infoFile = backupPath.createNewFile(MetadataManager.INFO_V5_FILE, null);
        Path metadataFile = backupPath.createNewFile(MetadataManager.META_V5_FILE, null);
        writeString(infoFile, "{"
                + "\"version\":7,"
                + "\"backup_time\":1,"
                + "\"flags\":" + BackupFlags.BACKUP_APK_FILES + ","
                + "\"user_handle\":0,"
                + "\"tar_type\":\"" + TarUtils.TAR_GZIP + "\","
                + "\"checksum_algo\":\"" + DigestUtils.SHA_256 + "\","
                + "\"crypto\":\"" + CryptoUtils.MODE_NO_ENCRYPTION + "\""
                + "}");
        writeString(metadataFile, "{"
                + "\"version\":7,"
                + "\"backup_name\":null,"
                + "\"label\":\"DNSFilter\","
                + "\"package_name\":\"dnsfilter.android\","
                + "\"version_name\":\"1\","
                + "\"version_code\":1,"
                + "\"data_dirs\":[],"
                + "\"is_system\":false,"
                + "\"is_split_apk\":false,"
                + "\"split_configs\":[],"
                + "\"has_rules\":false,"
                + "\"apk_name\":\"base.apk\","
                + "\"instruction_set\":\"arm64\","
                + "\"key_store\":false,"
                + "\"installer\":null,"
                + "\"default_roles\":[],"
                + "\"verification_status\":\"verified\","
                + "\"verification_time\":1,"
                + "\"verification_failed_files\":0"
                + "}");
        try (BackupItems.Checksum checksum = new BackupItems.Checksum(
                backupPath.createNewFile("checksums.txt", null), "w")) {
            checksum.add(infoFile.getName(), DigestUtils.getHexDigest(DigestUtils.SHA_256, infoFile));
            checksum.add(metadataFile.getName(), DigestUtils.getHexDigest(DigestUtils.SHA_256, metadataFile));
            checksum.add(archive.getName(), DigestUtils.getHexDigest(DigestUtils.SHA_256, archive));
        }
        BackupItems.BackupItem backupItem = BackupItems.findBackupItem(BackupUtils.getV5RelativeDir(backupUuid));

        BackupException exception = assertThrows(BackupException.class, () -> {
            try (VerifyOp verifyOp = new VerifyOp(backupItem)) {
                verifyOp.verify();
            }
        });

        assertTrue(exception.getMessage().contains("Could not read APK archive."));
    }

    @Test
    public void aRestoreThatMustUninstallTheAppChecksItsSignerPinFirst() throws Throwable {
        // The first restore installs the app. Robolectric's copy has no signing certificate, so it
        // doesn't match the backup's, and an APK restore past the skipped signature check has to
        // uninstall it before installing the backup's APK
        testRestoreV4Default();
        String packageName = "dnsfilter.android";
        char[] key = new char[64];
        Arrays.fill(key, 'b');
        String pinned = new String(key);
        SignerPinStore pins = new SignerPinStore(ContextUtils.getContext());
        pins.put(packageName, new SignerPin(Collections.singletonList(pinned), 1));
        try {
            RestoreOpOptions options = new RestoreOpOptions(packageName, 0, null,
                    1110 | BackupFlags.BACKUP_NO_SIGNATURE_CHECK);
            BackupException refused = assertThrows(BackupException.class,
                    () -> new BackupManager().restore(options, null));

            StringBuilder messages = new StringBuilder();
            for (Throwable th = refused; th != null; th = th.getCause()) {
                messages.append(th.getMessage()).append('\n');
            }
            assertTrue(messages.toString(), messages.toString().contains(packageName + " is pinned to "
                    + SignerPin.format(pinned)));
            assertNotNull(ContextUtils.getContext().getPackageManager().getPackageInfo(packageName, 0));
        } finally {
            pins.clear();
        }
    }

    @Test
    public void testVerifyAndRestoreRejectCrc32Backup() throws Exception {
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        assertNotNull(rscBackupPath.findFile("AppManager")
                .copyTo(tmpBackupPath, true));
        Path metadataFile = tmpBackupPath.findFile("AppManager")
                .findFile("dnsfilter.android")
                .findFile("0")
                .findFile(MetadataManager.META_V2_FILE);
        String metadata = metadataFile.getContentAsString()
                .replace("\"checksum_algo\": \"SHA-256\"", "\"checksum_algo\": \"CRC32\"");
        writeString(metadataFile, metadata);
        BackupManager backupManager = new BackupManager();

        BackupException verifyException = assertThrows(BackupException.class,
                () -> backupManager.verify("dnsfilter.android/0"));
        assertTrue(verifyException.getMessage().contains("non-cryptographic CRC32"));

        RestoreOpOptions options = new RestoreOpOptions(
                "dnsfilter.android", 0, "dnsfilter.android/0", 1110);
        BackupException restoreException = assertThrows(BackupException.class,
                () -> backupManager.restore(options, null));
        assertTrue(restoreException.getMessage().contains("non-cryptographic CRC32"));
    }

    @Test
    public void legacyGcmWarningOnlyAppliesToEncryptedPreV4Backups() throws Exception {
        BackupMetadataV5.Info legacyAes = backupInfo(3, CryptoUtils.MODE_AES);
        BackupMetadataV5.Info modernAes = backupInfo(4, CryptoUtils.MODE_AES);
        BackupMetadataV5.Info legacyUnencrypted = backupInfo(3, CryptoUtils.MODE_NO_ENCRYPTION);

        String warning = RestoreOp.getLegacyGcmIntegrityWarning(legacyAes);
        assertNotNull(warning);
        assertTrue(warning.contains("32-bit GCM"));
        assertNull(RestoreOp.getLegacyGcmIntegrityWarning(modernAes));
        assertNull(RestoreOp.getLegacyGcmIntegrityWarning(legacyUnencrypted));
    }

    @Test
    public void extrasRestoreEscalatesOnlyWhenFailuresAreTheMajority() throws BackupException {
        RestoreOp.requireAcceptableExtraRestoreResult(0, 0);
        RestoreOp.requireAcceptableExtraRestoreResult(2, 1);
        RestoreOp.requireAcceptableExtraRestoreResult(1, 1);

        BackupException allFailed = assertThrows(BackupException.class,
                () -> RestoreOp.requireAcceptableExtraRestoreResult(0, 1));
        assertTrue(allFailed.getMessage().contains("failed for 1 of 1 attempted rules"));

        BackupException majorityFailed = assertThrows(BackupException.class,
                () -> RestoreOp.requireAcceptableExtraRestoreResult(1, 2));
        assertTrue(majorityFailed.getMessage().contains("The restore may be partial"));
    }

    @Test
    public void apkExtractionFiltersMatchMetadataNamesLiterally() {
        String[] filters = RestoreOp.getLiteralApkExtractionFilters(new String[]{
                "base.apk", "split_config.arm64_v8a.apk", "split[feature]+.apk"
        });

        assertTrue(Pattern.compile(filters[0]).matcher("base.apk").matches());
        assertFalse(Pattern.compile(filters[0]).matcher("baseXapk").matches());
        assertTrue(Pattern.compile(filters[2]).matcher("split[feature]+.apk").matches());
        assertFalse(Pattern.compile(filters[2]).matcher("splitf.apk").matches());
    }

    @Test
    public void testRestoreDoesNotClearDataBeforeArchiveExtractionSucceeds() throws Exception {
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        assertNotNull(rscBackupPath.findFile("AppManager")
                .copyTo(tmpBackupPath, true));
        Path backupPath = tmpBackupPath.findFile("AppManager")
                .findFile("dnsfilter.android")
                .findFile("0");
        Path dataArchive = backupPath.findFile("data0.tar.gz.0");
        writeBytes(dataArchive, new byte[]{0x1f});
        Path checksumFile = backupPath.findFile("checksums.txt");
        String updatedChecksums = replaceChecksum(checksumFile.getContentAsString(),
                dataArchive.getName(), DigestUtils.getHexDigest(DigestUtils.SHA_256, dataArchive));
        writeString(checksumFile, updatedChecksums);
        BackupManager bm = new BackupManager();
        RestoreOpOptions options = new RestoreOpOptions("dnsfilter.android", 0, "dnsfilter.android/0", 1110);

        BackupException exception = assertThrows(BackupException.class, () -> bm.restore(options, null));

        assertTrue(exception.getMessage().contains("Failed to restore data files for index 0."));
        assertEquals(0, ShadowPackageManagerCompat.getClearApplicationUserDataCalls());
    }

    @Test
    public void aDirectoryThatCannotBeRelabeledFailsTheRestoreOnlyAfterTheRestIsBack() throws Exception {
        List<String> chowned = Collections.synchronizedList(new ArrayList<>());
        restoreconFailsOnAnOlderBackup(chowned);
        BackupManager bm = new BackupManager();
        RestoreOpOptions options = new RestoreOpOptions("dnsfilter.android", 0, "dnsfilter.android/0",
                DATA_EXTRAS_AND_RULES);

        BackupException exception = assertThrows(BackupException.class, () -> bm.restore(options, null));

        assertEquals("Failed to restore SELinux context for index 0.", exception.getMessage());
        // A single-user device restores the backup's /storage/emulated/0 directory under /sdcard
        String externalDir = "/sdcard/Android/data/dnsfilter.android";
        assertTrue(chowned.toString(), Paths.get(RoboUtils.getTestBaseDir().getAbsolutePath() + externalDir
                + "/files/PersonalDNSFilter/dnsfilter.conf").exists());
        assertEquals(2, chowned.size());
        assertTrue(chowned.get(1), chowned.get(1).endsWith(externalDir));
        assertFalse(bm.getRestoreExtraWarnings().isEmpty());
    }

    @Test
    public void aBatchRestoreThatFailsLateKeepsItsWarnings() throws Exception {
        restoreconFailsOnAnOlderBackup(Collections.synchronizedList(new ArrayList<>()));
        BatchOpsManager.BatchOpsInfo info = BatchOpsManager.BatchOpsInfo.getInstance(
                BatchOpsManager.OP_RESTORE_BACKUP, Collections.singletonList("dnsfilter.android"),
                Collections.singletonList(0),
                new BatchBackupOptions(DATA_EXTRAS_AND_RULES, null, new String[]{"dnsfilter.android/0"}));

        BatchOpsManager.Result result = new BatchOpsManager(null).performOp(info, null);

        assertEquals(Collections.singletonList("dnsfilter.android"), result.getFailedPackages());
        assertFalse(result.getWarnings().isEmpty());
    }

    /**
     * Puts a copy of the test backup on the volume, marked as made on Android 11 so restoring it
     * warns, and makes restorecon fail. Index 0 is the backup's only internal directory, so it's
     * the only one restorecon runs on. Every chown target is added to the list.
     * <p>
     * The app counts as installed through the shadow, so the restore leaves the APK alone:
     * Robolectric keeps an APK it parsed open, and on Windows that leaves the copied backup
     * undeletable for the tests that run after this one.
     */
    private void restoreconFailsOnAnOlderBackup(List<String> chowned) throws Exception {
        ApplicationInfo applicationInfo = new ApplicationInfo();
        applicationInfo.packageName = "dnsfilter.android";
        applicationInfo.uid = 10421;
        applicationInfo.publicSourceDir = RoboUtils.getTestBaseDir().getAbsolutePath()
                + "/data/app/dnsfilter.android/base.apk";
        applicationInfo.sourceDir = applicationInfo.publicSourceDir;
        applicationInfo.dataDir = "/data/data/dnsfilter.android";
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.packageName = "dnsfilter.android";
        packageInfo.applicationInfo = applicationInfo;
        ShadowPackageManagerCompat.setPackageInfoForUser("dnsfilter.android", 0, packageInfo);
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        assertNotNull(rscBackupPath.findFile("AppManager")
                .copyTo(tmpBackupPath, true));
        Path backupPath = tmpBackupPath.findFile("AppManager")
                .findFile("dnsfilter.android")
                .findFile("0");
        Path metadataFile = backupPath.findFile(MetadataManager.META_V2_FILE);
        writeString(metadataFile, new JSONObject(metadataFile.getContentAsString())
                .put("source_api_level", 30).toString());
        Path checksumFile = backupPath.findFile("checksums.txt");
        writeString(checksumFile, replaceChecksum(checksumFile.getContentAsString(),
                metadataFile.getName(), DigestUtils.getHexDigest(DigestUtils.SHA_256, metadataFile)));
        RestoreOp.setDirectoryCommandHook(command -> {
            if (command[0].equals("chown")) {
                chowned.add(command[command.length - 1].replace('\\', '/'));
            }
            return !command[0].equals("restorecon");
        });
    }

    @Test
    public void testBackupV4Default() throws BackupException, IOException {
        MetadataManager.setCurrentBackupMetaVersion(4);
        // First run restore
        testRestoreV4Default();
        // Do backup
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        BackupManager bm = new BackupManager();
        BackupOpOptions options = new BackupOpOptions("dnsfilter.android", 0, 1110, null, true);
        bm.backup(options, null);
        BackupItems.BackupItem backupItem = BackupItems.findBackupItem("dnsfilter.android/0");
        assertEquals(1, backupItem.getSourceFiles().length);
        assertEquals(1, backupItem.getDataFiles(0).length);
        assertEquals(1, backupItem.getDataFiles(1).length);
        assertTrue(backupItem.getIconFile().exists());
        assertFalse(backupItem.isV5AndUp());
        assertTrue(backupItem.getMetadataV2File().exists());
        BackupMetadataV5 metadata = backupItem.getMetadata();
        assertNull(metadata.metadata.backupName);
        assertEquals(0, metadata.info.userId);
        assertEquals(MetadataManager.getCurrentBackupMetaVersion(), metadata.info.version);
        assertTrue(metadata.isBaseBackup());
        assertEquals("dnsfilter.android", metadata.metadata.packageName);
        assertEquals(2, metadata.metadata.dataDirs.length);
        assertEquals(BuildConfig.APPLICATION_ID, metadata.metadata.installer);
        assertFalse(metadata.metadata.isSplitApk);
        bm.verify("dnsfilter.android/0");
    }


    @Test
    public void testBackupV4Custom() throws BackupException, IOException {
        MetadataManager.setCurrentBackupMetaVersion(4);
        // First run restore
        testRestoreV4Default();
        // Do backup
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        BackupManager bm = new BackupManager();
        BackupOpOptions options = new BackupOpOptions("dnsfilter.android", 0, 1110 | BackupFlags.BACKUP_MULTIPLE, "test_backup", false);
        bm.backup(options, null);
        BackupItems.BackupItem backupItem = BackupItems.findBackupItem("dnsfilter.android/0_test_backup");
        assertEquals(1, backupItem.getSourceFiles().length);
        assertEquals(1, backupItem.getDataFiles(0).length);
        assertEquals(1, backupItem.getDataFiles(1).length);
        assertTrue(backupItem.getIconFile().exists());
        assertFalse(backupItem.isV5AndUp());
        assertTrue(backupItem.getMetadataV2File().exists());
        BackupMetadataV5 metadata = backupItem.getMetadata();
        assertEquals("test_backup", metadata.metadata.backupName);
        assertEquals(0, metadata.info.userId);
        assertEquals(MetadataManager.getCurrentBackupMetaVersion(), metadata.info.version);
        assertFalse(metadata.isBaseBackup());
        assertEquals("dnsfilter.android", metadata.metadata.packageName);
        assertEquals(2, metadata.metadata.dataDirs.length);
        assertEquals(BuildConfig.APPLICATION_ID, metadata.metadata.installer);
        assertFalse(metadata.metadata.isSplitApk);
        bm.verify("dnsfilter.android/0_test_backup");
    }

    @Test
    public void testRestoreV4Default() throws BackupException {
        Prefs.Storage.setVolumePath(rscBackupPath.getUri().toString());
        new AppDb().loadInstalledOrBackedUpApplications(ContextUtils.getContext());
        BackupManager bm = new BackupManager();
        RestoreOpOptions options = new RestoreOpOptions("dnsfilter.android", 0, null, 1110);
        bm.restore(options, null);
    }

    @Test
    public void testRestoreV4DefaultBatchOps() throws BackupException {
        Prefs.Storage.setVolumePath(rscBackupPath.getUri().toString());
        new AppDb().loadInstalledOrBackedUpApplications(ContextUtils.getContext());
        BackupManager bm = new BackupManager();
        BatchBackupOptions options = new BatchBackupOptions(1110, null, null);
        bm.restore(options.getRestoreOpOptions("dnsfilter.android", 0), null);
    }

    @Test
    public void testRestoreV4DefaultAsCustom() throws BackupException {
        Prefs.Storage.setVolumePath(rscBackupPath.getUri().toString());
        BackupManager bm = new BackupManager();
        RestoreOpOptions options = new RestoreOpOptions("dnsfilter.android", 0, "dnsfilter.android/0", 1110);
        bm.restore(options, null);
    }

    @Test
    public void testRestoreV4DefaultAsRelativeDirBatchOps() throws BackupException {
        Prefs.Storage.setVolumePath(rscBackupPath.getUri().toString());
        new AppDb().loadInstalledOrBackedUpApplications(ContextUtils.getContext());
        BackupManager bm = new BackupManager();
        BatchBackupOptions options = new BatchBackupOptions(1110, null, new String[]{"dnsfilter.android/0"});
        bm.restore(options.getRestoreOpOptions("dnsfilter.android", 0), null);
    }

    @Test
    public void testRestoreV4Custom() throws BackupException {
        Prefs.Storage.setVolumePath(rscBackupPath.getUri().toString());
        BackupManager bm = new BackupManager();
        RestoreOpOptions options = new RestoreOpOptions("dnsfilter.android", 0, "dnsfilter.android/0_test", 1110);
        bm.restore(options, null);
    }

    @Test
    public void testRestoreV4CustomAsBackupNameBatchOps() throws BackupException {
        Prefs.Storage.setVolumePath(rscBackupPath.getUri().toString());
        new AppDb().loadInstalledOrBackedUpApplications(ContextUtils.getContext());
        BackupManager bm = new BackupManager();
        BatchBackupOptions options = new BatchBackupOptions(1110, new String[]{"test"}, null);
        bm.restore(options.getRestoreOpOptions("dnsfilter.android", 0), null);
    }

    @Test
    public void testRestoreV4CustomAsRelativeDirBatchOps() throws BackupException {
        Prefs.Storage.setVolumePath(rscBackupPath.getUri().toString());
        new AppDb().loadInstalledOrBackedUpApplications(ContextUtils.getContext());
        BackupManager bm = new BackupManager();
        BatchBackupOptions options = new BatchBackupOptions(1110, null, new String[]{"dnsfilter.android/0_test"});
        bm.restore(options.getRestoreOpOptions("dnsfilter.android", 0), null);
    }

    @Test
    public void testDeleteV4Default() throws IOException, BackupException {
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        assertNotNull(rscBackupPath.findFile("AppManager")
                .copyTo(tmpBackupPath, true));
        Path amDir = tmpBackupPath.findFile("AppManager");
        assertTrue(amDir.exists());
        new AppDb().loadInstalledOrBackedUpApplications(ContextUtils.getContext());
        BackupManager bm = new BackupManager();
        DeleteOpOptions options = new DeleteOpOptions("dnsfilter.android", 0, null);
        bm.deleteBackup(options);
        assertTrue(amDir.exists());
        Path appBackupPath = amDir.findFile("dnsfilter.android");
        assertFalse(appBackupPath.hasFile("0"));
        assertTrue(appBackupPath.hasFile("0_test"));
    }

    @Test
    public void testDeleteV4DefaultBatchOps() throws IOException, BackupException {
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        assertNotNull(rscBackupPath.findFile("AppManager")
                .copyTo(tmpBackupPath, true));
        Path amDir = tmpBackupPath.findFile("AppManager");
        assertTrue(amDir.exists());
        new AppDb().loadInstalledOrBackedUpApplications(ContextUtils.getContext());
        BackupManager bm = new BackupManager();
        BatchBackupOptions options = new BatchBackupOptions(1110, null, null);
        bm.deleteBackup(options.getDeleteOpOptions("dnsfilter.android", 0));
        assertTrue(amDir.exists());
        Path appBackupPath = amDir.findFile("dnsfilter.android");
        assertFalse(appBackupPath.hasFile("0"));
        assertTrue(appBackupPath.hasFile("0_test"));
    }

    @Test
    public void testDeleteV4AllVersions() throws IOException, BackupException {
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        assertNotNull(rscBackupPath.findFile("AppManager")
                .copyTo(tmpBackupPath, true));
        Path amDir = tmpBackupPath.findFile("AppManager");
        assertTrue(amDir.exists());
        new AppDb().loadInstalledOrBackedUpApplications(ContextUtils.getContext());
        BackupManager bm = new BackupManager();
        DeleteOpOptions options = new DeleteOpOptions("dnsfilter.android", 0, null,
                DeleteOpOptions.DELETE_SCOPE_ALL_VERSIONS);
        bm.deleteBackup(options);
        assertTrue(amDir.exists());
        assertFalse(amDir.hasFile("dnsfilter.android"));
    }

    @Test
    public void testDeleteV4DefaultAsCustom() throws IOException, BackupException {
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        assertNotNull(rscBackupPath.findFile("AppManager")
                .copyTo(tmpBackupPath, true));
        Path amDir = tmpBackupPath.findFile("AppManager");
        assertTrue(amDir.exists());
        BackupManager bm = new BackupManager();
        DeleteOpOptions options = new DeleteOpOptions("dnsfilter.android", 0, new String[]{"dnsfilter.android/0"});
        bm.deleteBackup(options);
        assertTrue(amDir.exists());
        Path appBackupPath = amDir.findFile("dnsfilter.android");
        appBackupPath.findFile("0_test");
    }

    @Test
    public void testDeleteV4DefaultRelativeDirBatchOps() throws IOException, BackupException {
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        assertNotNull(rscBackupPath.findFile("AppManager")
                .copyTo(tmpBackupPath, true));
        Path amDir = tmpBackupPath.findFile("AppManager");
        assertTrue(amDir.exists());
        new AppDb().loadInstalledOrBackedUpApplications(ContextUtils.getContext());
        BackupManager bm = new BackupManager();
        BatchBackupOptions options = new BatchBackupOptions(1110, null, new String[]{"dnsfilter.android/0"});
        bm.deleteBackup(options.getDeleteOpOptions("dnsfilter.android", 0));
        assertTrue(amDir.exists());
        Path appBackupPath = amDir.findFile("dnsfilter.android");
        appBackupPath.findFile("0_test");
    }

    @Test
    public void testDeleteV4Custom() throws IOException, BackupException {
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        assertNotNull(rscBackupPath.findFile("AppManager")
                .copyTo(tmpBackupPath, true));
        Path amDir = tmpBackupPath.findFile("AppManager");
        assertTrue(amDir.exists());
        BackupManager bm = new BackupManager();
        DeleteOpOptions options = new DeleteOpOptions("dnsfilter.android", 0, new String[]{"dnsfilter.android/0_test"});
        bm.deleteBackup(options);
        assertTrue(amDir.exists());
        Path appBackupPath = amDir.findFile("dnsfilter.android");
        appBackupPath.findFile("0");
    }

    @Test
    public void testDeleteV4CustomRelativeDirBatchOps() throws IOException, BackupException {
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        assertNotNull(rscBackupPath.findFile("AppManager")
                .copyTo(tmpBackupPath, true));
        Path amDir = tmpBackupPath.findFile("AppManager");
        assertTrue(amDir.exists());
        new AppDb().loadInstalledOrBackedUpApplications(ContextUtils.getContext());
        BackupManager bm = new BackupManager();
        BatchBackupOptions options = new BatchBackupOptions(1110, null, new String[]{"dnsfilter.android/0_test"});
        bm.deleteBackup(options.getDeleteOpOptions("dnsfilter.android", 0));
        assertTrue(amDir.exists());
        Path appBackupPath = amDir.findFile("dnsfilter.android");
        appBackupPath.findFile("0");
    }

    @Test
    public void testDeleteV4CustomBackupNameBatchOps() throws IOException, BackupException {
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        assertNotNull(rscBackupPath.findFile("AppManager")
                .copyTo(tmpBackupPath, true));
        Path amDir = tmpBackupPath.findFile("AppManager");
        assertTrue(amDir.exists());
        new AppDb().loadInstalledOrBackedUpApplications(ContextUtils.getContext());
        BackupManager bm = new BackupManager();
        BatchBackupOptions options = new BatchBackupOptions(1110, new String[]{"test"}, null);
        bm.deleteBackup(options.getDeleteOpOptions("dnsfilter.android", 0));
        assertTrue(amDir.exists());
        Path appBackupPath = amDir.findFile("dnsfilter.android");
        appBackupPath.findFile("0");
    }

    @Test
    public void testDeleteV4DefaultAndCustom() throws IOException, BackupException {
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        assertNotNull(rscBackupPath.findFile("AppManager")
                .copyTo(tmpBackupPath, true));
        Path amDir = tmpBackupPath.findFile("AppManager");
        assertTrue(amDir.exists());
        BackupManager bm = new BackupManager();
        DeleteOpOptions options = new DeleteOpOptions("dnsfilter.android", 0, new String[]{"dnsfilter.android/0", "dnsfilter.android/0_test"});
        bm.deleteBackup(options);
        assertTrue(amDir.exists());
        assertFalse(amDir.hasFile("dnsfilter.android"));
    }

    @Test
    public void testDeleteV4DefaultAndCustomRelativeDirsBatchOps() throws IOException, BackupException {
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        assertNotNull(rscBackupPath.findFile("AppManager")
                .copyTo(tmpBackupPath, true));
        Path amDir = tmpBackupPath.findFile("AppManager");
        assertTrue(amDir.exists());
        new AppDb().loadInstalledOrBackedUpApplications(ContextUtils.getContext());
        BackupManager bm = new BackupManager();
        BatchBackupOptions options = new BatchBackupOptions(1110, null, new String[]{"dnsfilter.android/0", "dnsfilter.android/0_test"});
        bm.deleteBackup(options.getDeleteOpOptions("dnsfilter.android", 0));
        assertTrue(amDir.exists());
        assertFalse(amDir.hasFile("dnsfilter.android"));
    }

    @Test
    public void testDeleteV4DefaultAndCustomBackupNamesBatchOps() throws IOException, BackupException {
        Prefs.Storage.setVolumePath(tmpBackupPath.getUri().toString());
        assertNotNull(rscBackupPath.findFile("AppManager")
                .copyTo(tmpBackupPath, true));
        Path amDir = tmpBackupPath.findFile("AppManager");
        assertTrue(amDir.exists());
        new AppDb().loadInstalledOrBackedUpApplications(ContextUtils.getContext());
        BackupManager bm = new BackupManager();
        BatchBackupOptions options = new BatchBackupOptions(1110, new String[]{null, "test"}, null);
        bm.deleteBackup(options.getDeleteOpOptions("dnsfilter.android", 0));
        assertTrue(amDir.exists());
        assertFalse(amDir.hasFile("dnsfilter.android"));
    }

    @Test
    public void testVerifyV4Default() throws BackupException {
        Prefs.Storage.setVolumePath(rscBackupPath.getUri().toString());
        BackupManager bm = new BackupManager();
        bm.verify("dnsfilter.android/0");
    }

    @Test
    public void testVerifyV4DefaultAsCustom() throws BackupException {
        Prefs.Storage.setVolumePath(rscBackupPath.getUri().toString());
        BackupManager bm = new BackupManager();
        bm.verify("dnsfilter.android/0");
    }

    @Test
    public void testVerifyV4Custom() throws BackupException {
        Prefs.Storage.setVolumePath(rscBackupPath.getUri().toString());
        BackupManager bm = new BackupManager();
        bm.verify("dnsfilter.android/0_test");
    }

    private static void writeString(Path file, String contents) throws IOException {
        writeBytes(file, contents.getBytes(StandardCharsets.UTF_8));
    }

    private static void writeBytes(Path file, byte[] contents) throws IOException {
        try (OutputStream os = file.openOutputStream()) {
            os.write(contents);
        }
    }

    private static String replaceChecksum(String checksums, String filename, String checksum) {
        String[] lines = checksums.split("\\R", -1);
        for (int i = 0; i < lines.length; ++i) {
            if (lines[i].endsWith("\t" + filename)) {
                lines[i] = checksum + "\t" + filename;
                return String.join("\n", lines);
            }
        }
        fail("Missing checksum entry for " + filename);
        return checksums;
    }

    private static BackupMetadataV5.Info backupInfo(int version, String crypto) throws Exception {
        JSONObject info = new JSONObject()
                .put("version", version)
                .put("backup_time", 1L)
                .put("flags", BackupFlags.BACKUP_APK_FILES)
                .put("user_handle", 0)
                .put("tar_type", TarUtils.TAR_GZIP)
                .put("checksum_algo", DigestUtils.SHA_256)
                .put("crypto", crypto);
        if (!CryptoUtils.MODE_NO_ENCRYPTION.equals(crypto)) {
            info.put("iv", "00");
        }
        return new BackupMetadataV5.Info(info);
    }
}
