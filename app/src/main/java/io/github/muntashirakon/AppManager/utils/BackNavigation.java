// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.utils;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentActivity;

/**
 * Back, for code that runs while a fragment transaction is being carried out.
 * <p>
 * A fragment's {@code onViewCreated} and {@code onStart}, and every LiveData observer bound to its lifecycle, run
 * inside the transaction that adds or starts it. A Back press there reaches the FragmentManager's own back callback,
 * which pops the back stack at once, and the FragmentManager throws "FragmentManager is already executing
 * transactions" (#60, #100). Posting the press lets the running transaction finish first.
 */
public final class BackNavigation {
    private BackNavigation() {
    }

    /**
     * Presses Back for the activity once the main thread is done with what it is doing now. Nothing happens if the
     * activity is going away or has saved its state by then, since popping the back stack would fail there too.
     */
    @MainThread
    public static void goBack(@NonNull FragmentActivity activity) {
        new Handler(Looper.getMainLooper()).post(() -> {
            if (activity.isFinishing() || activity.isDestroyed()
                    || activity.getSupportFragmentManager().isStateSaved()) {
                return;
            }
            activity.getOnBackPressedDispatcher().onBackPressed();
        });
    }
}
