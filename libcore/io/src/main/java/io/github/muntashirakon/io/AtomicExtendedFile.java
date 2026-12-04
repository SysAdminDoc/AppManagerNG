// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.io;

import android.os.Build;
import android.os.RemoteException;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import java.util.UUID;

/**
 * Static library support version of the framework's {@link android.util.AtomicFile}, a helper class
 * for performing atomic operations on a file by writing to a new file and renaming it into the
 * place of the original file after the write has successfully completed.
 * <p>
 * Atomic file guarantees file integrity by ensuring that a file has been completely written and
 * sync'd to disk before renaming it to the original file. Previously this is done by renaming the
 * original file to a backup file beforehand, but this approach couldn't handle the case where the
 * file is created for the first time. This class will also handle the backup file created by the
 * old implementation properly.
 * <p>
 * Each write uses its own staging file. Concurrent writes publish whole versions in commit
 * order. Callers must coordinate read-modify-write operations and deletion themselves.
 */
public class AtomicExtendedFile {
    private static final String TAG = "AtomicExtendedFile";

    private final ExtendedFile mBaseName;
    private final ExtendedFile mLegacyNewName;
    private final ExtendedFile mLegacyBackupName;

    /**
     * Create a new AtomicFile for a file located at the given File path.
     */
    public AtomicExtendedFile(@NonNull ExtendedFile baseName) {
        mBaseName = baseName;
        ExtendedFile parent = Objects.requireNonNull(baseName.getParentFile());
        mLegacyNewName = parent.getChildFile(baseName.getName() + ".new");
        mLegacyBackupName = parent.getChildFile(baseName.getName() + ".bak");
    }

    /**
     * Return the path to the base file.  You should not generally use this,
     * as the data at that path may not be valid.
     */
    @NonNull
    public ExtendedFile getBaseFile() {
        return mBaseName;
    }

    /**
     * Delete the base file and any legacy staging or backup file.
     */
    public void delete() {
        mBaseName.delete();
        mLegacyNewName.delete();
        mLegacyBackupName.delete();
    }

    @FunctionalInterface
    public interface Writer {
        void write(@NonNull OutputStream stream) throws IOException;
    }

    /**
     * Write a replacement, synchronize it, and atomically publish it. The callback
     * must flush any buffering it adds and leave the supplied stream open.
     */
    @WorkerThread
    public void write(@NonNull Writer writer) throws IOException {
        if (mLegacyBackupName.exists()) {
            rename(mLegacyBackupName, mBaseName);
        }

        ExtendedFile parent = Objects.requireNonNull(mBaseName.getParentFile());
        if (!parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) {
            throw new IOException("Failed to create directory for " + mBaseName);
        }
        // A distinct sibling isolates each write. The IFW watcher only loads .xml files.
        ExtendedFile pending = parent.getChildFile(".atomic-" + UUID.randomUUID() + ".new");
        if (!pending.createNewFile()) {
            throw new IOException("Failed to create staging file " + pending);
        }
        boolean committed = false;
        try {
            if (pending instanceof RemoteFile) {
                try (FileChannel channel = ((RemoteFile) pending).openWriteChannel()) {
                    writer.write(Channels.newOutputStream(channel));
                    channel.force(true);
                }
            } else {
                try (FileOutputStream stream = pending.newOutputStream()) {
                    writer.write(stream);
                    stream.getFD().sync();
                }
            }
            rename(pending, mBaseName);
            committed = true;
        } finally {
            if (!committed && !pending.delete()) {
                Log.e(TAG, "Failed to delete staging file " + pending);
            }
        }
    }

    /**
     * Open the atomic file for reading. You should call close() on the FileInputStream when you are
     * done reading from it.
     * <p>
     * You must do your own threading protection for access to AtomicFile.
     */
    @WorkerThread
    @NonNull
    public FileInputStream openRead() throws IOException, RemoteException {
        if (mLegacyBackupName.exists()) {
            rename(mLegacyBackupName, mBaseName);
        }

        // Clean up a staging file left by the old fixed-name implementation.
        // Current writers use their own sibling files and can proceed alongside reads.
        if (mLegacyNewName.exists() && mBaseName.exists()) {
            if (!mLegacyNewName.delete()) {
                Log.e(TAG, "Failed to delete outdated new file " + mLegacyNewName);
            }
        }
        return mBaseName.newInputStream();
    }

    /**
     * Checks if the original or legacy backup file exists.
     * @return whether the original or legacy backup file exists.
     */
    public boolean exists() {
        return mBaseName.exists() || mLegacyBackupName.exists();
    }

    /**
     * A convenience for {@link #openRead()} that also reads all of the
     * file contents into a byte array which is returned.
     */
    @NonNull
    public byte[] readFully() throws IOException, RemoteException {
        try (FileInputStream stream = openRead()) {
            int pos = 0;
            int avail = stream.available();
            byte[] data = new byte[avail];
            while (true) {
                int amt = stream.read(data, pos, data.length - pos);
                //Log.i("foo", "Read " + amt + " bytes at " + pos
                //        + " of avail " + data.length);
                if (amt <= 0) {
                    //Log.i("foo", "**** FINISHED READING: pos=" + pos
                    //        + " len=" + data.length);
                    return data;
                }
                pos += amt;
                avail = stream.available();
                if (avail > data.length - pos) {
                    byte[] newData = new byte[pos + avail];
                    System.arraycopy(data, 0, newData, 0, pos);
                    data = newData;
                }
            }
        }
    }

    private static void rename(@NonNull ExtendedFile source, @NonNull ExtendedFile target) throws IOException {
        // We used to delete the target file before rename, but that isn't atomic, and the rename()
        // syscall should atomically replace the target file. However in the case where the target
        // file is a directory, a simple rename() won't work. We need to delete the file in this
        // case because there are callers who erroneously called mBaseName.mkdirs() (instead of
        // mBaseName.getParentFile().mkdirs()) before creating the AtomicFile, and it worked
        // regardless, so this deletion became some kind of API.
        if (target.isDirectory() && !target.delete()) {
            throw new IOException("Failed to delete file which is a directory " + target);
        }
        if (source instanceof LocalFile && Build.VERSION.SDK_INT >= 26) {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } else if (!source.renameTo(target)) {
            throw new IOException("Failed to rename " + source + " to " + target);
        }
    }
}
