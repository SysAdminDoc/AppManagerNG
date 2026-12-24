// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.backup;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Build;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

import io.github.muntashirakon.AppManager.backup.adb.AndroidBackupCreator;
import io.github.muntashirakon.AppManager.backup.adb.AndroidBackupExtractor;
import io.github.muntashirakon.AppManager.backup.struct.BackupMetadataV5;
import io.github.muntashirakon.AppManager.backup.struct.BackupOpOptions;
import io.github.muntashirakon.AppManager.compat.BackupCompat;
import io.github.muntashirakon.AppManager.db.entity.Backup;
import io.github.muntashirakon.AppManager.db.utils.AppDb;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.archivers.tar.TarArchiveEntry;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import io.github.muntashirakon.AppManager.utils.DigestUtils;
import io.github.muntashirakon.AppManager.utils.RoboUtils;
import io.github.muntashirakon.AppManager.utils.TarUtils;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;
import io.github.muntashirakon.test.CachedAppContext;
import io.github.muntashirakon.test.shadows.ShadowPackageManagerCompat;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.INSTRUMENTATION_TEST)
public class AdbBackupValidationTest {
    private static final String PACKAGE = "com.example.adbapp";
    private static final String HEADER_ONLY_COMPRESSED = "ANDROID BACKUP\n5\n1\nnone\n";

    private Path mTmpRoot;
    private String mPreviousVolume;
    private int mPreviousMetaVersion;

    @Before
    public void setUp() throws Exception {
        CachedAppContext.forgetWithPrefs();
        File volDir = new File(RoboUtils.getTestBaseDir(), "adb-val-" + System.nanoTime());
        assertTrue(volDir.mkdirs());
        mTmpRoot = Paths.get(volDir);
        mPreviousVolume = Prefs.Storage.getVolumePath().toString();
        mPreviousMetaVersion = MetadataManager.getCurrentBackupMetaVersion();
        MetadataManager.setCurrentBackupMetaVersion(5);
        Prefs.Storage.setVolumePath("file:///" + volDir.getAbsolutePath().replace('\\', '/'));
        BackupCompat.setTestBackend(null);
        BackupOp.setAdbOutputStreamHook(null);
        ShadowPackageManagerCompat.resetPackageInfo();
        ShadowPackageManagerCompat.resetClearApplicationUserDataCalls();
    }

    @After
    public void tearDown() {
        BackupCompat.setTestBackend(null);
        BackupOp.setAdbOutputStreamHook(null);
        MetadataManager.setCurrentBackupMetaVersion(mPreviousMetaVersion);
        ShadowPackageManagerCompat.resetPackageInfo();
        ShadowPackageManagerCompat.resetClearApplicationUserDataCalls();
        if (mTmpRoot != null) {
            mTmpRoot.delete();
        }
        Prefs.Storage.setVolumePath(mPreviousVolume);
        CachedAppContext.forgetWithPrefs();
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.R)
    public void emptyAdbBackupFailsAndKeepsPreviousBackup() throws Exception {
        byte[] validAb = buildValidAbBytes(PACKAGE, "initial-data");
        Path previousBackupDir = createPreviousAdbBackup(validAb);

        installTestPackage(Build.VERSION_CODES.R, ApplicationInfo.FLAG_ALLOW_BACKUP);
        stubAdbBackupBytes(new byte[0]);

        BackupException ex = assertThrows(BackupException.class, () ->
                new BackupManager().backup(new BackupOpOptions(PACKAGE, 0, BackupFlags.BACKUP_ADB_DATA, null, true), null));
        assertTrue(ex.getMessage(), ex.getMessage().contains("Failed to backup ADB data."));
        assertPreviousBackupIntact(previousBackupDir, validAb);
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.R)
    public void headerOnlyAdbBackupFailsAndKeepsPreviousBackup() throws Exception {
        byte[] validAb = buildValidAbBytes(PACKAGE, "initial-data");
        Path previousBackupDir = createPreviousAdbBackup(validAb);

        installTestPackage(Build.VERSION_CODES.R, ApplicationInfo.FLAG_ALLOW_BACKUP);
        stubAdbBackupBytes(HEADER_ONLY_COMPRESSED.getBytes(StandardCharsets.UTF_8));

        assertThrows(BackupException.class, () ->
                new BackupManager().backup(new BackupOpOptions(PACKAGE, 0, BackupFlags.BACKUP_ADB_DATA, null, true), null));
        assertPreviousBackupIntact(previousBackupDir, validAb);
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.R)
    public void headerWithEmptyTarAdbBackupFailsAndKeepsPreviousBackup() throws Exception {
        byte[] validAb = buildValidAbBytes(PACKAGE, "initial-data");
        Path previousBackupDir = createPreviousAdbBackup(validAb);

        installTestPackage(Build.VERSION_CODES.R, ApplicationInfo.FLAG_ALLOW_BACKUP);
        stubAdbBackupBytes(buildHeaderWithEmptyTarBytes());

        assertThrows(BackupException.class, () ->
                new BackupManager().backup(new BackupOpOptions(PACKAGE, 0, BackupFlags.BACKUP_ADB_DATA, null, true), null));
        assertPreviousBackupIntact(previousBackupDir, validAb);
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.R)
    public void truncatedAdbBackupFailsAndKeepsPreviousBackup() throws Exception {
        byte[] validAb = buildValidAbBytes(PACKAGE, "initial-data-payload-that-has-enough-bytes-to-slice");
        Path previousBackupDir = createPreviousAdbBackup(validAb);
        byte[] truncated = Arrays.copyOf(validAb, validAb.length / 2);

        installTestPackage(Build.VERSION_CODES.R, ApplicationInfo.FLAG_ALLOW_BACKUP);
        stubAdbBackupBytes(truncated);

        assertThrows(BackupException.class, () ->
                new BackupManager().backup(new BackupOpOptions(PACKAGE, 0, BackupFlags.BACKUP_ADB_DATA, null, true), null));
        assertPreviousBackupIntact(previousBackupDir, validAb);
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.R)
    public void throwingCopyDuringAdbBackupFailsAndKeepsPreviousBackup() throws Exception {
        byte[] validAb = buildValidAbBytes(PACKAGE, "initial-data");
        Path previousBackupDir = createPreviousAdbBackup(validAb);

        installTestPackage(Build.VERSION_CODES.R, ApplicationInfo.FLAG_ALLOW_BACKUP);
        stubAdbBackupBytes(validAb);
        BackupOp.setAdbOutputStreamHook(out -> new FilterOutputStream(out) {
            @Override
            public void write(@NonNull byte[] b, int off, int len) throws IOException {
                throw new IOException("Simulated disk write failure");
            }

            @Override
            public void write(int b) throws IOException {
                throw new IOException("Simulated disk write failure");
            }
        });

        BackupException ex = assertThrows(BackupException.class, () ->
                new BackupManager().backup(new BackupOpOptions(PACKAGE, 0, BackupFlags.BACKUP_ADB_DATA, null, true), null));
        assertTrue(ex.getMessage(), ex.getMessage().contains("Failed to backup ADB data."));
        assertPreviousBackupIntact(previousBackupDir, validAb);
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.R)
    public void validAdbBackupSucceedsAndPassesVerification() throws Exception {
        byte[] validAb = buildValidAbBytes(PACKAGE, "fresh-adb-data");
        installTestPackage(Build.VERSION_CODES.R, ApplicationInfo.FLAG_ALLOW_BACKUP);
        stubAdbBackupBytes(validAb);

        new BackupManager().backup(new BackupOpOptions(PACKAGE, 0, BackupFlags.BACKUP_ADB_DATA, null, true), null);

        Path[] backups = Prefs.Storage.getAppManagerDirectory()
                .findFile(BackupItems.BACKUP_DIRECTORY)
                .listFiles(Path::isDirectory);
        assertEquals(Arrays.toString(backups), 1, backups.length);
        try (BackupItems.BackupItem item = BackupItems.findBackupItem(BackupUtils.getV5RelativeDir(backups[0].getName()));
             VerifyOp verifyOp = new VerifyOp(item)) {
            verifyOp.verify();
            assertArrayEquals(validAb, item.getDataFiles(0)[0].getContentAsBinary());
        }
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.S)
    public void nonDebuggableApi31TargetFallsBackToNormalDataPath() throws Exception {
        installTestPackage(Build.VERSION_CODES.S, ApplicationInfo.FLAG_ALLOW_BACKUP);
        Path internalDir = BackupDataDirectoryInfo.getInfo("/data/user/0/" + PACKAGE, 0).getDirectory();
        assertTrue(internalDir.mkdirs());
        writeBytes(internalDir.createNewFile("prefs.txt", null), "normal-data".getBytes(StandardCharsets.UTF_8));
        AtomicInteger adbCalls = new AtomicInteger();
        BackupCompat.setTestBackend(new BackupCompat.TestBackend() {
            @Override
            public boolean isAppEligibleForBackupForUser(int userId, @NonNull String packageName) {
                return true;
            }

            @Override
            public void adbBackup(int userId, @NonNull OutputStream outputStream, boolean includeApks,
                                  boolean includeObbs, boolean includeShared, boolean doWidgets, boolean allApps,
                                  boolean allIncludesSystem, boolean doCompress, boolean doKeyValue,
                                  @NonNull String[] packageNames) {
                adbCalls.incrementAndGet();
            }

            @Override
            public void adbRestore(int userId, @NonNull InputStream inputStream) {
            }
        });

        new BackupManager().backup(new BackupOpOptions(PACKAGE, 0, BackupFlags.BACKUP_ADB_DATA, null, true), null);

        assertEquals(0, adbCalls.get());
        Path[] backups = Prefs.Storage.getAppManagerDirectory()
                .findFile(BackupItems.BACKUP_DIRECTORY)
                .listFiles(Path::isDirectory);
        assertEquals(Arrays.toString(backups), 1, backups.length);
        try (BackupItems.BackupItem item = BackupItems.findBackupItem(BackupUtils.getV5RelativeDir(backups[0].getName()))) {
            BackupMetadataV5 metadata = item.getMetadata();
            assertFalse(metadata.info.flags.backupAdbData());
            assertTrue(metadata.info.flags.backupInternalData());
            assertFalse(Arrays.asList(metadata.metadata.dataDirs).contains(BackupManager.DATA_BACKUP_SPECIAL_ADB));
        }
    }

    @Test
    public void verifyOpRejectsEmptyHeaderOnlyAndTruncatedAbFiles() throws Exception {
        assertVerifyFailsForAbPayload(new byte[0]);
        assertVerifyFailsForAbPayload(HEADER_ONLY_COMPRESSED.getBytes(StandardCharsets.UTF_8));
        assertVerifyFailsForAbPayload(buildHeaderWithEmptyTarBytes());
        byte[] valid = buildValidAbBytes(PACKAGE, "valid-content-to-truncate");
        assertVerifyFailsForAbPayload(Arrays.copyOf(valid, valid.length / 2));
        assertVerifyFailsForAbPayload(buildValidAbBytes("com.other.package", "wrong-package"));

        // Uncompressed .ab (the format BackupOp.backupAdb produces): cutting off the TAR EOF
        // blocks right on a 512-byte boundary or mid-header must also fail verification.
        byte[] validUncompressed = buildValidAbBytes(PACKAGE, "uncompressed-valid-content", false);
        assertVerifyFailsForAbPayload(Arrays.copyOf(validUncompressed, validUncompressed.length - 1024));
        assertVerifyFailsForAbPayload(Arrays.copyOf(validUncompressed, validUncompressed.length - 800));

        // Encrypted AES-256 uncompressed empty TAR (1040 ciphertext bytes) must be rejected,
        // while a non-empty encrypted archive (>= 1552 bytes) passes header/length verification.
        assertVerifyFailsForAbPayload(buildEncryptedAbBytes(false, 1040));
        assertVerifyFailsForAbPayload(buildEncryptedAbBytes(true, 32));
        Path validEncrypted = mTmpRoot.createNewFile("valid-enc.ab", null);
        writeBytes(validEncrypted, buildEncryptedAbBytes(false, 1552));
        AndroidBackupExtractor.verifyReadable(validEncrypted, PACKAGE);
    }

    @Test
    public void adbBackupThrowingExceptionJoinsTransferThreadBeforeReturning() throws Exception {
        java.util.concurrent.atomic.AtomicBoolean outputClosed = new java.util.concurrent.atomic.AtomicBoolean();
        BackupCompat.setTestBackend(new BackupCompat.TestBackend() {
            @Override
            public boolean isAppEligibleForBackupForUser(int userId, @NonNull String packageName) {
                return true;
            }

            @Override
            public void adbBackup(int userId, @NonNull OutputStream outputStream, boolean includeApks,
                                  boolean includeObbs, boolean includeShared, boolean doWidgets, boolean allApps,
                                  boolean allIncludesSystem, boolean doCompress, boolean doKeyValue,
                                  @NonNull String[] packageNames) throws IOException {
                outputStream.write(new byte[1024]);
                outputStream.flush();
                throw new IOException("Simulated adbBackup failure");
            }

            @Override
            public void adbRestore(int userId, @NonNull InputStream inputStream) {
            }
        });
        OutputStream slowSink = new OutputStream() {
            @Override
            public void write(int b) {
            }

            @Override
            public void write(@NonNull byte[] b, int off, int len) {
                try {
                    Thread.sleep(60);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            @Override
            public void close() {
                outputClosed.set(true);
            }
        };

        assertThrows(IOException.class, () -> BackupCompat.adbBackupToStream(
                0, slowSink, false, false, false, false, false, false, false, false, new String[]{PACKAGE}));
        assertTrue("TransferThread must finish and close outputStream before adbBackupToStream unwinds",
                outputClosed.get());
    }

    private void assertVerifyFailsForAbPayload(@NonNull byte[] payload) throws Exception {
        String uuid = "bbbbbbbb-bbbb-bbbb-bbbb-" + String.format("%012d", System.nanoTime() % 1_000_000_000_000L);
        Path dir = writeStandaloneAdbBackup(uuid, payload);
        BackupItems.BackupItem item = BackupItems.findBackupItem(BackupUtils.getV5RelativeDir(uuid));
        BackupException ex = assertThrows(BackupException.class, () -> {
            try (VerifyOp verifyOp = new VerifyOp(item)) {
                verifyOp.verify();
            }
        });
        assertTrue(ex.getMessage(), ex.getMessage().contains("Could not read ADB data archive"));
        dir.delete();
    }

    private void stubAdbBackupBytes(@NonNull byte[] bytesToWrite) {
        BackupCompat.setTestBackend(new BackupCompat.TestBackend() {
            @Override
            public boolean isAppEligibleForBackupForUser(int userId, @NonNull String packageName) {
                return true;
            }

            @Override
            public void adbBackup(int userId, @NonNull OutputStream outputStream, boolean includeApks,
                                  boolean includeObbs, boolean includeShared, boolean doWidgets, boolean allApps,
                                  boolean allIncludesSystem, boolean doCompress, boolean doKeyValue,
                                  @NonNull String[] packageNames) throws IOException {
                if (bytesToWrite.length > 0) {
                    outputStream.write(bytesToWrite);
                }
                outputStream.flush();
            }

            @Override
            public void adbRestore(int userId, @NonNull InputStream inputStream) {
            }
        });
    }

    private void installTestPackage(int targetSdk, int flags) throws IOException {
        Path apkDir = mTmpRoot.findOrCreateDirectory("data").findOrCreateDirectory("app")
                .findOrCreateDirectory(PACKAGE);
        Path apkFile = apkDir.createNewFile("base.apk", null);
        writeBytes(apkFile, "fake-apk".getBytes(StandardCharsets.UTF_8));

        ApplicationInfo appInfo = new ApplicationInfo();
        appInfo.packageName = PACKAGE;
        appInfo.uid = 10501;
        appInfo.targetSdkVersion = targetSdk;
        appInfo.flags = flags;
        appInfo.publicSourceDir = apkFile.getFilePath();
        appInfo.sourceDir = apkFile.getFilePath();
        appInfo.dataDir = "/data/user/0/" + PACKAGE;

        PackageInfo packageInfo = new PackageInfo();
        packageInfo.packageName = PACKAGE;
        packageInfo.versionName = "1.0";
        packageInfo.applicationInfo = appInfo;
        ShadowPackageManagerCompat.setPackageInfoForUser(PACKAGE, 0, packageInfo);
    }

    @NonNull
    private Path createPreviousAdbBackup(@NonNull byte[] abBytes) throws Exception {
        String uuid = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
        Path dir = writeStandaloneAdbBackup(uuid, abBytes);
        try (BackupItems.BackupItem item = BackupItems.findBackupItem(BackupUtils.getV5RelativeDir(uuid))) {
            new AppDb().insert(Backup.fromBackupMetadataV5(item.getMetadata()));
        }
        return dir;
    }

    @NonNull
    private Path writeStandaloneAdbBackup(@NonNull String uuid, @NonNull byte[] abBytes) throws Exception {
        Path backupDir = Prefs.Storage.getAppManagerDirectory()
                .findOrCreateDirectory(BackupItems.BACKUP_DIRECTORY)
                .findOrCreateDirectory(uuid);
        Path abFile = backupDir.createNewFile("data0.ab", null);
        writeBytes(abFile, abBytes);

        JSONObject info = new JSONObject();
        info.put("version", 5);
        info.put("backup_time", 1757779627086L);
        info.put("flags", BackupFlags.BACKUP_ADB_DATA);
        info.put("user_handle", 0);
        info.put("tar_type", TarUtils.TAR_GZIP);
        info.put("checksum_algo", DigestUtils.SHA_256);
        info.put("crypto", CryptoUtils.MODE_NO_ENCRYPTION);

        JSONObject meta = new JSONObject();
        meta.put("version", 5);
        meta.put("backup_name", JSONObject.NULL);
        meta.put("label", "ADB App");
        meta.put("package_name", PACKAGE);
        meta.put("version_name", "1.0");
        meta.put("version_code", 1);
        meta.put("data_dirs", new JSONArray().put(BackupManager.DATA_BACKUP_SPECIAL_ADB));
        meta.put("is_system", false);
        meta.put("is_split_apk", false);
        meta.put("split_configs", new JSONArray());
        meta.put("has_rules", false);
        meta.put("apk_name", "base.apk");
        meta.put("instruction_set", "arm64");
        meta.put("key_store", false);
        meta.put("installer", JSONObject.NULL);
        meta.put("default_roles", new JSONArray());
        meta.put("verification_status", "verified");
        meta.put("verification_time", 1757779627086L);
        meta.put("verification_failed_files", 0);

        Path infoFile = backupDir.createNewFile(MetadataManager.INFO_V5_FILE, null);
        Path metaFile = backupDir.createNewFile(MetadataManager.META_V5_FILE, null);
        writeBytes(infoFile, info.toString().getBytes(StandardCharsets.UTF_8));
        writeBytes(metaFile, meta.toString().getBytes(StandardCharsets.UTF_8));

        try (BackupItems.Checksum checksum = new BackupItems.Checksum(
                backupDir.createNewFile("checksums.txt", null), "w")) {
            checksum.add(abFile.getName(), DigestUtils.getHexDigest(DigestUtils.SHA_256, abFile));
            checksum.add(infoFile.getName(), DigestUtils.getHexDigest(DigestUtils.SHA_256, infoFile));
            checksum.add(metaFile.getName(), DigestUtils.getHexDigest(DigestUtils.SHA_256, metaFile));
        }
        return backupDir;
    }

    private void assertPreviousBackupIntact(@NonNull Path previousBackupDir, @NonNull byte[] expectedAb)
            throws IOException {
        assertTrue(previousBackupDir.exists());
        Path abFile = previousBackupDir.findFile("data0.ab");
        assertArrayEquals(expectedAb, abFile.getContentAsBinary());
        AndroidBackupExtractor.verifyReadable(abFile, PACKAGE);
        Path[] backups = Prefs.Storage.getAppManagerDirectory()
                .findFile(BackupItems.BACKUP_DIRECTORY)
                .listFiles(Path::isDirectory);
        assertEquals(Arrays.toString(backups), 1, backups.length);
        assertEquals(previousBackupDir.getName(), backups[0].getName());
    }

    @NonNull
    private byte[] buildValidAbBytes(@NonNull String packageName, @NonNull String content) throws IOException {
        return buildValidAbBytes(packageName, content, true);
    }

    @NonNull
    private byte[] buildValidAbBytes(@NonNull String packageName, @NonNull String content, boolean compress)
            throws IOException {
        Path workDir = mTmpRoot.createNewDirectory("ab-build-" + System.nanoTime());
        Path tarFile = workDir.createNewFile("data.tar", null);
        Path abFile = workDir.createNewFile("data.ab", null);
        byte[] payload = content.getBytes(StandardCharsets.UTF_8);
        try (OutputStream os = tarFile.openOutputStream();
             TarArchiveOutputStream tos = new TarArchiveOutputStream(os)) {
            TarArchiveEntry entry = new TarArchiveEntry("apps/" + packageName + "/f/state.txt");
            entry.setSize(payload.length);
            tos.putArchiveEntry(entry);
            tos.write(payload);
            tos.closeArchiveEntry();
            tos.finish();
        }
        AndroidBackupCreator.fromTar(tarFile, abFile, null, Build.VERSION_CODES.R, compress);
        byte[] result = abFile.getContentAsBinary();
        workDir.delete();
        return result;
    }

    @NonNull
    private static byte[] buildEncryptedAbBytes(boolean compress, int ciphertextLength) throws IOException {
        String header = "ANDROID BACKUP\n5\n" + (compress ? "1" : "0") + "\nAES-256\n"
                + "00112233445566778899aabbccddeeff\n"
                + "ffeeddccbbaa99887766554433221100\n"
                + "10000\n"
                + "0102030405060708090a0b0c0d0e0f10\n"
                + "aabbccddeeff00112233445566778899\n";
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        baos.write(header.getBytes(StandardCharsets.UTF_8));
        byte[] ciphertext = new byte[ciphertextLength];
        Arrays.fill(ciphertext, (byte) 0x5A);
        baos.write(ciphertext);
        return baos.toByteArray();
    }

    @NonNull
    private static byte[] buildHeaderWithEmptyTarBytes() throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        baos.write(HEADER_ONLY_COMPRESSED.getBytes(StandardCharsets.UTF_8));
        try (DeflaterOutputStream dos = new DeflaterOutputStream(baos, new Deflater(Deflater.DEFAULT_COMPRESSION), true)) {
            dos.write(new byte[1024]);
            dos.finish();
        }
        return baos.toByteArray();
    }

    private static void writeBytes(@NonNull Path file, @NonNull byte[] bytes) throws IOException {
        try (OutputStream os = file.openOutputStream()) {
            os.write(bytes);
        }
    }
}
