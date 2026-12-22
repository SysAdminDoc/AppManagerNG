// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.settings;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.CallSuper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.XmlRes;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceGroup;
import androidx.recyclerview.widget.RecyclerView;

import java.util.Objects;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.i18n.LanguagePackCompat;
import io.github.muntashirakon.util.UiUtils;

public abstract class PreferenceFragment extends PreferenceFragmentCompat {
    public static final String PREF_KEY = "key";
    public static final String PREF_SECONDARY = "secondary";

    @Nullable
    private String mPrefKey;
    @Nullable
    private String mLastFocusedPrefKey;
    private boolean mOpeningPrefKey;

    @CallSuper
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        boolean secondary = false;
        if (getArguments() != null) {
            mPrefKey = requireArguments().getString(PREF_KEY);
            secondary = requireArguments().getBoolean(PREF_SECONDARY);
            requireArguments().remove(PREF_KEY);
            requireArguments().remove(PREF_SECONDARY);
        }
        // https://github.com/androidx/androidx/blob/androidx-main/preference/preference/res/layout/preference_recyclerview.xml
        RecyclerView recyclerView = view.findViewById(R.id.recycler_view);
        recyclerView.setFitsSystemWindows(true);
        recyclerView.setClipToPadding(true);
        if (secondary) {
            if (this instanceof MainPreferences) {
                UiUtils.applyWindowInsetsAsPadding(recyclerView, false, true, true, false);
            } else {
                UiUtils.applyWindowInsetsAsPadding(recyclerView, false, true, false, true);
            }
        } else UiUtils.applyWindowInsetsAsPaddingNoTop(recyclerView);
    }

    @CallSuper
    @Override
    public void onStart() {
        requireActivity().setTitle(getTitle());
        super.onStart();
        if (requireActivity() instanceof SettingsActivity) {
            SettingsActivity settingsActivity = (SettingsActivity) requireActivity();
            if (settingsActivity.searchView != null) {
                settingsActivity.searchView.setVisibility(this instanceof MainPreferences ? View.VISIBLE : View.GONE);
            }
        }
        updateUi();
    }

    @StringRes
    public abstract int getTitle();

    @Override
    public void setPreferencesFromResource(@XmlRes int preferencesResId, @Nullable String key) {
        super.setPreferencesFromResource(preferencesResId, key);
        LanguagePackCompat.translatePreferences(getPreferenceManager().getContext(), preferencesResId,
                getPreferenceScreen(), key, false);
    }

    @Override
    public void addPreferencesFromResource(@XmlRes int preferencesResId) {
        boolean merged = getPreferenceScreen() != null;
        super.addPreferencesFromResource(preferencesResId);
        LanguagePackCompat.translatePreferences(getPreferenceManager().getContext(), preferencesResId,
                getPreferenceScreen(), null, merged);
    }

    public void setPrefKey(@Nullable String prefKey) {
        mPrefKey = prefKey;
        mLastFocusedPrefKey = null;
        updateUi();
    }

    @VisibleForTesting
    @Nullable
    String getLastFocusedPreferenceKey() {
        return mLastFocusedPrefKey;
    }

    /**
     * Whether the click being handled is this page opening the key it was given (a saved or linked
     * path), not a tap by the user.
     */
    boolean isOpeningPrefKey() {
        return mOpeningPrefKey;
    }

    public <T extends androidx.preference.Preference> T requirePreference(CharSequence key) {
        return Objects.requireNonNull(findPreference(key));
    }

    protected void enablePrefs(boolean enable, Preference ...prefs) {
        if (prefs == null) {
            return;
        }
        for (Preference pref : prefs) {
            pref.setEnabled(enable);
        }
    }

    @SuppressLint("RestrictedApi")
    private void updateUi() {
        if (mPrefKey == null || getView() == null) {
            return;
        }
        String targetKey = mPrefKey;
        mPrefKey = null;
        SettingsActivity settingsActivity = getActivity() instanceof SettingsActivity
                ? (SettingsActivity) getActivity() : null;
        boolean hasMoreSegments = settingsActivity != null
                && settingsActivity.hasNextRouteSegment(this, targetKey);
        Preference prefToNavigate = findPreference(targetKey);
        if (prefToNavigate == null || !prefToNavigate.isVisible()) {
            if (settingsActivity != null) {
                settingsActivity.onRouteSegmentUnavailable(this, targetKey);
            }
            return;
        }
        scrollToPreference(prefToNavigate);
        if (prefToNavigate.getFragment() != null) {
            if (!prefToNavigate.isEnabled()) {
                focusPreferenceRow(prefToNavigate, targetKey);
                if (settingsActivity != null) {
                    settingsActivity.onRouteSegmentUnavailable(this, targetKey);
                }
                return;
            }
            mOpeningPrefKey = true;
            try {
                prefToNavigate.performClick();
            } finally {
                mOpeningPrefKey = false;
            }
            return;
        }
        focusPreferenceRow(prefToNavigate, targetKey);
        if (hasMoreSegments && settingsActivity != null) {
            settingsActivity.onRouteSegmentUnavailable(this, targetKey);
        }
    }

    private void focusPreferenceRow(@NonNull Preference preference, @NonNull String key) {
        mLastFocusedPrefKey = key;
        RecyclerView listView = getListView();
        if (listView == null) {
            return;
        }
        RecyclerView.Adapter<?> adapter = listView.getAdapter();
        if (!(adapter instanceof PreferenceGroup.PreferencePositionCallback)) {
            return;
        }
        int position = ((PreferenceGroup.PreferencePositionCallback) adapter)
                .getPreferenceAdapterPosition(preference);
        if (position == RecyclerView.NO_POSITION) {
            return;
        }
        listView.post(() -> {
            RecyclerView.ViewHolder holder = listView.findViewHolderForAdapterPosition(position);
            if (holder != null) {
                holder.itemView.requestFocus();
                return;
            }
            // scrollToPreference() posts scrollToPosition(), which lays out asynchronously;
            // wait one layout pass for off-screen rows to bind their ViewHolder.
            listView.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                           int oldLeft, int oldTop, int oldRight, int oldBottom) {
                    listView.removeOnLayoutChangeListener(this);
                    RecyclerView.ViewHolder bound = listView.findViewHolderForAdapterPosition(position);
                    if (bound != null) {
                        bound.itemView.requestFocus();
                    }
                }
            });
        });
    }
}
