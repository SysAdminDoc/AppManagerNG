// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.io;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.system.ErrnoException;
import android.system.OsConstants;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, shadows = RemoteFileChannelTest.ShadowSixteenKbPageFifo.class)
public class AtomicExtendedFileTest {
    private static final byte[] ORIGINAL = {1, 2, 3};
    private static final byte[] REPLACEMENT = {4, 5, 6, 7};

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private final List<String> calls = new ArrayList<>();
    private final Map<Integer, RandomAccessFile> handles = new HashMap<>();
    private int nextHandle;
    private String failAt;
    private File base;

    @Before
    public void setUp() throws IOException {
        RemoteFileChannelTest.ShadowSixteenKbPageFifo.reset();
        base = folder.newFile("rules.xml");
        Files.write(base.toPath(), ORIGINAL);
    }

    @After
    public void tearDown() throws IOException {
        for (RandomAccessFile file : handles.values()) {
            file.close();
        }
        RemoteFileChannelTest.ShadowSixteenKbPageFifo.reset();
    }

    @Test
    public void localReplacementPublishesOnlyAfterTheWriterReturns() throws IOException {
        local().write(output -> {
            output.write(REPLACEMENT);
            assertArrayEquals(ORIGINAL, Files.readAllBytes(base.toPath()));
        });

        assertBaseAndNoStagingFiles(REPLACEMENT);
    }

    @Test
    public void localSyncFailureKeepsOriginal() throws IOException {
        assertThrows(IOException.class, () -> local().write(output -> {
            output.write(REPLACEMENT);
            output.close(); // Invalidate the descriptor before sync.
        }));

        assertBaseAndNoStagingFiles(ORIGINAL);
    }

    @Test
    public void localWriteFailureRemovesStagingFile() throws IOException {
        IOException failure = new IOException("serializer failed");
        assertEquals(failure, assertThrows(IOException.class, () -> local().write(output -> {
            output.write(REPLACEMENT);
            throw failure;
        })));

        assertBaseAndNoStagingFiles(ORIGINAL);
    }

    @Test
    public void failedWritePreservesRestoredLegacyBackup() throws IOException {
        File backup = folder.newFile(base.getName() + ".bak");
        Files.write(backup.toPath(), REPLACEMENT);

        assertThrows(IOException.class, () -> local().write(output -> {
            output.write(ORIGINAL);
            throw new IOException("serializer failed");
        }));

        assertBaseAndNoStagingFiles(REPLACEMENT);
    }

    @Test
    public void remoteCommitDrainsEveryChunkThenSyncsAndClosesBeforeRename() throws IOException {
        byte[] data = new byte[3 * FileSystemService.PIPE_CAPACITY + 1];
        new Random(1).nextBytes(data);
        remote().write(output -> {
            output.write(data);
            assertArrayEquals(ORIGINAL, Files.readAllBytes(base.toPath()));
        });

        assertEquals(Arrays.asList("open", "write", "write", "write", "write",
                "sync", "close", "rename"), calls);
        assertTrue(handles.isEmpty());
        assertBaseAndNoStagingFiles(data);
    }

    @Test
    public void remoteWriteErrorReachesCallerAndAbortsCommit() throws IOException {
        failAt = "write";
        IOException failure = assertThrows(IOException.class, () -> remote().write(
                output -> output.write(REPLACEMENT)));

        assertTrue(failure.getCause() instanceof ErrnoException);
        assertEquals(OsConstants.ENOSPC, ((ErrnoException) failure.getCause()).errno);
        assertEquals(Arrays.asList("open", "write", "close"), calls);
        assertTrue(handles.isEmpty());
        assertBaseAndNoStagingFiles(ORIGINAL);
    }

    @Test
    public void remoteSyncFailureClosesHandleAndKeepsOriginal() throws IOException {
        failAt = "sync";
        assertThrows(IOException.class, () -> remote().write(output -> output.write(REPLACEMENT)));

        assertEquals(Arrays.asList("open", "write", "sync", "close"), calls);
        assertTrue(handles.isEmpty());
        assertBaseAndNoStagingFiles(ORIGINAL);
    }

    @Test
    public void remoteCloseFailureKeepsOriginal() throws IOException {
        failAt = "close";
        assertThrows(IOException.class, () -> remote().write(output -> output.write(REPLACEMENT)));

        assertEquals(Arrays.asList("open", "write", "sync", "close"), calls);
        assertTrue(handles.isEmpty());
        assertBaseAndNoStagingFiles(ORIGINAL);
    }

    @Test
    public void remoteRenameFailureKeepsOriginalAndRemovesStagingFile() throws IOException {
        failAt = "rename";
        assertThrows(IOException.class, () -> remote().write(output -> output.write(REPLACEMENT)));

        assertEquals(Arrays.asList("open", "write", "sync", "close", "rename"), calls);
        assertTrue(handles.isEmpty());
        assertBaseAndNoStagingFiles(ORIGINAL);
    }

    @Test
    public void overlappingRemoteWritesUseSeparateStagingFiles() throws IOException {
        byte[] first = {10, 11};
        byte[] last = {20, 21};
        AtomicExtendedFile file = remote();
        file.write(outer -> {
            outer.write(first);
            file.write(inner -> inner.write(REPLACEMENT));
            assertArrayEquals(REPLACEMENT, Files.readAllBytes(base.toPath()));
            outer.write(last);
        });

        assertBaseAndNoStagingFiles(new byte[]{10, 11, 20, 21});
        assertTrue(handles.isEmpty());
    }

    private AtomicExtendedFile local() {
        return new AtomicExtendedFile(FileSystemManager.getLocal().getFile(base.getPath()));
    }

    private AtomicExtendedFile remote() {
        IFileSystemService service = (IFileSystemService) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[]{IFileSystemService.class, RemoteFileChannelTest.InThisPackage.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "isDirectory":
                            return new File((String) args[0]).isDirectory();
                        case "createNewFile":
                            return new IOResult(new File((String) args[0]).createNewFile());
                        case "checkAccess":
                            return new File((String) args[0]).exists();
                        case "delete":
                            return new File((String) args[0]).delete();
                        case "openChannel": {
                            calls.add("open");
                            File staging = new File((String) args[0]);
                            assertFalse(staging.getName().endsWith(".xml"));
                            int handle = nextHandle++;
                            handles.put(handle, new RandomAccessFile(staging, "rw"));
                            return new IOResult(handle);
                        }
                        case "pwrite": {
                            calls.add("write");
                            byte[] chunk = RemoteFileChannelTest.ShadowSixteenKbPageFifo.drain((int) args[1]);
                            if ("write".equals(failAt)) {
                                return new IOResult(new ErrnoException("write", OsConstants.ENOSPC));
                            }
                            handles.get((int) args[0]).write(chunk);
                            return new IOResult();
                        }
                        case "sync":
                            calls.add("sync");
                            assertEquals(Boolean.TRUE, args[1]);
                            if ("sync".equals(failAt)) {
                                return new IOResult(new ErrnoException("fsync", OsConstants.EIO));
                            }
                            handles.get((int) args[0]).getFD().sync();
                            return new IOResult();
                        case "close":
                            calls.add("close");
                            handles.remove((int) args[0]).close();
                            return "close".equals(failAt)
                                    ? new IOResult(new ErrnoException("close", OsConstants.EIO)) : new IOResult();
                        case "renameTo":
                            calls.add("rename");
                            if ("rename".equals(failAt)) return false;
                            Files.move(new File((String) args[0]).toPath(), new File((String) args[1]).toPath(),
                                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                            return true;
                        default:
                            throw new AssertionError("Unexpected service operation " + method.getName());
                    }
                });
        return new AtomicExtendedFile(new RemoteFile(service, base.getPath()));
    }

    private void assertBaseAndNoStagingFiles(byte[] expected) throws IOException {
        assertArrayEquals(expected, Files.readAllBytes(base.toPath()));
        assertArrayEquals(new String[]{base.getName()}, folder.getRoot().list());
    }
}
