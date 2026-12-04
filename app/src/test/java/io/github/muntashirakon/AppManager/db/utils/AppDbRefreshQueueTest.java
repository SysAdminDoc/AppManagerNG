// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.db.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.muntashirakon.AppManager.compat.PackageManagerCompat.PackageEnumerationWarning;

/**
 * Every main list load asked for a full refresh of the app database, and each one queued behind the last. With
 * root on a phone with many apps one refresh takes minutes, so a few loads kept them running back to back (#93).
 * Requests made while one runs now share the one after it.
 */
@RunWith(RobolectricTestRunner.class)
public class AppDbRefreshQueueTest {
    private ExecutorService mThread;
    private final AtomicInteger mPosted = new AtomicInteger();
    private final List<Boolean> mRuns = Collections.synchronizedList(new ArrayList<>());

    @Before
    public void setUp() {
        mThread = Executors.newSingleThreadExecutor();
    }

    @After
    public void tearDown() {
        mThread.shutdownNow();
    }

    @Test(timeout = 60_000)
    public void requestsMadeDuringARefreshShareTheNextOne() throws Exception {
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        PackageEnumerationWarning firstResult = new PackageEnumerationWarning(1, 0);
        PackageEnumerationWarning secondResult = new PackageEnumerationWarning(2, 0);
        AppDbRefreshQueue queue = new AppDbRefreshQueue(this::post, loadBackups -> {
            mRuns.add(loadBackups);
            if (mRuns.size() == 1) {
                firstStarted.countDown();
                await(releaseFirst);
                return firstResult;
            }
            return secondResult;
        });
        List<PackageEnumerationWarning> answers = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch answered = new CountDownLatch(4);

        queue.request(false, warning -> {
            answers.add(warning);
            answered.countDown();
        });
        assertTrue(firstStarted.await(10, TimeUnit.SECONDS));
        // Three more loads while the first refresh runs, one of them asking for the backups too
        for (int i = 0; i < 3; ++i) {
            boolean loadBackups = i == 1;
            queue.request(loadBackups, warning -> {
                answers.add(warning);
                answered.countDown();
            });
        }
        queue.request(false, null);
        releaseFirst.countDown();
        assertTrue(answered.await(10, TimeUnit.SECONDS));
        mThread.shutdown();
        assertTrue(mThread.awaitTermination(10, TimeUnit.SECONDS));

        // One refresh for the first load and one for everything asked while it ran
        assertEquals(2, mRuns.size());
        assertFalse(mRuns.get(0));
        assertTrue("the follow-up reads the backups when any request asked for them", mRuns.get(1));
        assertEquals(1, mPosted.get());
        assertEquals(4, answers.size());
        assertSame(firstResult, answers.get(0));
        for (int i = 1; i < 4; ++i) {
            assertSame(secondResult, answers.get(i));
        }
    }

    @Test(timeout = 60_000)
    public void aFailedRefreshStillAnswersAndTheNextRequestRunsOneAgain() {
        AppDbRefreshQueue queue = new AppDbRefreshQueue(Runnable::run, loadBackups -> {
            mRuns.add(loadBackups);
            if (mRuns.size() == 1) {
                throw new IllegalStateException("package manager died");
            }
            return null;
        });
        List<PackageEnumerationWarning> answers = new ArrayList<>();
        AtomicInteger calls = new AtomicInteger();

        queue.request(true, warning -> {
            calls.incrementAndGet();
            answers.add(warning);
        });
        queue.request(false, warning -> calls.incrementAndGet());

        assertEquals(2, mRuns.size());
        assertEquals(2, calls.get());
        assertNull(answers.get(0));
    }

    private void post(Runnable runnable) {
        mPosted.incrementAndGet();
        mThread.execute(runnable);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("never released");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
