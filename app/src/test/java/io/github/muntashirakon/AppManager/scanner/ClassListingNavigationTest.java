// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.scanner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.settings.Ops;

/**
 * Issues 60 and 100: the class list left its screen with a Back press from {@code onViewCreated} when the scan had
 * no class list (a failed load, a saved scan result). That runs inside the transaction adding the fragment, so the
 * FragmentManager threw "already executing transactions". Tapping "0 classes" also opened that empty list.
 */
@RunWith(RobolectricTestRunner.class)
public class ClassListingNavigationTest {
    @Rule
    public TemporaryFolder mTemp = new TemporaryFolder();

    private ActivityController<ScannerActivity> mController;

    @Before
    public void setUp() {
        Ops.setAuthenticated(ApplicationProvider.getApplicationContext(), true);
    }

    @After
    public void tearDown() {
        if (mController != null) {
            mController.pause().stop().destroy();
        }
        Ops.setAuthenticated(ApplicationProvider.getApplicationContext(), false);
    }

    @Test
    public void zeroClassesDoesNotOpenAnEmptyList() throws Exception {
        ScannerActivity activity = openScannedGarbage();
        TextView title = activity.findViewById(R.id.classes_title);
        assertEquals(activity.getResources().getQuantityString(R.plurals.classes, 0, 0), title.getText().toString());

        activity.findViewById(R.id.classes).performClick();
        idle();

        assertEquals(0, activity.getSupportFragmentManager().getBackStackEntryCount());
        assertTrue(shown(activity) instanceof ScannerFragment);
        assertEquals(activity.getString(R.string.scanner_no_classes_to_list), ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void aListWithoutClassesGoesBackWithoutCrashing() throws Exception {
        ScannerActivity activity = openScannedGarbage();
        // A saved scan result keeps no class list, and neither does a scan restored after the process died
        ScannerViewModel model = new ViewModelProvider(activity).get(ScannerViewModel.class);
        ReflectionHelpers.setField(model, "mAllClasses", null);

        activity.loadNewFragment(new ClassListingFragment());
        // Threw IllegalStateException: FragmentManager is already executing transactions
        idle();

        assertEquals(0, activity.getSupportFragmentManager().getBackStackEntryCount());
        assertTrue(shown(activity) instanceof ScannerFragment);
        assertFalse(activity.isFinishing());
        assertEquals(activity.getString(R.string.scanner_no_classes_to_list), ShadowToast.getTextOfLatestToast());
    }

    /** Scans a file that isn't an APK and waits until the scan is done, the way "rupoop" ended with 0 classes. */
    @NonNull
    private ScannerActivity openScannedGarbage() throws Exception {
        File file = mTemp.newFile("broken.apk");
        Files.write(file.toPath(), "not an apk".getBytes(StandardCharsets.UTF_8));
        Intent intent = new Intent(ApplicationProvider.getApplicationContext(), ScannerActivity.class)
                .setData(Uri.fromFile(file))
                .putExtra(ScannerActivity.EXTRA_IS_EXTERNAL, true);
        mController = Robolectric.buildActivity(ScannerActivity.class, intent);
        ScannerActivity activity = mController.setup().get();
        ScannerViewModel model = new ViewModelProvider(activity).get(ScannerViewModel.class);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        // The tracker and library matches use a native library a JVM test can't load, so this waits for the class list
        // the classes row counts
        while (model.allClassesLiveData().getValue() == null) {
            assertTrue("the scan never finished", System.nanoTime() < deadline);
            idle();
            Thread.sleep(20);
        }
        idle();
        assertNotNull(model.getAllClasses());
        assertTrue(model.getAllClasses().isEmpty());
        return activity;
    }

    @NonNull
    private static Fragment shown(@NonNull ScannerActivity activity) {
        idle();
        return activity.getSupportFragmentManager().findFragmentById(R.id.main_layout);
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }
}
