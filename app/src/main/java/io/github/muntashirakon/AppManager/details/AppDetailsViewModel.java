// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import static io.github.muntashirakon.AppManager.compat.PackageManagerCompat.GET_SIGNING_CERTIFICATES;
import static io.github.muntashirakon.AppManager.compat.PackageManagerCompat.MATCH_DISABLED_COMPONENTS;
import static io.github.muntashirakon.AppManager.compat.PackageManagerCompat.MATCH_UNINSTALLED_PACKAGES;

import android.Manifest;
import android.annotation.SuppressLint;
import android.annotation.UserIdInt;
import android.app.ActivityManager;
import android.app.AppOpsManager;
import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.om.OverlayInfo;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ComponentInfo;
import android.content.pm.ConfigurationInfo;
import android.content.pm.FeatureInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.content.pm.ProviderInfo;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.RemoteException;
import android.os.UserHandleHidden;
import android.text.TextUtils;

import androidx.annotation.AnyThread;
import androidx.annotation.GuardedBy;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.UiThread;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;
import androidx.core.content.pm.PermissionInfoCompat;
import androidx.core.util.Consumer;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.android.apksig.ApkVerifier;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.apk.ApkFile;
import io.github.muntashirakon.AppManager.apk.ApkSource;
import io.github.muntashirakon.AppManager.apk.ApkUtils;
import io.github.muntashirakon.AppManager.apk.CachedApkSource;
import io.github.muntashirakon.AppManager.apk.parser.ManifestComponent;
import io.github.muntashirakon.AppManager.apk.parser.ManifestIntentFilter;
import io.github.muntashirakon.AppManager.apk.parser.ManifestParser;
import io.github.muntashirakon.AppManager.apk.signing.SignerInfo;
import io.github.muntashirakon.AppManager.compat.ActivityManagerCompat;
import io.github.muntashirakon.AppManager.compat.AppOpsManagerCompat;
import io.github.muntashirakon.AppManager.compat.ApplicationInfoCompat;
import io.github.muntashirakon.AppManager.compat.ManifestCompat;
import io.github.muntashirakon.AppManager.compat.OverlayManagerCompact;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.compat.PermissionCompat;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsActivityItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsAppOpItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsComponentItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsDefinedPermissionItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsFeatureItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsLibraryItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsOverlayItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsPermissionItem;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsServiceItem;
import io.github.muntashirakon.AppManager.details.components.ProviderQueryUtils;
import io.github.muntashirakon.AppManager.details.components.ReceiverBroadcastUtils;
import io.github.muntashirakon.AppManager.details.components.ServiceActionUtils;
import io.github.muntashirakon.AppManager.history.ops.MutationRecorder;
import io.github.muntashirakon.AppManager.history.ops.MutationState;
import io.github.muntashirakon.AppManager.history.ops.OpHistoryManager;
import io.github.muntashirakon.AppManager.history.ops.OperationJournalMetadata;
import io.github.muntashirakon.AppManager.history.ops.SingleAppActionHistoryItem;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.misc.AdvancedSearchView;
import io.github.muntashirakon.AppManager.misc.AdvancedSearchView.ChoiceGenerator;
import io.github.muntashirakon.AppManager.misc.AdvancedSearchView.ChoicesGenerator;
import io.github.muntashirakon.AppManager.permission.AppOpDescriptions;
import io.github.muntashirakon.AppManager.permission.DevelopmentPermission;
import io.github.muntashirakon.AppManager.permission.PermUtils;
import io.github.muntashirakon.AppManager.permission.Permission;
import io.github.muntashirakon.AppManager.permission.PermissionException;
import io.github.muntashirakon.AppManager.permission.PermissionTexts;
import io.github.muntashirakon.AppManager.permission.ReadOnlyPermission;
import io.github.muntashirakon.AppManager.permission.RuntimePermission;
import io.github.muntashirakon.AppManager.rules.RuleType;
import io.github.muntashirakon.AppManager.rules.compontents.ComponentUtils;
import io.github.muntashirakon.AppManager.rules.compontents.ComponentsBlocker;
import io.github.muntashirakon.AppManager.rules.internet.InternetAccess;
import io.github.muntashirakon.AppManager.rules.struct.AppOpReferenceRule;
import io.github.muntashirakon.AppManager.rules.struct.AppOpRule;
import io.github.muntashirakon.AppManager.rules.struct.ComponentRule;
import io.github.muntashirakon.AppManager.rules.struct.PermissionReferenceRule;
import io.github.muntashirakon.AppManager.rules.struct.RuleEntry;
import io.github.muntashirakon.AppManager.safety.AppOpsUidGuard;
import io.github.muntashirakon.AppManager.scanner.NativeLibraries;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.types.PackageChangeReceiver;
import io.github.muntashirakon.AppManager.users.UserInfo;
import io.github.muntashirakon.AppManager.users.Users;
import io.github.muntashirakon.AppManager.utils.ArrayUtils;
import io.github.muntashirakon.AppManager.utils.ExUtils;
import io.github.muntashirakon.AppManager.utils.FreezeUtils;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.AppManager.utils.Utils;
import io.github.muntashirakon.io.IoUtils;

public class AppDetailsViewModel extends AndroidViewModel {
    public static final String TAG = AppDetailsViewModel.class.getSimpleName();
    private static final String OPERATION_RESET_APP_OPS = "app_ops_reset";
    private static final String OPERATION_IGNORE_DANGEROUS_APP_OPS = "app_ops_ignore_dangerous";

    private final PackageManager mPackageManager;
    private final Object mBlockerLocker = new Object();
    private final ExecutorService mExecutor = Executors.newFixedThreadPool(4);
    private final Object mInternetToggleLock = new Object();
    private final CountDownLatch mPackageInfoWatcher = new CountDownLatch(1);
    private final MutableLiveData<PackageInfo> mPackageInfoLiveData = new MutableLiveData<>();
    private final MutableLiveData<Boolean> mTagsAlteredLiveData = new MutableLiveData<>();
    private final MutableLiveData<Integer> mFreezeTypeLiveData = new MutableLiveData<>();
    private final MutableLiveData<AppDetailsComponentItem> mComponentChangedLiveData = new MutableLiveData<>();
    private final MutableLiveData<PermOpResult> mPermOpResultLiveData = new MutableLiveData<>();
    private final ThreadLocal<AppOpsUidGuard.Impact> mAppOpsUidImpact = new ThreadLocal<>();

    public static final class PermOpResult {
        /**
         * The {@link AppDetailsFragment.Property} tab that initiated the operation. Three
         * permission tabs share this LiveData; only the initiating tab may consume the result.
         */
        @AppDetailsFragment.Property
        public final int property;
        public final boolean success;
        @StringRes
        public final int failureMessageRes;
        @Nullable
        public final AppOpsUidGuard.Impact uidImpact;
        @Nullable
        public final Object changedItem;

        PermOpResult(@AppDetailsFragment.Property int property, boolean success,
                     @StringRes int failureMessageRes, @Nullable AppOpsUidGuard.Impact uidImpact,
                     @Nullable Object changedItem) {
            this.property = property;
            this.success = success;
            this.failureMessageRes = failureMessageRes;
            this.uidImpact = uidImpact;
            this.changedItem = changedItem;
        }

        static PermOpResult success(@AppDetailsFragment.Property int property) {
            return new PermOpResult(property, true, 0, null, null);
        }

        static PermOpResult successWithItem(@AppDetailsFragment.Property int property, @NonNull Object item) {
            return new PermOpResult(property, true, 0, null, item);
        }

        static PermOpResult failure(@AppDetailsFragment.Property int property, @StringRes int messageRes) {
            return failure(property, messageRes, null);
        }

        static PermOpResult failure(@AppDetailsFragment.Property int property, @StringRes int messageRes,
                                    @Nullable AppOpsUidGuard.Impact uidImpact) {
            return new PermOpResult(property, false, messageRes, uidImpact, null);
        }
    }

    @NonNull
    public LiveData<PermOpResult> getPermOpResult() {
        return mPermOpResultLiveData;
    }

    public void clearPermOpResult() {
        mPermOpResultLiveData.setValue(null);
    }

    /**
     * Hands a permission or app op result to the tab that asked, and after a change has App Info count the
     * dangerous permissions again, since a grant changes no package and nothing else reloads App Info (#103).
     */
    @AnyThread
    private void postPermOpResult(@NonNull PermOpResult result) {
        mPermOpResultLiveData.postValue(result);
        if (result.success) {
            mTagsAlteredLiveData.postValue(true);
        }
    }

    public void resetAppOpsAsync(@AppDetailsFragment.Property int property) {
        mExecutor.execute(() -> {
            boolean ok = resetAppOps();
            postPermOpResult(ok
                    ? PermOpResult.success(property)
                    : appOpsFailure(property, R.string.failed_to_reset_app_ops));
        });
    }

    public void ignoreDangerousAppOpsAsync(@AppDetailsFragment.Property int property) {
        mExecutor.execute(() -> {
            boolean ok = ignoreDangerousAppOps();
            postPermOpResult(ok
                    ? PermOpResult.success(property)
                    : appOpsFailure(property, R.string.failed_to_deny_dangerous_app_ops));
        });
    }

    public void setAppOpAsync(@AppDetailsFragment.Property int property, int op, int mode) {
        mExecutor.execute(() -> {
            boolean ok = setAppOp(op, mode);
            postPermOpResult(ok
                    ? PermOpResult.success(property)
                    : appOpsFailure(property, R.string.failed_to_enable_op));
        });
    }

    public void revokeDangerousPermissionsAsync(@AppDetailsFragment.Property int property) {
        mExecutor.execute(() -> {
            boolean ok = revokeDangerousPermissions();
            postPermOpResult(ok
                    ? PermOpResult.success(property)
                    : PermOpResult.failure(property, R.string.failed_to_deny_dangerous_perms));
        });
    }

    public void setAppOpModeAsync(@AppDetailsFragment.Property int property, @NonNull AppDetailsAppOpItem item,
                                  @AppOpsManagerCompat.Mode int mode) {
        mExecutor.execute(() -> {
            boolean ok = setAppOpMode(item, mode);
            postPermOpResult(ok
                    ? PermOpResult.successWithItem(property, item)
                    : appOpsFailure(property, R.string.failed_to_change_app_op_mode));
        });
    }

    public void setAudioVolumeAppOpsAsync(@AppDetailsFragment.Property int property, int[] ops,
                                          @AppOpsManagerCompat.Mode int mode) {
        mExecutor.execute(() -> {
            boolean ok = setAppOps(ops, mode);
            postPermOpResult(ok
                    ? PermOpResult.success(property)
                    : appOpsFailure(property, R.string.failed_to_change_app_op_mode));
        });
    }

    @NonNull
    private PermOpResult appOpsFailure(@AppDetailsFragment.Property int property,
                                       @StringRes int messageRes) {
        AppOpsUidGuard.Impact impact = mAppOpsUidImpact.get();
        mAppOpsUidImpact.remove();
        return PermOpResult.failure(property, messageRes, impact);
    }

    private void beginAppOpsMutation() {
        mAppOpsUidImpact.remove();
    }

    private void recordAppOpsUidImpact(@Nullable Throwable throwable) {
        AppOpsUidGuard.Impact impact = AppOpsUidGuard.findImpact(throwable);
        if (impact != null) {
            mAppOpsUidImpact.set(impact);
        }
    }

    public void togglePermissionAsync(@AppDetailsFragment.Property int property,
                                      @NonNull AppDetailsPermissionItem item) {
        mExecutor.execute(() -> {
            try {
                if (togglePermission(item)) {
                    postPermOpResult(PermOpResult.successWithItem(property, item));
                } else {
                    postPermOpResult(PermOpResult.failure(property, item.isGranted()
                            ? R.string.failed_to_revoke_permission
                            : R.string.failed_to_grant_permission));
                }
            } catch (Exception e) {
                Log.e(TAG, "Could not change permission %s.", e, item.name);
                postPermOpResult(PermOpResult.failure(property, item.isGranted()
                        ? R.string.failed_to_revoke_permission
                        : R.string.failed_to_grant_permission));
            }
        });
    }

    /**
     * Flips the app's saved internet rule and reports where it stands on the row.
     */
    @AnyThread
    public void toggleInternetAccessAsync(@AppDetailsFragment.Property int property,
                                          @NonNull AppDetailsPermissionItem item) {
        String packageName = mPackageName;
        if (item.internetAccess == null || packageName == null) return;
        int userId = mUserId;
        mExecutor.execute(() -> {
            try {
                // One flip at a time, each from where the last one left it, so a double tap flips twice
                synchronized (mInternetToggleLock) {
                    InternetAccess.Status current = item.internetAccess;
                    // A tap queued behind another one may find the switch can't be used anymore
                    if (current.canChange()) {
                        item.internetAccess = InternetAccess.setBlocked(packageName, userId, !current.blocked);
                    }
                }
                postPermOpResult(PermOpResult.successWithItem(property, item));
            } catch (Exception e) {
                Log.e(TAG, "Could not change internet access of %s.", e, packageName);
                postPermOpResult(PermOpResult.failure(property, R.string.internet_access_change_failed));
            }
        });
    }

    @Nullable
    private PackageInfo mPackageInfo;
    @Nullable
    private PackageInfo mInstalledPackageInfo;
    @Nullable
    private String mPackageName;
    @GuardedBy("blockerLocker")
    private ComponentsBlocker mBlocker;
    @Nullable
    private PackageIntentReceiver mReceiver;
    @Nullable
    private String mApkPath;
    @Nullable
    private ApkSource mApkSource;
    @Nullable
    private ApkFile mApkFile;
    private int mUserId;
    private boolean mDataOnlyPackage = false;
    @AppDetailsFragment.SortOrder
    private int mSortOrderComponents = Prefs.AppDetailsPage.getComponentsSortOrder();
    @AppDetailsFragment.SortOrder
    private int mSortOrderAppOps = Prefs.AppDetailsPage.getAppOpsSortOrder();
    @AppDetailsFragment.SortOrder
    private int mSortOrderPermissions = Prefs.AppDetailsPage.getPermissionsSortOrder();
    @AppDetailsFragment.SortOrder
    private int mSortOrderOverlays = Prefs.AppDetailsPage.getOverlaysSortOrder();
    private String mSearchQuery;
    @AdvancedSearchView.SearchType
    private int mSearchType;
    private boolean mWaitForBlocker;
    private boolean mExternalApk = false;
    /**
     * Whether Uses Permissions lists only dangerous (runtime) permissions. Set by the App Info permissions row and
     * the tab's own menu; it lasts as long as the screen.
     */
    private volatile boolean mDangerousPermissionsOnly = false;
    @ComponentRunFilter.Mode
    private volatile int mComponentRunFilter = ComponentRunFilter.ALL;
    /** Per component tab, whether root, Shizuku or ADB answered when its rows were last filtered. */
    private final Map<Integer, Boolean> mComponentsPrivileged = new ConcurrentHashMap<>();
    /** The component tabs whose rows the run filter hid, every one of them, when they were last filtered. */
    private final Set<Integer> mRunFilterHidAll = ConcurrentHashMap.newKeySet();

    public AppDetailsViewModel(@NonNull Application application) {
        super(application);
        mPackageManager = application.getPackageManager();
        mReceiver = new PackageIntentReceiver(this);
        mWaitForBlocker = true;
    }

    @GuardedBy("blockerLocker")
    @Override
    public void onCleared() {
        Log.d(TAG, "On Clear called for %s", mPackageName);
        super.onCleared();
        synchronized (mBlockerLocker) {
            if (mBlocker != null) {
                // To prevent commit if a mutable instance was created in the middle,
                // set the instance read only again
                mBlocker.setReadOnly();
                mBlocker.close();
            }
        }
        if (mReceiver != null) {
            mReceiver.close();
        }
        mReceiver = null;
        IoUtils.closeQuietly(mApkFile);
        if (mApkSource instanceof CachedApkSource) {
            ((CachedApkSource) mApkSource).cleanup();
        }
        mExecutor.shutdownNow();
    }

    public LiveData<Integer> getFreezeTypeLiveData() {
        return mFreezeTypeLiveData;
    }

    public void loadFreezeType() {
        mExecutor.submit(() -> {
            Integer freezeType = FreezeUtils.loadFreezeMethod(mPackageName);
            mFreezeTypeLiveData.postValue(freezeType);
        });
    }

    public MutableLiveData<Boolean> getTagsAlteredLiveData() {
        return mTagsAlteredLiveData;
    }

    @UiThread
    @NonNull
    public LiveData<PackageInfo> setPackage(@NonNull ApkSource apkSource) {
        mApkSource = apkSource;
        mExternalApk = true;
        mDataOnlyPackage = false;
        mExecutor.submit(() -> {
            try {
                Log.d(TAG, "Package Uri is being set");
                mApkFile = mApkSource.resolve();
                setPackageName(mApkFile.getPackageName());
                File cachedApkFile = mApkFile.getBaseEntry().getFile(false);
                if (!cachedApkFile.canRead()) throw new Exception("Cannot read " + cachedApkFile);
                mApkPath = cachedApkFile.getAbsolutePath();
                setPackageInfo(false);
                mPackageInfoLiveData.postValue(getPackageInfo());
            } catch (Throwable e) { // ApkFileException extends Throwable, not Exception
                Log.e(TAG, "Could not fetch package info.", e);
                mPackageInfoLiveData.postValue(null);
            } finally {
                mPackageInfoWatcher.countDown();
            }
        });
        return mPackageInfoLiveData;
    }

    @UiThread
    @NonNull
    public LiveData<PackageInfo> setPackage(@NonNull String packageName) {
        mExternalApk = false;
        mDataOnlyPackage = false;
        mExecutor.submit(() -> {
            try {
                Log.d(TAG, "Package name is being set");
                setPackageName(packageName);
                setPackageInfo(false);
                PackageInfo pi = getPackageInfo();
                if (pi == null) throw new ApkFile.ApkFileException("Package not installed.");
                if (!mDataOnlyPackage) {
                    mApkSource = ApkSource.getApkSource(pi.applicationInfo);
                    mApkFile = mApkSource.resolve();
                }
                mPackageInfoLiveData.postValue(pi);
            } catch (Throwable e) { // ApkFileException extends Throwable, not Exception
                Log.e(TAG, "Could not fetch package info.", e);
                mPackageInfoLiveData.postValue(null);
            } finally {
                mPackageInfoWatcher.countDown();
            }
        });
        return mPackageInfoLiveData;
    }

    @AnyThread
    public void setUserId(@UserIdInt int userId) {
        mUserId = userId;
    }

    @AnyThread
    public int getUserId() {
        return mUserId;
    }

    @AnyThread
    @GuardedBy("blockerLocker")
    private void setPackageName(String packageName) {
        if (mPackageName != null) return;
        Log.d(TAG, "Package name is being set for %s", packageName);
        mPackageName = packageName;
        if (mExternalApk) return;
        mExecutor.submit(() -> {
            synchronized (mBlockerLocker) {
                try {
                    mWaitForBlocker = true;
                    if (mBlocker != null) {
                        // To prevent commit if a mutable instance was created in the middle,
                        // set the instance read only again
                        mBlocker.setReadOnly();
                        mBlocker.close();
                    }
                    mBlocker = ComponentsBlocker.getInstance(packageName, mUserId);
                } finally {
                    mWaitForBlocker = false;
                    mBlockerLocker.notifyAll();
                }
            }
        });
    }

    @AnyThread
    public String getPackageName() {
        return mPackageName;
    }

    @Nullable
    public ApkFile getApkFile() {
        return mApkFile;
    }

    @AnyThread
    @Nullable
    public ApkSource getApkSource() {
        return mApkSource;
    }

    public boolean isTestOnlyApp() {
        return mPackageInfo != null && ApplicationInfoCompat.isTestOnly(mPackageInfo.applicationInfo);
    }

    @AnyThread
    @SuppressLint("SwitchIntDef")
    public void setSortOrder(@AppDetailsFragment.SortOrder int sortOrder, @AppDetailsFragment.Property int property) {
        switch (property) {
            case AppDetailsFragment.ACTIVITIES:
            case AppDetailsFragment.SERVICES:
            case AppDetailsFragment.RECEIVERS:
            case AppDetailsFragment.PROVIDERS:
                mSortOrderComponents = sortOrder;
                Prefs.AppDetailsPage.setComponentsSortOrder(sortOrder);
                break;
            case AppDetailsFragment.APP_OPS:
                mSortOrderAppOps = sortOrder;
                Prefs.AppDetailsPage.setAppOpsSortOrder(sortOrder);
                break;
            case AppDetailsFragment.USES_PERMISSIONS:
                mSortOrderPermissions = sortOrder;
                Prefs.AppDetailsPage.setPermissionsSortOrder(sortOrder);
                break;
            case AppDetailsFragment.OVERLAYS:
                mSortOrderOverlays = sortOrder;
                Prefs.AppDetailsPage.setOverlaysSortOrder(sortOrder);
        }
        mExecutor.submit(() -> filterAndSortItemsInternal(property));
    }

    @AnyThread
    @SuppressLint("SwitchIntDef")
    @AppDetailsFragment.SortOrder
    public int getSortOrder(@AppDetailsFragment.Property int property) {
        switch (property) {
            case AppDetailsFragment.ACTIVITIES:
            case AppDetailsFragment.SERVICES:
            case AppDetailsFragment.RECEIVERS:
            case AppDetailsFragment.PROVIDERS:
                return mSortOrderComponents;
            case AppDetailsFragment.APP_OPS:
                return mSortOrderAppOps;
            case AppDetailsFragment.USES_PERMISSIONS:
                return mSortOrderPermissions;
            case AppDetailsFragment.OVERLAYS:
                return mSortOrderOverlays;
        }
        return AppDetailsFragment.SORT_BY_NAME;
    }

    @AnyThread
    public void setSearchQuery(String searchQuery, int searchType, @AppDetailsFragment.Property int property) {
        mSearchQuery = searchType == AdvancedSearchView.SEARCH_TYPE_REGEX ? searchQuery
                : searchQuery.toLowerCase(Locale.ROOT);
        mSearchType = searchType;
        mExecutor.submit(() -> filterAndSortItemsInternal(property));
    }

    @AnyThread
    public String getSearchQuery() {
        return mSearchQuery;
    }

    public void filterAndSortItems(@AppDetailsFragment.Property int property) {
        mExecutor.submit(() -> filterAndSortItemsInternal(property));
    }

    @SuppressLint({"SwitchIntDef", "NewApi", "WrongThreadInterprocedural"})
    @WorkerThread
    private void filterAndSortItemsInternal(@AppDetailsFragment.Property int property) {
        switch (property) {
            case AppDetailsFragment.ACTIVITIES:
                synchronized (mActivityItems) {
                    List<AppDetailsItem<ComponentInfo>> activities = filterAndSortComponents(mActivityItems);
                    mActivities.postValue(activities == null ? null : runFilter(property, ComponentListFilter.launchableOnly(
                            activities, !mExternalApk && Prefs.AppDetailsPage.showLaunchableActivitiesOnly())));
                }
                break;
            case AppDetailsFragment.PROVIDERS:
                synchronized (mProviderItems) {
                    mProviders.postValue(runFilter(property, filterAndSortComponents(mProviderItems)));
                }
                break;
            case AppDetailsFragment.RECEIVERS:
                synchronized (mReceiverItems) {
                    mReceivers.postValue(runFilter(property, filterAndSortComponents(mReceiverItems)));
                }
                break;
            case AppDetailsFragment.SERVICES:
                synchronized (mServiceItems) {
                    mServices.postValue(runFilter(property, filterAndSortComponents(mServiceItems)));
                }
                break;
            case AppDetailsFragment.APP_OPS: {
                List<AppDetailsAppOpItem> appDetailsItems;
                synchronized (mAppOpItems) {
                    if (!TextUtils.isEmpty(mSearchQuery)) {
                        appDetailsItems = AdvancedSearchView.matches(mSearchQuery, mAppOpItems,
                                (ChoicesGenerator<AppDetailsAppOpItem>) item ->
                                        AppDetailsSearchChoices.forAppOp(item, mSearchType),
                                mSearchType);
                    } else appDetailsItems = new ArrayList<>(mAppOpItems);
                }
                Collections.sort(appDetailsItems, (o1, o2) -> {
                    switch (mSortOrderAppOps) {
                        case AppDetailsFragment.SORT_BY_NAME:
                            return o1.name.compareToIgnoreCase(o2.name);
                        case AppDetailsFragment.SORT_BY_APP_OP_VALUES:
                            Integer o1Op = o1.getOp();
                            Integer o2Op = o2.getOp();
                            return o1Op.compareTo(o2Op);
                        case AppDetailsFragment.SORT_BY_DENIED_APP_OPS:
                            // A slight hack to sort it this way: ignore > foreground > deny > default[ > ask] > allow
                            Integer o1Mode = o1.getMode();
                            Integer o2Mode = o2.getMode();
                            return -o1Mode.compareTo(o2Mode);
                    }
                    return 0;
                });
                mAppOps.postValue(appDetailsItems);
                break;
            }
            case AppDetailsFragment.USES_PERMISSIONS: {
                List<AppDetailsPermissionItem> appDetailsItems;
                synchronized (mUsesPermissionItems) {
                    if (!TextUtils.isEmpty(mSearchQuery)) {
                        appDetailsItems = AdvancedSearchView.matches(mSearchQuery, mUsesPermissionItems,
                                (ChoicesGenerator<AppDetailsPermissionItem>) item ->
                                        AppDetailsSearchChoices.forUsesPermission(item, mSearchType), mSearchType);
                    } else appDetailsItems = new ArrayList<>(mUsesPermissionItems);
                }
                appDetailsItems = keepDangerousOnly(appDetailsItems, mDangerousPermissionsOnly);
                Collections.sort(appDetailsItems, (o1, o2) -> {
                    switch (mSortOrderPermissions) {
                        case AppDetailsFragment.SORT_BY_NAME:
                            return o1.name.compareToIgnoreCase(o2.name);
                        case AppDetailsFragment.SORT_BY_DANGEROUS_PERMS:
                            return -Boolean.compare(o1.isDangerous, o2.isDangerous);
                        case AppDetailsFragment.SORT_BY_DENIED_PERMS:
                            return Boolean.compare(o1.permission.isGranted(), o2.permission.isGranted());
                    }
                    return 0;
                });
                mUsesPermissions.postValue(new ArrayList<>(appDetailsItems));
                break;
            }
            case AppDetailsFragment.PERMISSIONS:
                synchronized (mPermissionItems) {
                    mPermissions.postValue(filterAndSortPermissions(mPermissionItems));
                }
                break;
            case AppDetailsFragment.OVERLAYS:
                mOverlayList.refilter();
                break;
            case AppDetailsFragment.APP_INFO:
            case AppDetailsFragment.CONFIGURATIONS:
            case AppDetailsFragment.FEATURES:
            case AppDetailsFragment.SHARED_LIBRARIES:
            case AppDetailsFragment.SIGNATURES:
                // do nothing
                break;
        }
    }

    @AnyThread
    public boolean isDangerousPermissionsOnly() {
        return mDangerousPermissionsOnly;
    }

    /**
     * Lists only dangerous permissions in Uses Permissions, or all of them again, and refilters the tab.
     */
    @AnyThread
    public void setDangerousPermissionsOnly(boolean dangerousOnly) {
        mDangerousPermissionsOnly = dangerousOnly;
        filterAndSortItems(AppDetailsFragment.USES_PERMISSIONS);
    }

    @AnyThread
    @ComponentRunFilter.Mode
    public int getComponentRunFilter() {
        return mComponentRunFilter;
    }

    /**
     * Filters the four component tabs by what the current mode can do with a row, and refilters them all, so a tab
     * opened next shows the same filter its menu has checked.
     */
    @AnyThread
    public void setComponentRunFilter(@ComponentRunFilter.Mode int mode) {
        mComponentRunFilter = mode;
        mExecutor.submit(() -> {
            // A tab that hasn't loaded yet gets the filter when it does
            if (mActivities.getValue() != null) filterAndSortItemsInternal(AppDetailsFragment.ACTIVITIES);
            if (mServices.getValue() != null) filterAndSortItemsInternal(AppDetailsFragment.SERVICES);
            if (mReceivers.getValue() != null) filterAndSortItemsInternal(AppDetailsFragment.RECEIVERS);
            if (mProviders.getValue() != null) filterAndSortItemsInternal(AppDetailsFragment.PROVIDERS);
        });
    }

    /**
     * The permission rows Uses Permissions shows: all of them, or with {@code dangerousOnly} just the dangerous
     * (runtime) ones. The given list is left alone.
     */
    @VisibleForTesting
    @NonNull
    static List<AppDetailsPermissionItem> keepDangerousOnly(@NonNull List<AppDetailsPermissionItem> items,
                                                           boolean dangerousOnly) {
        if (!dangerousOnly) {
            return new ArrayList<>(items);
        }
        List<AppDetailsPermissionItem> dangerous = new ArrayList<>();
        for (AppDetailsPermissionItem item : items) {
            if (item.isDangerous) {
                dangerous.add(item);
            }
        }
        return dangerous;
    }

    /**
     * The rows the component tabs' run filter keeps, as a new list. Whether root, Shizuku or ADB answered is kept for
     * the tab, so its buttons are drawn with the answer its rows were filtered with.
     */
    @WorkerThread
    @Nullable
    private List<AppDetailsItem<ComponentInfo>> runFilter(@AppDetailsFragment.Property int property,
                                                          @Nullable List<AppDetailsItem<ComponentInfo>> items) {
        if (items == null) {
            return null;
        }
        boolean privileged = ComponentRunFilter.privilegedNow();
        mComponentsPrivileged.put(property, privileged);
        List<AppDetailsItem<ComponentInfo>> kept = ComponentRunFilter.apply(items, mComponentRunFilter, privileged);
        if (!items.isEmpty() && kept.isEmpty()) {
            mRunFilterHidAll.add(property);
        } else {
            mRunFilterHidAll.remove(property);
        }
        return kept;
    }

    /**
     * Whether the tab has rows that the run filter hides, every one of them, so its empty state can say so instead of
     * claiming the app declares none.
     */
    @AnyThread
    public boolean isRunFilterHidingAll(@AppDetailsFragment.Property int property) {
        return mRunFilterHidAll.contains(property);
    }

    /**
     * Whether root, Shizuku or ADB answered when the tab's rows were last filtered. Its Start, Send, Query and Launch
     * buttons go by this, so a row the filter calls privileged-only never has one that's on (#92).
     */
    @AnyThread
    public boolean isComponentsPrivileged(@AppDetailsFragment.Property int property) {
        Boolean privileged = mComponentsPrivileged.get(property);
        return privileged != null && privileged;
    }

    @SuppressLint("WrongThreadInterprocedural") // AdvancedSearchView's matcher is pure and does not touch the widget.
    @WorkerThread
    @Nullable
    @VisibleForTesting
    List<AppDetailsItem<ComponentInfo>> filterAndSortComponents(
            @Nullable List<AppDetailsItem<ComponentInfo>> appDetailsItems) {
        if (appDetailsItems == null) return null;
        if (TextUtils.isEmpty(mSearchQuery)) {
            // A copy: the tab's adapter diffs the posted list on the main thread while a reload refills this one
            List<AppDetailsItem<ComponentInfo>> copy = new ArrayList<>(appDetailsItems);
            sortComponents(copy);
            return copy;
        }
        List<AppDetailsItem<ComponentInfo>> appDetailsItemsInt = AdvancedSearchView.matches(mSearchQuery, appDetailsItems,
                (ChoicesGenerator<AppDetailsItem<ComponentInfo>>) item ->
                        AppDetailsSearchChoices.forComponent(item, mSearchType), mSearchType);
        sortComponents(appDetailsItemsInt);
        return appDetailsItemsInt;
    }

    @SuppressLint("WrongThreadInterprocedural") // AdvancedSearchView's matcher is pure and does not touch the widget.
    @WorkerThread
    @Nullable
    @VisibleForTesting
    List<AppDetailsItem<PermissionInfo>> filterAndSortPermissions(
            @Nullable List<AppDetailsItem<PermissionInfo>> appDetailsItems) {
        if (appDetailsItems == null) return null;
        if (TextUtils.isEmpty(mSearchQuery)) {
            // A copy, for the same reason as filterAndSortComponents
            List<AppDetailsItem<PermissionInfo>> copy = new ArrayList<>(appDetailsItems);
            Collections.sort(copy, (o1, o2) -> o1.name.compareToIgnoreCase(o2.name));
            return copy;
        }
        List<AppDetailsItem<PermissionInfo>> appDetailsItemsInt = AdvancedSearchView.matches(mSearchQuery,
                appDetailsItems, (ChoicesGenerator<AppDetailsItem<PermissionInfo>>) item ->
                        AppDetailsSearchChoices.forDefinedPermission(item, permissionLabel(item.item), mSearchType),
                mSearchType);
        Collections.sort(appDetailsItemsInt, (o1, o2) -> o1.name.compareToIgnoreCase(o2.name));
        return appDetailsItemsInt;
    }

    /**
     * The label a declared permission's row shows, or {@code null} when it has none of its own.
     */
    @WorkerThread
    @Nullable
    private CharSequence permissionLabel(@NonNull PermissionInfo info) {
        try {
            CharSequence label = info.loadLabel(mPackageManager);
            return label.toString().equals(info.name) ? null : label;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Return lowercase string if regex isn't enabled (among the search types, only regex is case-sensitive).
     */
    private String lowercaseIfNotRegex(String s, @AdvancedSearchView.SearchType int filterType) {
        return filterType == AdvancedSearchView.SEARCH_TYPE_REGEX ? s : s.toLowerCase(Locale.ROOT);
    }

    @WorkerThread
    private void recordSingleAppAction(@NonNull String action,
                                       @NonNull String operationLabel,
                                       @NonNull String targetLabel,
                                       @Nullable String detail,
                                       boolean success,
                                       @OperationJournalMetadata.Risk int risk,
                                       boolean reversible,
                                       @Nullable Throwable failure,
                                       @Nullable String executionId) {
        if (mPackageName == null) {
            return;
        }
        try {
            SingleAppActionHistoryItem item = new SingleAppActionHistoryItem(
                    action, operationLabel, mPackageName, mUserId, targetLabel, detail);
            OperationJournalMetadata metadata = OperationJournalMetadata.forSingleAppAction(getApplication(), item,
                    success, risk, reversible, failure);
            OpHistoryManager.addHistoryItem(OpHistoryManager.HISTORY_TYPE_SINGLE_APP_ACTION, item, success,
                    executionId != null ? metadata.withExecutionId(executionId) : metadata);
        } catch (Exception e) {
            Log.e(TAG, "Could not record single-app operation history.", e);
        }
    }

    @WorkerThread
    private void recordPermissionHistory(@NonNull AppDetailsPermissionItem permissionItem,
                                         boolean grant,
                                         boolean success,
                                         @Nullable Throwable failure,
                                         @NonNull MutationRecorder recorder) {
        recordSingleAppAction(grant
                        ? SingleAppActionHistoryItem.ACTION_PERMISSION_GRANT
                        : SingleAppActionHistoryItem.ACTION_PERMISSION_REVOKE,
                getApplication().getString(grant
                        ? R.string.op_history_single_action_grant_permission
                        : R.string.op_history_single_action_revoke_permission),
                permissionItem.name,
                null,
                success,
                OperationJournalMetadata.RISK_MEDIUM,
                false,
                failure,
                recorder.getExecutionId());
    }

    @WorkerThread
    private void recordAppOpHistory(int op,
                                    int mode,
                                    boolean success,
                                    @Nullable Throwable failure,
                                    @NonNull MutationRecorder recorder) {
        String opName = AppOpsManagerCompat.opToName(op);
        recordSingleAppAction(SingleAppActionHistoryItem.ACTION_APP_OP_SET,
                getApplication().getString(R.string.op_history_single_action_set_app_op),
                opName,
                AppOpsManagerCompat.modeToName(mode),
                success,
                OperationJournalMetadata.RISK_MEDIUM,
                false,
                failure,
                recorder.getExecutionId());
    }

    @NonNull
    private static MutationRecorder newMutationRecorder(@NonNull String action) {
        return MutationRecorder.forSystem(MutationRecorder.newExecutionId(),
                MutationRecorder.singleOperation(action));
    }

    /** Images of a permission write: the permission, and its app op when the write moves that too. */
    @WorkerThread
    @NonNull
    private List<MutationRecorder.Pending> beginPermissionImages(@NonNull MutationRecorder recorder,
                                                                 @NonNull Permission permission,
                                                                 boolean grant) {
        List<MutationRecorder.Pending> images = new ArrayList<>(2);
        images.add(recorder.begin(mPackageName, mUserId, MutationState.KIND_PERMISSION, permission.getName(),
                grant ? MutationState.GRANTED : MutationState.DENIED));
        if (permission.affectsAppOp()) {
            images.add(recorder.begin(mPackageName, mUserId, MutationState.KIND_APP_OP,
                    String.valueOf(permission.getAppOp()),
                    String.valueOf(grant ? AppOpsManager.MODE_ALLOWED : AppOpsManager.MODE_IGNORED)));
        }
        return images;
    }

    /** Images of an app op write: the op, and its linked permission when the write moves that too. */
    @WorkerThread
    @NonNull
    private List<MutationRecorder.Pending> beginAppOpImages(@NonNull MutationRecorder recorder,
                                                            @NonNull AppDetailsAppOpItem appOpItem,
                                                            int mode) {
        List<MutationRecorder.Pending> images = new ArrayList<>(2);
        images.add(recorder.begin(mPackageName, mUserId, MutationState.KIND_APP_OP,
                String.valueOf(appOpItem.getOp()), String.valueOf(mode)));
        if (appOpItem.hasModifiablePermission && appOpItem.permission != null) {
            images.add(recorder.begin(mPackageName, mUserId, MutationState.KIND_PERMISSION,
                    appOpItem.permission.getName(), AppDetailsAppOpItem.grantsLinkedPermission(mode)
                            ? MutationState.GRANTED : MutationState.DENIED));
        }
        return images;
    }

    /** Reads the mode the service has stored for one op of the package being reset. */
    @VisibleForTesting
    interface ModeReader {
        int read(int op) throws RemoteException;
    }

    /**
     * The ops a package has set away from their defaults, each once. Before Android 8 the package's entries leave
     * out UID modes, which Android 6 and later write, and the entries can fail to load. Either way every op is read
     * one at a time instead, so the reset doesn't drop an op that rollback would need to set again. An op that can't
     * be read, such as a vendor op this build doesn't know, goes without an image rather than stopping the reset.
     * When the entries didn't load and no op can be read either, nothing could be put back, so the reset stops.
     *
     * @throws RemoteException when the entries didn't load and no single op could be read
     */
    @VisibleForTesting
    @NonNull
    static int[] setOps(@Nullable List<AppOpsManagerCompat.OpEntry> entries, int sdkInt,
                        @NonNull ModeReader modes) throws RemoteException {
        List<Integer> ops = new ArrayList<>();
        if (entries != null) {
            for (AppOpsManagerCompat.OpEntry entry : entries) {
                int op = entry.getOp();
                if (entry.getMode() != AppOpsManagerCompat.opToDefaultMode(op) && !ops.contains(op)) {
                    ops.add(op);
                }
            }
        }
        if (entries == null || sdkInt < Build.VERSION_CODES.O) {
            int read = 0;
            Exception lastFailure = null;
            for (int op : AppOpsManagerCompat.getAllOps()) {
                if (ops.contains(op)) {
                    continue;
                }
                int mode;
                try {
                    mode = modes.read(op);
                } catch (RemoteException | SecurityException | IllegalArgumentException e) {
                    Log.w(TAG, "Could not read app op %d before the reset, so it has no image", e, op);
                    lastFailure = e;
                    continue;
                }
                ++read;
                if (mode != AppOpsManagerCompat.opToDefaultMode(op)) {
                    ops.add(op);
                }
            }
            if (entries == null && read == 0 && lastFailure != null) {
                RemoteException stop = new RemoteException("No app op could be read, so a reset couldn't be undone");
                stop.initCause(lastFailure);
                throw stop;
            }
        }
        return ArrayUtils.convertToIntArray(ops);
    }

    /** Resets every app op with an image of each op that was set, so per-app rollback can set them again. */
    @VisibleForTesting
    @WorkerThread
    static void resetAppOpsWithImages(@NonNull MutationRecorder recorder, @NonNull String packageName, int userId,
                                      @NonNull int[] setOps, @NonNull MutationRecorder.Write<RemoteException> reset)
            throws RemoteException {
        List<MutationRecorder.Pending> images = new ArrayList<>(setOps.length);
        for (int op : setOps) {
            images.add(recorder.begin(packageName, userId, MutationState.KIND_APP_OP, String.valueOf(op),
                    String.valueOf(AppOpsManagerCompat.opToDefaultMode(op))));
        }
        MutationRecorder.around(images, reset);
    }

    @WorkerThread
    private void recordComponentRuleHistory(@NonNull String componentName,
                                            @NonNull RuleType type,
                                            @NonNull String componentStatus,
                                            boolean success,
                                            @Nullable Throwable failure) {
        recordSingleAppAction(SingleAppActionHistoryItem.ACTION_COMPONENT_RULE,
                getApplication().getString(R.string.op_history_single_action_component_rule),
                componentName,
                type.name() + ":" + componentStatus,
                success,
                OperationJournalMetadata.RISK_MEDIUM,
                true,
                failure,
                null);
    }

    @WorkerThread
    @GuardedBy("blockerLocker")
    private boolean applyComponentRules(boolean apply) {
        boolean applied = mBlocker.applyRules(apply);
        if (!applied) {
            // ComponentsBlocker has logged each component Android refused. Nothing is rolled back: the rules stay
            // saved, so the banner offers to apply them again.
            Log.w(TAG, "Android refused part of %s the rules of %s; they stay saved.", apply ? "applying" : "removing",
                    mPackageName);
            ThreadUtils.postOnMainThread(() -> UIUtils.displayLongToast(R.string.rules_apply_failed));
        }
        return applied;
    }

    public static final int RULE_APPLIED = 0;
    public static final int RULE_NOT_APPLIED = 1;
    public static final int RULE_NO_RULE = 2;

    @NonNull
    private final MutableLiveData<Integer> mRuleApplicationStatus = new MutableLiveData<>();

    @UiThread
    public LiveData<Integer> getRuleApplicationStatus() {
        if (mRuleApplicationStatus.getValue() == null) {
            mExecutor.submit(this::setRuleApplicationStatus);
        }
        return mRuleApplicationStatus;
    }

    @WorkerThread
    @GuardedBy("blockerLocker")
    public void setRuleApplicationStatus() {
        if (mPackageName == null || mExternalApk) {
            mRuleApplicationStatus.postValue(RULE_NO_RULE);
            return;
        }
        synchronized (mBlockerLocker) {
            waitForBlockerOrExit();
            final AtomicInteger newRuleApplicationStatus = new AtomicInteger();
            newRuleApplicationStatus.set(mBlocker.isRulesApplied() ? RULE_APPLIED : RULE_NOT_APPLIED);
            if (mBlocker.componentCount() == 0) newRuleApplicationStatus.set(RULE_NO_RULE);
            mRuleApplicationStatus.postValue(newRuleApplicationStatus.get());
        }
    }

    @AnyThread
    @GuardedBy("blockerLocker")
    public void updateRulesForComponent(@NonNull AppDetailsComponentItem componentItem, @NonNull RuleType type,
                                        @ComponentRule.ComponentStatus String componentStatus) {
        if (mExternalApk) return;
        mExecutor.submit(() -> {
            Optional.ofNullable(mReceiver).ifPresent(PackageIntentReceiver::pauseWatcher);
            String componentName = componentItem.name;
            synchronized (mBlockerLocker) {
                try {
                    waitForBlockerOrExit();
                    mBlocker.setMutable();
                    if (mBlocker.hasComponentName(componentName)) {
                        // Simply delete it
                        mBlocker.deleteComponent(componentName);
                    }
                    // Add to the list
                    mBlocker.addComponent(componentName, type, componentStatus);
                    // Direct edits should take effect immediately. The saved rule
                    // list and the actual component state should not drift apart.
                    boolean applied = applyComponentRules(true);
                    // Set new status
                    setRuleApplicationStatus();
                    // Commit changes
                    mBlocker.commit();
                    recordComponentRuleHistory(componentName, type, componentStatus, applied, null);
                    mBlocker.setReadOnly();
                } finally {
                    // Always resume the watcher and wake waiters, even if applyRules/commit
                    // throws (e.g. privilege loss mid-session) — otherwise the watcher stays
                    // paused and App Details stops reacting to package changes.
                    Optional.ofNullable(mReceiver).ifPresent(PackageIntentReceiver::resumeWatcher);
                    mBlockerLocker.notifyAll();
                    // The row shows the state Android has now, whether or not the write went through. The watcher
                    // is paused while the rule is written, so nothing else reloads the tab, and a row still holding
                    // its old state blocked again on the next tap.
                    Integer property = propertyOf(type);
                    if (property != null) load(property);
                }
            }
        });
    }

    /**
     * The component tab that lists components of the given rule type.
     */
    @Nullable
    @AppDetailsFragment.Property
    static Integer propertyOf(@NonNull RuleType type) {
        switch (type) {
            case ACTIVITY:
                return AppDetailsFragment.ACTIVITIES;
            case SERVICE:
                return AppDetailsFragment.SERVICES;
            case RECEIVER:
                return AppDetailsFragment.RECEIVERS;
            case PROVIDER:
                return AppDetailsFragment.PROVIDERS;
            default:
                return null;
        }
    }

    @AnyThread
    @GuardedBy("blockerLocker")
    public void updateRulesForComponents(@NonNull List<AppDetailsComponentItem> componentItems,
                                         @NonNull RuleType type,
                                         @ComponentRule.ComponentStatus String componentStatus,
                                         @AppDetailsFragment.Property int propertyToReload,
                                         @Nullable Consumer<Boolean> onResult) {
        if (mExternalApk || componentItems.isEmpty()) return;
        mExecutor.submit(() -> {
            Optional.ofNullable(mReceiver).ifPresent(PackageIntentReceiver::pauseWatcher);
            boolean applied = false;
            synchronized (mBlockerLocker) {
                try {
                    waitForBlockerOrExit();
                    mBlocker.setMutable();
                    for (AppDetailsComponentItem componentItem : componentItems) {
                        String componentName = componentItem.name;
                        if (mBlocker.hasComponentName(componentName)) {
                            mBlocker.deleteComponent(componentName);
                        }
                        mBlocker.addComponent(componentName, type, componentStatus);
                    }
                    applied = applyComponentRules(true);
                    setRuleApplicationStatus();
                    mBlocker.commit();
                    for (AppDetailsComponentItem componentItem : componentItems) {
                        recordComponentRuleHistory(componentItem.name, type, componentStatus, applied, null);
                    }
                    mBlocker.setReadOnly();
                } finally {
                    Optional.ofNullable(mReceiver).ifPresent(PackageIntentReceiver::resumeWatcher);
                    mBlockerLocker.notifyAll();
                }
            }
            load(propertyToReload);
            if (onResult != null) {
                // Only after the work: a "blocked" snackbar shown up front claimed success for rules Android refused
                boolean result = applied;
                ThreadUtils.postOnMainThread(() -> onResult.accept(result));
            }
        });
    }

    @Nullable
    public ComponentRule getComponentRule(String componentName) {
        synchronized (mBlockerLocker) {
            if (mBlocker != null) {
                return mBlocker.getComponent(componentName);
            }
            return null;
        }
    }

    /**
     * Saves blocking rules for the given components and applies them when asked to, when instant blocking is on or
     * when the saved rules are already in effect.
     *
     * @return {@code false} when the rules had to be applied and Android refused one of them
     */
    @WorkerThread
    @GuardedBy("blockerLocker")
    public boolean addRules(List<? extends RuleEntry> entries, boolean forceApply) {
        if (mExternalApk) return false;
        synchronized (mBlockerLocker) {
            waitForBlockerOrExit();
            mBlocker.setMutable();
            for (RuleEntry entry : entries) {
                String componentName = entry.name;
                if (mBlocker.hasComponentName(componentName)) {
                    // Remove from the list
                    mBlocker.removeComponent(componentName);
                }
                // Add to the list (again)
                mBlocker.addComponent(componentName, entry.type);
            }
            // Apply rules if global blocking enable or already applied
            boolean shouldApply = forceApply || Prefs.Blocking.globalBlockingEnabled()
                    || (mRuleApplicationStatus.getValue() != null && RULE_APPLIED == mRuleApplicationStatus.getValue());
            boolean success = !shouldApply || mBlocker.applyRules(true);
            // Set new status
            setRuleApplicationStatus();
            // Commit changes
            mBlocker.commit();
            for (RuleEntry entry : entries) {
                recordComponentRuleHistory(entry.name, entry.type, ComponentRule.COMPONENT_TO_BE_BLOCKED_IFW_DISABLE,
                        success, null);
            }
            mBlocker.setReadOnly();
            // Update UI
            reloadComponents();
            return success;
        }
    }

    /**
     * Removes the blocking rules of the given components, restoring each one's default state when the rules have to
     * be applied (see {@link #addRules(List, boolean)}).
     *
     * @return {@code false} when the change had to be applied and Android refused part of it
     */
    @WorkerThread
    @GuardedBy("blockerLocker")
    public boolean removeRules(List<? extends RuleEntry> entries, boolean forceApply) {
        if (mExternalApk) return false;
        synchronized (mBlockerLocker) {
            waitForBlockerOrExit();
            mBlocker.setMutable();
            for (RuleEntry entry : entries) {
                String componentName = entry.name;
                if (mBlocker.hasComponentName(componentName)) {
                    // Remove from the list
                    mBlocker.removeComponent(componentName);
                }
            }
            // Apply rules if global blocking enable or already applied
            boolean shouldApply = forceApply || Prefs.Blocking.globalBlockingEnabled()
                    || (mRuleApplicationStatus.getValue() != null && RULE_APPLIED == mRuleApplicationStatus.getValue());
            boolean success = !shouldApply || mBlocker.applyRules(true);
            // Set new status
            setRuleApplicationStatus();
            // Commit changes
            mBlocker.commit();
            for (RuleEntry entry : entries) {
                recordComponentRuleHistory(entry.name, entry.type, ComponentRule.COMPONENT_TO_BE_DEFAULTED, success, null);
            }
            mBlocker.setReadOnly();
            // Update UI
            reloadComponents();
            return success;
        }
    }

    @VisibleForTesting
    void setBlockerForTesting(@NonNull String packageName, @NonNull ComponentsBlocker blocker) {
        synchronized (mBlockerLocker) {
            mPackageName = packageName;
            mBlocker = blocker;
            mBlockerLocker.notifyAll();
        }
    }

    /**
     * Stands in for {@link #setPackage(String)}'s package info, so the loaders stop waiting for it.
     */
    @VisibleForTesting
    void setPackageInfoForTesting(@Nullable PackageInfo packageInfo) {
        mPackageInfo = packageInfo;
        mPackageInfoWatcher.countDown();
    }

    @WorkerThread
    @GuardedBy("blockerLocker")
    public boolean togglePermission(final AppDetailsPermissionItem permissionItem) {
        if (mExternalApk) return false;
        PackageInfo packageInfo = getPackageInfoInternal();
        if (packageInfo == null) return false;
        boolean grant = !permissionItem.isGranted();
        MutationRecorder recorder = newMutationRecorder(grant ? SingleAppActionHistoryItem.ACTION_PERMISSION_GRANT
                : SingleAppActionHistoryItem.ACTION_PERMISSION_REVOKE);
        List<MutationRecorder.Pending> images = beginPermissionImages(recorder, permissionItem.permission, grant);
        try {
            if (grant) {
                Log.d(TAG, "Granting permission: %s", permissionItem.name);
                permissionItem.grantPermission(packageInfo, mAppOpsManager);
            } else {
                Log.d(TAG, "Revoking permission: %s", permissionItem.name);
                permissionItem.revokePermission(packageInfo, mAppOpsManager);
            }
        } catch (RemoteException | PermissionException e) {
            Log.e(TAG, e);
            MutationRecorder.finishAll(images, false);
            recordPermissionHistory(permissionItem, grant, false, e, recorder);
            return false;
        }
        MutationRecorder.finishAll(images, true);
        recordPermissionHistory(permissionItem, grant, true, null, recorder);
        mExecutor.submit(() -> {
            synchronized (mBlockerLocker) {
                waitForBlockerOrExit();
                mBlocker.setMutable();
                mBlocker.setPermission(permissionItem.name, permissionItem.permission.isGranted(),
                        permissionItem.permission.getFlags());
                mBlocker.commit();
                mBlocker.setReadOnly();
                mBlockerLocker.notifyAll();
            }
        });
        setUsesPermission(permissionItem);
        return true;
    }

    @WorkerThread
    @GuardedBy("blockerLocker")
    public boolean pinPermissionReference(final AppDetailsPermissionItem permissionItem) {
        if (mExternalApk) return false;
        synchronized (mBlockerLocker) {
            waitForBlockerOrExit();
            if (mBlocker == null) return false;
            mBlocker.setMutable();
            mBlocker.setPermissionReference(permissionItem.name, permissionItem.isGranted());
            mBlocker.commit();
            PermissionReferenceRule reference = mBlocker.getPermissionReference(permissionItem.name);
            permissionItem.setReference(reference);
            mBlocker.setReadOnly();
            mBlockerLocker.notifyAll();
        }
        setUsesPermission(permissionItem);
        return true;
    }

    @WorkerThread
    @GuardedBy("blockerLocker")
    public boolean unpinPermissionReference(@NonNull final AppDetailsPermissionItem permissionItem) {
        if (mExternalApk) return false;
        synchronized (mBlockerLocker) {
            waitForBlockerOrExit();
            if (mBlocker == null) return false;
            mBlocker.setMutable();
            mBlocker.deletePermissionReference(permissionItem.name);
            mBlocker.commit();
            permissionItem.setReference(mBlocker.getPermissionReference(permissionItem.name));
            mBlocker.setReadOnly();
            mBlockerLocker.notifyAll();
        }
        setUsesPermission(permissionItem);
        return !permissionItem.hasReference;
    }

    @WorkerThread
    @GuardedBy("blockerLocker")
    public boolean restorePermissionReference(final AppDetailsPermissionItem permissionItem) {
        if (mExternalApk || !permissionItem.hasReference || !permissionItem.modifiable) return false;
        PermissionReferenceRule reference = getPermissionReference(permissionItem.name);
        if (reference == null) return false;
        if (permissionItem.isGranted() == reference.isGranted()) return true;
        PackageInfo packageInfo = getPackageInfoInternal();
        if (packageInfo == null) return false;
        boolean grant = reference.isGranted();
        MutationRecorder recorder = newMutationRecorder(grant ? SingleAppActionHistoryItem.ACTION_PERMISSION_GRANT
                : SingleAppActionHistoryItem.ACTION_PERMISSION_REVOKE);
        List<MutationRecorder.Pending> images = beginPermissionImages(recorder, permissionItem.permission, grant);
        try {
            if (grant) {
                permissionItem.grantPermission(packageInfo, mAppOpsManager);
            } else {
                permissionItem.revokePermission(packageInfo, mAppOpsManager);
            }
        } catch (RemoteException | PermissionException e) {
            Log.e(TAG, e);
            MutationRecorder.finishAll(images, false);
            recordPermissionHistory(permissionItem, grant, false, e, recorder);
            return false;
        }
        MutationRecorder.finishAll(images, true);
        recordPermissionHistory(permissionItem, grant, true, null, recorder);
        synchronized (mBlockerLocker) {
            waitForBlockerOrExit();
            if (mBlocker == null) return false;
            mBlocker.setMutable();
            mBlocker.setPermission(permissionItem.name, permissionItem.permission.isGranted(),
                    permissionItem.permission.getFlags());
            mBlocker.commit();
            permissionItem.setReference(mBlocker.getPermissionReference(permissionItem.name));
            mBlocker.setReadOnly();
            mBlockerLocker.notifyAll();
        }
        setUsesPermission(permissionItem);
        return true;
    }

    @WorkerThread
    @GuardedBy("blockerLocker")
    public boolean revokeDangerousPermissions() {
        if (mExternalApk) return false;
        PackageInfo packageInfo = getPackageInfoInternal();
        if (packageInfo == null) return false;
        boolean loaded;
        synchronized (mUsesPermissionItems) {
            loaded = !mUsesPermissionItems.isEmpty();
        }
        if (!loaded) {
            // App Info offers this before the Uses Permissions tab has ever loaded, so there was nothing to walk and
            // the revoke reported success without revoking anything
            loadUsesPermissions();
        }
        List<AppDetailsPermissionItem> revokedPermissions = new ArrayList<>();
        boolean isSuccessful = true;
        synchronized (mUsesPermissionItems) {
            for (AppDetailsPermissionItem permissionItem : mUsesPermissionItems) {
                if (!permissionItem.isDangerous || !permissionItem.permission.isGranted()) continue;
                MutationRecorder recorder = newMutationRecorder(SingleAppActionHistoryItem.ACTION_PERMISSION_REVOKE);
                List<MutationRecorder.Pending> images = beginPermissionImages(recorder, permissionItem.permission,
                        false);
                try {
                    permissionItem.revokePermission(packageInfo, mAppOpsManager);
                    revokedPermissions.add(permissionItem);
                    MutationRecorder.finishAll(images, true);
                    recordPermissionHistory(permissionItem, false, true, null, recorder);
                } catch (RemoteException | PermissionException e) {
                    Log.e(TAG, e);
                    MutationRecorder.finishAll(images, false);
                    recordPermissionHistory(permissionItem, false, false, e, recorder);
                    isSuccessful = false;
                }
            }
        }
        // Save values to the blocking rules
        mExecutor.submit(() -> {
            synchronized (mBlockerLocker) {
                waitForBlockerOrExit();
                mBlocker.setMutable();
                for (AppDetailsPermissionItem permItem : revokedPermissions) {
                    mBlocker.setPermission(permItem.name, permItem.permission.isGranted(), permItem.permission.getFlags());
                }
                mBlocker.commit();
                mBlocker.setReadOnly();
                mBlockerLocker.notifyAll();
            }
        });
        return isSuccessful;
    }

    @NonNull
    private final AppOpsManagerCompat mAppOpsManager = new AppOpsManagerCompat();

    @WorkerThread
    @GuardedBy("blockerLocker")
    public boolean setAppOp(int op, int mode) {
        beginAppOpsMutation();
        if (mExternalApk) return false;
        PackageInfo packageInfo = getPackageInfoInternal();
        if (packageInfo == null) return false;
        MutationRecorder recorder = newMutationRecorder(SingleAppActionHistoryItem.ACTION_APP_OP_SET);
        MutationRecorder.Pending image = recorder.begin(mPackageName, mUserId, MutationState.KIND_APP_OP,
                String.valueOf(op), String.valueOf(mode));
        try {
            // Set mode
            PermUtils.setAppOpMode(mAppOpsManager, op, mPackageName, packageInfo.applicationInfo.uid, mode);
            image.finish(true);
            recordAppOpHistory(op, mode, true, null, recorder);
            mExecutor.submit(() -> {
                synchronized (mBlockerLocker) {
                    waitForBlockerOrExit();
                    mBlocker.setMutable();
                    mBlocker.setAppOp(op, mode);
                    mBlocker.commit();
                    mBlocker.setReadOnly();
                    mBlockerLocker.notifyAll();
                }
            });
        } catch (PermissionException e) {
            Log.e(TAG, e);
            recordAppOpsUidImpact(e);
            image.finish(false);
            recordAppOpHistory(op, mode, false, e, recorder);
            return false;
        }
        return true;
    }

    @WorkerThread
    @GuardedBy("blockerLocker")
    public boolean setAppOps(@NonNull int[] ops, int mode) {
        beginAppOpsMutation();
        if (mExternalApk || ops.length == 0) return false;
        PackageInfo packageInfo = getPackageInfoInternal();
        if (packageInfo == null) return false;
        boolean isSuccessful = true;
        for (int op : ops) {
            MutationRecorder recorder = newMutationRecorder(SingleAppActionHistoryItem.ACTION_APP_OP_SET);
            MutationRecorder.Pending image = recorder.begin(mPackageName, mUserId, MutationState.KIND_APP_OP,
                    String.valueOf(op), String.valueOf(mode));
            try {
                PermUtils.setAppOpMode(mAppOpsManager, op, mPackageName, packageInfo.applicationInfo.uid, mode);
                image.finish(true);
                recordAppOpHistory(op, mode, true, null, recorder);
            } catch (PermissionException e) {
                Log.e(TAG, e);
                recordAppOpsUidImpact(e);
                image.finish(false);
                recordAppOpHistory(op, mode, false, e, recorder);
                isSuccessful = false;
            }
        }
        mExecutor.submit(() -> {
            synchronized (mBlockerLocker) {
                waitForBlockerOrExit();
                mBlocker.setMutable();
                for (int op : ops) {
                    mBlocker.setAppOp(op, mode);
                }
                mBlocker.commit();
                mBlocker.setReadOnly();
                mBlockerLocker.notifyAll();
            }
        });
        return isSuccessful;
    }

    @WorkerThread
    @GuardedBy("blockerLocker")
    public boolean setAppOpMode(AppDetailsAppOpItem appOpItem) {
        beginAppOpsMutation();
        if (mExternalApk) return false;
        PackageInfo packageInfo = getPackageInfoInternal();
        if (packageInfo == null) return false;
        boolean allow = !appOpItem.isAllowed();
        MutationRecorder recorder = newMutationRecorder(SingleAppActionHistoryItem.ACTION_APP_OP_SET);
        List<MutationRecorder.Pending> images = beginAppOpImages(recorder, appOpItem,
                allow ? AppOpsManager.MODE_ALLOWED : AppOpsManager.MODE_IGNORED);
        try {
            if (allow) {
                appOpItem.allowAppOp(packageInfo, mAppOpsManager);
            } else {
                appOpItem.disallowAppOp(packageInfo, mAppOpsManager);
            }
            MutationRecorder.finishAll(images, true);
            setAppOp(appOpItem);
            recordAppOpHistory(appOpItem.getOp(), appOpItem.getMode(), true, null, recorder);
            mExecutor.submit(() -> {
                synchronized (mBlockerLocker) {
                    waitForBlockerOrExit();
                    mBlocker.setMutable();
                    mBlocker.setAppOp(appOpItem.getOp(), appOpItem.getMode());
                    mBlocker.commit();
                    mBlocker.setReadOnly();
                    mBlockerLocker.notifyAll();
                }
            });
            return true;
        } catch (PermissionException e) {
            Log.e(TAG, e);
            recordAppOpsUidImpact(e);
            MutationRecorder.finishAll(images, false);
            recordAppOpHistory(appOpItem.getOp(), appOpItem.getMode(), false, e, recorder);
            return false;
        }
    }

    @WorkerThread
    @GuardedBy("blockerLocker")
    public boolean setAppOpMode(AppDetailsAppOpItem appOpItem, @AppOpsManagerCompat.Mode int mode) {
        beginAppOpsMutation();
        if (mExternalApk) return false;
        PackageInfo packageInfo = getPackageInfoInternal();
        if (packageInfo == null) return false;
        MutationRecorder recorder = newMutationRecorder(SingleAppActionHistoryItem.ACTION_APP_OP_SET);
        List<MutationRecorder.Pending> images = beginAppOpImages(recorder, appOpItem, mode);
        try {
            appOpItem.setAppOp(packageInfo, mAppOpsManager, mode);
            MutationRecorder.finishAll(images, true);
            setAppOp(appOpItem);
            recordAppOpHistory(appOpItem.getOp(), mode, true, null, recorder);
            mExecutor.submit(() -> {
                synchronized (mBlockerLocker) {
                    waitForBlockerOrExit();
                    mBlocker.setMutable();
                    mBlocker.setAppOp(appOpItem.getOp(), appOpItem.getMode());
                    mBlocker.commit();
                    mBlocker.setReadOnly();
                    mBlockerLocker.notifyAll();
                }
            });
            return true;
        } catch (PermissionException e) {
            Log.e(TAG, e);
            recordAppOpsUidImpact(e);
            MutationRecorder.finishAll(images, false);
            recordAppOpHistory(appOpItem.getOp(), mode, false, e, recorder);
            return false;
        }
    }

    @WorkerThread
    @GuardedBy("blockerLocker")
    public boolean pinAppOpReference(final AppDetailsAppOpItem appOpItem) {
        if (mExternalApk) return false;
        synchronized (mBlockerLocker) {
            waitForBlockerOrExit();
            if (mBlocker == null) return false;
            mBlocker.setMutable();
            mBlocker.setAppOpReference(appOpItem.getOp(), appOpItem.getMode());
            mBlocker.commit();
            appOpItem.setReference(mBlocker.getAppOpReference(appOpItem.getOp()));
            mBlocker.setReadOnly();
            mBlockerLocker.notifyAll();
        }
        setAppOp(appOpItem);
        return true;
    }

    @WorkerThread
    @GuardedBy("blockerLocker")
    public boolean unpinAppOpReference(@NonNull final AppDetailsAppOpItem appOpItem) {
        if (mExternalApk) return false;
        synchronized (mBlockerLocker) {
            waitForBlockerOrExit();
            if (mBlocker == null) return false;
            mBlocker.setMutable();
            mBlocker.deleteAppOpReference(appOpItem.getOp());
            mBlocker.commit();
            appOpItem.setReference(mBlocker.getAppOpReference(appOpItem.getOp()));
            mBlocker.setReadOnly();
            mBlockerLocker.notifyAll();
        }
        setAppOp(appOpItem);
        return !appOpItem.hasReference;
    }

    @WorkerThread
    @GuardedBy("blockerLocker")
    public boolean restoreAppOpReference(final AppDetailsAppOpItem appOpItem) {
        if (mExternalApk || !appOpItem.hasReference) return false;
        AppOpReferenceRule reference = getAppOpReference(appOpItem.getOp());
        if (reference == null) return false;
        if (appOpItem.getMode() == reference.getMode()) return true;
        boolean restored = setAppOpMode(appOpItem, reference.getMode());
        if (restored) {
            appOpItem.setReference(reference);
        }
        return restored;
    }

    @WorkerThread
    @GuardedBy("blockerLocker")
    public boolean resetAppOps() {
        beginAppOpsMutation();
        if (mExternalApk) return false;
        PackageInfo packageInfo = getPackageInfoInternal();
        if (packageInfo == null || mPackageName == null) return false;
        try {
            String packageName = mPackageName;
            int uid = packageInfo.applicationInfo.uid;
            resetAppOpsWithImages(newMutationRecorder(OPERATION_RESET_APP_OPS), packageName, mUserId,
                    setOps(AppOpsManagerCompat.getOpsForPackageOrNull(uid, packageName), Build.VERSION.SDK_INT,
                            op -> mAppOpsManager.checkOperationRaw(op, uid, packageName)),
                    () -> mAppOpsManager.resetAllModes(mUserId, packageName));
            mExecutor.submit(this::loadAppOps);
            // Save values to the blocking rules
            mExecutor.submit(() -> {
                synchronized (mBlockerLocker) {
                    waitForBlockerOrExit();
                    List<AppOpRule> appOpEntries = mBlocker.getAll(AppOpRule.class);
                    mBlocker.setMutable();
                    for (AppOpRule entry : appOpEntries)
                        mBlocker.removeEntry(entry);
                    mBlocker.commit();
                    mBlocker.setReadOnly();
                    mBlockerLocker.notifyAll();
                }
            });
            return true;
        } catch (Exception e) {
            Log.e(TAG, e);
            recordAppOpsUidImpact(e);
        }
        return false;
    }

    @WorkerThread
    @GuardedBy("blockerLocker")
    public boolean ignoreDangerousAppOps() {
        beginAppOpsMutation();
        if (mExternalApk) return false;
        PackageInfo packageInfo = getPackageInfoInternal();
        if (packageInfo == null) return false;
        String permName;
        final List<Integer> opItems = new ArrayList<>();
        synchronized (mAppOpItems) {
            for (AppDetailsAppOpItem mAppOpItem : mAppOpItems) {
                try {
                    permName = AppOpsManagerCompat.opToPermission(mAppOpItem.getOp());
                    if (permName != null) {
                        PermissionInfo permissionInfo = mPackageManager.getPermissionInfo(permName,
                                PackageManager.GET_META_DATA);
                        int basePermissionType = PermissionInfoCompat.getProtection(permissionInfo);
                        if (basePermissionType == PermissionInfo.PROTECTION_DANGEROUS) {
                            opItems.add(mAppOpItem.getOp());
                        }
                    }
                } catch (PackageManager.NameNotFoundException | IllegalArgumentException |
                         IndexOutOfBoundsException ignore) {
                }
            }
            if (opItems.isEmpty()) {
                return true;
            }
            int[] operations = ArrayUtils.convertToIntArray(opItems);
            try {
                requireDangerousAppOpsAllowed(packageInfo.applicationInfo.uid, mPackageName, operations);
            } catch (SecurityException e) {
                Log.e(TAG, e);
                recordAppOpsUidImpact(e);
                return false;
            }
            MutationRecorder recorder = newMutationRecorder(OPERATION_IGNORE_DANGEROUS_APP_OPS);
            for (AppDetailsAppOpItem appOpItem : mAppOpItems) {
                if (!opItems.contains(appOpItem.getOp())) {
                    continue;
                }
                try {
                    int op = appOpItem.getOp();
                    MutationRecorder.around(Collections.singletonList(recorder.begin(mPackageName, mUserId,
                                    MutationState.KIND_APP_OP, String.valueOf(op),
                                    String.valueOf(AppOpsManager.MODE_IGNORED))),
                            () -> PermUtils.setAppOpMode(mAppOpsManager, op, mPackageName,
                                    packageInfo.applicationInfo.uid, AppOpsManager.MODE_IGNORED,
                                    AppOpsUidGuard.MutationSource.IGNORE_DANGEROUS, null));
                    appOpItem.invalidate(mAppOpsManager, packageInfo);
                } catch (PermissionException e) {
                    Log.e(TAG, e);
                    recordAppOpsUidImpact(e);
                    return false;
                }
            }
        }
        // Save values to the blocking rules
        mExecutor.submit(() -> {
            synchronized (mBlockerLocker) {
                waitForBlockerOrExit();
                mBlocker.setMutable();
                for (int op : opItems)
                    mBlocker.setAppOp(op, AppOpsManager.MODE_IGNORED);
                mBlocker.commit();
                mBlocker.setReadOnly();
                mBlockerLocker.notifyAll();
            }
        });
        return true;
    }

    private static void requireDangerousAppOpsAllowed(int uid, @NonNull String packageName,
                                                      @NonNull int[] operations) {
        AppOpsUidGuard.requireAllowed(uid, packageName, operations,
                AppOpsUidGuard.MutationSource.IGNORE_DANGEROUS, null);
    }

    @VisibleForTesting
    static void requireDangerousAppOpsAllowed(int uid, @NonNull String packageName,
                                              @NonNull int[] operations,
                                              @NonNull AppOpsUidGuard.PackageResolver resolver) {
        AppOpsUidGuard.requireAllowed(uid, packageName, operations,
                AppOpsUidGuard.MutationSource.IGNORE_DANGEROUS, null, resolver);
    }

    /**
     * Applies the saved component rules or turns them off, whichever the menu item or the banner offered.
     *
     * @param shownStatus The {@link #getRuleApplicationStatus() status} the offer was made for
     */
    @AnyThread
    @GuardedBy("blockerLocker")
    public void applyRules(int shownStatus) {
        if (mExternalApk) return;
        mExecutor.submit(() -> {
            synchronized (mBlockerLocker) {
                waitForBlockerOrExit();
                boolean appliedNow = mBlocker.isRulesApplied();
                boolean apply = shouldApplyRules(shownStatus, appliedNow);
                if (apply == appliedNow) {
                    // The screen and the system disagree, e.g. a rule Android refused earlier. Do what the user saw.
                    Log.i(TAG, "Rules of %s read as %s, but the screen offered to %s them.", mPackageName,
                            appliedNow ? "applied" : "not applied", apply ? "apply" : "remove");
                }
                mBlocker.setMutable();
                applyComponentRules(apply);
                mBlocker.commit();
                mBlocker.setReadOnly();
                reloadComponents();
                setRuleApplicationStatus();
                mBlockerLocker.notifyAll();
            }
        });
    }

    /**
     * Whether a tap on the rules menu item or banner applies the saved rules. The answer follows what the screen
     * offered, never a second look at the rules taken at tap time: "Apply saved rules" must never turn them off.
     */
    @VisibleForTesting
    static boolean shouldApplyRules(int shownStatus, boolean appliedNow) {
        return shownStatus != RULE_APPLIED;
    }

    @UiThread
    public LiveData<List<AppDetailsItem<?>>> get(@AppDetailsFragment.Property int property) {
        switch (property) {
            case AppDetailsFragment.ACTIVITIES:
                return observeInternal(mActivities);
            case AppDetailsFragment.SERVICES:
                return observeInternal(mServices);
            case AppDetailsFragment.RECEIVERS:
                return observeInternal(mReceivers);
            case AppDetailsFragment.PROVIDERS:
                return observeInternal(mProviders);
            case AppDetailsFragment.APP_OPS:
                return observeInternal(mAppOps);
            case AppDetailsFragment.USES_PERMISSIONS:
                return observeInternal(mUsesPermissions);
            case AppDetailsFragment.PERMISSIONS:
                return observeInternal(mPermissions);
            case AppDetailsFragment.FEATURES:
                return observeInternal(mFeatures);
            case AppDetailsFragment.CONFIGURATIONS:
                return observeInternal(mConfigurations);
            case AppDetailsFragment.SIGNATURES:
                return observeInternal(mSignatures);
            case AppDetailsFragment.SHARED_LIBRARIES:
                return observeInternal(mSharedLibraries);
            case AppDetailsFragment.OVERLAYS:
                return observeInternal(mOverlays);
            case AppDetailsFragment.APP_INFO:
                return observeInternal(mAppInfo);
            default:
                throw new IllegalArgumentException("Invalid property: " + property);
        }
    }

    @SuppressWarnings("unchecked")
    @AnyThread
    @NonNull
    private MutableLiveData<List<AppDetailsItem<?>>> observeInternal(@NonNull MutableLiveData<?> liveData) {
        return (MutableLiveData<List<AppDetailsItem<?>>>) liveData;
    }

    @AnyThread
    public void load(@AppDetailsFragment.Property int property) {
        mExecutor.submit(() -> {
            Optional.ofNullable(mReceiver).ifPresent(PackageIntentReceiver::pauseWatcher);
            switch (property) {
                case AppDetailsFragment.ACTIVITIES:
                    loadActivities();
                    break;
                case AppDetailsFragment.SERVICES:
                    loadServices();
                    break;
                case AppDetailsFragment.RECEIVERS:
                    loadReceivers();
                    break;
                case AppDetailsFragment.PROVIDERS:
                    loadProviders();
                    break;
                case AppDetailsFragment.APP_OPS:
                    loadAppOps();
                    break;
                case AppDetailsFragment.USES_PERMISSIONS:
                    loadUsesPermissions();
                    break;
                case AppDetailsFragment.PERMISSIONS:
                    loadPermissions();
                    break;
                case AppDetailsFragment.FEATURES:
                    loadFeatures();
                    break;
                case AppDetailsFragment.CONFIGURATIONS:
                    loadConfigurations();
                    break;
                case AppDetailsFragment.SIGNATURES:
                    loadSignatures();
                    break;
                case AppDetailsFragment.SHARED_LIBRARIES:
                    loadSharedLibraries();
                    break;
                case AppDetailsFragment.OVERLAYS:
                    loadOverlays();
                    break;
                case AppDetailsFragment.APP_INFO:
                    loadAppInfo();
                    break;
            }
            Optional.ofNullable(mReceiver).ifPresent(PackageIntentReceiver::resumeWatcher);
        });
    }


    private final MutableLiveData<Boolean> mIsPackageExistLiveData = new MutableLiveData<>();
    private boolean mIsPackageExist = true;

    @UiThread
    public LiveData<Boolean> getIsPackageExistLiveData() {
        if (mIsPackageExistLiveData.getValue() == null)
            mIsPackageExistLiveData.setValue(mIsPackageExist);
        return mIsPackageExistLiveData;
    }

    @AnyThread
    public boolean isPackageExist() {
        return mIsPackageExist;
    }

    @NonNull
    private final MutableLiveData<Boolean> mPackageChanged = new MutableLiveData<>();

    @UiThread
    public LiveData<Boolean> isPackageChanged() {
        if (mPackageChanged.getValue() == null) {
            mPackageChanged.setValue(false);
        }
        return mPackageChanged;
    }

    @AnyThread
    public void triggerPackageChange() {
        mExecutor.submit(this::setPackageChanged);
    }

    @WorkerThread
    public void setPackageChanged() {
        // setPackageInfo acquires mBlockerLocker internally
        setPackageInfo(true);
        if (mExternalApk || mExecutor.isShutdown() || mExecutor.isTerminated()) return;
        mExecutor.submit(() -> {
            synchronized (mBlockerLocker) {
                try {
                    waitForBlockerOrExit();
                    // Reload app components
                    mBlocker.reloadComponents();
                } finally {
                    mBlockerLocker.notifyAll();
                }
            }
        });
    }

    @AnyThread
    public boolean isExternalApk() {
        return mExternalApk;
    }

    @AnyThread
    public boolean isDataOnlyPackage() {
        return mDataOnlyPackage;
    }

    @AnyThread
    public int getSplitCount() {
        if (mApkFile != null && mApkFile.isSplit()) {
            return mApkFile.getEntries().size() - 1;
        }
        return 0;
    }

    @WorkerThread
    @GuardedBy("blockerLocker")
    private void waitForBlockerOrExit() {
        if (mExternalApk) return;
        if (mBlocker == null) {
            try {
                while (mWaitForBlocker) mBlockerLocker.wait();
            } catch (InterruptedException e) {
                Log.e(TAG, e);
                Thread.currentThread().interrupt();
            }
        }
    }

    @WorkerThread
    private void reloadComponents() {
        mCachedIntentDetails = null;
        mExecutor.submit(() -> {
            Optional.ofNullable(mReceiver).ifPresent(PackageIntentReceiver::pauseWatcher);
            loadActivities();
            loadServices();
            loadReceivers();
            loadProviders();
            loadOverlays();
            Optional.ofNullable(mReceiver).ifPresent(PackageIntentReceiver::resumeWatcher);
        });
    }

    @SuppressLint("WrongConstant")
    @WorkerThread
    private void setPackageInfo(boolean reload) {
        // Package name cannot be null
        if (mPackageName == null) return;
        // Wait for component blocker to appear
        synchronized (mBlockerLocker) {
            waitForBlockerOrExit();
        }
        if (!reload && mPackageInfo != null) return;
        try {
            try {
                PackageInfo installedPackageInfo = PackageManagerCompat.getPackageInfo(mPackageName, PackageManager.GET_META_DATA
                                | PackageManager.GET_PERMISSIONS | PackageManager.GET_ACTIVITIES | MATCH_DISABLED_COMPONENTS
                                | PackageManager.GET_RECEIVERS | PackageManager.GET_PROVIDERS | MATCH_UNINSTALLED_PACKAGES
                                | PackageManager.GET_SERVICES | PackageManager.GET_CONFIGURATIONS | GET_SIGNING_CERTIFICATES
                                | PackageManager.GET_SHARED_LIBRARY_FILES | PackageManager.GET_URI_PERMISSION_PATTERNS
                                | PackageManagerCompat.MATCH_STATIC_SHARED_AND_SDK_LIBRARIES,
                        mUserId);
                if (ApplicationInfoCompat.isInstalled(installedPackageInfo.applicationInfo)) {
                    mInstalledPackageInfo = installedPackageInfo;
                    mDataOnlyPackage = false;
                } else if (ApplicationInfoCompat.isOnlyDataInstalled(installedPackageInfo.applicationInfo)) {
                    mInstalledPackageInfo = mExternalApk ? null : installedPackageInfo;
                    mDataOnlyPackage = !mExternalApk;
                } else {
                    throw new ApkFile.ApkFileException("App not installed. It only has data.");
                }
            } catch (Throwable e) {
                Log.e(TAG, e);
                mInstalledPackageInfo = null;
                mDataOnlyPackage = false;
            }
            if (mExternalApk) {
                // Do not get signatures via Android framework as it will simply return NULL without any clarifications.
                // All signatures are fetched using PackageUtils where a fallback method is used in case the PackageInfo
                // didn't load any signature. So, we should be safe from any harm.
                mPackageInfo = mPackageManager.getPackageArchiveInfo(mApkPath, PackageManager.GET_PERMISSIONS
                        | PackageManager.GET_ACTIVITIES | PackageManager.GET_RECEIVERS | PackageManager.GET_PROVIDERS
                        | PackageManager.GET_SERVICES | MATCH_DISABLED_COMPONENTS | PackageManager.GET_CONFIGURATIONS
                        | PackageManager.GET_SHARED_LIBRARY_FILES | PackageManager.GET_URI_PERMISSION_PATTERNS
                        | PackageManager.GET_META_DATA);
                if (mPackageInfo == null) {
                    throw new PackageManager.NameNotFoundException("Package cannot be parsed");
                }
                if (mInstalledPackageInfo == null) {
                    Log.d(TAG, "%s not installed for user %d", mPackageName, mUserId);
                }
                mPackageInfo.applicationInfo.sourceDir = mApkPath;
                mPackageInfo.applicationInfo.publicSourceDir = mApkPath;
            } else {
                mPackageInfo = mInstalledPackageInfo;
                if (mPackageInfo == null) {
                    throw new PackageManager.NameNotFoundException("Package not installed");
                }
            }
            mIsPackageExistLiveData.postValue(mIsPackageExist = true);
        } catch (PackageManager.NameNotFoundException e) {
            Log.e(TAG, e);
            mDataOnlyPackage = false;
            mIsPackageExistLiveData.postValue(mIsPackageExist = false);
        } catch (Exception e) {
            Log.e(TAG, e);
        } finally {
            mPackageChanged.postValue(true);
        }
    }

    @WorkerThread
    @Nullable
    private PackageInfo getPackageInfoInternal() {
        try {
            mPackageInfoWatcher.await();
        } catch (InterruptedException e) {
            return null;
        }
        return mPackageInfo;
    }

    @AnyThread
    @Nullable
    public PackageInfo getPackageInfo() {
        return mPackageInfo;
    }

    @AnyThread
    @Nullable
    public PackageInfo getInstalledPackageInfo() {
        return mInstalledPackageInfo;
    }

    @NonNull
    public LiveData<UserInfo> getUserInfo() {
        MutableLiveData<UserInfo> userInfoMutableLiveData = new MutableLiveData<>();
        mExecutor.submit(() -> {
            if (mExternalApk) {
                return;
            }
            final List<UserInfo> userInfoList = Users.getUsers();
            if (userInfoList.size() > 1) {
                for (UserInfo userInfo : userInfoList) {
                    if (userInfo.id == mUserId) {
                        userInfoMutableLiveData.postValue(userInfo);
                        break;
                    }
                }
            }
        });
        return userInfoMutableLiveData;
    }

    @NonNull
    private final MutableLiveData<List<AppDetailsItem<PackageInfo>>> mAppInfo = new MutableLiveData<>();

    @WorkerThread
    private void loadAppInfo() {
        PackageInfo packageInfo = getPackageInfoInternal();
        if (packageInfo == null) {
            mAppInfo.postValue(null);
            return;
        }
        AppDetailsItem<PackageInfo> appDetailsItem = new AppDetailsItem<>(packageInfo);
        appDetailsItem.name = packageInfo.packageName;
        List<AppDetailsItem<PackageInfo>> appDetailsItems = Collections.singletonList(appDetailsItem);
        mAppInfo.postValue(appDetailsItems);
    }

    @NonNull
    private final MutableLiveData<List<AppDetailsItem<ComponentInfo>>> mActivities = new MutableLiveData<>();
    @NonNull
    private final List<AppDetailsItem<ComponentInfo>> mActivityItems = new ArrayList<>();

    @WorkerThread
    @GuardedBy("blockerLocker")
    private void loadActivities() {
        synchronized (mActivityItems) {
            mActivityItems.clear();
            PackageInfo packageInfo = getPackageInfoInternal();
            if (packageInfo == null || packageInfo.activities == null) {
                mActivities.postValue(new ArrayList<>(mActivityItems));
                return;
            }
            Map<String, ComponentIntentDetails> allIntentDetails = collectAllIntentDetails(packageInfo);
            CharSequence appLabel = packageInfo.applicationInfo.loadLabel(mPackageManager);
            boolean canStartAnyActivity = SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.START_ANY_ACTIVITY);
            boolean canStartViaAssist = UserHandleHidden.myUserId() == mUserId &&
                    SelfPermissions.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS);
            for (ActivityInfo activityInfo : packageInfo.activities) {
                AppDetailsActivityItem componentItem = new AppDetailsActivityItem(activityInfo);
                componentItem.label = getComponentLabel(activityInfo, appLabel);
                ComponentIntentDetails intentDetails = allIntentDetails.get(activityInfo.name);
                if (intentDetails != null) {
                    componentItem.setIntentActions(new ArrayList<>(intentDetails.actions));
                    componentItem.setIntentCategories(new ArrayList<>(intentDetails.categories));
                }
                synchronized (mBlockerLocker) {
                    if (!mExternalApk) {
                        componentItem.setRule(mBlocker.getComponent(activityInfo.name));
                    }
                }
                String activityTrackerLabel = ComponentUtils.getTrackerLabel(activityInfo.name);
                componentItem.setTracker(activityTrackerLabel != null);
                componentItem.setTrackerLabel(activityTrackerLabel);
                componentItem.setDisabled(isComponentDisabled(activityInfo));
                componentItem.canLaunch = !mExternalApk && (canStartAnyActivity || activityInfo.exported)
                        && !componentItem.isDisabled() && !componentItem.isBlocked();
                componentItem.canLaunchAssist = !mExternalApk && canStartViaAssist && !componentItem.isDisabled()
                        && !componentItem.isBlocked();
                // Only START_ANY_ACTIVITY, which takes root, Shizuku or ADB, opens an activity that isn't exported
                componentItem.needsPrivilege = !activityInfo.exported;
                mActivityItems.add(componentItem);
            }
            filterAndSortItemsInternal(AppDetailsFragment.ACTIVITIES);
        }
    }

    @NonNull
    private final MutableLiveData<List<AppDetailsItem<ComponentInfo>>> mServices = new MutableLiveData<>();
    @NonNull
    private final List<AppDetailsItem<ComponentInfo>> mServiceItems = new ArrayList<>();

    @WorkerThread
    @GuardedBy("blockerLocker")
    private void loadServices() {
        synchronized (mServiceItems) {
            mServiceItems.clear();
            PackageInfo packageInfo = getPackageInfoInternal();
            if (packageInfo == null || packageInfo.services == null) {
                // There are no services
                mServices.postValue(Collections.emptyList());
                return;
            }
            Map<String, ComponentIntentDetails> allIntentDetails = collectAllIntentDetails(packageInfo);
            List<ActivityManager.RunningServiceInfo> runningServiceInfoList;
            runningServiceInfoList = ActivityManagerCompat.getRunningServices(mPackageName, mUserId);
            CharSequence appLabel = packageInfo.applicationInfo.loadLabel(mPackageManager);
            for (ServiceInfo serviceInfo : packageInfo.services) {
                AppDetailsServiceItem serviceItem = new AppDetailsServiceItem(serviceInfo);
                serviceItem.label = getComponentLabel(serviceInfo, appLabel);
                ComponentIntentDetails intentDetails = allIntentDetails.get(serviceInfo.name);
                if (intentDetails != null) {
                    serviceItem.setIntentActions(new ArrayList<>(intentDetails.actions));
                    serviceItem.setIntentCategories(new ArrayList<>(intentDetails.categories));
                }
                synchronized (mBlockerLocker) {
                    if (!mExternalApk) {
                        serviceItem.setRule(mBlocker.getComponent(serviceInfo.name));
                    }
                }
                String serviceTrackerLabel = ComponentUtils.getTrackerLabel(serviceInfo.name);
                serviceItem.setTracker(serviceTrackerLabel != null);
                serviceItem.setTrackerLabel(serviceTrackerLabel);
                serviceItem.setDisabled(isComponentDisabled(serviceInfo));
                for (ActivityManager.RunningServiceInfo runningServiceInfo : runningServiceInfoList) {
                    if (runningServiceInfo.service.getClassName().equals(serviceInfo.name)) {
                        serviceItem.setRunningServiceInfo(runningServiceInfo);
                    }
                }
                // A service is allowed to launch only if it's
                // 1) Not from an external APK
                // 2) Root enabled or the service is exportable without any permission
                // 3) App or the service is not disabled and/or blocked
                serviceItem.canLaunch = !mExternalApk && canLaunchService(serviceInfo, mUserId) && !serviceItem.isDisabled()
                        && !serviceItem.isBlocked();
                serviceItem.needsPrivilege = serviceNeedsPrivilege(serviceInfo, mUserId);
                mServiceItems.add(serviceItem);
            }
            filterAndSortItemsInternal(AppDetailsFragment.SERVICES);
        }
    }

    @NonNull
    private final MutableLiveData<List<AppDetailsItem<ComponentInfo>>> mReceivers = new MutableLiveData<>();
    @NonNull
    private final List<AppDetailsItem<ComponentInfo>> mReceiverItems = new ArrayList<>();

    @WorkerThread
    @GuardedBy("blockerLocker")
    private void loadReceivers() {
        synchronized (mReceiverItems) {
            mReceiverItems.clear();
            PackageInfo packageInfo = getPackageInfoInternal();
            if (packageInfo == null || packageInfo.receivers == null) {
                // There are no receivers
                mReceivers.postValue(Collections.emptyList());
                return;
            }
            Map<String, ComponentIntentDetails> receiverIntentDetails = collectAllIntentDetails(packageInfo);
            CharSequence appLabel = packageInfo.applicationInfo.loadLabel(mPackageManager);
            // The mode decides, not a server left bound after a switch to No-root (#92)
            boolean privileged = ComponentRunFilter.privilegedNow();
            int myUserId = UserHandleHidden.myUserId();
            for (ActivityInfo activityInfo : packageInfo.receivers) {
                AppDetailsComponentItem componentItem = new AppDetailsComponentItem(activityInfo);
                componentItem.label = getComponentLabel(activityInfo, appLabel);
                ComponentIntentDetails intentDetails = receiverIntentDetails.get(activityInfo.name);
                if (intentDetails != null) {
                    componentItem.setIntentActions(new ArrayList<>(intentDetails.actions));
                    componentItem.setIntentCategories(new ArrayList<>(intentDetails.categories));
                }
                synchronized (mBlockerLocker) {
                    if (!mExternalApk) {
                        componentItem.setRule(mBlocker.getComponent(activityInfo.name));
                    }
                }
                String activityTrackerLabel = ComponentUtils.getTrackerLabel(activityInfo.name);
                componentItem.setTracker(activityTrackerLabel != null);
                componentItem.setTrackerLabel(activityTrackerLabel);
                componentItem.setDisabled(isComponentDisabled(activityInfo));
                // The same rule the Send broadcast dialog follows, for a broadcast with no protected action
                componentItem.needsPrivilege = ReceiverBroadcastUtils.needsPrivilegedDispatch(null,
                        activityInfo.exported, mUserId, myUserId);
                componentItem.canLaunch = !mExternalApk && (!componentItem.needsPrivilege || privileged)
                        && !componentItem.isDisabled() && !componentItem.isBlocked();
                mReceiverItems.add(componentItem);
            }
            filterAndSortItemsInternal(AppDetailsFragment.RECEIVERS);
        }
    }

    @Nullable
    private Map<String, ComponentIntentDetails> mCachedIntentDetails;

    @NonNull
    private synchronized Map<String, ComponentIntentDetails> collectAllIntentDetails(@NonNull PackageInfo packageInfo) {
        if (mCachedIntentDetails != null) {
            return mCachedIntentDetails;
        }
        ApplicationInfo applicationInfo = packageInfo.applicationInfo;
        if (applicationInfo == null || applicationInfo.publicSourceDir == null) {
            mCachedIntentDetails = Collections.emptyMap();
            return mCachedIntentDetails;
        }
        Map<String, ComponentIntentDetails> intentDetails = new HashMap<>();
        try {
            ManifestParser parser = new ManifestParser(ApkUtils.getManifestFromApk(new File(applicationInfo.publicSourceDir)));
            for (ManifestComponent component : parser.parseComponents()) {
                String componentName = ReceiverBroadcastUtils.toQualifiedComponentName(packageInfo.packageName,
                        component.cn.getClassName());
                ComponentIntentDetails details = intentDetails.get(componentName);
                if (details == null) {
                    details = new ComponentIntentDetails();
                    intentDetails.put(componentName, details);
                }
                for (ManifestIntentFilter filter : component.intentFilters) {
                    details.actions.addAll(filter.actions);
                    details.categories.addAll(filter.categories);
                }
            }
        } catch (Throwable e) {
            Log.w(TAG, "Could not parse intent filters for %s", e, packageInfo.packageName);
            mCachedIntentDetails = Collections.emptyMap();
            return mCachedIntentDetails;
        }
        mCachedIntentDetails = intentDetails;
        return mCachedIntentDetails;
    }

    private static class ComponentIntentDetails {
        final Set<String> actions = new LinkedHashSet<>();
        final Set<String> categories = new LinkedHashSet<>();
    }

    @NonNull
    private final MutableLiveData<List<AppDetailsItem<ComponentInfo>>> mProviders = new MutableLiveData<>();
    @NonNull
    private final List<AppDetailsItem<ComponentInfo>> mProviderItems = new ArrayList<>();

    @WorkerThread
    @GuardedBy("blockerLocker")
    private void loadProviders() {
        synchronized (mProviderItems) {
            mProviderItems.clear();
            PackageInfo packageInfo = getPackageInfoInternal();
            if (packageInfo == null || packageInfo.providers == null) {
                // There are no providers
                mProviders.postValue(Collections.emptyList());
                return;
            }
            Map<String, ComponentIntentDetails> allIntentDetails = collectAllIntentDetails(packageInfo);
            CharSequence appLabel = packageInfo.applicationInfo.loadLabel(mPackageManager);
            for (ProviderInfo providerInfo : packageInfo.providers) {
                AppDetailsComponentItem componentItem = new AppDetailsComponentItem(providerInfo);
                componentItem.label = getComponentLabel(providerInfo, appLabel);
                ComponentIntentDetails intentDetails = allIntentDetails.get(providerInfo.name);
                if (intentDetails != null) {
                    componentItem.setIntentActions(new ArrayList<>(intentDetails.actions));
                    componentItem.setIntentCategories(new ArrayList<>(intentDetails.categories));
                }
                synchronized (mBlockerLocker) {
                    if (!mExternalApk) {
                        componentItem.setRule(mBlocker.getComponent(providerInfo.name));
                    }
                }
                String providerTrackerLabel = ComponentUtils.getTrackerLabel(providerInfo.name);
                componentItem.setTracker(providerTrackerLabel != null);
                componentItem.setTrackerLabel(providerTrackerLabel);
                componentItem.setDisabled(isComponentDisabled(providerInfo));
                // The Query button has no privileged route: a provider it can't read stays closed in every mode
                componentItem.canLaunch = !mExternalApk && canQueryProvider(providerInfo);
                mProviderItems.add(componentItem);
            }
            filterAndSortItemsInternal(AppDetailsFragment.PROVIDERS);
        }
    }

    @NonNull
    private CharSequence getComponentLabel(@NonNull ComponentInfo componentInfo, @NonNull CharSequence appLabel) {
        CharSequence componentLabel = componentInfo.loadLabel(mPackageManager);
        if (componentLabel.equals(componentInfo.name) || componentLabel.equals(appLabel)) {
            // Component label is as good as null
            componentLabel = null;
        }
        return componentLabel != null ? componentLabel : Utils.camelCaseToSpaceSeparatedString(
                Utils.getLastComponent(componentInfo.name));
    }

    @SuppressLint("SwitchIntDef")
    @WorkerThread
    private void sortComponents(List<AppDetailsItem<ComponentInfo>> appDetailsItems) {
        Collections.sort(appDetailsItems, (o1, o2) -> {
            AppDetailsComponentItem component1 = (AppDetailsComponentItem) o1;
            AppDetailsComponentItem component2 = (AppDetailsComponentItem) o2;
            // Tracker components should never be buried inside long component lists.
            int trackerCompare = -Boolean.compare(component1.isTracker(), component2.isTracker());
            if (trackerCompare != 0) return trackerCompare;
            switch (mSortOrderComponents) {
                case AppDetailsFragment.SORT_BY_BLOCKED:
                    int blockedCompare = -Boolean.compare(component1.isBlocked(), component2.isBlocked());
                    if (blockedCompare != 0) return blockedCompare;
                    break;
                case AppDetailsFragment.SORT_BY_TRACKERS:
                    int trackerLabelCompare = compareTrackerLabel(component1, component2);
                    if (trackerLabelCompare != 0) return trackerLabelCompare;
                    break;
            }
            return o1.name.compareToIgnoreCase(o2.name);
        });
    }

    private static int compareTrackerLabel(@NonNull AppDetailsComponentItem component1,
                                           @NonNull AppDetailsComponentItem component2) {
        String trackerLabel1 = component1.getTrackerLabel();
        String trackerLabel2 = component2.getTrackerLabel();
        if (trackerLabel1 == null && trackerLabel2 == null) return 0;
        if (trackerLabel1 == null) return 1;
        if (trackerLabel2 == null) return -1;
        return trackerLabel1.compareToIgnoreCase(trackerLabel2);
    }

    public boolean isComponentDisabled(@NonNull ComponentInfo componentInfo) {
        if (mInstalledPackageInfo == null || FreezeUtils.isFrozen(mInstalledPackageInfo.applicationInfo)) {
            return true;
        }
        ComponentName componentName = new ComponentName(componentInfo.packageName, componentInfo.name);
        try {
            int componentEnabledSetting = PackageManagerCompat.getComponentEnabledSetting(componentName, mUserId);
            switch (componentEnabledSetting) {
                case PackageManager.COMPONENT_ENABLED_STATE_DISABLED:
                case PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED:
                case PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER:
                    return true;
                case PackageManager.COMPONENT_ENABLED_STATE_ENABLED:
                    return false;
                case PackageManager.COMPONENT_ENABLED_STATE_DEFAULT:
                default:
            }
        } catch (Throwable ignore) {
        }
        return !componentInfo.isEnabled();
    }

    /**
     * Whether the current mode can start the service. A server left over from ADB or root mode stays bound after a
     * switch to No-root, so the mode decides, not whichever server answers (#92).
     */
    @WorkerThread
    private static boolean canLaunchService(@NonNull ServiceInfo info, int userId) {
        return ComponentRunFilter.privilegedNow() || !serviceNeedsPrivilege(info, userId);
    }

    /**
     * Whether starting the service takes root, Shizuku or ADB, whatever the current mode is. The other route is the
     * app's own startService, so only the app's own permissions count; a bound server would answer for itself.
     */
    @WorkerThread
    private static boolean serviceNeedsPrivilege(@NonNull ServiceInfo info, int userId) {
        boolean hasPermission = info.permission != null && SelfPermissions.checkSelfPermission(info.permission);
        return ServiceActionUtils.needsPrivilegedDispatch(info.exported, info.permission, hasPermission, userId,
                UserHandleHidden.myUserId());
    }

    /**
     * The provider row's Query button rule, as the tab checks it.
     */
    @WorkerThread
    private boolean canQueryProvider(@NonNull ProviderInfo info) {
        if (ProviderQueryUtils.parseAuthorities(info.authority).isEmpty()) {
            return false;
        }
        boolean hasReadPermission = info.readPermission == null
                || SelfPermissions.checkSelfPermission(info.readPermission);
        String providerPackageName = info.packageName == null ? mPackageName : info.packageName;
        return ProviderQueryUtils.canUseUnprivilegedQuery(info.exported, info.readPermission, hasReadPermission,
                providerPackageName, getApplication().getPackageName(), mUserId, UserHandleHidden.myUserId());
    }

    /**
     * Gives an app op row its permission's label and its description, the text the search also looks at: the app's
     * own (translatable) description of the op when it has one, else the permission's.
     */
    @VisibleForTesting
    @WorkerThread
    static void describeAppOp(@NonNull Context context, @NonNull AppDetailsAppOpItem item) {
        item.description = AppOpDescriptions.getDescription(context, item.name);
        if (item.permissionInfo == null) return;
        try {
            item.label = PermissionTexts.shortLabel(context, item.permissionInfo);
            if (item.description == null) {
                item.description = PermissionTexts.description(context, item.permissionInfo);
            }
        } catch (RuntimeException e) {
            // The row still shows the op and its permission name without them
            Log.w(TAG, "Couldn't load the label of %s", e, item.permissionInfo.name);
        }
    }

    @NonNull
    private final MutableLiveData<List<AppDetailsAppOpItem>> mAppOps = new MutableLiveData<>();
    @NonNull
    private final List<AppDetailsAppOpItem> mAppOpItems = new ArrayList<>();

    @WorkerThread
    public void setAppOp(AppDetailsAppOpItem appDetailsItem) {
        synchronized (mAppOpItems) {
            for (int i = 0; i < mAppOpItems.size(); ++i) {
                if (mAppOpItems.get(i).name.equals(appDetailsItem.name)) {
                    mAppOpItems.set(i, appDetailsItem);
                    break;
                }
            }
        }
    }

    @WorkerThread
    private void loadAppOps() {
        PackageInfo packageInfo = getPackageInfoInternal();
        if (packageInfo == null || mExternalApk || !SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.GET_APP_OPS_STATS)) {
            mAppOps.postValue(Collections.emptyList());
            return;
        }
        boolean canGetGrantRevokeRuntimePermissions = SelfPermissions.checkGetGrantRevokeRuntimePermissions();
        synchronized (mAppOpItems) {
            mAppOpItems.clear();
            try {
                int uid = packageInfo.applicationInfo.uid;
                String packageName = packageInfo.packageName;
                HashMap<Integer, AppOpsManagerCompat.OpEntry> opToOpEntryMap = new HashMap<>(AppOpsManagerCompat._NUM_OP);
                for (AppOpsManagerCompat.OpEntry opEntry : AppOpsManagerCompat
                        .getConfiguredOpsForPackage(mAppOpsManager, packageName, uid)) {
                    if (opToOpEntryMap.get(opEntry.getOp()) == null) {
                        opToOpEntryMap.put(opEntry.getOp(), opEntry);
                    }
                }
                // Include from permissions
                List<String> permissions = getRawPermissions();
                HashSet<Integer> otherOps = new HashSet<>(AppOpsManagerCompat._NUM_OP);
                for (String permission : permissions) {
                    int op = AppOpsManagerCompat.permissionToOpCode(permission);
                    if (op == AppOpsManagerCompat.OP_NONE
                            || op >= AppOpsManagerCompat._NUM_OP
                            || opToOpEntryMap.get(op) != null) {
                        // Invalid/unsupported app operation
                        continue;
                    }
                    otherOps.add(op);
                }
                // Include defaults i.e. app ops without any associated permissions if requested
                if (Prefs.AppDetailsPage.displayDefaultAppOps()) {
                    for (int op : AppOpsManagerCompat.getOpsWithoutPermissions()) {
                        if (op == AppOpsManagerCompat.OP_NONE
                                || op >= AppOpsManagerCompat._NUM_OP
                                || opToOpEntryMap.get(op) != null) {
                            // Invalid/unsupported app operation
                            continue;
                        }
                        otherOps.add(op);
                    }
                }
                for (AppOpsManagerCompat.OpEntry entry : opToOpEntryMap.values()) {
                    AppDetailsAppOpItem appDetailsItem;
                    String permissionName = AppOpsManagerCompat.opToPermission(entry.getOp());
                    if (permissionName != null) {
                        boolean isGranted = PermissionCompat.checkPermission(permissionName, packageName, mUserId)
                                == PackageManager.PERMISSION_GRANTED;
                        int permissionFlags = canGetGrantRevokeRuntimePermissions
                                ? PermissionCompat.getPermissionFlags(permissionName, packageName, mUserId)
                                : PermissionCompat.FLAG_PERMISSION_NONE;
                        PermissionInfo permissionInfo = PermissionCompat.getPermissionInfo(permissionName, packageName, 0);
                        if (permissionInfo == null) {
                            permissionInfo = new PermissionInfo();
                            permissionInfo.name = permissionName;
                        }
                        appDetailsItem = new AppDetailsAppOpItem(entry, permissionInfo, isGranted, permissionFlags,
                                permissions.contains(permissionName));
                    } else {
                        appDetailsItem = new AppDetailsAppOpItem(entry);
                    }
                    appDetailsItem.setReference(getAppOpReference(appDetailsItem.getOp()));
                    describeAppOp(getApplication(), appDetailsItem);
                    mAppOpItems.add(appDetailsItem);
                }
                // Add other ops
                for (int op : otherOps) {
                    AppDetailsAppOpItem appDetailsItem;
                    String permissionName = AppOpsManagerCompat.opToPermission(op);
                    if (permissionName != null) {
                        boolean isGranted = PermissionCompat.checkPermission(permissionName, packageName, mUserId)
                                == PackageManager.PERMISSION_GRANTED;
                        int permissionFlags = canGetGrantRevokeRuntimePermissions
                                ? PermissionCompat.getPermissionFlags(permissionName, packageName, mUserId)
                                : PermissionCompat.FLAG_PERMISSION_NONE;
                        PermissionInfo permissionInfo = PermissionCompat.getPermissionInfo(permissionName, packageName, 0);
                        if (permissionInfo == null) {
                            permissionInfo = new PermissionInfo();
                            permissionInfo.name = permissionName;
                        }
                        appDetailsItem = new AppDetailsAppOpItem(op, permissionInfo, isGranted, permissionFlags,
                                permissions.contains(permissionName));
                    } else {
                        appDetailsItem = new AppDetailsAppOpItem(op);
                    }
                    appDetailsItem.setReference(getAppOpReference(appDetailsItem.getOp()));
                    describeAppOp(getApplication(), appDetailsItem);
                    mAppOpItems.add(appDetailsItem);
                }
            } catch (Throwable e) {
                Log.e(TAG, e);
            }
        }
        filterAndSortItemsInternal(AppDetailsFragment.APP_OPS);
    }

    @NonNull
    private final MutableLiveData<List<AppDetailsItem<PermissionInfo>>> mUsesPermissions = new MutableLiveData<>();
    private final List<AppDetailsPermissionItem> mUsesPermissionItems = new ArrayList<>();

    @WorkerThread
    public void setUsesPermission(AppDetailsPermissionItem appDetailsPermissionItem) {
        AppDetailsPermissionItem permissionItem;
        synchronized (mUsesPermissionItems) {
            for (int i = 0; i < mUsesPermissionItems.size(); ++i) {
                permissionItem = mUsesPermissionItems.get(i);
                if (permissionItem.name.equals(appDetailsPermissionItem.name)) {
                    mUsesPermissionItems.set(i, appDetailsPermissionItem);
                    break;
                }
            }
        }
    }

    @SuppressLint("SwitchIntDef")
    @WorkerThread
    private void loadUsesPermissions() {
        synchronized (mUsesPermissionItems) {
            mUsesPermissionItems.clear();
            PackageInfo packageInfo = getPackageInfoInternal();
            if (packageInfo == null || packageInfo.requestedPermissions == null) {
                // No requested permissions
                mUsesPermissions.postValue(Collections.emptyList());
                return;
            }
            List<AppOpsManagerCompat.OpEntry> opEntries = ExUtils.requireNonNullElse(() -> AppOpsManagerCompat
                            .getConfiguredOpsForPackage(mAppOpsManager, packageInfo.packageName, packageInfo.applicationInfo.uid),
                    Collections.emptyList());
            for (int i = 0; i < packageInfo.requestedPermissions.length; ++i) {
                AppDetailsPermissionItem permissionItem = getPermissionItem(packageInfo.requestedPermissions[i],
                        (packageInfo.requestedPermissionsFlags[i] & PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0,
                        opEntries);
                if (permissionItem != null) {
                    mUsesPermissionItems.add(permissionItem);
                }
            }
        }
        filterAndSortItemsInternal(AppDetailsFragment.USES_PERMISSIONS);
    }

    @WorkerThread
    public List<String> getRawPermissions() {
        List<String> rawPermissions = new ArrayList<>();
        PackageInfo packageInfo = getPackageInfoInternal();
        if (packageInfo != null && packageInfo.requestedPermissions != null) {
            rawPermissions.addAll(Arrays.asList(packageInfo.requestedPermissions));
        }
        return rawPermissions;
    }

    @Nullable
    private AppDetailsPermissionItem getPermissionItem(@NonNull String permissionName, boolean isGranted,
                                                       @NonNull List<AppOpsManagerCompat.OpEntry> opEntries) {
        PackageInfo packageInfo = getPackageInfoInternal();
        if (packageInfo == null) return null;
        try {
            PermissionInfo permissionInfo = PermissionCompat.getPermissionInfo(permissionName,
                    packageInfo.packageName, PackageManager.GET_META_DATA);
            if (permissionInfo == null) {
                Log.d(TAG, "Couldn't fetch info for permission %s", permissionName);
                permissionInfo = new PermissionInfo();
                permissionInfo.name = permissionName;
            }
            int flags = permissionInfo.flags;
            int appOp = AppOpsManagerCompat.permissionToOpCode(permissionName);
            int permissionFlags;
            boolean appOpAllowed = false;
            if (!mExternalApk && SelfPermissions.checkGetGrantRevokeRuntimePermissions()) {
                permissionFlags = PermissionCompat.getPermissionFlags(
                        permissionName, packageInfo.packageName, mUserId);
            } else permissionFlags = PermissionCompat.FLAG_PERMISSION_NONE;
            if (!mExternalApk && appOp != AppOpsManagerCompat.OP_NONE) {
                int mode = AppOpsManagerCompat.getModeFromOpEntriesOrDefault(appOp, opEntries);
                appOpAllowed = mode == AppOpsManager.MODE_ALLOWED;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    appOpAllowed |= mode == AppOpsManager.MODE_FOREGROUND;
                }
            }
            int protection = PermissionInfoCompat.getProtection(permissionInfo);
            int protectionFlags = PermissionInfoCompat.getProtectionFlags(permissionInfo);
            Permission permission;
            if (protection == PermissionInfo.PROTECTION_DANGEROUS && PermUtils.systemSupportsRuntimePermissions()) {
                permission = new RuntimePermission(permissionName, isGranted, appOp, appOpAllowed, permissionFlags);
            } else if ((protectionFlags & PermissionInfo.PROTECTION_FLAG_DEVELOPMENT) != 0) {
                permission = new DevelopmentPermission(permissionName, isGranted, appOp, appOpAllowed, permissionFlags);
            } else {
                permission = new ReadOnlyPermission(permissionName, isGranted, appOp, appOpAllowed, permissionFlags);
            }
            AppDetailsPermissionItem appDetailsItem = new AppDetailsPermissionItem(permissionInfo, permission, flags);
            appDetailsItem.name = permissionName;
            try {
                appDetailsItem.label = PermissionTexts.shortLabel(getApplication(), permissionInfo);
                appDetailsItem.description = PermissionTexts.description(getApplication(), permissionInfo);
            } catch (RuntimeException e) {
                // The row still shows the permission without them
                Log.w(TAG, "Couldn't load the label of %s", e, permissionName);
            }
            appDetailsItem.setReference(getPermissionReference(permissionName));
            if (!mExternalApk && Manifest.permission.INTERNET.equals(permissionName)) {
                // Also puts a saved block back if the firewall has lost it
                appDetailsItem.internetAccess = InternetAccess.apply(packageInfo.packageName, mUserId);
            }
            return appDetailsItem;
        } catch (Throwable th) {
            Log.e(TAG, th);
            return null;
        }
    }

    @Nullable
    @WorkerThread
    private PermissionReferenceRule getPermissionReference(@NonNull String permissionName) {
        if (mExternalApk) return null;
        synchronized (mBlockerLocker) {
            waitForBlockerOrExit();
            if (mBlocker == null) return null;
            return mBlocker.getPermissionReference(permissionName);
        }
    }

    @Nullable
    @WorkerThread
    private AppOpReferenceRule getAppOpReference(int op) {
        if (mExternalApk) return null;
        synchronized (mBlockerLocker) {
            waitForBlockerOrExit();
            if (mBlocker == null) return null;
            return mBlocker.getAppOpReference(op);
        }
    }

    @NonNull
    private final MutableLiveData<List<AppDetailsItem<PermissionInfo>>> mPermissions = new MutableLiveData<>();
    private final List<AppDetailsItem<PermissionInfo>> mPermissionItems = new ArrayList<>();

    @WorkerThread
    private void loadPermissions() {
        synchronized (mPermissionItems) {
            mPermissionItems.clear();
            PackageInfo packageInfo = getPackageInfoInternal();
            if (packageInfo == null) {
                // No custom permissions
                mPermissions.postValue(new ArrayList<>(mPermissionItems));
                return;
            }
            Set<String> visitedPerms = new HashSet<>();
            if (packageInfo.permissions != null) {
                for (PermissionInfo permissionInfo : packageInfo.permissions) {
                    AppDetailsDefinedPermissionItem appDetailsItem = new AppDetailsDefinedPermissionItem(permissionInfo, false);
                    mPermissionItems.add(appDetailsItem);
                    visitedPerms.add(permissionInfo.name);
                }
            }
            if (packageInfo.activities != null) {
                for (ActivityInfo activityInfo : packageInfo.activities) {
                    if (activityInfo.permission != null && !visitedPerms.contains(activityInfo.permission)) {
                        try {
                            PermissionInfo permissionInfo = PermissionCompat.getPermissionInfo(activityInfo.permission,
                                    packageInfo.packageName, PackageManager.GET_META_DATA);
                            if (permissionInfo == null) {
                                Log.d(TAG, "Couldn't fetch info for permission %s", activityInfo.permission);
                                permissionInfo = new PermissionInfo();
                                permissionInfo.name = activityInfo.permission;
                            }
                            AppDetailsDefinedPermissionItem appDetailsItem = new AppDetailsDefinedPermissionItem(permissionInfo, true);
                            mPermissionItems.add(appDetailsItem);
                            visitedPerms.add(permissionInfo.name);
                        } catch (RemoteException e) {
                            Log.e(TAG, e);
                        }
                    }
                }
            }
            if (packageInfo.services != null) {
                for (ServiceInfo serviceInfo : packageInfo.services) {
                    if (serviceInfo.permission != null && !visitedPerms.contains(serviceInfo.permission)) {
                        try {
                            PermissionInfo permissionInfo = PermissionCompat.getPermissionInfo(serviceInfo.permission,
                                    packageInfo.packageName, PackageManager.GET_META_DATA);
                            if (permissionInfo == null) {
                                Log.d(TAG, "Couldn't fetch info for permission %s", serviceInfo.permission);
                                permissionInfo = new PermissionInfo();
                                permissionInfo.name = serviceInfo.permission;
                            }
                            AppDetailsDefinedPermissionItem appDetailsItem = new AppDetailsDefinedPermissionItem(permissionInfo, true);
                            mPermissionItems.add(appDetailsItem);
                            visitedPerms.add(permissionInfo.name);
                        } catch (RemoteException e) {
                            Log.e(TAG, e);
                        }
                    }
                }
            }
            if (packageInfo.providers != null) {
                for (ProviderInfo providerInfo : packageInfo.providers) {
                    if (providerInfo.readPermission != null && !visitedPerms.contains(providerInfo.readPermission)) {
                        try {
                            PermissionInfo permissionInfo = PermissionCompat.getPermissionInfo(providerInfo.readPermission,
                                    packageInfo.packageName, PackageManager.GET_META_DATA);
                            if (permissionInfo == null) {
                                Log.d(TAG, "Couldn't fetch info for permission %s", providerInfo.readPermission);
                                permissionInfo = new PermissionInfo();
                                permissionInfo.name = providerInfo.readPermission;
                            }
                            AppDetailsDefinedPermissionItem appDetailsItem = new AppDetailsDefinedPermissionItem(permissionInfo, true);
                            mPermissionItems.add(appDetailsItem);
                            visitedPerms.add(permissionInfo.name);
                        } catch (RemoteException e) {
                            Log.e(TAG, e);
                        }
                    }
                    if (providerInfo.writePermission != null && !visitedPerms.contains(providerInfo.writePermission)) {
                        try {
                            PermissionInfo permissionInfo = PermissionCompat.getPermissionInfo(providerInfo.writePermission,
                                    packageInfo.packageName, PackageManager.GET_META_DATA);
                            if (permissionInfo == null) {
                                Log.d(TAG, "Couldn't fetch info for permission %s", providerInfo.writePermission);
                                permissionInfo = new PermissionInfo();
                                permissionInfo.name = providerInfo.writePermission;
                            }
                            AppDetailsDefinedPermissionItem appDetailsItem = new AppDetailsDefinedPermissionItem(permissionInfo, true);
                            mPermissionItems.add(appDetailsItem);
                            visitedPerms.add(permissionInfo.name);
                        } catch (RemoteException e) {
                            Log.e(TAG, e);
                        }
                    }
                }
            }
            if (packageInfo.receivers != null) {
                for (ActivityInfo activityInfo : packageInfo.receivers) {
                    if (activityInfo.permission != null && !visitedPerms.contains(activityInfo.permission)) {
                        try {
                            PermissionInfo permissionInfo = PermissionCompat.getPermissionInfo(activityInfo.permission,
                                    packageInfo.packageName, PackageManager.GET_META_DATA);
                            if (permissionInfo == null) {
                                Log.d(TAG, "Couldn't fetch info for permission %s", activityInfo.permission);
                                permissionInfo = new PermissionInfo();
                                permissionInfo.name = activityInfo.permission;
                            }
                            AppDetailsDefinedPermissionItem appDetailsItem = new AppDetailsDefinedPermissionItem(permissionInfo, true);
                            mPermissionItems.add(appDetailsItem);
                            visitedPerms.add(permissionInfo.name);
                        } catch (RemoteException e) {
                            Log.e(TAG, e);
                        }
                    }
                }
            }
            mPermissions.postValue(filterAndSortPermissions(mPermissionItems));
        }
    }

    @NonNull
    private final MutableLiveData<List<AppDetailsFeatureItem>> mFeatures = new MutableLiveData<>();

    @WorkerThread
    private void loadFeatures() {
        List<AppDetailsFeatureItem> appDetailsItems = new ArrayList<>();
        PackageInfo packageInfo = getPackageInfoInternal();
        if (packageInfo == null || packageInfo.reqFeatures == null) {
            // No required features
            mFeatures.postValue(appDetailsItems);
            return;
        }
        for (FeatureInfo fi : packageInfo.reqFeatures) {
            if (fi.name == null) fi.name = AppDetailsFeatureItem.OPEN_GL_ES;
        }
        for (FeatureInfo featureInfo : packageInfo.reqFeatures) {
            String name = featureInfo.name;
            boolean isAvailable;
            if (name == null) {
                // At most, only one name could be null
                name = AppDetailsFeatureItem.OPEN_GL_ES;
                ActivityManager activityManager = (ActivityManager) getApplication().getSystemService(Context.ACTIVITY_SERVICE);
                int glEsVersion = activityManager.getDeviceConfigurationInfo().reqGlEsVersion;
                isAvailable = featureInfo.reqGlEsVersion <= glEsVersion;
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                isAvailable = mPackageManager.hasSystemFeature(featureInfo.name, featureInfo.version);
            } else {
                isAvailable = mPackageManager.hasSystemFeature(featureInfo.name);
            }
            AppDetailsFeatureItem appDetailsItem = new AppDetailsFeatureItem(featureInfo, isAvailable);
            appDetailsItems.add(appDetailsItem);
            appDetailsItem.name = name;
        }
        Collections.sort(appDetailsItems, (o1, o2) -> o1.name.compareToIgnoreCase(o2.name));
        mFeatures.postValue(appDetailsItems);
    }

    @NonNull
    private final MutableLiveData<List<AppDetailsItem<ConfigurationInfo>>> mConfigurations = new MutableLiveData<>();

    @WorkerThread
    private void loadConfigurations() {
        List<AppDetailsItem<ConfigurationInfo>> appDetailsItems = new ArrayList<>();
        PackageInfo packageInfo = getPackageInfoInternal();
        if (packageInfo != null && packageInfo.configPreferences != null) {
            for (ConfigurationInfo configurationInfo : packageInfo.configPreferences) {
                AppDetailsItem<ConfigurationInfo> appDetailsItem = new AppDetailsItem<>(configurationInfo);
                appDetailsItems.add(appDetailsItem);
            }
        }
        mConfigurations.postValue(appDetailsItems);
    }

    @NonNull
    private final MutableLiveData<List<AppDetailsItem<X509Certificate>>> mSignatures = new MutableLiveData<>();
    private ApkVerifier.Result mApkVerifierResult;

    @AnyThread
    public ApkVerifier.Result getApkVerifierResult() {
        return mApkVerifierResult;
    }

    @WorkerThread
    private void loadSignatures() {
        List<AppDetailsItem<X509Certificate>> appDetailsItems = new ArrayList<>();
        PackageInfo packageInfo = getPackageInfoInternal();
        if (packageInfo == null || mApkFile == null) {
            mSignatures.postValue(appDetailsItems);
            return;
        }
        try {
            File idsigFile = mApkFile.getIdsigFile();
            ApkVerifier.Builder builder = new ApkVerifier.Builder(mApkFile.getBaseEntry().getFile(false))
                    .setMaxCheckedPlatformVersion(Build.VERSION.SDK_INT);
            if (idsigFile != null) {
                builder.setV4SignatureFile(idsigFile);
            }
            ApkVerifier apkVerifier = builder.build();
            mApkVerifierResult = apkVerifier.verify();
            SignerInfo signerInfo = new SignerInfo(mApkVerifierResult);
            // Get signer certificates
            X509Certificate[] certificates = signerInfo.getCurrentSignerCerts();
            if (certificates != null) {
                for (X509Certificate certificate : certificates) {
                    AppDetailsItem<X509Certificate> item = new AppDetailsItem<>(certificate);
                    item.name = getApplication().getString(R.string.signer_certificate);
                    appDetailsItems.add(item);
                }
            } else {
                //noinspection ConstantConditions Null is deliberately set here to get at least one row
                appDetailsItems.add(new AppDetailsItem<>(null));
            }
            // Get source stamp certificate
            if (mApkVerifierResult.isSourceStampVerified()) {
                X509Certificate certificate = signerInfo.getSourceStampCert();
                if (certificate != null) {
                    AppDetailsItem<X509Certificate> item = new AppDetailsItem<>(certificate);
                    item.name = getApplication().getString(R.string.source_stamp_certificate);
                    appDetailsItems.add(item);
                }
            }
            // Get source lineage certificates
            certificates = signerInfo.getSignerCertsInLineage();
            if (certificates != null) {
                for (X509Certificate certificate : certificates) {
                    AppDetailsItem<X509Certificate> item = new AppDetailsItem<>(certificate);
                    item.name = getApplication().getString(R.string.lineage_certificate);
                    appDetailsItems.add(item);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, e);
        }
        mSignatures.postValue(appDetailsItems);
    }

    @NonNull
    private final MutableLiveData<List<AppDetailsLibraryItem<?>>> mSharedLibraries = new MutableLiveData<>();

    @WorkerThread
    private void loadSharedLibraries() {
        List<AppDetailsLibraryItem<?>> appDetailsItems = new ArrayList<>();
        PackageInfo packageInfo = getPackageInfoInternal();
        if (packageInfo == null || mApkFile == null) {
            mSharedLibraries.postValue(appDetailsItems);
            return;
        }
        // Add shared libraries including the static shared libraries (which are basically APK files)
        ApplicationInfo info = packageInfo.applicationInfo;
        if (info.sharedLibraryFiles != null) {
            for (String sharedLibrary : info.sharedLibraryFiles) {
                File sharedLib = new File(sharedLibrary);
                AppDetailsLibraryItem<?> appDetailsItem = null;
                if (sharedLib.exists() && sharedLib.getName().endsWith(".apk")) {
                    // APK file
                    PackageInfo packageArchiveInfo = mPackageManager.getPackageArchiveInfo(sharedLibrary, 0);
                    if (packageArchiveInfo != null) {
                        appDetailsItem = new AppDetailsLibraryItem<>(packageArchiveInfo);
                        appDetailsItem.name = packageArchiveInfo.applicationInfo.loadLabel(mPackageManager).toString();
                        appDetailsItem.type = "APK";
                    }
                }
                if (appDetailsItem == null) {
                    appDetailsItem = new AppDetailsLibraryItem<>(sharedLib);
                    appDetailsItem.name = sharedLib.getName();
                    appDetailsItem.type = sharedLibrary.endsWith(".so") ? "SO" : "JAR";
                }
                appDetailsItem.path = sharedLib;
                appDetailsItem.size = sharedLib.length();
                appDetailsItems.add(appDetailsItem);
            }
        }
        // Add native libraries (shared objects)
        List<ApkFile.Entry> entries = mApkFile.getEntries();
        for (ApkFile.Entry entry : entries) {
            if (entry.type == ApkFile.APK_BASE
                    || entry.type == ApkFile.APK_SPLIT_FEATURE
                    || entry.type == ApkFile.APK_SPLIT_ABI
                    || entry.type == ApkFile.APK_SPLIT_UNKNOWN) {
                // Scan for .so files
                NativeLibraries nativeLibraries;
                try {
                    // The file-backed parser also reports the exact ZIP data offset for
                    // uncompressed native entries. Fall back to the stream parser when a
                    // temporary file cannot be materialized.
                    nativeLibraries = new NativeLibraries(entry.getFile(false));
                } catch (IOException e) {
                    try (InputStream is = entry.getInputStream(false)) {
                        nativeLibraries = new NativeLibraries(is);
                    } catch (IOException streamException) {
                        Log.e(TAG, streamException);
                        continue;
                    }
                }
                try {
                    for (NativeLibraries.NativeLib nativeLib : nativeLibraries.getLibs()) {
                        AppDetailsLibraryItem<?> appDetailsItem = new AppDetailsLibraryItem<>(nativeLib);
                        appDetailsItem.name = nativeLib.getName();
                        if (nativeLib instanceof NativeLibraries.ElfLib) {
                            switch (((NativeLibraries.ElfLib) nativeLib).getType()) {
                                case NativeLibraries.ElfLib.TYPE_DYN:
                                    appDetailsItem.type = "SHARED";
                                    break;
                                case NativeLibraries.ElfLib.TYPE_EXEC:
                                    appDetailsItem.type = "EXEC";
                                    break;
                                default:
                                    appDetailsItem.type = "SO";
                            }
                        } else appDetailsItem.type = "⚠️";
                        appDetailsItems.add(appDetailsItem);
                    }
                } catch (Exception e) {
                    Log.e(TAG, e);
                }
            }
        }
        Collections.sort(appDetailsItems, (o1, o2) -> o1.name.compareToIgnoreCase(o2.name));
        mSharedLibraries.postValue(appDetailsItems);
    }

    @NonNull
    private final MutableLiveData<List<AppDetailsOverlayItem>> mOverlays = new MutableLiveData<>();

    @NonNull
    private final OverlayList<AppDetailsOverlayItem> mOverlayList = new OverlayList<>(this::filterAndSortOverlays,
            mOverlays::postValue);

    @WorkerThread
    private void loadOverlays() {
        long read = mOverlayList.startRead();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || mPackageName == null || mExternalApk
                || !SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.CHANGE_OVERLAY_PACKAGES)) {
            mOverlayList.finishRead(read, Collections.emptyList());
            return;
        }
        final List<OverlayInfo> overlays = ExUtils.requireNonNullElse(() -> OverlayManagerCompact
                        .getOverlayManager().getOverlayInfosForTarget(mPackageName, mUserId),
                Collections.emptyList());
        List<AppDetailsOverlayItem> overlayItems = new ArrayList<>(overlays.size());
        for (OverlayInfo overlay : overlays) {
            overlayItems.add(new AppDetailsOverlayItem(overlay));
        }
        mOverlayList.finishRead(read, overlayItems);
    }

    @SuppressLint({"SwitchIntDef", "WrongThreadInterprocedural"}) // The Overlays tab offers only these two sorts. AdvancedSearchView's matcher is pure and does not touch the widget.
    @NonNull
    private List<AppDetailsOverlayItem> filterAndSortOverlays(@NonNull List<AppDetailsOverlayItem> all) {
        List<AppDetailsOverlayItem> appDetailsItems;
        if (!TextUtils.isEmpty(mSearchQuery)) {
            appDetailsItems = AdvancedSearchView.matches(mSearchQuery, all,
                    (ChoiceGenerator<AppDetailsOverlayItem>) item -> lowercaseIfNotRegex(item.name,
                            mSearchType), mSearchType);
        } else appDetailsItems = all;
        Collections.sort(appDetailsItems, (o1, o2) -> {
            switch (mSortOrderOverlays) {
                case AppDetailsFragment.SORT_BY_NAME:
                    return o1.name.compareToIgnoreCase(o2.name);
                case AppDetailsFragment.SORT_BY_PRIORITY:
                    // Android 8 has overlays but doesn't report their priority
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                        return 0;
                    }
                    return Integer.compare(o1.getPriority(), o2.getPriority());
            }
            return 0;
        });
        return appDetailsItems;
    }

    @NonNull
    private final OverlayToggler mOverlayToggler = new OverlayToggler(command -> mExecutor.execute(command),
            this::applyOverlayState, this::loadOverlays);

    /**
     * Turns an overlay on or off, then shows every overlay's state as the overlay manager reports
     * it, whether the change went through or not.
     *
     * @return {@code false} when this overlay is still being changed, in which case nothing is done
     */
    @AnyThread
    public boolean setOverlayEnabled(@NonNull String overlayPackage, boolean enable) {
        return mOverlayToggler.setEnabled(overlayPackage, enable, success -> {
            if (!success) {
                ThreadUtils.postOnMainThread(() -> UIUtils.displayShortToast(R.string.failed));
            }
        });
    }

    @AnyThread
    public boolean isOverlayChanging(@NonNull String overlayPackage) {
        return mOverlayToggler.isChanging(overlayPackage);
    }

    @WorkerThread
    private boolean applyOverlayState(@NonNull String overlayPackage, boolean enable) throws RemoteException {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return false;
        }
        return OverlayManagerCompact.getOverlayManager().setEnabled(overlayPackage, enable, mUserId);
    }

    /**
     * Helper class to look for interesting changes to the installed apps
     * so that the loader can be updated.
     */
    public static class PackageIntentReceiver extends PackageChangeReceiver {
        final AppDetailsViewModel mModel;
        volatile boolean mPauseWatcher = false;
        int mChangeCount = 0;

        public PackageIntentReceiver(@NonNull AppDetailsViewModel model) {
            super(model.getApplication());
            mModel = model;
        }

        public void resumeWatcher() {
            if (mChangeCount > 0) {
                mChangeCount = 0;
                mModel.setPackageChanged();
            }
            mPauseWatcher = false;
        }

        public void pauseWatcher() {
            mChangeCount = 0;
            mPauseWatcher = true;
        }

        @Override
        @WorkerThread
        protected void onPackageChanged(Intent intent, @Nullable Integer uid, @Nullable String[] packages) {
            boolean packageChanged = false;
            if (uid != null) {
                if (mModel.mPackageInfo != null && mModel.mPackageInfo.applicationInfo.uid == uid) {
                    Log.d(TAG, "Package is changed.");
                    packageChanged = true;
                }
            } else if (packages != null) {
                for (String packageName : packages) {
                    if (packageName.equals(mModel.mPackageName)) {
                        Log.d(TAG, "Package availability changed.");
                        packageChanged = true;
                        break;
                    }
                }
            }
            if (packageChanged) {
                if (mPauseWatcher) {
                    ++mChangeCount;
                } else mModel.setPackageChanged();
            }
        }
    }
}
