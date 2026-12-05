// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.misc;

import static com.google.android.material.theme.overlay.MaterialThemeOverlay.wrap;

import android.annotation.SuppressLint;
import android.app.SearchableInfo;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Parcel;
import android.os.Parcelable;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.ImageSpan;
import android.util.AttributeSet;
import android.view.Menu;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.IntDef;
import androidx.annotation.AnyThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.PopupMenu;
import androidx.appcompat.widget.TooltipCompat;
import androidx.customview.view.AbsSavedState;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.internal.ThemeEnforcement;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.i18n.LanguagePackCompat;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.util.UiUtils;
import io.github.muntashirakon.widget.SearchView;

public class AdvancedSearchView extends SearchView {
    @IntDef(flag = true, value = {
            SEARCH_TYPE_CONTAINS,
            SEARCH_TYPE_PREFIX,
            SEARCH_TYPE_SUFFIX,
            SEARCH_TYPE_REGEX,
            SEARCH_TYPE_RELATED})
    @Retention(RetentionPolicy.SOURCE)
    public @interface SearchType {
    }

    /**
     * Search using {@link String#contains(CharSequence)}.
     */
    public static final int SEARCH_TYPE_CONTAINS = 1;
    /**
     * The start of the text or of any word in it, see {@link #findMatch}.
     */
    public static final int SEARCH_TYPE_PREFIX = 1 << 1;
    /**
     * The end of the text or of any word in it, see {@link #findMatch}.
     */
    public static final int SEARCH_TYPE_SUFFIX = 1 << 2;
    /**
     * Search using {@link String#matches(String)} or {@link java.util.regex.Pattern}.
     */
    public static final int SEARCH_TYPE_REGEX = 1 << 3;
    /**
     * Plain text that also matches words related to the query's, see {@link RelatedWords}. Only screens that ask for
     * it offer it.
     */
    public static final int SEARCH_TYPE_RELATED = 1 << 4;

    private static final int DEF_STYLE_RES = io.github.muntashirakon.ui.R.style.Widget_AppTheme_SearchView;

    @SearchType
    private int mType = SEARCH_TYPE_CONTAINS;
    @SearchType
    private int mEnabledTypes = SEARCH_TYPE_CONTAINS | SEARCH_TYPE_PREFIX | SEARCH_TYPE_SUFFIX | SEARCH_TYPE_REGEX;
    private CharSequence mQueryHint;
    private final ImageView mSearchTypeSelectionButton;
    private final SearchAutoComplete mSearchSrcTextView;
    private final Drawable mSearchHintIcon;
    @Nullable
    private OnQueryTextListener mOnQueryTextListener;
    @Nullable
    private OnClickListener mOnSearchIconClickListener;
    private final OnClickListener mOnSearchIconClickListenerSuper;
    @Nullable
    private OnFocusChangeListener mOnQueryTextFocusChangeListener;
    private final OnFocusChangeListener mOnQueryTextFocusChangeListenerSuper;
    private final SearchView.OnQueryTextListener mOnQueryTextListenerSuper = new SearchView.OnQueryTextListener() {
        @Override
        public boolean onQueryTextSubmit(String query) {
            if (mOnQueryTextListener != null) {
                return mOnQueryTextListener.onQueryTextSubmit(query, mType);
            }
            return false;
        }

        @Override
        public boolean onQueryTextChange(String newText) {
            if (mOnQueryTextListener != null) {
                return mOnQueryTextListener.onQueryTextChange(newText, mType);
            }
            return false;
        }
    };
    private final View.OnClickListener onClickSearchIcon = v -> {
        PopupMenu popupMenu = new PopupMenu(getContext(), v);
        popupMenu.inflate(R.menu.view_advanced_search_type_selections);
        LanguagePackCompat.translateMenu(getContext(), R.menu.view_advanced_search_type_selections, popupMenu.getMenu());
        popupMenu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_search_regex_help) {
                showRegexHelp(getContext());
                return true;
            }
            int type = typeOf(item.getItemId());
            if (type != 0) {
                mType = type;
            }
            if (mOnQueryTextListener != null) {
                mOnQueryTextListener.onQueryTextChange(getQuery().toString(), mType);
            }
            updateQueryHint();
            return true;
        });
        showEnabledTypes(popupMenu.getMenu(), mEnabledTypes);
        popupMenu.show();
    };

    /** @return The search type a menu item of {@code R.menu.view_advanced_search_type_selections} picks, or 0. */
    @SearchType
    static int typeOf(int itemId) {
        if (itemId == R.id.action_search_type_contains) {
            return SEARCH_TYPE_CONTAINS;
        } else if (itemId == R.id.action_search_type_prefix) {
            return SEARCH_TYPE_PREFIX;
        } else if (itemId == R.id.action_search_type_suffix) {
            return SEARCH_TYPE_SUFFIX;
        } else if (itemId == R.id.action_search_type_regex) {
            return SEARCH_TYPE_REGEX;
        } else if (itemId == R.id.action_search_type_related) {
            return SEARCH_TYPE_RELATED;
        }
        return 0;
    }

    /** Shows only the types in {@code enabledTypes} in a menu inflated from the type selections. */
    static void showEnabledTypes(@NonNull Menu menu, @SearchType int enabledTypes) {
        menu.findItem(R.id.action_search_type_contains).setVisible((enabledTypes & SEARCH_TYPE_CONTAINS) != 0);
        menu.findItem(R.id.action_search_type_prefix).setVisible((enabledTypes & SEARCH_TYPE_PREFIX) != 0);
        menu.findItem(R.id.action_search_type_suffix).setVisible((enabledTypes & SEARCH_TYPE_SUFFIX) != 0);
        menu.findItem(R.id.action_search_type_regex).setVisible((enabledTypes & SEARCH_TYPE_REGEX) != 0);
        menu.findItem(R.id.action_search_type_related).setVisible((enabledTypes & SEARCH_TYPE_RELATED) != 0);
        menu.findItem(R.id.action_search_regex_help).setVisible((enabledTypes & SEARCH_TYPE_REGEX) != 0);
    }

    /** What a regular expression search understands, with examples (#31). */
    @NonNull
    static AlertDialog showRegexHelp(@NonNull Context context) {
        return new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.search_regex_help)
                .setMessage(R.string.search_regex_help_text)
                .setPositiveButton(R.string.close, null)
                .show();
    }

    public AdvancedSearchView(@NonNull Context context) {
        this(context, null);
    }

    public AdvancedSearchView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, androidx.appcompat.R.attr.searchViewStyle);
    }

    @SuppressLint("RestrictedApi")
    public AdvancedSearchView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(wrap(context, attrs, defStyleAttr, DEF_STYLE_RES), attrs, defStyleAttr);
        context = getContext();
        mSearchSrcTextView = findViewById(androidx.appcompat.R.id.search_src_text);
        mSearchTypeSelectionButton = findViewById(androidx.appcompat.R.id.search_mag_icon);
        mSearchTypeSelectionButton.setImageResource(R.drawable.ic_filter_menu);
        mSearchTypeSelectionButton.setBackground(UiUtils.getDrawable(context, android.R.attr.selectableItemBackgroundBorderless));
        mSearchTypeSelectionButton.setOnClickListener(onClickSearchIcon);
        // A bare icon, so TalkBack and the long-press tooltip need a name for it.
        CharSequence searchType = context.getString(R.string.search_type);
        mSearchTypeSelectionButton.setContentDescription(searchType);
        TooltipCompat.setTooltipText(mSearchTypeSelectionButton, searchType);
        final TypedArray a = ThemeEnforcement.obtainStyledAttributes(
                context, attrs, io.github.muntashirakon.ui.R.styleable.SearchView, defStyleAttr, DEF_STYLE_RES);
        mQueryHint = a.getText(io.github.muntashirakon.ui.R.styleable.SearchView_queryHint);
        mSearchHintIcon = a.getDrawable(io.github.muntashirakon.ui.R.styleable.SearchView_searchHintIcon);
        a.recycle();
        setIconified(isIconified());
        updateQueryHint();
        mOnQueryTextFocusChangeListenerSuper = (v, hasFocus) -> {
            v.postDelayed(() -> {
                // This has to be like this because the {@link SearchAutoComplete#onFocusChanged(boolean, int, Rect)}
                // has an issue.
                // FIXME: 29/11/21 Override SearchAutoComplete and create a new search layout from the original to
                //  include the overridden class
                if (!isIconified()) {
                    mSearchTypeSelectionButton.setVisibility(VISIBLE);
                }
            }, 1);
            if (mOnQueryTextFocusChangeListener != null) {
                mOnQueryTextFocusChangeListener.onFocusChange(v, hasFocus);
            }
        };
        mOnSearchIconClickListenerSuper = v -> {
            mSearchTypeSelectionButton.setVisibility(VISIBLE);
            if (mOnSearchIconClickListener != null) {
                mOnSearchIconClickListener.onClick(v);
            }
        };
        mSearchSrcTextView.setOnFocusChangeListener(mOnQueryTextFocusChangeListenerSuper);
        super.setOnSearchClickListener(mOnSearchIconClickListenerSuper);
    }

    protected static class SavedState extends AbsSavedState {
        int type;
        int enabledTypes;

        SavedState(@NonNull Parcelable superState) {
            super(superState);
        }

        public SavedState(@NonNull Parcel source, @Nullable ClassLoader loader) {
            super(source, loader);
            type = source.readInt();
            enabledTypes = source.readInt();
        }

        @Override
        public void writeToParcel(@NonNull Parcel dest, int flags) {
            super.writeToParcel(dest, flags);
            dest.writeInt(type);
            dest.writeInt(enabledTypes);
        }

        @NonNull
        @Override
        public String toString() {
            return "AdvancedSearchView.SavedState{"
                    + Integer.toHexString(System.identityHashCode(this))
                    + " type=" + type
                    + " enabledTypes=" + enabledTypes + "}";
        }

        public static final Creator<SavedState> CREATOR = new ClassLoaderCreator<SavedState>() {
            @Override
            public SavedState createFromParcel(Parcel in, ClassLoader loader) {
                return new SavedState(in, loader);
            }

            @Override
            public SavedState createFromParcel(Parcel in) {
                return new SavedState(in, null);
            }

            @Override
            public SavedState[] newArray(int size) {
                return new SavedState[size];
            }
        };
    }

    @Override
    protected Parcelable onSaveInstanceState() {
        Parcelable superState = super.onSaveInstanceState();
        SavedState ss = new SavedState(superState);
        ss.type = mType;
        ss.enabledTypes = mEnabledTypes;
        return ss;
    }

    @Override
    protected void onRestoreInstanceState(Parcelable state) {
        if (state instanceof SavedState) {
            SavedState ss = (SavedState) state;
            super.onRestoreInstanceState(ss.getSuperState());
            mType = ss.type;
            mEnabledTypes = ss.enabledTypes;
        } else super.onRestoreInstanceState(state);
        if (!isIconified()) mSearchTypeSelectionButton.setVisibility(VISIBLE);
        updateQueryHint();
        requestLayout();
    }

    @Override
    public boolean requestFocus(int direction, Rect previouslyFocusedRect) {
        boolean result = super.requestFocus(direction, previouslyFocusedRect);
        if (result && !isIconified()) mSearchTypeSelectionButton.setVisibility(VISIBLE);
        return result;
    }

    @Override
    public void setOnQueryTextFocusChangeListener(OnFocusChangeListener listener) {
        mOnQueryTextFocusChangeListener = listener;
    }

    public void setOnQueryTextListener(@Nullable OnQueryTextListener listener) {
        if (listener == null) return;
        mOnQueryTextListener = listener;
        super.setOnQueryTextListener(mOnQueryTextListenerSuper);
    }

    /**
     * @deprecated This method is ignored. Use {@link #setOnQueryTextListener(OnQueryTextListener)} instead.
     */
    @Override
    public final void setOnQueryTextListener(SearchView.OnQueryTextListener listener) {
        throw new UnsupportedOperationException("Wrong function. Use the other function by the same name.");
    }

    @Override
    public void setOnSearchClickListener(OnClickListener listener) {
        mOnSearchIconClickListener = listener;
    }

    @Override
    public void setIconifiedByDefault(boolean iconified) {
        super.setIconifiedByDefault(iconified);
        updateQueryHint();
    }

    @Override
    public void setSearchableInfo(SearchableInfo searchable) {
        super.setSearchableInfo(searchable);
        if (!isIconified()) mSearchTypeSelectionButton.setVisibility(VISIBLE);
    }

    @Override
    public void setSubmitButtonEnabled(boolean enabled) {
        super.setSubmitButtonEnabled(enabled);
        if (!isIconified()) mSearchTypeSelectionButton.setVisibility(VISIBLE);
    }

    @Override
    public void setQueryHint(@Nullable CharSequence hint) {
        super.setQueryHint(hint);
        mQueryHint = hint;
    }

    public void setEnabledTypes(@SearchType int enabledTypes) {
        this.mEnabledTypes = enabledTypes;
        if (this.mEnabledTypes == 0) {
            mEnabledTypes = SEARCH_TYPE_CONTAINS;
        }
    }

    @SearchType
    public int getEnabledTypes() {
        return mEnabledTypes;
    }

    public void addEnabledTypes(@SearchType int enabledTypes) {
        this.mEnabledTypes |= enabledTypes;
    }

    public void removeEnabledTypes(@SearchType int enabledTypes) {
        this.mEnabledTypes &= ~enabledTypes;
        if (this.mEnabledTypes == 0) {
            mEnabledTypes = SEARCH_TYPE_CONTAINS;
        }
    }

    @SuppressLint("WrongThreadInterprocedural") // Pure matcher; no SearchView state is accessed.
    @AnyThread
    public static boolean matches(@NonNull String query, @NonNull String text, @SearchType int type) {
        switch (type) {
            case SEARCH_TYPE_CONTAINS:
                return text.contains(query);
            case SEARCH_TYPE_PREFIX:
            case SEARCH_TYPE_SUFFIX:
                return findMatch(query, text, type) != null;
            case SEARCH_TYPE_REGEX:
                // Guard a malformed pattern (never crash the caller) and use find() so this
                // overload matches the substring semantics of the collection overloads below
                // instead of diverging into full-match.
                try {
                    return Pattern.compile(query).matcher(text).find();
                } catch (PatternSyntaxException e) {
                    return false;
                }
            case SEARCH_TYPE_RELATED:
                return TextQuery.of(query, false, true).matches(text);
        }
        return false;
    }

    /**
     * Where {@code query} matches {@code text} the way {@code type} searches, as {start, end}, or {@code null}
     * when it doesn't. Contains, Prefix and Suffix ignore case. Prefix matches the start of the text or of any
     * word in it, Suffix the end of the text or of any word: words are split at anything that isn't a letter or
     * a digit (space . - _ and the like) and where camel case turns to a capital. A regular expression keeps its
     * case and gives its first match that isn't empty.
     */
    @Nullable
    @AnyThread
    public static int[] findMatch(@NonNull String query, @NonNull String text, @SearchType int type) {
        int length = query.length();
        if (length == 0) {
            return null;
        }
        switch (type) {
            case SEARCH_TYPE_CONTAINS:
                for (int start = 0; start + length <= text.length(); ++start) {
                    if (text.regionMatches(true, start, query, 0, length)) {
                        return new int[]{start, start + length};
                    }
                }
                return null;
            case SEARCH_TYPE_PREFIX:
                for (int start = 0; start + length <= text.length(); ++start) {
                    if (isWordStart(text, start) && text.regionMatches(true, start, query, 0, length)) {
                        return new int[]{start, start + length};
                    }
                }
                return null;
            case SEARCH_TYPE_SUFFIX:
                for (int end = length; end <= text.length(); ++end) {
                    if (isWordEnd(text, end) && text.regionMatches(true, end - length, query, 0, length)) {
                        return new int[]{end - length, end};
                    }
                }
                return null;
            case SEARCH_TYPE_REGEX:
                try {
                    Matcher matcher = Pattern.compile(query).matcher(text);
                    while (matcher.find()) {
                        if (matcher.end() > matcher.start()) {
                            return new int[]{matcher.start(), matcher.end()};
                        }
                    }
                } catch (PatternSyntaxException ignore) {
                }
                return null;
            default:
                return null;
        }
    }

    /** A word starts at the text's start, at or right after a separator, and where camel case turns to a capital. */
    private static boolean isWordStart(@NonNull String text, int index) {
        if (index == 0) {
            return true;
        }
        char before = text.charAt(index - 1);
        char at = text.charAt(index);
        if (!Character.isLetterOrDigit(before) || !Character.isLetterOrDigit(at)) {
            return true;
        }
        if (Character.isLowerCase(before) && Character.isUpperCase(at)) {
            // appManager: Manager
            return true;
        }
        // HTTPServer: Server
        return Character.isUpperCase(before) && Character.isUpperCase(at) && index + 1 < text.length()
                && Character.isLowerCase(text.charAt(index + 1));
    }

    /** A word ends at the text's end, at or right before a separator, and where the next word starts. */
    private static boolean isWordEnd(@NonNull String text, int index) {
        return index == text.length() || isWordStart(text, index);
    }

    public interface ChoiceGenerator<T> {
        @Nullable
        String getChoice(T object);
    }

    public interface ChoicesGenerator<T> {
        List<String> getChoices(T object);
    }

    @SuppressLint("WrongThreadInterprocedural") // Pure matcher; no SearchView state is accessed.
    @AnyThread
    public static <T> List<T> matches(@NonNull String query, @Nullable Collection<T> choices,
                                      @NonNull ChoiceGenerator<T> generator, @SearchType int type) {
        if (choices == null) return null;
        if (choices.size() == 0) return Collections.emptyList();
        List<T> results = new ArrayList<>(choices.size());
        if (type == SEARCH_TYPE_REGEX) {
            Pattern p;
            try {
                p = Pattern.compile(query);
                for (T choice : choices) {
                    String text = generator.getChoice(choice);
                    if (text == null) continue;
                    if (p.matcher(text).find()) {
                        results.add(choice);
                    }
                }
            } catch (PatternSyntaxException ignore) {
            }
            return results;
        }
        // Worked out once for every row.
        TextQuery related = type == SEARCH_TYPE_RELATED ? TextQuery.of(query, false, true) : null;
        // Rests are typical
        for (T choice : choices) {
            String text = generator.getChoice(choice);
            if (text == null) continue;
            if (related != null ? related.matches(text) : matches(query, text, type)) {
                results.add(choice);
            }
        }
        return results;
    }

    @SuppressLint("WrongThreadInterprocedural") // Pure matcher; no SearchView state is accessed.
    @AnyThread
    public static <T> List<T> matches(@NonNull String query, @Nullable Collection<T> choices,
                                      @NonNull ChoicesGenerator<T> generator, @SearchType int type) {
        if (choices == null) return null;
        if (choices.isEmpty()) return Collections.emptyList();
        List<T> results = new ArrayList<>(choices.size());
        if (type == SEARCH_TYPE_REGEX) {
            Pattern p;
            try {
                p = Pattern.compile(query);
                for (T choice : choices) {
                    if (ThreadUtils.isInterrupted()) {
                        return Collections.emptyList();
                    }
                    List<String> texts = generator.getChoices(choice);
                    for (String text : texts) {
                        if (text == null) continue;
                        if (p.matcher(text).find()) {
                            results.add(choice);
                            break; // Only a single match is enough
                        }
                    }
                }
            } catch (PatternSyntaxException ignore) {
            }
            return results;
        }
        TextQuery related = type == SEARCH_TYPE_RELATED ? TextQuery.of(query, false, true) : null;
        // Rests are typical
        for (T choice : choices) {
            if (ThreadUtils.isInterrupted()) {
                return Collections.emptyList();
            }
            List<String> texts = generator.getChoices(choice);
            if (related != null) {
                // The query's words may be spread over the texts.
                if (related.matches(texts.toArray(new CharSequence[0]))) {
                    results.add(choice);
                }
                continue;
            }
            for (String text : texts) {
                if (text == null) continue;
                if (matches(query, text, type)) {
                    results.add(choice);
                    break; // Only a single match is enough
                }
            }
        }
        return results;
    }

    private void updateQueryHint() {
        // mQueryHint is null when no queryHint attribute or setQueryHint() was supplied; concatenating
        // it directly would render a literal "null (...)" hint.
        CharSequence baseHint = mQueryHint != null && mQueryHint.length() > 0
                ? mQueryHint
                : getContext().getString(android.R.string.search_go);
        CharSequence hintText = mType == SEARCH_TYPE_CONTAINS
                ? baseHint
                : baseHint + " (" + getQueryHint(mType) + ")";
        if (!isIconfiedByDefault() && mSearchHintIcon != null) {
            // Search icon isn't displayed when it is iconified by default.
            final int textSize = (int) (mSearchSrcTextView.getTextSize() * 1.25);
            mSearchHintIcon.setBounds(0, 0, textSize, textSize);

            final SpannableStringBuilder ssb = new SpannableStringBuilder("   ");
            ssb.setSpan(new ImageSpan(mSearchHintIcon), 1, 2, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            ssb.append(hintText);
            super.setQueryHint(ssb);
            return;
        }
        super.setQueryHint(hintText);
    }

    @NonNull
    private CharSequence getQueryHint(@SearchType int type) {
        switch (type) {
            default:
            case SEARCH_TYPE_CONTAINS:
                return getContext().getString(R.string.search_type_contains);
            case SEARCH_TYPE_PREFIX:
                return getContext().getString(R.string.search_type_prefix);
            case SEARCH_TYPE_REGEX:
                return getContext().getString(R.string.search_type_regular_expressions);
            case SEARCH_TYPE_SUFFIX:
                return getContext().getString(R.string.search_type_suffix);
            case SEARCH_TYPE_RELATED:
                return getContext().getString(R.string.search_type_related);
        }
    }

    public interface OnQueryTextListener {
        boolean onQueryTextChange(String newText, @SearchType int type);

        boolean onQueryTextSubmit(String query, @SearchType int type);
    }
}
