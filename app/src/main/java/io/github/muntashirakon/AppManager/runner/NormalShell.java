// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.runner;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import com.topjohnwu.superuser.Shell;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import io.github.muntashirakon.AppManager.logs.Log;

class NormalShell extends Runner {
    private final Shell mShell;

    public NormalShell(boolean isRoot) {
        // Shell.getShell() builds libsu's default shell, which asks for root. A non-root shell may
        // only reuse a main shell that already exists and is itself non-root.
        Shell mainShell = isRoot ? Shell.getShell() : Shell.getCachedShell();
        if (mainShell != null && mainShell.isRoot() == isRoot) {
            mShell = mainShell;
            return;
        }
        int flags = isRoot ? Shell.FLAG_MOUNT_MASTER : Shell.FLAG_NON_ROOT_SHELL;
        mShell = Shell.Builder.create().setFlags(flags).setTimeout(10).build();
    }

    @Override
    public boolean isRoot() {
        return mShell.isRoot();
    }

    @Override
    void close() {
        if (mShell == Shell.getCachedShell()) {
            // libsu's main shell stays for everyone else
            return;
        }
        try {
            mShell.close();
        } catch (IOException e) {
            Log.w(TAG, "Could not close the shell.", e);
        }
    }

    @WorkerThread
    @NonNull
    @Override
    protected synchronized Result runCommand() {
        List<String> stdout = new ArrayList<>();
        List<String> stderr = new ArrayList<>();
        Shell.Job job = mShell.newJob().add(commands.toArray(new String[0])).to(stdout, stderr);
        for (InputStream is : inputStreams) {
            job.add(is);
        }
        Shell.Result result = execThroughInterrupts(job);
        return new Result(stdout, stderr, result.getCode());
    }

    /**
     * Runs the job to the end even when this thread is interrupted, and keeps the interrupt for the caller.
     *
     * <p>libsu's {@code exec()} returns as soon as the waiting thread is interrupted (a screen cancelling its load
     * with {@code Future.cancel(true)}), but leaves the job's output readers on the shell's shared streams. The next
     * job then drops the rest of that output, end marker included, and a reader that never sees its marker blocks in
     * {@code read()} holding the stream's lock. Every later command on this shell hangs behind it, and the Runner
     * lock with it. The job runs on libsu's own task thread instead, which nothing here interrupts.
     */
    @WorkerThread
    @NonNull
    static Shell.Result execThroughInterrupts(@NonNull Shell.Job job) {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Shell.Result> result = new AtomicReference<>();
        job.submit(Runnable::run, r -> {
            result.set(r);
            done.countDown();
        });
        boolean interrupted = false;
        while (true) {
            try {
                done.await();
                break;
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
        return result.get();
    }
}
