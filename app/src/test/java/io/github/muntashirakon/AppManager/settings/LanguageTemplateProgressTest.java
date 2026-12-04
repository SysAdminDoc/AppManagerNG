// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.widget.ListAdapter;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.StaticDataset;
import io.github.muntashirakon.AppManager.debloat.DebloatObject;
import io.github.muntashirakon.AppManager.i18n.LanguagePackManager;

/**
 * Settings, Language files, Start a translation listed the built-in translations by name only, so there was no telling
 * a finished one from one barely started, and the Debloater's file didn't say it adds to a language file (#95). Each
 * now shows the count "Your language files" shows, and the Debloater's file "+ N strings".
 */
@RunWith(RobolectricTestRunner.class)
public class LanguageTemplateProgressTest {
    private ActivityController<AppCompatActivity> mController;
    private Context mContext;
    private LanguagePackManager mManager;

    @Before
    public void setUp() {
        mController = Robolectric.buildActivity(AppCompatActivity.class);
        mController.get().setTheme(R.style.AppTheme_V2);
        mController.setup();
        mContext = mController.get();
        mManager = LanguagePackManager.getInstance(mContext);
        // One description with a warning and one without: three strings to translate
        StaticDataset.setDebloatObjectsForTesting(Arrays.asList(
                definition("com.example.bloat", "Shows ads on the lock screen.",
                        "Turning it off stops the lock screen widgets."),
                definition("com.example.other", "An old demo.", null)));
    }

    @After
    public void tearDown() {
        StaticDataset.clearDebloatObjectsCache();
        LanguagePackManager.setInstanceForTesting(null);
        mController.pause().stop().destroy();
    }

    @Test
    public void eachBuiltInTranslationShowsHowFarItIs() throws Exception {
        LanguagePackManager.Progress ru = mManager.builtInProgress("ru");
        assertTrue(ru.translated > 100);
        assertTrue(ru.translated <= ru.total);

        assertEquals(mContext.getResources().getQuantityString(R.plurals.language_files_translated, ru.total,
                        ru.translated, ru.total),
                String.valueOf(LanguagePacksPreferences.templateProgress(mContext, mManager, "ru")));
    }

    @Test
    public void theDebloaterFileSaysItAddsItsStrings() {
        assertEquals("+ 3 strings", String.valueOf(LanguagePacksPreferences.templateProgress(mContext, mManager,
                "debloat")));
    }

    @Test
    public void startingFromNothingHasNoCount() {
        assertNull(LanguagePacksPreferences.templateProgress(mContext, mManager, ""));
    }

    @Test
    public void theOpenListFillsInTheCounts() throws Exception {
        List<String> tags = Arrays.asList("", "ru", "debloat");
        CharSequence[] labels = {"Nothing", "Russian", "Debloater"};
        AlertDialog dialog = new MaterialAlertDialogBuilder(mContext)
                .setItems(labels, null)
                .show();

        LanguagePacksPreferences.showTemplateProgress(mContext, mManager, dialog, tags, labels);

        ListAdapter adapter = dialog.getListView().getAdapter();
        long deadline = System.currentTimeMillis() + 60_000;
        while (!String.valueOf(adapter.getItem(2)).contains("strings")) {
            assertTrue("the counts never reached the open list", System.currentTimeMillis() < deadline);
            Thread.sleep(20);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertEquals("Nothing", String.valueOf(adapter.getItem(0)));
        assertEquals("Russian\n" + LanguagePacksPreferences.templateProgress(mContext, mManager, "ru"),
                String.valueOf(adapter.getItem(1)));
        assertEquals("Debloater\n+ 3 strings", String.valueOf(adapter.getItem(2)));
        dialog.dismiss();
    }

    /** An entry as the debloat list has it (Gson can't build one on the JVM: it has a Drawable field). */
    private static DebloatObject definition(String packageName, String description, String warning) {
        DebloatObject object = new DebloatObject();
        object.packageName = packageName;
        object.type = "oem";
        try {
            for (String[] field : new String[][]{{"mRemoval", "safe"}, {"mDescription", description},
                    {"mWarning", warning}}) {
                Field f = DebloatObject.class.getDeclaredField(field[0]);
                f.setAccessible(true);
                f.set(object, field[1]);
            }
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        return object;
    }
}
