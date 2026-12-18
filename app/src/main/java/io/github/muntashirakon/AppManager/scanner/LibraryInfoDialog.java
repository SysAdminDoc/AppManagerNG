// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.scanner;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.appcompat.widget.SearchView;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.databinding.DialogLibraryFiltersBinding;
import io.github.muntashirakon.dialog.BottomSheetAlertDialogFragment;
import io.github.muntashirakon.util.UiUtils;

/**
 * The libraries an APK uses, each with its vendor and category (#82). Category chips and a search over name,
 * vendor and package narrow the list.
 */
public class LibraryInfoDialog extends BottomSheetAlertDialogFragment {
    public static final String TAG = LibraryInfoDialog.class.getSimpleName();

    private static final String ARG_ROWS = "rows";
    private static final String ARG_SEARCH_KEYS = "search_keys";
    private static final String ARG_CATEGORIES = "categories";

    /**
     * @param rows       One entry per library, already styled.
     * @param searchKeys What each row is found by, from {@link LibraryMetadata#buildSearchKey}.
     * @param categories The translated category of each row, or an empty string.
     */
    @NonNull
    public static LibraryInfoDialog getInstance(@NonNull CharSequence subtitle, @NonNull List<CharSequence> rows,
                                                @NonNull List<String> searchKeys, @NonNull List<String> categories) {
        LibraryInfoDialog dialog = new LibraryInfoDialog();
        Bundle args = getArgs(null, subtitle, null);
        args.putCharSequenceArray(ARG_ROWS, rows.toArray(new CharSequence[0]));
        args.putStringArray(ARG_SEARCH_KEYS, searchKeys.toArray(new String[0]));
        args.putStringArray(ARG_CATEGORIES, categories.toArray(new String[0]));
        dialog.setArguments(args);
        return dialog;
    }

    private CharSequence[] mRows;
    private String[] mSearchKeys;
    private String[] mCategories;
    @Nullable
    private String mCategory;
    @NonNull
    private String mQuery = "";

    @Override
    public void onBodyInitialized(@NonNull View bodyView, @Nullable Bundle savedInstanceState) {
        super.onBodyInitialized(bodyView, savedInstanceState);
        setTitle(R.string.lib_details);
        setMessageIsSelectable(true);
        Bundle args = requireArguments();
        CharSequence[] rows = args.getCharSequenceArray(ARG_ROWS);
        String[] searchKeys = args.getStringArray(ARG_SEARCH_KEYS);
        String[] categories = args.getStringArray(ARG_CATEGORIES);
        mRows = rows != null ? rows : new CharSequence[0];
        mSearchKeys = searchKeys != null && searchKeys.length == mRows.length ? searchKeys : new String[mRows.length];
        mCategories = categories != null && categories.length == mRows.length ? categories : new String[mRows.length];
        if (mRows.length > 1) {
            Context context = bodyView.getContext();
            DialogLibraryFiltersBinding filterBinding = DialogLibraryFiltersBinding.inflate(LayoutInflater.from(context));
            setupSearch(filterBinding.librarySearch);
            setupCategories(context, filterBinding.libraryCategories);
            prependView(filterBinding.getRoot(), createFilterLayoutParams(context));
        }
        showMatches();
    }

    @Override
    public void onStart() {
        super.onStart();
        // Keep the list above the keyboard while searching.
        Dialog dialog = getDialog();
        Window window = dialog != null ? dialog.getWindow() : null;
        if (window != null) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    private void setupSearch(@NonNull SearchView searchView) {
        searchView.setQueryHint(getString(R.string.lib_search_hint));
        searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {
                return onQueryTextChange(query);
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                mQuery = newText != null ? newText : "";
                showMatches();
                return true;
            }
        });
    }

    private void setupCategories(@NonNull Context context, @NonNull ChipGroup chipGroup) {
        Map<String, Integer> counts = countCategories(mCategories);
        if (counts.size() <= 1) {
            chipGroup.setVisibility(View.GONE);
            return;
        }
        addChip(context, chipGroup, getString(R.string.all), null).setChecked(true);
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            addChip(context, chipGroup, getString(R.string.scanner_category_chip, entry.getKey(), entry.getValue()),
                    entry.getKey());
        }
    }

    @NonNull
    private Chip addChip(@NonNull Context context, @NonNull ChipGroup chipGroup, @NonNull CharSequence text,
                         @Nullable String category) {
        Chip chip = (Chip) LayoutInflater.from(context).inflate(R.layout.item_chip, chipGroup, false);
        chip.setId(View.generateViewId());
        chip.setCheckable(true);
        chip.setText(text);
        chip.setTag(category);
        chip.setOnClickListener(v -> {
            chip.setChecked(true);
            mCategory = category;
            showMatches();
        });
        chipGroup.addView(chip);
        return chip;
    }

    private void showMatches() {
        List<Integer> matches = matchingRows(mSearchKeys, mCategories, mCategory, mQuery);
        if (matches.isEmpty()) {
            setMessage(R.string.lib_search_no_matches);
            return;
        }
        List<CharSequence> rows = new ArrayList<>(matches.size());
        for (int index : matches) {
            rows.add(mRows[index]);
        }
        setMessage(UiUtils.getOrderedList(rows));
    }

    /** Categories that rows have, in alphabetical order, with how many rows each has. */
    @VisibleForTesting
    @NonNull
    static Map<String, Integer> countCategories(@NonNull String[] categories) {
        Map<String, Integer> counts = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (String category : categories) {
            if (category == null || category.isEmpty()) {
                continue;
            }
            Integer count = counts.get(category);
            counts.put(category, count == null ? 1 : count + 1);
        }
        return counts;
    }

    /**
     * Rows in the chosen category (any when {@code null}) whose search key holds every word of the query.
     */
    @VisibleForTesting
    @NonNull
    static List<Integer> matchingRows(@NonNull String[] searchKeys, @NonNull String[] categories,
                                      @Nullable String category, @Nullable String query) {
        String normalized = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
        String[] words = normalized.isEmpty() ? new String[0] : normalized.split("\\s+");
        List<Integer> matches = new ArrayList<>();
        for (int i = 0; i < searchKeys.length; ++i) {
            if (category != null && !category.equalsIgnoreCase(categories[i])) {
                continue;
            }
            String key = searchKeys[i] != null ? searchKeys[i] : "";
            boolean all = true;
            for (String word : words) {
                if (!key.contains(word)) {
                    all = false;
                    break;
                }
            }
            if (all) {
                matches.add(i);
            }
        }
        return matches.isEmpty() ? Collections.emptyList() : matches;
    }

    @NonNull
    private LinearLayoutCompat.LayoutParams createFilterLayoutParams(@NonNull Context context) {
        LinearLayoutCompat.LayoutParams layoutParams = new LinearLayoutCompat.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        layoutParams.bottomMargin = UiUtils.dpToPx(context, 8);
        layoutParams.leftMargin = layoutParams.rightMargin = UiUtils.dpToPx(context, 16);
        return layoutParams;
    }
}
