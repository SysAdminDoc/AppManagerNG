// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.usage;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.view.View;

import androidx.fragment.app.FragmentActivity;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import io.github.muntashirakon.AppManager.R;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AppUsageDetailsDialogTest {

    @Test
    public void validUsageInfoDismissesLoaderImmediately() {
        FragmentActivity activity = createHostActivity();
        PackageUsageInfo info = new PackageUsageInfo(activity, "com.example.app", 0, null);
        info.screenTime = 60_000L;
        info.timesOpened = 3;
        info.lastUsageTime = System.currentTimeMillis() - 10_000L;

        AppUsageDetailsDialog dialog = AppUsageDetailsDialog.getInstance(
                info, IntervalType.INTERVAL_DAILY, System.currentTimeMillis());
        dialog.show(activity.getSupportFragmentManager(), AppUsageDetailsDialog.TAG);
        shadowOf(Looper.getMainLooper()).idle();

        View root = dialog.getView();
        assertNotNull(root);
        assertEquals(View.GONE, root.findViewById(io.github.muntashirakon.ui.R.id.loader).getVisibility());
        assertEquals(View.VISIBLE, root.findViewById(io.github.muntashirakon.ui.R.id.body).getVisibility());
    }

    @Test
    public void nullUsageInfoDismissesLoaderWithoutCrashing() {
        FragmentActivity activity = createHostActivity();
        AppUsageDetailsDialog dialog = AppUsageDetailsDialog.getInstance(
                null, IntervalType.INTERVAL_DAILY, System.currentTimeMillis());
        dialog.show(activity.getSupportFragmentManager(), AppUsageDetailsDialog.TAG);
        shadowOf(Looper.getMainLooper()).idle();

        View root = dialog.getView();
        assertNotNull(root);
        assertEquals(View.GONE, root.findViewById(io.github.muntashirakon.ui.R.id.loader).getVisibility());
    }

    @Test
    public void throwingIconLoadStillDismissesLoaderWithoutCrashing() {
        FragmentActivity activity = createHostActivity();
        ApplicationInfo throwingAppInfo = new ApplicationInfo() {
            @Override
            public CharSequence loadLabel(PackageManager pm) {
                return "Throwing App";
            }

            @Override
            public Drawable loadIcon(PackageManager pm) {
                throw new SecurityException("Blocked icon load");
            }
        };
        throwingAppInfo.packageName = "com.example.restricted";
        Context context = ApplicationProvider.getApplicationContext();
        PackageUsageInfo info = new PackageUsageInfo(context, "com.example.restricted", 0, throwingAppInfo);

        AppUsageDetailsDialog dialog = AppUsageDetailsDialog.getInstance(
                info, IntervalType.INTERVAL_DAILY, System.currentTimeMillis());
        dialog.show(activity.getSupportFragmentManager(), AppUsageDetailsDialog.TAG);
        shadowOf(Looper.getMainLooper()).idle();

        View root = dialog.getView();
        assertNotNull(root);
        assertEquals(View.GONE, root.findViewById(io.github.muntashirakon.ui.R.id.loader).getVisibility());
        assertEquals(View.VISIBLE, root.findViewById(io.github.muntashirakon.ui.R.id.body).getVisibility());
    }

    private static FragmentActivity createHostActivity() {
        FragmentActivity activity = Robolectric.buildActivity(FragmentActivity.class).create().start().resume().get();
        activity.setTheme(R.style.AppTheme_V2);
        return activity;
    }
}
