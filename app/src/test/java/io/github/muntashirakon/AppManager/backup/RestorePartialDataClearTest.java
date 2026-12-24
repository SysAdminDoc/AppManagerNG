// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.backup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.LooperMode;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import io.github.muntashirakon.AppManager.backup.struct.RestoreOpOptions;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.utils.DigestUtils;
import io.github.muntashirakon.AppManager.utils.RoboUtils;
import io.github.muntashirakon.AppManager.utils.TarUtils;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;
import io.github.muntashirakon.test.CachedAppContext;
import io.github.muntashirakon.test.shadows.ShadowPackageManagerCompat;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.INSTRUMENTATION_TEST)
public class RestorePartialDataClearTest {
    private static final String PACKAGE = "com.example.partial";
    private static final String INTERNAL_DIR = "/data/user/0/" + PACKAGE;
    private static final String EXTERNAL_DATA_DIR = "/storage/emulated/0/Android/data/" + PACKAGE;
    private static final String OBB_DIR = "/storage/emulated/0/Android/obb/" + PACKAGE;
    private static final String MEDIA_DIR = "/storage/emulated/0/Android/media/" + PACKAGE;

    private Path mTmpRoot;
    private String mPreviousVolume;

    @Before
    public void setUp() {
        CachedAppContext.forgetWithPrefs();
        mTmpRoot = Paths.get(RoboUtils.getTestBaseDir());
        mPreviousVolume = Prefs.Storage.getVolumePath().toString();
        Prefs.Storage.setVolumePath(mTmpRoot.getUri().toString());
        ShadowPackageManagerCompat.resetClearApplicationUserDataCalls();
        ShadowPackageManagerCompat.resetPackageInfo();
        registerInstalledPackage();
    }

    @After
    public void tearDown() {
        RestoreOp.setDirectoryCommandHook(null);
        ShadowPackageManagerCompat.resetClearApplicationUserDataCalls();
        ShadowPackageManagerCompat.resetPackageInfo();
        for (Path child : mTmpRoot.listFiles()) {
            child.delete();
        }
        Prefs.Storage.setVolumePath(mPreviousVolume);
        CachedAppContext.forgetWithPrefs();
    }

    @Test
    public void restoringOnlyExternalDataDoesNotClearPrivateInternalData() throws Exception {
        String backupId = createBackup(
                new String[]{INTERNAL_DIR, EXTERNAL_DATA_DIR},
                new String[]{"internal-from-backup", "external-from-backup"},
                BackupFlags.BACKUP_INT_DATA | BackupFlags.BACKUP_EXT_DATA);
        Path existingInternalFile = writeLiveFile(INTERNAL_DIR, "session.txt", "live-private-session");
        List<String> restoredDirs = Collections.synchronizedList(new ArrayList<>());
        RestoreOp.setDirectoryCommandHook(command -> {
            if ("chown".equals(command[0])) {
                restoredDirs.add(command[command.length - 1].replace('\\', '/'));
            }
            return true;
        });

        new BackupManager().restore(new RestoreOpOptions(PACKAGE, 0, backupId, BackupFlags.BACKUP_EXT_DATA), null);

        assertEquals(0, ShadowPackageManagerCompat.getClearApplicationUserDataCalls());
        assertEquals("live-private-session", existingInternalFile.getContentAsString());
        assertEquals(1, restoredDirs.size());
        assertEquals("external-from-backup",
                Paths.get(restoredDirs.get(0)).findFile("payload.txt").getContentAsString());
    }

    @Test
    public void restoringOnlyObbAndMediaDoesNotClearPrivateInternalData() throws Exception {
        String backupId = createBackup(
                new String[]{INTERNAL_DIR, OBB_DIR, MEDIA_DIR},
                new String[]{"internal-from-backup", "obb-from-backup", "media-from-backup"},
                BackupFlags.BACKUP_INT_DATA | BackupFlags.BACKUP_EXT_OBB_MEDIA);
        Path existingInternalFile = writeLiveFile(INTERNAL_DIR, "session.txt", "live-private-session");
        List<String> restoredDirs = Collections.synchronizedList(new ArrayList<>());
        RestoreOp.setDirectoryCommandHook(command -> {
            if ("chown".equals(command[0])) {
                restoredDirs.add(command[command.length - 1].replace('\\', '/'));
            }
            return true;
        });

        new BackupManager().restore(new RestoreOpOptions(PACKAGE, 0, backupId, BackupFlags.BACKUP_EXT_OBB_MEDIA), null);

        assertEquals(0, ShadowPackageManagerCompat.getClearApplicationUserDataCalls());
        assertEquals("live-private-session", existingInternalFile.getContentAsString());
        assertEquals(2, restoredDirs.size());
        assertEquals("obb-from-backup",
                Paths.get(restoredDirs.get(0)).findFile("payload.txt").getContentAsString());
        assertEquals("media-from-backup",
                Paths.get(restoredDirs.get(1)).findFile("payload.txt").getContentAsString());
    }

    @Test
    public void externalOnlyBackupRestoredWithDefaultDataFlagsDoesNotClearPrivateInternalData() throws Exception {
        String backupId = createBackup(
                new String[]{EXTERNAL_DATA_DIR},
                new String[]{"external-only-payload"},
                BackupFlags.BACKUP_EXT_DATA);
        Path existingInternalFile = writeLiveFile(INTERNAL_DIR, "session.txt", "live-private-session");
        List<String> restoredDirs = Collections.synchronizedList(new ArrayList<>());
        RestoreOp.setDirectoryCommandHook(command -> {
            if ("chown".equals(command[0])) {
                restoredDirs.add(command[command.length - 1].replace('\\', '/'));
            }
            return true;
        });

        int defaultDataFlags = BackupFlags.BACKUP_INT_DATA
                | BackupFlags.BACKUP_EXT_DATA
                | BackupFlags.BACKUP_EXT_OBB_MEDIA;
        new BackupManager().restore(new RestoreOpOptions(PACKAGE, 0, backupId, defaultDataFlags), null);

        assertEquals(0, ShadowPackageManagerCompat.getClearApplicationUserDataCalls());
        assertEquals("live-private-session", existingInternalFile.getContentAsString());
        assertEquals(1, restoredDirs.size());
        assertEquals("external-only-payload",
                Paths.get(restoredDirs.get(0)).findFile("payload.txt").getContentAsString());
    }

    @Test
    @org.robolectric.annotation.Config(sdk = android.os.Build.VERSION_CODES.R)
    public void externalOnlyRestoreWithKeyStoreBackupSkipsMasterKeyAndKeyStoreRestore() throws Exception {
        String backupId = createBackup(
                new String[]{INTERNAL_DIR, EXTERNAL_DATA_DIR},
                new String[]{"internal-from-backup", "external-from-backup"},
                BackupFlags.BACKUP_INT_DATA | BackupFlags.BACKUP_EXT_DATA,
                true);
        Path existingInternalFile = writeLiveFile(INTERNAL_DIR, "session.txt", "live-private-session");
        List<String> restoredDirs = Collections.synchronizedList(new ArrayList<>());
        RestoreOp.setDirectoryCommandHook(command -> {
            if ("chown".equals(command[0])) {
                restoredDirs.add(command[command.length - 1].replace('\\', '/'));
            }
            return true;
        });

        // Backup has keyStore=true and no keystore archive/master key on host; external-only
        // restore must not check the master key or attempt to stage/restore KeyStore files.
        new BackupManager().restore(new RestoreOpOptions(PACKAGE, 0, backupId, BackupFlags.BACKUP_EXT_DATA), null);

        assertEquals(0, ShadowPackageManagerCompat.getClearApplicationUserDataCalls());
        assertEquals("live-private-session", existingInternalFile.getContentAsString());
        assertEquals(1, restoredDirs.size());
        assertEquals("external-from-backup",
                Paths.get(restoredDirs.get(0)).findFile("payload.txt").getContentAsString());
    }

    @Test
    public void restoringInternalAndExternalDataStillClearsAppDataBeforeCommit() throws Exception {
        String backupId = createBackup(
                new String[]{INTERNAL_DIR, EXTERNAL_DATA_DIR},
                new String[]{"internal-restored", "external-restored"},
                BackupFlags.BACKUP_INT_DATA | BackupFlags.BACKUP_EXT_DATA);
        List<String> restoredDirs = Collections.synchronizedList(new ArrayList<>());
        RestoreOp.setDirectoryCommandHook(command -> {
            if ("chown".equals(command[0])) {
                restoredDirs.add(command[command.length - 1].replace('\\', '/'));
            }
            return true;
        });

        new BackupManager().restore(new RestoreOpOptions(PACKAGE, 0, backupId,
                BackupFlags.BACKUP_INT_DATA | BackupFlags.BACKUP_EXT_DATA), null);

        assertEquals(1, ShadowPackageManagerCompat.getClearApplicationUserDataCalls());
        assertEquals(2, restoredDirs.size());
        assertEquals("internal-restored",
                Paths.get(restoredDirs.get(0)).findFile("payload.txt").getContentAsString());
        assertEquals("external-restored",
                Paths.get(restoredDirs.get(1)).findFile("payload.txt").getContentAsString());
    }

    private void registerInstalledPackage() {
        ApplicationInfo appInfo = new ApplicationInfo();
        appInfo.packageName = PACKAGE;
        appInfo.uid = 10455;
        appInfo.publicSourceDir = RoboUtils.getTestBaseDir().getAbsolutePath()
                + "/data/app/" + PACKAGE + "/base.apk";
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
        Path liveDir = BackupDataDirectoryInfo.getInfo(rawDir, 0).getDirectory();
        if (!liveDir.exists()) {
            assertTrue(liveDir.mkdirs());
        }
        Path file = liveDir.createNewFile(fileName, null);
        writeBytes(file, content.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    @NonNull
    private String createBackup(@NonNull String[] dataDirs, @NonNull String[] payloads, int flags) throws Exception {
        return createBackup(dataDirs, payloads, flags, false);
    }

    @NonNull
    private String createBackup(@NonNull String[] dataDirs, @NonNull String[] payloads, int flags, boolean keyStore)
            throws Exception {
        String uuid = "11111111-1111-1111-1111-111111111111";
        Path backupPath = Prefs.Storage.getAppManagerDirectory()
                .findOrCreateDirectory(BackupItems.BACKUP_DIRECTORY)
                .findOrCreateDirectory(uuid);
        List<Path> checksumFiles = new ArrayList<>();
        for (int i = 0; i < dataDirs.length; ++i) {
            Path srcDir = mTmpRoot.createNewDirectory("src-" + i + "-" + System.nanoTime());
            writeBytes(srcDir.createNewFile("payload.txt", null), payloads[i].getBytes(StandardCharsets.UTF_8));
            List<Path> archives = TarUtils.create(TarUtils.TAR_GZIP, srcDir, backupPath,
                    BackupUtils.getDataFilePrefix(i, BackupManager.getExt(TarUtils.TAR_GZIP)),
                    null, null, null, false);
            assertNotNull(archives);
            assertEquals(1, archives.size());
            checksumFiles.add(archives.get(0));
        }

        JSONObject info = new JSONObject();
        info.put("version", 7);
        info.put("backup_time", 1757779627086L);
        info.put("flags", flags);
        info.put("user_handle", 0);
        info.put("tar_type", TarUtils.TAR_GZIP);
        info.put("checksum_algo", DigestUtils.SHA_256);
        info.put("crypto", CryptoUtils.MODE_NO_ENCRYPTION);

        JSONArray dataDirsJson = new JSONArray();
        for (String dir : dataDirs) {
            dataDirsJson.put(dir);
        }
        JSONObject meta = new JSONObject();
        meta.put("version", 7);
        meta.put("backup_name", JSONObject.NULL);
        meta.put("label", "Partial App");
        meta.put("package_name", PACKAGE);
        meta.put("version_name", "1.0");
        meta.put("version_code", 1);
        meta.put("data_dirs", dataDirsJson);
        meta.put("is_system", false);
        meta.put("is_split_apk", false);
        meta.put("split_configs", new JSONArray());
        meta.put("has_rules", false);
        meta.put("apk_name", "base.apk");
        meta.put("instruction_set", "arm64");
        meta.put("key_store", keyStore);
        meta.put("installer", JSONObject.NULL);
        meta.put("default_roles", new JSONArray());
        meta.put("verification_status", "verified");
        meta.put("verification_time", 1757779627086L);
        meta.put("verification_failed_files", 0);

        Path infoFile = backupPath.createNewFile(MetadataManager.INFO_V5_FILE, null);
        Path metaFile = backupPath.createNewFile(MetadataManager.META_V5_FILE, null);
        writeBytes(infoFile, info.toString().getBytes(StandardCharsets.UTF_8));
        writeBytes(metaFile, meta.toString().getBytes(StandardCharsets.UTF_8));
        checksumFiles.add(infoFile);
        checksumFiles.add(metaFile);

        try (BackupItems.Checksum checksum = new BackupItems.Checksum(
                backupPath.createNewFile("checksums.txt", null), "w")) {
            for (Path file : checksumFiles) {
                checksum.add(file.getName(), DigestUtils.getHexDigest(DigestUtils.SHA_256, file));
            }
        }
        return BackupUtils.getV5RelativeDir(uuid);
    }

    private static void writeBytes(@NonNull Path file, @NonNull byte[] bytes) throws IOException {
        try (OutputStream os = file.openOutputStream()) {
            os.write(bytes);
        }
    }
}
