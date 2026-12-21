// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import android.annotation.UserIdInt;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Parcel;
import android.os.Parcelable;
import android.os.UserHandleHidden;
import android.view.MenuItem;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.core.os.BundleCompat;
import androidx.core.os.ParcelCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;

import java.util.Arrays;
import java.util.Objects;

import io.github.muntashirakon.AppManager.BaseActivity;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.apk.ApkSource;
import io.github.muntashirakon.AppManager.details.info.AppInfoFragment;
import io.github.muntashirakon.AppManager.intercept.IntentCompat;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.main.MainActivity;
import io.github.muntashirakon.AppManager.misc.AdvancedSearchView;
import io.github.muntashirakon.AppManager.self.SelfUriManager;
import io.github.muntashirakon.AppManager.types.UserPackagePair;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;
import io.github.muntashirakon.util.UiUtils;

public class AppDetailsActivity extends BaseActivity {
    public static final String ALIAS_APP_INFO = "io.github.muntashirakon.AppManager.details.AppInfoActivity";

    private static final String EXTRA_PACKAGE_NAME = "android.intent.extra.PACKAGE_NAME"; // Intent.EXTRA_PACKAGE_NAME
    private static final String EXTRA_APK_SOURCE = "src";
    private static final String EXTRA_USER_HANDLE = "user";
    private static final String EXTRA_BACK_TO_MAIN = "main";
    private static final String EXTRA_INITIAL_TAB = "tab";
    private static final String EXTRA_APPLY_TRACKER_SORT = "tracker_sort";

    @NonNull
    public static Intent getIntent(@NonNull Context context, @NonNull String packageName, @UserIdInt int userId) {
        Intent intent = new Intent(context, AppDetailsActivity.class);
        intent.putExtra(EXTRA_PACKAGE_NAME, packageName);
        intent.putExtra(EXTRA_USER_HANDLE, userId);
        return intent;
    }

    /**
     * Open the app details with the Activities tab pre-selected and tracker sort applied
     * across all four component tabs, so known tracker components float to the top of
     * each list. Used by the per-app tracker badge tap on the main list.
     */
    @NonNull
    public static Intent getIntentForTrackers(@NonNull Context context, @NonNull String packageName,
                                              @UserIdInt int userId) {
        Intent intent = new Intent(context, AppDetailsActivity.class);
        intent.putExtra(EXTRA_PACKAGE_NAME, packageName);
        intent.putExtra(EXTRA_USER_HANDLE, userId);
        intent.putExtra(EXTRA_INITIAL_TAB, AppDetailsFragment.ACTIVITIES);
        intent.putExtra(EXTRA_APPLY_TRACKER_SORT, true);
        return intent;
    }

    /**
     * Open the app details with the Permissions tab pre-selected. Used by the
     * per-app dangerous-perms chip on the App info tab and (eventually) by a
     * main-list badge. No sort applied — the user lands on the existing
     * permission view which already groups dangerous perms at the top via
     * {@code SORT_BY_DANGEROUS_PERMS}.
     */
    @NonNull
    public static Intent getIntentForPermissions(@NonNull Context context, @NonNull String packageName,
                                                  @UserIdInt int userId) {
        Intent intent = new Intent(context, AppDetailsActivity.class);
        intent.putExtra(EXTRA_PACKAGE_NAME, packageName);
        intent.putExtra(EXTRA_USER_HANDLE, userId);
        intent.putExtra(EXTRA_INITIAL_TAB, AppDetailsFragment.USES_PERMISSIONS);
        return intent;
    }

    @NonNull
    public static Intent getIntent(@NonNull Context context, @NonNull String packageName, @UserIdInt int userId,
                                   boolean backToMainPage) {
        Intent intent = new Intent(context, AppDetailsActivity.class);
        intent.putExtra(EXTRA_PACKAGE_NAME, packageName);
        intent.putExtra(EXTRA_USER_HANDLE, userId);
        intent.putExtra(EXTRA_BACK_TO_MAIN, backToMainPage);
        return intent;
    }

    @NonNull
    public static Intent getIntent(@NonNull Context context, @NonNull ApkSource apkSource, boolean backToMainPage) {
        Intent intent = new Intent(context, AppDetailsActivity.class);
        IntentCompat.putWrappedParcelableExtra(intent, EXTRA_APK_SOURCE, apkSource);
        intent.putExtra(EXTRA_BACK_TO_MAIN, backToMainPage);
        return intent;
    }

    @NonNull
    public static Intent getIntent(@NonNull Context context, @NonNull Path apkPath, boolean backToMainPage) {
        return getIntent(context, apkPath.getUri(), apkPath.getType(), backToMainPage);
    }

    @NonNull
    public static Intent getIntent(@NonNull Context context, @NonNull Uri apkPath, @Nullable String mimeType, boolean backToMainPage) {
        Intent intent = new Intent(context, AppDetailsActivity.class);
        if (mimeType != null) {
            intent.setDataAndType(apkPath, mimeType);
        } else {
            intent.setData(apkPath);
        }
        intent.putExtra(EXTRA_BACK_TO_MAIN, backToMainPage);
        return intent;
    }

    public AppDetailsViewModel model;
    public AdvancedSearchView searchView;

    private ViewPager2 mViewPager;
    @Nullable
    private ViewPager2.OnPageChangeCallback mPageChangeCallback;
    private CharSequence[] mTabTitles;
    private Fragment[] mTabFragments;
    private boolean[] mLoadedTabs;
    private boolean mPackageReady;
    private boolean mPackageRemovedDialogShown;

    private boolean mBackToMainPage;
    @Nullable
    private String mPackageName;
    @Nullable
    private ApkSource mApkSource;
    @Nullable
    private String mApkType;
    @UserIdInt
    private int mUserId;
    private int mSelectedTab;

    @Override
    protected void onAuthenticated(@Nullable Bundle savedInstanceState) {
        setContentView(R.layout.activity_app_details);
        setSupportActionBar(findViewById(R.id.toolbar));
        setTitle("…");
        model = new ViewModelProvider(this).get(AppDetailsViewModel.class);
        // Restore instance state (fall back to the launch intent if saved state is empty/corrupt after process death, #126)
        SavedState ss = readSavedState(savedInstanceState);
        @StringRes int apkIntentError = 0;
        if (ss != null && (ss.mPackageName != null || ss.mApkSource != null)) {
            mBackToMainPage = ss.mBackToMainPage;
            mPackageName = ss.mPackageName;
            mApkSource = ss.mApkSource;
            mApkType = ss.mApkType;
            mUserId = ss.mUserId;
            mSelectedTab = ss.mSelectedTab;
        } else {
            Intent intent = getIntent();
            mBackToMainPage = intent.getBooleanExtra(EXTRA_BACK_TO_MAIN, mBackToMainPage);
            Target target = resolveTarget(intent);
            mPackageName = target.packageName;
            mApkSource = target.apkSource;
            mUserId = target.userId;
            apkIntentError = target.error;
            mApkType = intent.getType();
        }
        model.setUserId(mUserId);
        // Initialize tabs
        // As text, so a language file on Android 10 and older names the tabs too
        mTabTitles = getResources().getTextArray(R.array.TAB_TITLES);
        mTabFragments = new Fragment[mTabTitles.length];
        mLoadedTabs = new boolean[mTabTitles.length];
        if (mPackageName == null && mApkSource == null) {
            UIUtils.displayLongToast(apkIntentError != 0 ? apkIntentError : R.string.empty_package_name);
            finish();
            return;
        }
        // Set search
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setDisplayShowCustomEnabled(true);
            searchView = UIUtils.setupAdvancedSearchView(actionBar, null);
        }
        mViewPager = findViewById(R.id.pager);
        TabLayout tabLayout = findViewById(R.id.tab_layout);
        UiUtils.applyWindowInsetsAsPadding(tabLayout, false, true);
        final AlertDialog progressDialog = UIUtils.getProgressDialog(this, getText(R.string.loading), true);
        if (mPackageName == null) {
            // Display progress dialog only for external apk files
            progressDialog.show();
        }
        // Set tabs
        mViewPager.setOffscreenPageLimit(1);
        mViewPager.setAdapter(new AppDetailsFragmentPagerAdapter(this));
        new TabLayoutMediator(tabLayout, mViewPager, (tab, position) -> tab.setText(mTabTitles[position]))
                .attach();
        mPageChangeCallback = new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                loadSelectedTab(false);
            }
        };
        mViewPager.registerOnPageChangeCallback(mPageChangeCallback);
        // Apply incoming deep-link hints (initial tab + tracker sort) only on the first
        // creation; on rotation/restoration the user's last tab/sort selection wins.
        if (savedInstanceState == null) {
            Intent launchIntent = getIntent();
            int initialTab = launchIntent.getIntExtra(EXTRA_INITIAL_TAB, -1);
            if (initialTab >= 0 && initialTab < mTabTitles.length) {
                mViewPager.setCurrentItem(initialTab, false);
            }
            if (launchIntent.getBooleanExtra(EXTRA_APPLY_TRACKER_SORT, false)) {
                model.setSortOrder(AppDetailsFragment.SORT_BY_TRACKERS, AppDetailsFragment.ACTIVITIES);
                model.setSortOrder(AppDetailsFragment.SORT_BY_TRACKERS, AppDetailsFragment.SERVICES);
                model.setSortOrder(AppDetailsFragment.SORT_BY_TRACKERS, AppDetailsFragment.RECEIVERS);
                model.setSortOrder(AppDetailsFragment.SORT_BY_TRACKERS, AppDetailsFragment.PROVIDERS);
            }
        } else if (mSelectedTab > 0 && mSelectedTab < mTabTitles.length) {
            // After process death, BaseActivity authenticates asynchronously so ViewPager2 is
            // inflated after onRestoreInstanceState(); restore the user's selected tab explicitly (#126).
            mViewPager.setCurrentItem(mSelectedTab, false);
        }
        // Load package info
        (mPackageName != null
                ? model.setPackage(mPackageName)
                : model.setPackage(Objects.requireNonNull(mApkSource))
        ).observe(this, packageInfo -> {
            progressDialog.dismiss();
            if (packageInfo == null) {
                UIUtils.displayShortToast(R.string.failed_to_fetch_package_info);
                if (!isDestroyed()) {
                    finish();
                }
                return;
            }
            // Set title
            ApplicationInfo applicationInfo = packageInfo.applicationInfo;
            // Set title as the package label
            CharSequence title = applicationInfo != null
                    ? applicationInfo.loadLabel(getPackageManager())
                    : (mPackageName != null ? mPackageName : packageInfo.packageName);
            setTitle(title != null ? title : getString(R.string.app_info));
            mPackageReady = true;
            loadSelectedTab(savedInstanceState != null);
        });
        // Check for the existence of package
        model.getIsPackageExistLiveData().observe(this, isPackageExist -> {
            if (!isPackageExist && !mPackageRemovedDialogShown) {
                if (isFinishing() || isDestroyed()) return;
                if (model.isExternalApk()) {
                    finish();
                    return;
                }
                mPackageRemovedDialogShown = true;
                showPackageRemovedDialog();
            }
        });
        // Set subtitle as the username if more than one user exists
        model.getUserInfo().observe(this, userInfo -> {
            ActionBar ab = getSupportActionBar();
            if (ab != null) {
                ab.setSubtitle(getString(R.string.user_profile_with_id, userInfo.getDisplayName(this), userInfo.id));
            }
        });
        // Check for package changes
        model.isPackageChanged().observe(this, isPackageChanged -> {
            if (isPackageChanged && model.isPackageExist()) {
                invalidateLoadedTabs();
                loadSelectedTab(true);
            }
        });
    }

    /** What an intent asks App Details to show: an installed package, an APK, or an error to report. */
    @VisibleForTesting
    static final class Target {
        @Nullable
        final String packageName;
        @Nullable
        final ApkSource apkSource;
        @UserIdInt
        final int userId;
        /** The message to show and close with, or 0 when there is something to show. */
        @StringRes
        final int error;

        Target(@Nullable String packageName, @Nullable ApkSource apkSource, @UserIdInt int userId,
               @StringRes int error) {
            this.packageName = packageName;
            this.apkSource = apkSource;
            this.userId = userId;
            this.error = error;
        }
    }

    /** Deep links first, then a package name, then an opened or shared APK. */
    @VisibleForTesting
    @NonNull
    static Target resolveTarget(@NonNull Intent intent) {
        UserPackagePair pair = SelfUriManager.getUserPackagePairFromUri(intent.getData());
        if (pair != null) {
            return new Target(pair.getPackageName(), null, pair.getUserId(), 0);
        }
        String packageName = getPackageNameFromExtras(intent);
        ApkIntentSource apkIntentSource = ApkIntentSource.resolve(intent);
        ApkSource apkSource = getApkSource(intent, apkIntentSource);
        int userId = intent.getIntExtra(EXTRA_USER_HANDLE, UserHandleHidden.myUserId());
        int error = 0;
        if (packageName == null && apkSource == null) {
            error = apkIntentSource.error != 0 ? apkIntentSource.error : R.string.empty_package_name;
        }
        return new Target(packageName, apkSource, userId, error);
    }

    @Nullable
    private static String getPackageNameFromExtras(@NonNull Intent intent) {
        String pkg = intent.getStringExtra(EXTRA_PACKAGE_NAME);
        if (pkg == null) {
            // Legacy argument, kept for compatibility
            pkg = intent.getStringExtra("pkg");
        }
        if (pkg != null) {
            // Package name needs to be sanitized since it's also a file
            return Paths.sanitizeFilename(pkg);
        }
        return null;
    }

    @Nullable
    private static ApkSource getApkSource(@NonNull Intent intent, @NonNull ApkIntentSource apkIntentSource) {
        if (apkIntentSource.uri != null) {
            return ApkSource.getApkSource(apkIntentSource.uri, intent.getType());
        }
        if (apkIntentSource.error != 0) {
            return null;
        }
        return IntentCompat.getUnwrappedParcelableExtra(intent, EXTRA_APK_SOURCE, ApkSource.class);
    }

    @Nullable
    private static SavedState readSavedState(@Nullable Bundle savedInstanceState) {
        if (savedInstanceState == null) {
            return null;
        }
        try {
            return BundleCompat.getParcelable(savedInstanceState, "ss", SavedState.class);
        } catch (RuntimeException e) {
            Log.w("ADA", "Could not restore AppDetails saved state; falling back to intent.", e);
            return null;
        }
    }

    static class SavedState implements Parcelable {
        private boolean mBackToMainPage;
        @Nullable
        private String mPackageName;
        @Nullable
        private ApkSource mApkSource;
        @Nullable
        private String mApkType;
        private int mUserId;
        private int mSelectedTab;

        protected SavedState() {
        }

        public SavedState(Parcel source) {
            mBackToMainPage = ParcelCompat.readBoolean(source);
            mPackageName = source.readString();
            mApkSource = ParcelCompat.readParcelable(source, ApkSource.class.getClassLoader(), ApkSource.class);
            mApkType = source.readString();
            mUserId = source.readInt();
            mSelectedTab = source.dataAvail() > 0 ? source.readInt() : 0;
        }

        @Override
        public int describeContents() {
            return 0;
        }

        @Override
        public void writeToParcel(Parcel dest, int flags) {
            ParcelCompat.writeBoolean(dest, mBackToMainPage);
            dest.writeString(mPackageName);
            dest.writeParcelable(mApkSource, flags);
            dest.writeString(mApkType);
            dest.writeInt(mUserId);
            dest.writeInt(mSelectedTab);
        }

        public static final Creator<SavedState> CREATOR = new ClassLoaderCreator<SavedState>() {
            @Override
            public SavedState createFromParcel(Parcel in, ClassLoader loader) {
                return new SavedState(in);
            }

            @Override
            public SavedState createFromParcel(Parcel in) {
                return new SavedState(in);
            }

            @Override
            public SavedState[] newArray(int size) {
                return new SavedState[size];
            }
        };
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        if (mApkSource != null || mPackageName != null) {
            SavedState ss = new SavedState();
            ss.mBackToMainPage = mBackToMainPage;
            ss.mPackageName = mPackageName;
            ss.mApkSource = mApkSource;
            ss.mApkType = mApkType;
            ss.mUserId = mUserId;
            ss.mSelectedTab = mViewPager != null ? mViewPager.getCurrentItem() : mSelectedTab;
            outState.putParcelable("ss", ss);
        }
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onDestroy() {
        if (mViewPager != null && mPageChangeCallback != null) {
            mViewPager.unregisterOnPageChangeCallback(mPageChangeCallback);
        }
        super.onDestroy();
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        final int id = item.getItemId();
        if (id == android.R.id.home) {
            if (mBackToMainPage) {
                Intent intent = new Intent(this, MainActivity.class);
                startActivity(intent);
            }
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void showPackageRemovedDialog() {
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.app_not_installed)
                .setMessage(R.string.package_removed_while_viewing)
                .setPositiveButton(R.string.go_back, (d, w) -> finish())
                .setNeutralButton(R.string.search, (d, w) -> {
                    Intent intent = new Intent(this, MainActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    startActivity(intent);
                    finish();
                })
                .setCancelable(false)
                .show();
    }

    private void invalidateLoadedTabs() {
        if (mLoadedTabs != null) {
            Arrays.fill(mLoadedTabs, false);
        }
    }

    /**
     * Opens Uses Permissions showing only the dangerous permissions; its menu shows them all again.
     */
    @MainThread
    public void showDangerousPermissions() {
        model.setDangerousPermissionsOnly(true);
        if (mViewPager != null) {
            mViewPager.setCurrentItem(AppDetailsFragment.USES_PERMISSIONS, true);
        }
    }

    private void loadSelectedTab(boolean force) {
        if (!mPackageReady || mViewPager == null || mLoadedTabs == null || !model.isPackageExist()) {
            return;
        }
        @AppDetailsFragment.Property int id = mViewPager.getCurrentItem();
        loadTab(id, force);
    }

    private void loadTab(@AppDetailsFragment.Property int id, boolean force) {
        if (id < 0 || id >= mLoadedTabs.length) {
            return;
        }
        if (!force && mLoadedTabs[id]) {
            return;
        }
        mLoadedTabs[id] = true;
        // The number, not the title: this log goes into support bundles, which stay English (#31)
        Log.d("ADA", "Loading tab %d", id);
        model.load(id);
    }

    // For tab layout
    private class AppDetailsFragmentPagerAdapter extends FragmentStateAdapter {
        AppDetailsFragmentPagerAdapter(@NonNull FragmentActivity fragmentActivity) {
            super(fragmentActivity);
        }

        @NonNull
        @Override
        public Fragment createFragment(@AppDetailsFragment.Property int position) {
            if (mTabFragments[position] != null) {
                return mTabFragments[position];
            }
            switch (position) {
                case AppDetailsFragment.APP_INFO:
                    return mTabFragments[position] = new AppInfoFragment();
                case AppDetailsFragment.ACTIVITIES:
                case AppDetailsFragment.SERVICES:
                case AppDetailsFragment.RECEIVERS:
                case AppDetailsFragment.PROVIDERS: {
                    AppDetailsComponentsFragment fragment = new AppDetailsComponentsFragment();
                    Bundle args = new Bundle();
                    args.putInt(AppDetailsFragment.ARG_TYPE, position);
                    fragment.setArguments(args);
                    return mTabFragments[position] = fragment;
                }
                case AppDetailsFragment.APP_OPS:
                case AppDetailsFragment.PERMISSIONS:
                case AppDetailsFragment.USES_PERMISSIONS: {
                    AppDetailsPermissionsFragment fragment = new AppDetailsPermissionsFragment();
                    Bundle args = new Bundle();
                    args.putInt(AppDetailsFragment.ARG_TYPE, position);
                    fragment.setArguments(args);
                    return mTabFragments[position] = fragment;
                }
                case AppDetailsFragment.CONFIGURATIONS:
                case AppDetailsFragment.FEATURES:
                case AppDetailsFragment.SHARED_LIBRARIES:
                case AppDetailsFragment.SIGNATURES: {
                    AppDetailsOtherFragment fragment = new AppDetailsOtherFragment();
                    Bundle args = new Bundle();
                    args.putInt(AppDetailsFragment.ARG_TYPE, position);
                    fragment.setArguments(args);
                    return mTabFragments[position] = fragment;
                }
                case AppDetailsFragment.OVERLAYS:
                    AppDetailsOverlaysFragment fragment = new AppDetailsOverlaysFragment();
                    Bundle args = new Bundle();
                    args.putInt(AppDetailsFragment.ARG_TYPE, position);
                    fragment.setArguments(args);
                    return mTabFragments[position] = fragment;
            }
            return mTabFragments[position];
        }

        @Override
        public int getItemCount() {
            return mTabTitles.length;
        }
    }
}
