// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.scanner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Dialog;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SearchView;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import io.github.muntashirakon.AppManager.R;

/** Issues 82 and 31: library details filter by translated category and search by name, vendor or package. */
@RunWith(RobolectricTestRunner.class)
public class LibraryInfoDialogTest {
    private static final String[] KEYS = {
            LibraryMetadata.buildSearchKey("OkHttp", "Square", "Utility", "com.squareup.okhttp3"),
            LibraryMetadata.buildSearchKey("Firebase Analytics", "Google", "Mobile analytics", "com.google.firebase"),
            LibraryMetadata.buildSearchKey("Glide", "bumptech", "UI component", "com.bumptech.glide"),
    };
    private static final String[] CATEGORIES = {"Utility", "Mobile analytics", "Utility"};

    private ActivityController<AppCompatActivity> mController;

    @Before
    public void setUp() {
        mController = Robolectric.buildActivity(AppCompatActivity.class);
        mController.get().setTheme(R.style.AppTheme_V2);
        mController.setup();
    }

    @After
    public void tearDown() {
        mController.pause().stop().destroy();
    }

    @Test
    public void rowsMatchTheCategoryAndEveryWordOfTheSearch() {
        assertEquals(Arrays.asList(0, 1, 2), LibraryInfoDialog.matchingRows(KEYS, CATEGORIES, null, null));
        assertEquals(Arrays.asList(0, 2), LibraryInfoDialog.matchingRows(KEYS, CATEGORIES, "Utility", "  "));
        assertEquals(Collections.singletonList(0), LibraryInfoDialog.matchingRows(KEYS, CATEGORIES, null, "SQUARE"));
        assertEquals(Collections.singletonList(1), LibraryInfoDialog.matchingRows(KEYS, CATEGORIES, null,
                "google firebase"));
        assertEquals(Collections.singletonList(2), LibraryInfoDialog.matchingRows(KEYS, CATEGORIES, null,
                "com.bumptech"));
        assertTrue(LibraryInfoDialog.matchingRows(KEYS, CATEGORIES, "Utility", "google").isEmpty());

        Map<String, Integer> counts = LibraryInfoDialog.countCategories(new String[]{"Utility", "", "Map", "utility"});
        assertEquals(Arrays.asList("Map", "Utility"), Arrays.asList(counts.keySet().toArray(new String[0])));
        assertEquals(Integer.valueOf(2), counts.get("Utility"));
    }

    @Test
    public void theDialogFiltersByCategoryChipAndBySearch() {
        List<CharSequence> rows = Arrays.asList("OkHttp · Square · Utility", "Firebase Analytics · Google",
                "Glide · bumptech");
        LibraryInfoDialog fragment = LibraryInfoDialog.getInstance("3 libraries", rows, Arrays.asList(KEYS),
                Arrays.asList(CATEGORIES));
        fragment.showNow(mController.get().getSupportFragmentManager(), LibraryInfoDialog.TAG);
        shadowOf(Looper.getMainLooper()).idle();
        Dialog dialog = fragment.getDialog();
        assertNotNull(dialog);
        assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
                dialog.getWindow().getAttributes().softInputMode & WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST);

        String all = message(dialog);
        assertTrue(all, all.contains("OkHttp") && all.contains("Firebase") && all.contains("Glide"));

        ChipGroup chips = dialog.findViewById(R.id.library_categories);
        assertEquals(View.VISIBLE, chips.getVisibility());
        // All, then the categories in order with their counts.
        assertEquals(3, chips.getChildCount());
        assertEquals(dialog.getContext().getString(R.string.all), ((Chip) chips.getChildAt(0)).getText().toString());
        Chip utility = (Chip) chips.getChildAt(2);
        assertEquals(dialog.getContext().getString(R.string.scanner_category_chip, "Utility", 2),
                utility.getText().toString());
        utility.performClick();
        shadowOf(Looper.getMainLooper()).idle();
        String utilities = message(dialog);
        assertTrue(utilities, utilities.contains("OkHttp") && utilities.contains("Glide"));
        assertFalse(utilities, utilities.contains("Firebase"));

        SearchView search = dialog.findViewById(R.id.library_search);
        search.setQuery("square", false);
        shadowOf(Looper.getMainLooper()).idle();
        String bySquare = message(dialog);
        assertTrue(bySquare, bySquare.contains("OkHttp"));
        assertFalse(bySquare, bySquare.contains("Glide"));

        search.setQuery("nothing like this", false);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(dialog.getContext().getString(R.string.lib_search_no_matches), message(dialog));
        fragment.dismissNow();
    }

    @NonNull
    private static String message(@NonNull Dialog dialog) {
        TextView message = dialog.findViewById(android.R.id.text1);
        assertNotNull(message);
        return message.getText().toString();
    }
}
