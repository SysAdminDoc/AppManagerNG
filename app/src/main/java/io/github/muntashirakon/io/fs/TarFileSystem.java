// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.io.fs;

import android.system.OsConstants;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.archivers.tar.TarArchiveEntry;
import io.github.muntashirakon.AppManager.thirdparty.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import io.github.muntashirakon.io.IoUtils;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;

/**
 * A read-only view of a tar archive, plain or compressed with gzip or bzip2. Mounting reads the
 * headers once; opening a file streams the archive again up to that entry, so nothing is
 * extracted ahead of time. Links, devices and FIFOs are listed nowhere: only files and folders.
 */
class TarFileSystem extends VirtualFileSystem {
    public static final String TYPE = ArchiveFormat.TAR_MIME;
    // The same ceiling the file manager puts on archive extraction
    static final int MAX_ENTRIES = 100_000;

    private final LruCache<String, Node<TarArchiveEntry>> mCache = new LruCache<>(100);
    @Nullable
    private Node<TarArchiveEntry> mRootNode;
    @Nullable
    private ArchiveFormat mFormat;

    protected TarFileSystem(@NonNull Path tarFile) {
        super(tarFile);
    }

    @Override
    public String getType() {
        return TYPE;
    }

    @Override
    protected Path onMount() throws IOException {
        if (Objects.requireNonNull(getOptions()).remount && mRootNode != null) {
            return Paths.get(this);
        }
        ArchiveFormat format = ArchiveFormat.detect(getFile());
        if (format == null || !format.isTar()) {
            throw new IOException("Not a tar archive: " + getFile());
        }
        mFormat = format;
        Node<TarArchiveEntry> root = new Node<>(null, Paths.PATH_SEPARATOR);
        try (TarArchiveInputStream tar = new TarArchiveInputStream(format.openUncompressed(getFile()))) {
            TarArchiveEntry entry;
            int count = 0;
            while ((entry = tar.getNextTarEntry()) != null) {
                if (++count > MAX_ENTRIES) {
                    throw new IOException("The archive has more than " + MAX_ENTRIES + " entries.");
                }
                if (ArchiveFormat.isPlainTarEntry(entry)) {
                    addToTree(root, entry);
                }
            }
        }
        mRootNode = root;
        return Paths.get(this);
    }

    @Nullable
    @Override
    protected File onUnmount(@NonNull Map<String, List<Action>> actions) {
        // Read-only: there's nothing to write back
        mRootNode = null;
        mCache.evictAll();
        return null;
    }

    @Nullable
    @Override
    protected Node<?> getNode(String path) {
        checkMounted();
        Node<TarArchiveEntry> targetNode = mCache.get(path);
        if (targetNode == null) {
            if (path.equals(Paths.PATH_SEPARATOR)) {
                targetNode = mRootNode;
            } else {
                targetNode = Objects.requireNonNull(mRootNode).getLastChild(Paths.sanitize(path, true));
            }
            if (targetNode != null) {
                mCache.put(path, targetNode);
            }
        }
        return targetNode;
    }

    @Override
    protected void invalidate(String path) {
        mCache.remove(path);
    }

    @Override
    protected long lastModified(@NonNull Node<?> node) {
        TarArchiveEntry entry = (TarArchiveEntry) node.getObject();
        Date date = entry != null ? entry.getModTime() : null;
        return date != null ? date.getTime() : getFile().lastModified();
    }

    @Override
    public long length(String path) {
        Node<?> targetNode = getNode(path);
        if (targetNode == null) {
            return -1;
        }
        if (targetNode.isDirectory()) {
            return 0;
        }
        TarArchiveEntry entry = (TarArchiveEntry) targetNode.getObject();
        return entry != null ? entry.getSize() : 0;
    }

    @Override
    public boolean setLastModified(String path, long time) {
        return false;
    }

    @Override
    public boolean checkAccess(String path, int access) {
        Node<?> targetNode = getNode(path);
        if (access == OsConstants.F_OK) {
            return targetNode != null;
        }
        // Read-only whatever the mount options say: changes would have nowhere to go
        return access == OsConstants.R_OK && targetNode != null;
    }

    @NonNull
    @Override
    protected InputStream getInputStream(@NonNull Node<?> node) throws IOException {
        TarArchiveEntry wanted = (TarArchiveEntry) node.getObject();
        if (wanted == null) {
            throw new FileNotFoundException(node.getFullPath() + " is not a file in the archive.");
        }
        TarArchiveInputStream tar = new TarArchiveInputStream(
                Objects.requireNonNull(mFormat).openUncompressed(getFile()));
        try {
            TarArchiveEntry entry;
            while ((entry = tar.getNextTarEntry()) != null) {
                if (!entry.isDirectory() && ArchiveFormat.isPlainTarEntry(entry)
                        && wanted.getName().equals(entry.getName())) {
                    return new FilterInputStream(tar) {
                    };
                }
            }
        } catch (IOException | RuntimeException e) {
            tar.close();
            throw e;
        }
        tar.close();
        throw new FileNotFoundException(node.getFullPath() + " is no longer in the archive.");
    }

    @Override
    protected void cacheFile(@NonNull Node<?> src, @NonNull File sink) throws IOException {
        try (InputStream is = getInputStream(src);
             FileOutputStream os = new FileOutputStream(sink)) {
            IoUtils.copy(is, os);
        }
    }

    private static void addToTree(@NonNull Node<TarArchiveEntry> rootNode, @NonNull TarArchiveEntry entry) {
        String filename = Paths.sanitize(entry.getName(), true);
        if (filename == null) {
            return;
        }
        String[] components = filename.split(Paths.PATH_SEPARATOR);
        if (components.length < 1) return;
        Node<TarArchiveEntry> lastNode = rootNode;
        for (int i = 0; i < components.length - 1; ++i) {
            if (components[i].equals("..") || components[i].equals(".")) return;
            Node<TarArchiveEntry> newNode = lastNode.getChild(components[i]);
            if (newNode == null) {
                newNode = new Node<>(lastNode, components[i]);
                lastNode.addChild(newNode);
            }
            lastNode = newNode;
        }
        String last = components[components.length - 1];
        if (last.equals("..") || last.equals(".")) return;
        if (entry.isDirectory()) {
            if (lastNode.getChild(last) == null) {
                lastNode.addChild(new Node<>(lastNode, last));
            }
        } else {
            lastNode.addChild(new Node<>(lastNode, last, entry));
        }
    }
}
