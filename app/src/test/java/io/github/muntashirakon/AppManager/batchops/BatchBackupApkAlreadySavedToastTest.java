// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.batchops;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowToast;

import io.github.muntashirakon.AppManager.R;

@RunWith(RobolectricTestRunner.class)
public class BatchBackupApkAlreadySavedToastTest {
    @Test
    public void singleAndBatchAlreadySavedApksShowExpectedToasts() {
        Context context = ApplicationProvider.getApplicationContext();
        ShadowToast.reset();

        BatchBackupOpsExecutor.notifyAlreadySavedApks(context, 1, 1);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(context.getString(R.string.apk_already_saved), ShadowToast.getTextOfLatestToast());

        ShadowToast.reset();
        BatchBackupOpsExecutor.notifyAlreadySavedApks(context, 2, 3);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(context.getResources().getQuantityString(R.plurals.apk_already_saved_count, 2, 2),
                ShadowToast.getTextOfLatestToast());
    }
}
