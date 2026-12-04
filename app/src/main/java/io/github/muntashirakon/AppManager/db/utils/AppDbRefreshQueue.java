// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.db.utils;

import androidx.annotation.GuardedBy;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.utils.PackageUtils;

/**
 * Runs the main list's background refresh of the app database, one at a time and never more than one behind.
 * <p>
 * Every list load asked for a full refresh, and with root on a phone with many apps one takes minutes. Each new
 * request queued another behind the running one, so after a few loads the refreshes ran back to back for a long
 * time (#93). A request made while one runs now waits for the next one, which starts once the running one ends and
 * picks up everything asked for meanwhile: whether to read the backups again, and every caller waiting for the
 * result.
 */
public final class AppDbRefreshQueue {
    public static final String TAG = AppDbRefreshQueue.class.getSimpleName();

    /**
     * One full refresh of the app database.
     */
    @VisibleForTesting
    public interface Refresh {
        @WorkerThread
        @Nullable
        PackageManagerCompat.PackageEnumerationWarning run(boolean loadBackups);
    }

    @NonNull
    private final Executor mExecutor;
    @NonNull
    private final Refresh mRefresh;
    private final Object mLock = new Object();
    @GuardedBy("mLock")
    private boolean mRunning;
    @GuardedBy("mLock")
    private boolean mPending;
    @GuardedBy("mLock")
    private boolean mPendingLoadBackups;
    @GuardedBy("mLock")
    private final List<PackageUtils.PackageEnumerationCallback> mPendingCallbacks = new ArrayList<>();

    @VisibleForTesting
    public AppDbRefreshQueue(@NonNull Executor executor, @NonNull Refresh refresh) {
        mExecutor = executor;
        mRefresh = refresh;
    }

    /**
     * Asks for a refresh. Runs it now if none is running, or folds it into the one after the running one.
     *
     * @param callback told the result of the refresh that covers this request
     */
    public void request(boolean loadBackups, @Nullable PackageUtils.PackageEnumerationCallback callback) {
        synchronized (mLock) {
            mPending = true;
            mPendingLoadBackups |= loadBackups;
            if (callback != null) {
                mPendingCallbacks.add(callback);
            }
            if (mRunning) {
                return;
            }
            mRunning = true;
        }
        try {
            mExecutor.execute(this::drain);
        } catch (RuntimeException e) {
            synchronized (mLock) {
                mRunning = false;
            }
            throw e;
        }
    }

    @WorkerThread
    private void drain() {
        while (true) {
            boolean loadBackups;
            List<PackageUtils.PackageEnumerationCallback> callbacks;
            synchronized (mLock) {
                if (!mPending) {
                    mRunning = false;
                    return;
                }
                mPending = false;
                loadBackups = mPendingLoadBackups;
                mPendingLoadBackups = false;
                callbacks = new ArrayList<>(mPendingCallbacks);
                mPendingCallbacks.clear();
            }
            PackageManagerCompat.PackageEnumerationWarning warning = null;
            try {
                warning = mRefresh.run(loadBackups);
            } catch (RuntimeException e) {
                // The next request tries again. The list keeps what the database already holds.
                Log.e(TAG, "Could not refresh the app database.", e);
            }
            for (PackageUtils.PackageEnumerationCallback callback : callbacks) {
                try {
                    callback.onPackageEnumerationComplete(warning);
                } catch (RuntimeException e) {
                    Log.e(TAG, "A refresh callback failed.", e);
                }
            }
        }
    }
}
