// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.runner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.util.reflector.Reflector.reflector;

import com.topjohnwu.superuser.Shell;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.util.reflector.Direct;
import org.robolectric.util.reflector.ForType;
import org.robolectric.util.reflector.Static;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Upstream App Manager #2048: libsu's default shell asks for root, so a no-root shell that went
 * through {@link Shell#getShell()} raised a superuser prompt in no-root mode.
 */
@RunWith(RobolectricTestRunner.class)
@Config(shadows = {NormalShellTest.RecordingShell.class, NormalShellTest.RecordingBuilder.class})
public class NormalShellTest {
    static final List<String> sCalls = new ArrayList<>();
    static Shell sCachedShell;
    static FakeShell sLastBuilt;
    /**
     * The application's static initializer hands libsu a real builder before any test runs, and
     * libsu requires its own implementation, so the shadows only take over inside a test.
     */
    static boolean sRecording;

    @Before
    public void setUp() {
        sCalls.clear();
        sRecording = true;
    }

    @After
    public void tearDown() {
        sRecording = false;
        sCalls.clear();
        sCachedShell = null;
        sLastBuilt = null;
    }

    @Test
    public void nonRootShellNeverBuildsTheDefaultRootShell() {
        NormalShell shell = new NormalShell(false);

        assertFalse(shell.isRoot());
        assertEquals(Arrays.asList("getCachedShell", "build flags=" + Shell.FLAG_NON_ROOT_SHELL), sCalls);
    }

    @Test
    public void nonRootShellReusesACachedNonRootMainShell() {
        sCachedShell = new FakeShell(Shell.NON_ROOT_SHELL);

        NormalShell shell = new NormalShell(false);

        assertFalse(shell.isRoot());
        assertEquals(Collections.singletonList("getCachedShell"), sCalls);
    }

    @Test
    public void nonRootShellNeverReusesACachedRootShell() {
        sCachedShell = new FakeShell(Shell.ROOT_SHELL);

        NormalShell shell = new NormalShell(false);

        assertFalse(shell.isRoot());
        assertEquals(Arrays.asList("getCachedShell", "build flags=" + Shell.FLAG_NON_ROOT_SHELL), sCalls);
    }

    @Test
    public void closingAShellItBuiltClosesThatShell() {
        // Dropping a root shell su refused closes it, or every retry would leave an sh behind
        NormalShell shell = new NormalShell(false);
        FakeShell built = sLastBuilt;

        shell.close();

        assertTrue(built.mClosed);
    }

    @Test
    public void closingNeverClosesLibsusMainShell() {
        FakeShell main = new FakeShell(Shell.NON_ROOT_SHELL);
        sCachedShell = main;
        NormalShell shell = new NormalShell(false);

        shell.close();

        assertFalse(main.mClosed);
    }

    @Test
    public void rootShellStillUsesTheMainShell() {
        // Positive control: the recorder does see a getShell() call when one happens.
        sCachedShell = new FakeShell(Shell.ROOT_SHELL);

        NormalShell shell = new NormalShell(true);

        assertTrue(shell.isRoot());
        assertEquals(Collections.singletonList("getShell"), sCalls);
    }

    @Test
    public void aCallerInterruptedMidCommandWaitsForTheCommandAndKeepsItsInterrupt() throws Exception {
        // A screen cancelling its load interrupts the thread while the shell still runs the command. Giving up
        // there left the command's output readers on the shell and hung every later command (No-root mode).
        LateJob job = new LateJob();
        AtomicReference<Shell.Result> got = new AtomicReference<>();
        AtomicBoolean keptInterrupt = new AtomicBoolean();
        Thread caller = new Thread(() -> {
            got.set(NormalShell.execThroughInterrupts(job));
            keptInterrupt.set(Thread.currentThread().isInterrupted());
        });
        caller.start();
        assertTrue(job.mSubmitted.await(5, TimeUnit.SECONDS));

        caller.interrupt();
        caller.join(300);
        assertTrue("returned before the shell finished the command", caller.isAlive());

        job.mFinish.countDown();
        caller.join(5000);
        assertFalse(caller.isAlive());
        assertEquals(0, got.get().getCode());
        assertEquals(Collections.singletonList("done"), got.get().getOut());
        assertTrue(keptInterrupt.get());
    }

    @Test
    public void aCallerInterruptedBeforeTheCommandStillRunsIt() {
        LateJob job = new LateJob();
        job.mFinish.countDown();
        Thread.currentThread().interrupt();

        Shell.Result result = NormalShell.execThroughInterrupts(job);

        assertTrue(Thread.interrupted());
        assertEquals(0, result.getCode());
        assertEquals(Collections.singletonList("done"), result.getOut());
    }

    /** A job the shell finishes on its own thread once {@link #mFinish} opens, as libsu's task thread does. */
    static final class LateJob extends Shell.Job {
        final CountDownLatch mSubmitted = new CountDownLatch(1);
        final CountDownLatch mFinish = new CountDownLatch(1);

        @Override
        public void submit(Executor executor, Shell.ResultCallback cb) {
            mSubmitted.countDown();
            new Thread(() -> {
                try {
                    mFinish.await();
                } catch (InterruptedException e) {
                    return;
                }
                Runnable deliver = () -> cb.onResult(new DoneResult());
                if (executor != null) {
                    executor.execute(deliver);
                } else {
                    deliver.run();
                }
            }).start();
        }

        @Override
        public Shell.Result exec() {
            throw new AssertionError("exec() gives up as soon as its thread is interrupted");
        }

        @Override
        public Future<Shell.Result> enqueue() {
            throw new AssertionError("enqueue() gives up as soon as its thread is interrupted");
        }

        @Override
        public Shell.Job to(List<String> stdout) {
            return this;
        }

        @Override
        public Shell.Job to(List<String> stdout, List<String> stderr) {
            return this;
        }

        @Override
        public Shell.Job add(String... cmds) {
            return this;
        }

        @Override
        public Shell.Job add(InputStream in) {
            return this;
        }
    }

    static final class DoneResult extends Shell.Result {
        @Override
        public List<String> getOut() {
            return Collections.singletonList("done");
        }

        @Override
        public List<String> getErr() {
            return Collections.emptyList();
        }

        @Override
        public int getCode() {
            return 0;
        }
    }

    @Implements(Shell.class)
    public static class RecordingShell {
        @Implementation
        protected static Shell getShell() {
            if (!sRecording) {
                return reflector(ShellReflector.class).getShell();
            }
            sCalls.add("getShell");
            return sCachedShell != null ? sCachedShell : new FakeShell(Shell.NON_ROOT_SHELL);
        }

        @Implementation
        protected static Shell getCachedShell() {
            if (!sRecording) {
                return reflector(ShellReflector.class).getCachedShell();
            }
            sCalls.add("getCachedShell");
            return sCachedShell;
        }
    }

    @Implements(Shell.Builder.class)
    public static class RecordingBuilder {
        @Implementation
        protected static Shell.Builder create() {
            if (!sRecording) {
                return reflector(BuilderReflector.class).create();
            }
            return new FakeBuilder();
        }
    }

    @ForType(Shell.class)
    interface ShellReflector {
        @Static
        @Direct
        Shell getShell();

        @Static
        @Direct
        Shell getCachedShell();
    }

    @ForType(Shell.Builder.class)
    interface BuilderReflector {
        @Static
        @Direct
        Shell.Builder create();
    }

    static final class FakeBuilder extends Shell.Builder {
        private int mFlags;

        @Override
        public Shell.Builder setFlags(int flags) {
            mFlags = flags;
            return this;
        }

        @Override
        public Shell.Builder setTimeout(long timeout) {
            return this;
        }

        @Override
        public Shell.Builder setCommands(String... commands) {
            return this;
        }

        @Override
        public Shell build() {
            sCalls.add("build flags=" + mFlags);
            sLastBuilt = new FakeShell((mFlags & Shell.FLAG_NON_ROOT_SHELL) != 0 ? Shell.NON_ROOT_SHELL : Shell.ROOT_SHELL);
            return sLastBuilt;
        }

        @Override
        public Shell build(Process process) {
            throw new UnsupportedOperationException();
        }
    }

    static final class FakeShell extends Shell {
        private final int mStatus;
        boolean mClosed;

        FakeShell(int status) {
            mStatus = status;
        }

        @Override
        public boolean isAlive() {
            return true;
        }

        @Override
        public void execTask(Task task) {
        }

        @Override
        public void submitTask(Task task) {
        }

        @Override
        public Job newJob() {
            throw new UnsupportedOperationException();
        }

        @Override
        public int getStatus() {
            return mStatus;
        }

        @Override
        public boolean waitAndClose(long timeout, TimeUnit unit) {
            return true;
        }

        @Override
        public void close() {
            mClosed = true;
        }
    }
}
