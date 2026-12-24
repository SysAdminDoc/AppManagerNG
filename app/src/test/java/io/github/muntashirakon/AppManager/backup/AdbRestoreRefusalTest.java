// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.backup;

import static org.junit.Assert.assertEquals;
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
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import io.github.muntashirakon.AppManager.backup.adb.AndroidBackupCreator;
import io.github.muntashirakon.AppManager.backup.struct.RestoreOpOptions;
import io.github.muntashirakon.AppManager.compat.BackupCompat;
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
public class AdbRestoreRefusalTest {
    private static final String PACKAGE = "com.example.adbrestore";
    private static final String INTERNAL_DIR = "/data/user/0/" + PACKAGE;
    private static final String OBB_DIR = "/storage/emulated/0/Android/obb/" + PACKAGE;

    private Path mVolRoot;
    private String mPreviousVolume;

    @Before
    public void setUp() {
        CachedAppContext.forgetWithPrefs();
        File volDir = new File(RoboUtils.getTestBaseDir(), "adb-restore-" + System.nanoTime());
        assertTrue(volDir.mkdirs());
        mVolRoot = Paths.get(volDir);
        mPreviousVolume = Prefs.Storage.getVolumePath().toString();
        Prefs.Storage.setVolumePath("file:///" + volDir.getAbsolutePath().replace('\\', '/'));
        BackupCompat.setTestBackend(null);
        ShadowPackageManagerCompat.resetPackageInfo();
        ShadowPackageManagerCompat.resetClearApplicationUserDataCalls();
        registerInstalledPackage();
    }

    @After
    public void tearDown() {
        BackupCompat.setTestBackend(null);
        RestoreOp.setDirectoryCommandHook(null);
        ShadowPackageManagerCompat.resetPackageInfo();
        ShadowPackageManagerCompat.resetClearApplicationUserDataCalls();
        if (mVolRoot != null) {
            mVolRoot.delete();
        }
        Prefs.Storage.setVolumePath(mPreviousVolume);
        CachedAppContext.forgetWithPrefs();
    }

    @Test
    public void refusedSmallAdbRestoreFailsWithReasonAndDoesNotClearAppOrObbData() throws Exception {
        byte[] abBytes = buildAbBytes("small-payload".getBytes(StandardCharsets.UTF_8));
        String backupId = createAdbBackup(abBytes, true);
        Path liveInternal = writeLiveFile(INTERNAL_DIR, "account.json", "signed-in-state");
        Path liveObb = writeLiveFile(OBB_DIR, "main.obb", "live-obb-content");

        // Stub adbRestore to return normally without reading (mirrors Android refusal/timeout).
        stubAdbRestore(inputStream -> {
            // Do not read a single byte.
        });

        BackupException ex = assertThrows(BackupException.class, () ->
                new BackupManager().restore(new RestoreOpOptions(PACKAGE, 0, backupId,
                        BackupFlags.BACKUP_ADB_DATA | BackupFlags.BACKUP_EXT_OBB_MEDIA), null));

        assertEquals(0, ShadowPackageManagerCompat.getClearApplicationUserDataCalls());
        assertNotNull(ex.getMessage());
        assertTrue("Expected refusal/timeout reason, got: " + ex.getMessage(),
                ex.getMessage().contains("refused") || ex.getMessage().contains("timed out"));
        assertEquals("signed-in-state", liveInternal.getContentAsString());
        assertEquals("live-obb-content", liveObb.getContentAsString());
    }

    @Test
    public void refusedLargeAdbRestoreExceedingPipeBufferFailsCleanlyWithoutClearingData() throws Exception {
        // Uncompressed > 64 KiB payload so TransferThread blocks in pipe write until closed.
        byte[] largePayload = new byte[128 * 1024];
        for (int i = 0; i < largePayload.length; ++i) {
            largePayload[i] = (byte) ((i * 31) ^ (i >>> 7));
        }
        byte[] abBytes = buildAbBytes(largePayload, false);
        assertTrue("Expected .ab larger than 64 KiB pipe buffer, got " + abBytes.length,
                abBytes.length > 65536);
        String backupId = createAdbBackup(abBytes, false);
        Path liveInternal = writeLiveFile(INTERNAL_DIR, "account.json", "signed-in-state");

        stubAdbRestore(inputStream -> {
            // Return without reading while TransferThread is blocked on the full pipe.
        });

        BackupException ex = assertThrows(BackupException.class, () ->
                new BackupManager().restore(new RestoreOpOptions(PACKAGE, 0, backupId,
                        BackupFlags.BACKUP_ADB_DATA), null));

        assertEquals(0, ShadowPackageManagerCompat.getClearApplicationUserDataCalls());
        assertNotNull(ex.getMessage());
        assertTrue(ex.getMessage(), ex.getMessage().contains("refused") || ex.getMessage().contains("timed out"));
        assertEquals("signed-in-state", liveInternal.getContentAsString());
    }

    @Test
    public void partiallyReadAdbRestoreFailsWithoutClearingData() throws Exception {
        byte[] abBytes = buildAbBytes("partial-read-payload-1234567890".getBytes(StandardCharsets.UTF_8));
        String backupId = createAdbBackup(abBytes, false);
        Path liveInternal = writeLiveFile(INTERNAL_DIR, "account.json", "signed-in-state");

        stubAdbRestore(inputStream -> {
            byte[] headerPeek = new byte[16];
            int n = inputStream.read(headerPeek);
            assertTrue(n > 0);
            // Stop without reading the rest of the backup.
        });

        assertThrows(BackupException.class, () ->
                new BackupManager().restore(new RestoreOpOptions(PACKAGE, 0, backupId,
                        BackupFlags.BACKUP_ADB_DATA), null));

        assertEquals(0, ShadowPackageManagerCompat.getClearApplicationUserDataCalls());
        assertEquals("signed-in-state", liveInternal.getContentAsString());
    }

    @Test
    public void acceptedAdbRestoreThatConsumesFullStreamSucceedsWithoutPreClearingData() throws Exception {
        byte[] abBytes = buildAbBytes("full-restore-payload".getBytes(StandardCharsets.UTF_8));
        String backupId = createAdbBackup(abBytes, true);
        RestoreOp.setDirectoryCommandHook(command -> true);
        AtomicLong bytesRead = new AtomicLong();

        stubAdbRestore(inputStream -> {
            byte[] buf = new byte[4096];
            int n;
            while ((n = inputStream.read(buf)) != -1) {
                bytesRead.addAndGet(n);
            }
        });

        new BackupManager().restore(new RestoreOpOptions(PACKAGE, 0, backupId,
                BackupFlags.BACKUP_ADB_DATA | BackupFlags.BACKUP_EXT_OBB_MEDIA), null);

        assertEquals(abBytes.length, bytesRead.get());
        assertEquals(0, ShadowPackageManagerCompat.getClearApplicationUserDataCalls());
        Path restoredObb = BackupDataDirectoryInfo.getInfo(
                BackupUtils.getWritableDataDirectory(OBB_DIR, 0, 0), 0).getDirectory().findFile("main.obb");
        assertEquals("backup-obb-content", restoredObb.getContentAsString());
    }

    @Test
    public void acceptedUncompressedAdbRestoreStoppingAtFirstTarZeroBlockSucceeds() throws Exception {
        // Mirrors AOSP PerformAdbRestoreTask / TarBackupReader, which stops reading immediately
        // after the first 512-byte zero EOF block, leaving the second 512-byte zero block unread
        // in the pipe.
        byte[] abBytes = buildAbBytes("uncompressed-restore-payload".getBytes(StandardCharsets.UTF_8), false);
        String backupId = createAdbBackup(abBytes, true);
        RestoreOp.setDirectoryCommandHook(command -> true);
        int stopAt = abBytes.length - 512;
        assertTrue(stopAt > 0);
        AtomicLong bytesRead = new AtomicLong();

        stubAdbRestore(inputStream -> {
            byte[] buf = new byte[512];
            long remaining = stopAt;
            while (remaining > 0) {
                int toRead = (int) Math.min(buf.length, remaining);
                int n = inputStream.read(buf, 0, toRead);
                if (n == -1) {
                    break;
                }
                bytesRead.addAndGet(n);
                remaining -= n;
            }
        });

        new BackupManager().restore(new RestoreOpOptions(PACKAGE, 0, backupId,
                BackupFlags.BACKUP_ADB_DATA | BackupFlags.BACKUP_EXT_OBB_MEDIA), null);

        assertEquals(stopAt, bytesRead.get());
        assertEquals(0, ShadowPackageManagerCompat.getClearApplicationUserDataCalls());
        Path restoredObb = BackupDataDirectoryInfo.getInfo(
                BackupUtils.getWritableDataDirectory(OBB_DIR, 0, 0), 0).getDirectory().findFile("main.obb");
        assertEquals("backup-obb-content", restoredObb.getContentAsString());
    }

    @Test
    public void obbOnlyRestoreFromAdbPlusObbBackupSkipsAdbRestore() throws Exception {
        byte[] abBytes = buildAbBytes("adb-data-should-not-run".getBytes(StandardCharsets.UTF_8), false);
        String backupId = createAdbBackup(abBytes, true);
        Path liveInternal = writeLiveFile(INTERNAL_DIR, "account.json", "signed-in-state");
        RestoreOp.setDirectoryCommandHook(command -> true);
        AtomicLong adbRestoreCalls = new AtomicLong();

        stubAdbRestore(inputStream -> adbRestoreCalls.incrementAndGet());

        new BackupManager().restore(new RestoreOpOptions(PACKAGE, 0, backupId,
                BackupFlags.BACKUP_EXT_OBB_MEDIA), null);

        assertEquals(0, adbRestoreCalls.get());
        assertEquals(0, ShadowPackageManagerCompat.getClearApplicationUserDataCalls());
        assertEquals("signed-in-state", liveInternal.getContentAsString());
        Path restoredObb = BackupDataDirectoryInfo.getInfo(
                BackupUtils.getWritableDataDirectory(OBB_DIR, 0, 0), 0).getDirectory().findFile("main.obb");
        assertEquals("backup-obb-content", restoredObb.getContentAsString());
    }

    private interface AdbRestoreConsumer {
        void accept(@NonNull InputStream inputStream) throws IOException;
    }

    private void stubAdbRestore(@NonNull AdbRestoreConsumer consumer) {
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
            }

            @Override
            public void adbRestore(int userId, @NonNull InputStream inputStream) throws IOException {
                consumer.accept(inputStream);
            }
        });
    }

    private void registerInstalledPackage() {
        ApplicationInfo appInfo = new ApplicationInfo();
        appInfo.packageName = PACKAGE;
        appInfo.uid = 10510;
        appInfo.publicSourceDir = mVolRoot.getFilePath() + "/data/app/" + PACKAGE + "/base.apk";
        appInfo.sourceDir = appInfo.publicSourceDir;
        appInfo.dataDir = INTERNAL_DIR;
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.packageName = PACKAGE;
        packageInfo.applicationInfo = appInfo;
        ShadowPackageManagerCompat.setPackageInfoForUser(PACKAGE, 0, packageInfo);
    }

    @NonNull
    private Path writeLiveFile(@NonNull String rawDir, @NonNull String fileName, @NonNull String content)
            throws IOException {
        Path liveDir = BackupDataDirectoryInfo.getInfo(
                BackupUtils.getWritableDataDirectory(rawDir, 0, 0), 0).getDirectory();
        if (!liveDir.exists()) {
            assertTrue(liveDir.mkdirs());
        }
        Path file = liveDir.createNewFile(fileName, null);
        writeBytes(file, content.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    @NonNull
    private String createAdbBackup(@NonNull byte[] abBytes, boolean includeObb) throws Exception {
        String uuid = "cccccccc-cccc-cccc-cccc-cccccccccccc";
        Path backupDir = Prefs.Storage.getAppManagerDirectory()
                .findOrCreateDirectory(BackupItems.BACKUP_DIRECTORY)
                .findOrCreateDirectory(uuid);
        JSONArray dataDirs = new JSONArray();
        int abIndex = 0;
        Path obbArchive = null;
        if (includeObb) {
            Path obbSrc = mVolRoot.createNewDirectory("obb-src-" + System.nanoTime());
            writeBytes(obbSrc.createNewFile("main.obb", null), "backup-obb-content".getBytes(StandardCharsets.UTF_8));
            List<Path> archives = TarUtils.create(TarUtils.TAR_GZIP, obbSrc, backupDir,
                    BackupUtils.getDataFilePrefix(0, BackupManager.getExt(TarUtils.TAR_GZIP)),
                    null, null, null, false);
            assertEquals(1, archives.size());
            obbArchive = archives.get(0);
            dataDirs.put(OBB_DIR);
            abIndex = 1;
        }
        Path abFile = backupDir.createNewFile(BackupUtils.getDataFilePrefix(abIndex, ".ab"), null);
        writeBytes(abFile, abBytes);
        dataDirs.put(BackupManager.DATA_BACKUP_SPECIAL_ADB);

        int flags = BackupFlags.BACKUP_ADB_DATA | (includeObb ? BackupFlags.BACKUP_EXT_OBB_MEDIA : 0);
        JSONObject info = new JSONObject();
        info.put("version", 7);
        info.put("backup_time", 1757779627086L);
        info.put("flags", flags);
        info.put("user_handle", 0);
        info.put("tar_type", TarUtils.TAR_GZIP);
        info.put("checksum_algo", DigestUtils.SHA_256);
        info.put("crypto", CryptoUtils.MODE_NO_ENCRYPTION);

        JSONObject meta = new JSONObject();
        meta.put("version", 7);
        meta.put("backup_name", JSONObject.NULL);
        meta.put("label", "ADB Restore App");
        meta.put("package_name", PACKAGE);
        meta.put("version_name", "1.0");
        meta.put("version_code", 1);
        meta.put("data_dirs", dataDirs);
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
            if (obbArchive != null) {
                checksum.add(obbArchive.getName(), DigestUtils.getHexDigest(DigestUtils.SHA_256, obbArchive));
            }
            checksum.add(abFile.getName(), DigestUtils.getHexDigest(DigestUtils.SHA_256, abFile));
            checksum.add(infoFile.getName(), DigestUtils.getHexDigest(DigestUtils.SHA_256, infoFile));
            checksum.add(metaFile.getName(), DigestUtils.getHexDigest(DigestUtils.SHA_256, metaFile));
        }
        return BackupUtils.getV5RelativeDir(uuid);
    }

    @NonNull
    private byte[] buildAbBytes(@NonNull byte[] payload) throws IOException {
        return buildAbBytes(payload, true);
    }

    @NonNull
    private byte[] buildAbBytes(@NonNull byte[] payload, boolean compress) throws IOException {
        Path workDir = mVolRoot.createNewDirectory("ab-restore-build-" + System.nanoTime());
        Path tarFile = workDir.createNewFile("data.tar", null);
        Path abFile = workDir.createNewFile("data.ab", null);
        try (OutputStream os = tarFile.openOutputStream();
             TarArchiveOutputStream tos = new TarArchiveOutputStream(os)) {
            TarArchiveEntry entry = new TarArchiveEntry("apps/" + PACKAGE + "/f/state.bin");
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

    private static void writeBytes(@NonNull Path file, @NonNull byte[] bytes) throws IOException {
        try (OutputStream os = file.openOutputStream()) {
            os.write(bytes);
        }
    }
}
