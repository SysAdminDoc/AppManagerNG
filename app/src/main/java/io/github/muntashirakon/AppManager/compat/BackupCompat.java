// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.compat;

import android.annotation.UserIdInt;
import android.app.backup.IBackupManager;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;
import android.os.UserHandleHidden;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.util.ArrayList;
import java.util.List;

import aosp.libcore.util.EmptyArray;
import io.github.muntashirakon.AppManager.ipc.ProxyBinder;
import io.github.muntashirakon.AppManager.utils.ArrayUtils;
import io.github.muntashirakon.AppManager.utils.ExUtils;
import io.github.muntashirakon.AppManager.utils.ParcelFileDescriptorUtil;

/**
 * A complete recreation of the `bu` command (i.e. com.android.commands.bu.Backup class) with support for setting a
 * file location. Although the help page of the command include an -f switch for file, it actually does not work with
 * the command and only intended for ADB itself.
 */
public final class BackupCompat {

    @VisibleForTesting
    public interface TestBackend {
        boolean isAppEligibleForBackupForUser(@UserIdInt int userId, @NonNull String packageName);

        void adbBackup(@UserIdInt int userId, @NonNull OutputStream outputStream, boolean includeApks,
                       boolean includeObbs, boolean includeShared, boolean doWidgets, boolean allApps,
                       boolean allIncludesSystem, boolean doCompress, boolean doKeyValue,
                       @NonNull String[] packageNames) throws RemoteException, IOException;

        void adbRestore(@UserIdInt int userId, @NonNull InputStream inputStream) throws RemoteException, IOException;
    }

    @Nullable
    private static volatile TestBackend sTestBackend;

    @VisibleForTesting
    public static void setTestBackend(@Nullable TestBackend backend) {
        sTestBackend = backend;
    }

    private BackupCompat() {
    }

    /**
     * @see IBackupManager#setBackupEnabledForUser(int, boolean)
     */
    public static void setBackupEnabledForUser(@UserIdInt int userId, boolean isEnabled) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                getBackupManager().setBackupEnabledForUser(userId, isEnabled);
            } else {
                getBackupManager().setBackupEnabled(isEnabled);
            }
        } catch (RemoteException e) {
            ExUtils.rethrowFromSystemServer(e);
        }
    }

    /**
     * @see IBackupManager#isBackupEnabledForUser(int)
     */
    public static boolean isBackupEnabledForUser(@UserIdInt int userId) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                return getBackupManager().isBackupEnabledForUser(userId);
            }
            if (UserHandleHidden.myUserId() == userId) {
                return getBackupManager().isBackupEnabled();
            }
            // Multiuser backup only available since Android 10
            return false;
        } catch (RemoteException e) {
            return ExUtils.rethrowFromSystemServer(e);
        }
    }

    public static boolean setBackupPassword(String currentPw, String newPw) {
        try {
            return getBackupManager().setBackupPassword(currentPw, newPw);
        } catch (RemoteException e) {
            return ExUtils.rethrowFromSystemServer(e);
        }
    }

    public static boolean hasBackupPassword() {
        try {
            return getBackupManager().hasBackupPassword();
        } catch (RemoteException e) {
            return ExUtils.rethrowFromSystemServer(e);
        }
    }

    /**
     * Runs {@code adbBackup} and copies its pipe stream into {@code outputStream}, propagating any
     * transfer error before returning.
     */
    public static void adbBackupToStream(@UserIdInt int userId, @NonNull OutputStream outputStream,
                                         boolean includeApks, boolean includeObbs, boolean includeShared,
                                         boolean doWidgets, boolean allApps, boolean allIncludesSystem,
                                         boolean doCompress, boolean doKeyValue,
                                         @NonNull String[] packageNames) throws IOException, RemoteException {
        TestBackend backend = sTestBackend;
        if (backend != null) {
            PipedInputStream pipedIn = new PipedInputStream(65536);
            PipedOutputStream pipedOut = new PipedOutputStream(pipedIn);
            ParcelFileDescriptorUtil.TransferThread t = ParcelFileDescriptorUtil.startTransfer(pipedIn, outputStream);
            try {
                backend.adbBackup(userId, pipedOut, includeApks, includeObbs, includeShared, doWidgets,
                        allApps, allIncludesSystem, doCompress, doKeyValue, packageNames);
            } finally {
                try {
                    pipedOut.close();
                } catch (IOException ignored) {
                }
                joinQuietly(t, 5000);
            }
            joinTransferAndCheck(t);
            return;
        }
        ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
        ParcelFileDescriptor readSide = pipe[0];
        ParcelFileDescriptor writeSide = pipe[1];
        // The transfer thread drains readSide into outputStream. We must close our copy of
        // writeSide after handing it to adbBackup so the reader sees EOF, then join the transfer
        // thread (even when adbBackup throws) before returning — otherwise the tail of the .ab
        // stream is lost, descriptors leak, or cleanup deletes the staging file while t still writes.
        ParcelFileDescriptorUtil.TransferThread t = ParcelFileDescriptorUtil.pipeTo(outputStream, readSide);
        try {
            adbBackup(userId, writeSide, includeApks, includeObbs, includeShared, doWidgets,
                    allApps, allIncludesSystem, doCompress, doKeyValue, packageNames);
        } finally {
            try {
                writeSide.close();
            } catch (IOException ignored) {
            }
            joinQuietly(t, 5000);
        }
        joinTransferAndCheck(t);
    }

    /**
     * Streams an {@code .ab} archive into {@code adbRestore} and verifies that Android actually
     * consumed the stream. Android's {@code UserBackupManagerService} returns normally when the
     * user refuses or times out the restore confirmation dialog without reading a single byte.
     */
    public static void adbRestoreFromStream(@UserIdInt int userId, @NonNull InputStream inputStream)
            throws IOException, RemoteException {
        TestBackend backend = sTestBackend;
        if (backend != null) {
            PipedInputStream pipedIn = new PipedInputStream(65536);
            PipedOutputStream pipedOut = new PipedOutputStream(pipedIn);
            ParcelFileDescriptorUtil.TransferThread t = ParcelFileDescriptorUtil.startTransfer(inputStream, pipedOut);
            boolean readEndClosed = false;
            try {
                backend.adbRestore(userId, pipedIn);
                readEndClosed = verifyAdbRestoreConsumed(t, pipedIn, pipedIn);
            } finally {
                if (!readEndClosed) {
                    try {
                        pipedIn.close();
                    } catch (IOException ignored) {
                    }
                }
                joinQuietly(t, 2000);
            }
            return;
        }
        ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
        ParcelFileDescriptor readSide = pipe[0];
        ParcelFileDescriptor writeSide = pipe[1];
        // The transfer thread feeds inputStream into writeSide; adbRestore reads readSide.
        // Inspect whether Android consumed the stream before closing readSide.
        ParcelFileDescriptorUtil.TransferThread t = ParcelFileDescriptorUtil.pipeFrom(inputStream, writeSide);
        boolean readEndClosed = false;
        try {
            adbRestore(userId, readSide);
            readEndClosed = verifyAdbRestoreConsumed(t, readSide, null);
        } finally {
            if (!readEndClosed) {
                try {
                    readSide.close();
                } catch (IOException ignored) {
                }
            }
            joinQuietly(t, 2000);
        }
    }

    /**
     * Verifies that {@code t} finished transferring all bytes and no unread bytes remain on the
     * read end of the pipe. Returns {@code true} if this method closed {@code readEndCloseable}.
     */
    private static boolean verifyAdbRestoreConsumed(@NonNull ParcelFileDescriptorUtil.TransferThread t,
                                                    @NonNull java.io.Closeable readEndCloseable,
                                                    @Nullable InputStream directReadStream) throws IOException {
        try {
            // Brief grace window for TransferThread to observe EOF/close right as adbRestore returns.
            t.join(250);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while finishing ADB restore transfer.", e);
        }
        if (t.isAlive()) {
            // Transfer thread is still blocked writing into the pipe, meaning Android did not
            // drain the stream (prompt refused, timed out, or aborted). Close the read end so
            // TransferThread unblocks with EPIPE instead of hanging.
            try {
                readEndCloseable.close();
            } catch (IOException ignored) {
            }
            joinQuietly(t, 2000);
            throw new IOException(
                    "ADB restore was refused, timed out, or aborted before Android read the backup data.");
        }
        IOException transferError = t.getError();
        if (transferError != null) {
            throw new IOException(
                    "ADB restore stopped before Android finished reading the backup data.", transferError);
        }
        if (!t.isCompleted() || t.getBytesTransferred() <= 0) {
            throw new IOException("ADB restore did not transfer any backup data to Android.");
        }
        // TransferThread has exited and closed writeSide, so reading from the read end will not
        // block. For uncompressed .ab archives, AOSP's TarBackupReader stops on the first 512-byte
        // zero EOF block, legitimately leaving the second 512-byte zero block (or up to a standard
        // 10 KiB TAR zero-padding record) unread in the pipe. Any non-zero unread byte or unread
        // stream spanning the full archive means Android did not consume the backup (refused,
        // timed out, or aborted).
        if (directReadStream != null) {
            try {
                assertNoSubstantiveUnreadData(directReadStream, t.getBytesTransferred());
            } finally {
                try {
                    directReadStream.close();
                } catch (IOException ignored) {
                }
            }
            return true;
        }
        ParcelFileDescriptor readPfd = (ParcelFileDescriptor) readEndCloseable;
        try (InputStream probe = new ParcelFileDescriptor.AutoCloseInputStream(readPfd)) {
            assertNoSubstantiveUnreadData(probe, t.getBytesTransferred());
        }
        return true;
    }

    private static final int MAX_TRAILING_TAR_ZERO_PADDING_BYTES = 10240;

    private static void assertNoSubstantiveUnreadData(@NonNull InputStream probe, long bytesTransferred)
            throws IOException {
        byte[] buf = new byte[4096];
        long unreadBytes = 0;
        boolean sawNonZero = false;
        int n;
        while ((n = probe.read(buf)) != -1) {
            for (int i = 0; i < n; ++i) {
                if (buf[i] != 0) {
                    sawNonZero = true;
                    break;
                }
            }
            unreadBytes += n;
            if (sawNonZero || unreadBytes > MAX_TRAILING_TAR_ZERO_PADDING_BYTES || unreadBytes >= bytesTransferred) {
                break;
            }
        }
        if (unreadBytes > 0
                && (sawNonZero || unreadBytes > MAX_TRAILING_TAR_ZERO_PADDING_BYTES || unreadBytes >= bytesTransferred)) {
            throw new IOException(
                    "ADB restore was refused or timed out (Android did not read the backup data).");
        }
    }

    private static void joinQuietly(@NonNull Thread thread, long timeoutMs) {
        if (!thread.isAlive()) {
            return;
        }
        try {
            thread.join(timeoutMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void joinTransferAndCheck(@NonNull ParcelFileDescriptorUtil.TransferThread t) throws IOException {
        try {
            t.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while finishing ADB backup transfer", e);
        }
        t.rethrowError();
        if (!t.isCompleted()) {
            throw new IOException("ADB backup transfer did not complete cleanly.");
        }
    }

    @SuppressWarnings("deprecation")
    public static void adbBackup(@UserIdInt int userId, ParcelFileDescriptor fd, boolean includeApks, boolean includeObbs,
                                 boolean includeShared, boolean doWidgets, boolean allApps, boolean allIncludesSystem,
                                 boolean doCompress, boolean doKeyValue, String[] packageNames) throws RemoteException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getBackupManager().adbBackup(userId, fd, includeApks, includeObbs, includeShared, doWidgets, allApps, allIncludesSystem, doCompress, doKeyValue, packageNames);
        } else {
            if (UserHandleHidden.myUserId() != userId) {
                throw new RemoteException("Backup only allowed for current user");
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                getBackupManager().adbBackup(fd, includeApks, includeObbs, includeShared, doWidgets, allApps, allIncludesSystem, doCompress, doKeyValue, packageNames);
            } else {
                getBackupManager().fullBackup(fd, includeApks, includeObbs, includeShared, doWidgets, allApps, allIncludesSystem, doCompress, packageNames);
            }
        }
    }

    @SuppressWarnings("deprecation")
    public static void adbRestore(@UserIdInt int userId, ParcelFileDescriptor fd) throws RemoteException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getBackupManager().adbRestore(userId, fd);
        } else {
            if (UserHandleHidden.myUserId() != userId) {
                throw new RemoteException("Backup only allowed for current user");
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                getBackupManager().adbRestore(fd);
            } else getBackupManager().fullRestore(fd);
        }
    }

    /**
     * Checks whether {@code appInfo} is eligible for {@code adbBackup} under Android's
     * {@code BackupEligibilityRules}. On Android 12 (API 31) and later, non-debuggable apps
     * targeting API 31+ are excluded from ADB full backup even when {@code allowBackup=true}
     * makes them eligible for cloud backup.
     */
    public static boolean isAppEligibleForAdbBackup(@UserIdInt int userId, @NonNull ApplicationInfo appInfo) {
        if ((appInfo.flags & ApplicationInfo.FLAG_ALLOW_BACKUP) == 0) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && appInfo.targetSdkVersion >= Build.VERSION_CODES.S
                && (appInfo.flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0) {
            return false;
        }
        return isAppEligibleForBackupForUser(userId, appInfo.packageName);
    }

    @SuppressWarnings("deprecation")
    public static boolean isAppEligibleForBackupForUser(@UserIdInt int userId, String packageName) {
        TestBackend backend = sTestBackend;
        if (backend != null) {
            return backend.isAppEligibleForBackupForUser(userId, packageName);
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                return getBackupManager().isAppEligibleForBackupForUser(userId, packageName);
            } else {
                if (UserHandleHidden.myUserId() != userId) {
                    // Multiuser support unavailable
                    return false;
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    return getBackupManager().isAppEligibleForBackup(packageName);
                }
                // In API 23 and earlier, set it to eligible by default
                return true;
            }
        } catch (RemoteException e) {
            return ExUtils.rethrowFromSystemServer(e);
        }
    }

    @SuppressWarnings("deprecation")
    @NonNull
    public static String[] filterAppsEligibleForBackupForUser(@UserIdInt int userId, @NonNull String[] packages) {
        IBackupManager backupManager = getBackupManager();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return ArrayUtils.defeatNullable(ExUtils.<String[]>exceptionAsNull(() -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    backupManager.filterAppsEligibleForBackupForUser(userId, packages);
                } else {
                    backupManager.filterAppsEligibleForBackup(packages);
                }
                return null;
            }));
        }
        if (UserHandleHidden.myUserId() != userId) {
            // Multiuser support unavailable
            return EmptyArray.STRING;
        }
        // Check individually
        List<String> eligibleApps = new ArrayList<>(packages.length);
        for (String packageName : packages) {
            boolean isEligible;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                isEligible = Boolean.TRUE.equals(ExUtils.exceptionAsNull(() ->
                        backupManager.isAppEligibleForBackup(packageName)));
            } else isEligible = true;
            if (isEligible) {
                eligibleApps.add(packageName);
            }
        }
        return eligibleApps.toArray(new String[0]);
    }

    public static IBackupManager getBackupManager() {
        return IBackupManager.Stub.asInterface(ProxyBinder.getService("backup"));
    }
}
