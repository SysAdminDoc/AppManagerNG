// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.profiles;

import static io.github.muntashirakon.AppManager.compat.PackageManagerCompat.MATCH_DISABLED_COMPONENTS;
import static io.github.muntashirakon.AppManager.compat.PackageManagerCompat.MATCH_STATIC_SHARED_AND_SDK_LIBRARIES;
import static io.github.muntashirakon.AppManager.compat.PackageManagerCompat.MATCH_UNINSTALLED_PACKAGES;
import static io.github.muntashirakon.AppManager.utils.PackageUtils.getAppOpNames;

import android.annotation.SuppressLint;
import android.app.Application;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.RemoteException;
import android.os.UserHandleHidden;

import androidx.annotation.AnyThread;
import androidx.annotation.GuardedBy;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;
import androidx.core.util.Pair;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;

import org.json.JSONException;

import java.io.IOException;
import java.io.OutputStream;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Future;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.backup.BackupUtils;
import io.github.muntashirakon.AppManager.compat.AppOpsManagerCompat;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.db.entity.Backup;
import io.github.muntashirakon.AppManager.filters.FilterItem;
import io.github.muntashirakon.AppManager.filters.FilterableAppInfo;
import io.github.muntashirakon.AppManager.filters.FilteringUtils;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.main.MainListOptions;
import io.github.muntashirakon.AppManager.misc.AdvancedSearchView;
import io.github.muntashirakon.AppManager.misc.ListOptions;
import io.github.muntashirakon.AppManager.profiles.struct.AppsBaseProfile;
import io.github.muntashirakon.AppManager.profiles.struct.AppsFilterProfile;
import io.github.muntashirakon.AppManager.profiles.struct.AppsProfile;
import io.github.muntashirakon.AppManager.profiles.struct.BaseProfile;
import io.github.muntashirakon.AppManager.users.Users;
import io.github.muntashirakon.AppManager.utils.ArrayUtils;
import io.github.muntashirakon.AppManager.utils.PackageUtils;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.Utils;
import io.github.muntashirakon.io.Path;

public class AppsProfileViewModel extends AndroidViewModel implements ListOptions.ListOptionActions {
    private static final String TAG = AppsProfileViewModel.class.getSimpleName();

    private final Object mProfileLock = new Object();
    private final MutableLiveData<Pair<Integer, Boolean>> mToast = new MutableLiveData<>();
    private final MutableLiveData<ArrayList<SelectablePackageItem>> mInstalledApps = new MutableLiveData<>();
    private final MutableLiveData<String> mProfileLoaded = new MutableLiveData<>();
    private final MutableLiveData<Boolean> mProfileModifiedLiveData = new MutableLiveData<>();
    private final MutableLiveData<String> mApplyAfterSave = new MutableLiveData<>();
    private final MutableLiveData<String> mLogs = new MutableLiveData<>();

    private MutableLiveData<ArrayList<AppsFragment.AppsFragmentItem>> packagesLiveData;
    private MediatorLiveData<List<AppsFragment.AppsFragmentItem>> mDisplayedPackages;
    // The Apps tab's search and sort. Kept here rather than in Prefs.MainPage so sorting a
    // profile's list leaves the main list's order alone.
    private int mAppsSortBy = MainListOptions.SORT_BY_APP_LABEL;
    private boolean mAppsReverseSort;
    @NonNull
    private String mAppsQuery = "";
    @AdvancedSearchView.SearchType
    private int mAppsQueryType = AdvancedSearchView.SEARCH_TYPE_CONTAINS;
    @GuardedBy("profileLock")
    @Nullable
    private AppsBaseProfile mProfile;
    private boolean mIsModified;
    @Nullable
    private Future<?> mLoadProfileResult;
    private Future<?> mLoadAppsResult;

    public AppsProfileViewModel(@NonNull Application application) {
        super(application);
    }

    @Override
    protected void onCleared() {
        if (mLoadProfileResult != null) {
            mLoadProfileResult.cancel(true);
        }
        if (mLoadAppsResult != null) {
            mLoadAppsResult.cancel(true);
        }
        super.onCleared();
    }

    public boolean isModified() {
        return mIsModified;
    }

    @SuppressLint("WrongThread") // main thread check present
    @AnyThread
    public void setModified(boolean modified) {
        if (mIsModified != modified) {
            mIsModified = modified;
            if (ThreadUtils.isMainThread()) {
                mProfileModifiedLiveData.setValue(modified);
            } else {
                mProfileModifiedLiveData.postValue(modified);
            }
        }
    }

    public LiveData<Pair<Integer, Boolean>> observeToast() {
        return mToast;
    }

    public LiveData<ArrayList<SelectablePackageItem>> observeInstalledApps() {
        return mInstalledApps;
    }

    public LiveData<String> observeProfileLoaded() {
        return mProfileLoaded;
    }

    public LiveData<Boolean> getProfileModifiedLiveData() {
        return mProfileModifiedLiveData;
    }

    public LiveData<String> getLogs() {
        return mLogs;
    }

    @AnyThread
    public void loadInstalledApps() {
        if (mLoadAppsResult != null) {
            mLoadAppsResult.cancel(true);
        }
        mLoadAppsResult = ThreadUtils.postOnBackgroundThread(() -> {
            PackageManager pm = getApplication().getPackageManager();
            try {
                ArrayList<Pair<CharSequence, ApplicationInfo>> itemPairs;
                List<ApplicationInfo> applicationInfoList;
                applicationInfoList = PackageUtils.getAllApplications(MATCH_UNINSTALLED_PACKAGES
                        | MATCH_STATIC_SHARED_AND_SDK_LIBRARIES);
                HashSet<String> applicationInfoHashMap = new HashSet<>();
                itemPairs = new ArrayList<>();
                for (ApplicationInfo info : applicationInfoList) {
                    if (applicationInfoHashMap.contains(info.packageName)) {
                        continue;
                    }
                    applicationInfoHashMap.add(info.packageName);
                    itemPairs.add(new Pair<>(pm.getApplicationLabel(info), info));
                    if (ThreadUtils.isInterrupted()) {
                        return;
                    }
                }
                List<String> selectedPackages = mProfile instanceof AppsProfile ?
                        Arrays.asList(((AppsProfile) mProfile).packages) : Collections.emptyList();
                ArrayList<SelectablePackageItem> selectableItems = new ArrayList<>(itemPairs.size());
                for (Pair<CharSequence, ApplicationInfo> itemPair : itemPairs) {
                    selectableItems.add(SelectablePackageItem.fromApplicationInfo(itemPair.first, itemPair.second));
                }
                Map<String, Backup> latestBackups = BackupUtils.storeAllAndGetLatestBackupMetadata();
                selectableItems = mergeSelectablePackages(selectableItems, latestBackups, selectedPackages);
                Collator collator = Collator.getInstance();
                Collections.sort(selectableItems, (o1, o2) -> collator.compare(o1.label.toString(), o2.label.toString()));
                Collections.sort(selectableItems, (o1, o2) -> {
                    boolean o1Selected = selectedPackages.contains(o1.packageName);
                    boolean o2Selected = selectedPackages.contains(o2.packageName);
                    if (o1Selected && o2Selected) {
                        return 0;
                    }
                    if (o1Selected) {
                        return -1;
                    }
                    if (o2Selected) {
                        return +1;
                    }
                    return 0;
                });
                mInstalledApps.postValue(selectableItems);
            } catch (Exception e) {
                Log.w(TAG, e);
            }
        });
    }

    @VisibleForTesting
    @NonNull
    static ArrayList<SelectablePackageItem> mergeSelectablePackages(
            @NonNull List<SelectablePackageItem> installedItems,
            @NonNull Map<String, Backup> latestBackups,
            @NonNull List<String> selectedPackages) {
        ArrayList<SelectablePackageItem> selectableItems = new ArrayList<>(installedItems.size() + latestBackups.size());
        HashSet<String> packageNames = new HashSet<>(installedItems.size() + latestBackups.size());
        for (SelectablePackageItem item : installedItems) {
            selectableItems.add(item);
            packageNames.add(item.packageName);
        }
        for (Backup backup : latestBackups.values()) {
            if (!packageNames.add(backup.packageName)) {
                continue;
            }
            selectableItems.add(SelectablePackageItem.fromBackup(backup));
        }
        for (String selectedPackage : selectedPackages) {
            if (!packageNames.add(selectedPackage)) {
                continue;
            }
            selectableItems.add(SelectablePackageItem.fromPackageName(selectedPackage));
        }
        return selectableItems;
    }

    public String getProfileName() {
        return mProfile != null ? mProfile.name : null;
    }

    public String getProfileId() {
        return mProfile != null ? mProfile.profileId : null;
    }

    @AnyThread
    public void loadProfile(@NonNull String profileId) {
        if (mLoadProfileResult != null) {
            mLoadProfileResult.cancel(true);
        }
        mLoadProfileResult = ThreadUtils.postOnBackgroundThread(() -> {
            loadProfileInternal(profileId);
            mProfileLoaded.postValue(mProfile != null ? mProfile.name : null);
        });
    }

    @AnyThread
    public void loadLogs() {
        if (mProfile == null) {
            return;
        }
        ThreadUtils.postOnBackgroundThread(() -> mLogs.postValue(ProfileLogger.getAllLogs(mProfile.profileId)));
    }

    @WorkerThread
    @GuardedBy("profileLock")
    private void loadProfileInternal(@NonNull String profileId) {
        synchronized (mProfileLock) {
            Path profilePath = ProfileManager.findProfilePathById(profileId);
            try {
                mProfile = (AppsBaseProfile) BaseProfile.fromPath(profilePath);
            } catch (IOException | JSONException e) {
                Log.w(TAG, e);
            }
        }
    }

    @WorkerThread
    @GuardedBy("profileLock")
    private void cloneProfileInternal(@NonNull String newProfileName) {
        synchronized (mProfileLock) {
            mProfile = (AppsBaseProfile) BaseProfile.newProfile(newProfileName, mProfile.type, mProfile);
        }
    }

    @AnyThread
    public void cloneProfile(@NonNull String newProfileName) {
        if (mLoadProfileResult != null) {
            mLoadProfileResult.cancel(true);
        }
        mLoadProfileResult = ThreadUtils.postOnBackgroundThread(() -> {
            if (mProfile == null) {
                mToast.postValue(new Pair<>(R.string.failed, false));
                return;
            }
            cloneProfileInternal(newProfileName);
            mToast.postValue(new Pair<>(R.string.done, false));
            setModified(true);
            mProfileLoaded.postValue(mProfile != null ? mProfile.name : null);
        });
    }


    @AnyThread
    public void loadNewAppsProfile(@NonNull String newProfileName, @Nullable String[] initialPackages) {
        if (mLoadProfileResult != null) {
            mLoadProfileResult.cancel(true);
        }
        mLoadProfileResult = ThreadUtils.postOnBackgroundThread(() -> {
            AppsProfile appsProfile;
            synchronized (mProfileLock) {
                appsProfile = (AppsProfile) BaseProfile.newProfile(newProfileName, BaseProfile.PROFILE_TYPE_APPS, null);
            }
            if (initialPackages != null) {
                appsProfile.packages = initialPackages;
            }
            mProfile = appsProfile;
            setModified(true);
            mProfileLoaded.postValue(mProfile != null ? mProfile.name : null);
        });
    }

    @AnyThread
    public void loadNewAppsFilterProfile(@NonNull String newProfileName) {
        if (mLoadProfileResult != null) {
            mLoadProfileResult.cancel(true);
        }
        mLoadProfileResult = ThreadUtils.postOnBackgroundThread(() -> {
            synchronized (mProfileLock) {
                mProfile = (AppsFilterProfile) BaseProfile.newProfile(newProfileName, BaseProfile.PROFILE_TYPE_APPS_FILTER, null);
            }
            setModified(true);
            mProfileLoaded.postValue(mProfile != null ? mProfile.name : null);
        });
    }

    @AnyThread
    public void loadAndCloneProfile(@NonNull String profileId, @NonNull String newProfileName) {
        if (mLoadProfileResult != null) {
            mLoadProfileResult.cancel(true);
        }
        mLoadProfileResult = ThreadUtils.postOnBackgroundThread(() -> {
            if (mProfile == null) {
                loadProfileInternal(profileId);
                if (ThreadUtils.isInterrupted()) {
                    return;
                }
            }
            cloneProfileInternal(newProfileName);
            setModified(true);
            mProfileLoaded.postValue(mProfile != null ? mProfile.name : null);
        });
    }

    @AnyThread
    @GuardedBy("profileLock")
    public void setPackages(@NonNull List<String> packages) {
        if (mProfile == null) return;
        assert mProfile instanceof AppsProfile;
        setModified(true);
        synchronized (mProfileLock) {
            ((AppsProfile) mProfile).packages = packages.toArray(new String[0]);
            Log.e("Packages", "%s", packages);
            loadPackages();
        }
    }

    @GuardedBy("profileLock")
    public void deletePackage(@NonNull String packageName) {
        if (mProfile == null) return;
        assert mProfile instanceof AppsProfile;
        setModified(true);
        synchronized (mProfileLock) {
            AppsProfile profile = (AppsProfile) mProfile;
            profile.packages = Objects.requireNonNull(ArrayUtils.removeString(profile.packages, packageName));
            loadPackages();
        }
    }

    @AnyThread
    @GuardedBy("profileLock")
    public void save(boolean exitOnSave) {
        if (mProfile == null) return; // Should never happen
        ThreadUtils.postOnBackgroundThread(() -> {
            synchronized (mProfileLock) {
                try {
                    Path profilePath = ProfileManager.requireProfilePathById(mProfile.profileId);
                    try (OutputStream os = profilePath.openOutputStream()) {
                        mProfile.write(os);
                        mToast.postValue(new Pair<>(R.string.saved_successfully, exitOnSave));
                        setModified(false);
                    }
                } catch (IOException e) {
                    Log.w(TAG, e);
                    mToast.postValue(new Pair<>(R.string.saving_failed, false));
                }
            }
        });
    }

    public LiveData<String> observeApplyAfterSave() {
        return mApplyAfterSave;
    }

    /**
     * Writes the profile to disk, then signals {@link #observeApplyAfterSave()} so the caller can
     * launch the applier only once the new version is actually on disk. The applier reloads from
     * disk, so a plain async {@link #save} followed by an immediate launch would race and apply
     * the stale saved version.
     */
    public void saveAndApply() {
        if (mProfile == null) return;
        ThreadUtils.postOnBackgroundThread(() -> {
            synchronized (mProfileLock) {
                try {
                    Path profilePath = ProfileManager.requireProfilePathById(mProfile.profileId);
                    try (OutputStream os = profilePath.openOutputStream()) {
                        mProfile.write(os);
                        setModified(false);
                    }
                    mApplyAfterSave.postValue(mProfile.name);
                } catch (IOException e) {
                    Log.w(TAG, e);
                    mToast.postValue(new Pair<>(R.string.saving_failed, false));
                }
            }
        });
    }

    @AnyThread
    public void discard() {
        if (mLoadProfileResult != null) {
            mLoadProfileResult.cancel(true);
        }
        mLoadProfileResult = ThreadUtils.postOnBackgroundThread(() -> {
            synchronized (mProfileLock) {
                if (mProfile != null) {
                    loadProfileInternal(mProfile.profileId);
                }
                if (ThreadUtils.isInterrupted()) {
                    return;
                }
                loadPackages();
                setModified(false);
            }
        });
    }

    @AnyThread
    public void delete() {
        ThreadUtils.postOnBackgroundThread(() -> {
            synchronized (mProfileLock) {
                if (mProfile == null) return;
                if (ProfileManager.deleteProfile(mProfile.profileId)) {
                    mToast.postValue(new Pair<>(R.string.deleted_successfully, true));
                } else mToast.postValue(new Pair<>(R.string.deletion_failed, false));
            }
        });
    }

    @NonNull
    public LiveData<ArrayList<AppsFragment.AppsFragmentItem>> getPackages() {
        if (packagesLiveData == null) {
            packagesLiveData = new MutableLiveData<>();
            loadPackages();
        }
        return packagesLiveData;
    }

    /**
     * The profile's apps after the Apps tab's search and sort.
     */
    @NonNull
    public LiveData<List<AppsFragment.AppsFragmentItem>> getDisplayedPackages() {
        if (mDisplayedPackages == null) {
            mDisplayedPackages = new MediatorLiveData<>();
            mDisplayedPackages.addSource(getPackages(), packages -> refreshDisplayedPackages());
        }
        return mDisplayedPackages;
    }

    @NonNull
    public String getAppsQuery() {
        return mAppsQuery;
    }

    @MainThread
    public void setAppsQuery(@Nullable String query, @AdvancedSearchView.SearchType int type) {
        String newQuery = query != null ? query : "";
        if (newQuery.equals(mAppsQuery) && type == mAppsQueryType) {
            return;
        }
        mAppsQuery = newQuery;
        mAppsQueryType = type;
        refreshDisplayedPackages();
    }

    @Override
    public int getSortBy() {
        return mAppsSortBy;
    }

    @MainThread
    @Override
    public void setSortBy(int sortBy) {
        if (mAppsSortBy != sortBy) {
            mAppsSortBy = sortBy;
            refreshDisplayedPackages();
        }
    }

    @Override
    public boolean isReverseSort() {
        return mAppsReverseSort;
    }

    @MainThread
    @Override
    public void setReverseSort(boolean reverseSort) {
        if (mAppsReverseSort != reverseSort) {
            mAppsReverseSort = reverseSort;
            refreshDisplayedPackages();
        }
    }

    @MainThread
    private void refreshDisplayedPackages() {
        if (mDisplayedPackages == null || packagesLiveData == null) {
            return;
        }
        ArrayList<AppsFragment.AppsFragmentItem> packages = packagesLiveData.getValue();
        if (packages != null) {
            mDisplayedPackages.setValue(ProfileAppsListFilter.apply(packages, mAppsQuery, mAppsQueryType,
                    mAppsSortBy, mAppsReverseSort));
        }
    }

    public List<String> getCurrentPackages() {
        if (mProfile == null) {
            return Collections.emptyList();
        }
        assert mProfile instanceof AppsProfile;
        return Arrays.asList(((AppsProfile) mProfile).packages);
    }

    public FilterItem getFilterItem() {
        assert mProfile instanceof AppsFilterProfile;
        return ((AppsFilterProfile) mProfile).getFilterItem();
    }

    @StringRes
    public int getPreviewTitleString() {
        if (mProfile instanceof AppsProfile) {
            return R.string.apps;
        } else if (mProfile instanceof AppsFilterProfile) {
            return R.string.preview;
        }
        if (mProfile != null) {
            throw new UnsupportedOperationException("Invalid profile type: " + mProfile.type);
        } else throw new UnsupportedOperationException("Profile not initialized");
    }

    @AnyThread
    public void loadPackages() {
        if (mLoadProfileResult != null) {
            mLoadProfileResult.cancel(true);
        }
        mLoadProfileResult = ThreadUtils.postOnBackgroundThread(() -> {
            synchronized (mProfileLock) {
                if (mProfile instanceof AppsProfile) {
                    packagesLiveData.postValue(loadAppsPackages((AppsProfile) mProfile));
                } else if (mProfile instanceof AppsFilterProfile) {
                    packagesLiveData.postValue(loadAppsFilteredPackages((AppsFilterProfile) mProfile));
                }
            }
        });
    }

    @NonNull
    private ArrayList<AppsFragment.AppsFragmentItem> loadAppsPackages(@NonNull AppsProfile profile) {
        ArrayList<AppsFragment.AppsFragmentItem> oldItems = packagesLiveData.getValue();
        ArrayList<AppsFragment.AppsFragmentItem> items = new ArrayList<>(profile.packages.length);
        int userId = UserHandleHidden.myUserId();
        PackageManager pm = getApplication().getPackageManager();
        for (String packageName : profile.packages) {
            AppsFragment.AppsFragmentItem item = new AppsFragment.AppsFragmentItem(packageName);
            // Check for old item for faster loading in case there are hundreds of items
            if (oldItems != null) {
                int i = oldItems.indexOf(item);
                if (i != -1) {
                    AppsFragment.AppsFragmentItem oldItem = oldItems.get(i);
                    if (oldItem.applicationInfo != null) {
                        item.applicationInfo = oldItem.applicationInfo;
                        item.label = oldItem.label;
                        item.firstInstallTime = oldItem.firstInstallTime;
                        item.lastUpdateTime = oldItem.lastUpdateTime;
                    }
                }
            }
            if (item.applicationInfo == null) {
                try {
                    // The package info, not just the app info, so the list can sort by install and update dates
                    PackageInfo packageInfo = PackageManagerCompat.getPackageInfo(packageName,
                            MATCH_UNINSTALLED_PACKAGES | MATCH_DISABLED_COMPONENTS
                                    | MATCH_STATIC_SHARED_AND_SDK_LIBRARIES, userId);
                    item.applicationInfo = packageInfo.applicationInfo;
                    item.firstInstallTime = packageInfo.firstInstallTime;
                    item.lastUpdateTime = packageInfo.lastUpdateTime;
                } catch (RemoteException | PackageManager.NameNotFoundException ignore) {
                }
                if (item.applicationInfo != null) {
                    item.label = item.applicationInfo.loadLabel(pm);
                }
                if (item.applicationInfo == null) {
                    Backup backup = BackupUtils.getLatestBackupMetadataFromDbNoLockValidate(packageName);
                    if (backup != null) {
                        item.label = backup.label;
                    }
                }
                if (Objects.equals(item.label, packageName)) {
                    item.label = null;
                }
            }
            items.add(item);
        }
        return items;
    }

    public static class SelectablePackageItem {
        @NonNull
        public final String packageName;
        @NonNull
        public final CharSequence label;
        @Nullable
        public final ApplicationInfo applicationInfo;
        public final boolean system;
        public final boolean backupOnly;

        private SelectablePackageItem(@NonNull String packageName, @NonNull CharSequence label,
                                      @Nullable ApplicationInfo applicationInfo, boolean system,
                                      boolean backupOnly) {
            this.packageName = packageName;
            this.label = label;
            this.applicationInfo = applicationInfo;
            this.system = system;
            this.backupOnly = backupOnly;
        }

        @NonNull
        public static SelectablePackageItem fromApplicationInfo(@NonNull CharSequence label,
                                                               @NonNull ApplicationInfo applicationInfo) {
            return new SelectablePackageItem(applicationInfo.packageName, label, applicationInfo,
                    (applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0, false);
        }

        @NonNull
        public static SelectablePackageItem fromBackup(@NonNull Backup backup) {
            CharSequence label = backup.label != null ? backup.label : backup.packageName;
            return new SelectablePackageItem(backup.packageName, label, null, backup.isSystem, true);
        }

        @NonNull
        public static SelectablePackageItem fromPackageName(@NonNull String packageName) {
            return new SelectablePackageItem(packageName, packageName, null, false, true);
        }
    }

    List<FilterableAppInfo> mFilterableAppInfoList;

    @NonNull
    private ArrayList<AppsFragment.AppsFragmentItem> loadAppsFilteredPackages(@NonNull AppsFilterProfile profile) {
        int[] users = profile.users != null ? profile.users : Users.getUsersIds();
        if (mFilterableAppInfoList == null) {
            mFilterableAppInfoList = FilteringUtils.loadFilterableAppInfo(users, false,
                    profile.getFilterItem().hasFilterOptionType("domain_links"));
        }
        List<FilterItem.FilteredItemInfo<FilterableAppInfo>> filteredItems = profile.getFilterItem().getFilteredList(mFilterableAppInfoList);
        ArrayList<AppsFragment.AppsFragmentItem> items = new ArrayList<>(filteredItems.size());
        for (FilterItem.FilteredItemInfo<FilterableAppInfo> itemInfo : filteredItems) {
            AppsFragment.AppsFragmentItem item = new AppsFragment.AppsFragmentItem(itemInfo.info.getPackageName());
            item.label = itemInfo.info.getAppLabel();
            item.filterableAppInfo = itemInfo.info;
            items.add(item);
        }
        return items;
    }

    public void putBoolean(@NonNull String key, boolean value) {
        if (mProfile == null) return;
        setModified(true);
        switch (key) {
            case "freeze":
                mProfile.freeze = value;
                break;
            case "force_stop":
                mProfile.forceStop = value;
                break;
            case "clear_cache":
                mProfile.clearCache = value;
                break;
            case "clear_data":
                mProfile.clearData = value;
                break;
            case "block_trackers":
                mProfile.blockTrackers = value;
                break;
            case "block_internet":
                mProfile.blockInternet = value;
                break;
            case "save_apk":
                mProfile.saveApk = value;
                break;
            case "allow_routine":
                mProfile.allowRoutine = value;
                break;
        }
    }

    public boolean getBoolean(@NonNull String key, boolean defValue) {
        if (mProfile == null) return defValue;
        switch (key) {
            case "freeze":
                return mProfile.freeze;
            case "force_stop":
                return mProfile.forceStop;
            case "clear_cache":
                return mProfile.clearCache;
            case "clear_data":
                return mProfile.clearData;
            case "block_trackers":
                return mProfile.blockTrackers;
            case "block_internet":
                return mProfile.blockInternet;
            case "save_apk":
                return mProfile.saveApk;
            case "allow_routine":
                return mProfile.allowRoutine;
            default:
                return defValue;
        }
    }

    @Nullable
    public String getComment() {
        if (mProfile == null) return null;
        return mProfile.comment;
    }

    public void setComment(@Nullable String comment) {
        if (mProfile == null) return;
        setModified(true);
        mProfile.comment = comment;
    }

    public void setState(@BaseProfile.ProfileState String state) {
        if (mProfile == null) return;
        setModified(true);
        mProfile.state = state;
    }

    @NonNull
    @BaseProfile.ProfileState
    public String getState() {
        return mProfile == null || mProfile.state == null ? BaseProfile.STATE_OFF : mProfile.state;
    }

    public void setUsers(@Nullable int[] users) {
        if (mProfile == null) return;
        setModified(true);
        mProfile.users = users;
    }

    @WorkerThread
    @NonNull
    public int[] getUsers() {
        return mProfile == null || mProfile.users == null ? Users.getUsersIds() : mProfile.users;
    }

    public void setComponents(@Nullable String[] components) {
        if (mProfile == null) return;
        setModified(true);
        mProfile.components = components;
    }

    @Nullable
    public String[] getComponents() {
        if (mProfile == null) return null;
        return mProfile.components;
    }

    public void setPermissions(@Nullable String[] permissions) {
        if (mProfile == null) return;
        setModified(true);
        if (permissions != null) {
            for (String permission : permissions) {
                if (permission.equals("*")) {
                    // Wildcard found, ignore all permissions in favour of global wildcard
                    mProfile.permissions = new String[]{"*"};
                    return;
                }
            }
        }
        mProfile.permissions = permissions;
    }

    @Nullable
    public String[] getPermissions() {
        if (mProfile == null) return null;
        return mProfile.permissions;
    }

    public void setAppOps(@Nullable String[] appOpsStr) {
        if (mProfile == null) return;
        setModified(true);
        if (appOpsStr == null) {
            mProfile.appOps = null;
            return;
        }
        Set<Integer> selectedAppOps = new HashSet<>(appOpsStr.length);
        List<Integer> appOpList = AppOpsManagerCompat.getAllOps();
        List<CharSequence> appOpNameList = Arrays.asList(getAppOpNames(appOpList));
        for (CharSequence appOpStr : appOpsStr) {
            if (appOpStr.equals("*")) {
                // Wildcard found, ignore all app ops in favour of global wildcard
                mProfile.appOps = new int[]{AppOpsManagerCompat.OP_NONE};
                return;
            }
            try {
                selectedAppOps.add(Utils.getIntegerFromString(appOpStr, appOpNameList, appOpList));
            } catch (IllegalArgumentException ignore) {
            }
        }
        mProfile.appOps = selectedAppOps.isEmpty() ? null : ArrayUtils.convertToIntArray(selectedAppOps);
    }

    @Nullable
    public String[] getAppOpsStr() {
        if (mProfile == null) return null;
        int[] appOps = mProfile.appOps;
        if (appOps == null) return null;
        String[] appOpsStr = new String[appOps.length];
        for (int i = 0; i < appOps.length; ++i) {
            appOpsStr[i] = AppOpsManagerCompat.opToName(appOps[i]);
        }
        return appOpsStr;
    }

    public void setBackupInfo(@Nullable AppsBaseProfile.BackupInfo backupInfo) {
        if (mProfile == null) return;
        setModified(true);
        mProfile.backupData = backupInfo;
    }

    @Nullable
    public AppsBaseProfile.BackupInfo getBackupInfo() {
        if (mProfile == null) return null;
        return mProfile.backupData;
    }
}
