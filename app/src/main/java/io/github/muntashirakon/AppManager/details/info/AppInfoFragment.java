// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static io.github.muntashirakon.AppManager.compat.ApplicationInfoCompat.HIDDEN_API_ENFORCEMENT_BLACK;
import static io.github.muntashirakon.AppManager.compat.ApplicationInfoCompat.HIDDEN_API_ENFORCEMENT_DEFAULT;
import static io.github.muntashirakon.AppManager.compat.ApplicationInfoCompat.HIDDEN_API_ENFORCEMENT_DISABLED;
import static io.github.muntashirakon.AppManager.compat.ApplicationInfoCompat.HIDDEN_API_ENFORCEMENT_ENABLED;
import static io.github.muntashirakon.AppManager.compat.ApplicationInfoCompat.HIDDEN_API_ENFORCEMENT_JUST_WARN;
import static io.github.muntashirakon.AppManager.compat.ManifestCompat.permission.TERMUX_RUN_COMMAND;
import static io.github.muntashirakon.AppManager.utils.UIUtils.displayLongToast;
import static io.github.muntashirakon.AppManager.utils.UIUtils.displayShortToast;
import static io.github.muntashirakon.AppManager.utils.UIUtils.getBitmapFromDrawable;
import static io.github.muntashirakon.AppManager.utils.UIUtils.getDimmedBitmap;
import static io.github.muntashirakon.AppManager.utils.UIUtils.getSmallerText;
import static io.github.muntashirakon.AppManager.utils.UIUtils.getStyledKeyValue;
import static io.github.muntashirakon.AppManager.utils.Utils.openAsFolderInFM;

import android.Manifest;
import android.annotation.UserIdInt;
import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.app.ApplicationStartInfo;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.system.Os;
import android.system.OsConstants;
import android.os.Bundle;
import android.os.UserHandleHidden;
import android.provider.Settings;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.util.Pair;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.DrawableRes;
import androidx.annotation.GuardedBy;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.annotation.StringRes;
import androidx.annotation.UiThread;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;
import androidx.appcompat.app.AlertDialog;
import androidx.collection.ArrayMap;
import androidx.core.content.ContextCompat;
import androidx.core.content.pm.PackageInfoCompat;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.snackbar.Snackbar;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Set;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Future;

import io.github.muntashirakon.AppManager.BuildConfig;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.permission.RestrictedSettingsDetector;
import io.github.muntashirakon.AppManager.accessibility.AccessibilityMultiplexer;
import io.github.muntashirakon.AppManager.accessibility.BaseAccessibilityService;
import io.github.muntashirakon.AppManager.accessibility.NoRootAccessibilityService;
import io.github.muntashirakon.AppManager.apk.ApkFile;
import io.github.muntashirakon.AppManager.apk.ApkSource;
import io.github.muntashirakon.AppManager.apk.ApkUtils;
import io.github.muntashirakon.AppManager.apk.behavior.FreezeUnfreeze;
import io.github.muntashirakon.AppManager.apk.dexopt.DexOptDialog;
import io.github.muntashirakon.AppManager.apk.behavior.FreezeUnfreezeShortcutInfo;
import io.github.muntashirakon.AppManager.apk.installer.AppArchiveManager;
import io.github.muntashirakon.AppManager.apk.installer.PackageInstallerActivity;
import io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat;
import io.github.muntashirakon.AppManager.apk.splitapk.SplitApkExporter;
import io.github.muntashirakon.AppManager.apk.signing.SignerInfo;
import io.github.muntashirakon.AppManager.apk.whatsnew.WhatsNewDialogFragment;
import io.github.muntashirakon.AppManager.backup.dialog.BackupRestoreDialogFragment;
import io.github.muntashirakon.AppManager.batchops.BatchOpsManager;
import io.github.muntashirakon.AppManager.batchops.BatchOpsService;
import io.github.muntashirakon.AppManager.batchops.BatchQueueItem;
import io.github.muntashirakon.AppManager.batchops.SystemUninstallFallback;
import io.github.muntashirakon.AppManager.batchops.struct.BatchUninstallOptions;
import io.github.muntashirakon.AppManager.compat.ActivityManagerCompat;
import io.github.muntashirakon.AppManager.compat.ApplicationInfoCompat;
import io.github.muntashirakon.AppManager.compat.AppLocaleManagerCompat;
import io.github.muntashirakon.AppManager.compat.DeveloperVerificationCompat;
import io.github.muntashirakon.AppManager.compat.DeviceIdleManagerCompat;
import io.github.muntashirakon.AppManager.compat.DomainVerificationManagerCompat;
import io.github.muntashirakon.AppManager.compat.InstallSourceInfoCompat;
import io.github.muntashirakon.AppManager.compat.JobSchedulerCompat;
import io.github.muntashirakon.AppManager.compat.ManifestCompat;
import io.github.muntashirakon.AppManager.compat.NetworkPolicyManagerCompat;
import io.github.muntashirakon.AppManager.compat.PackageInfoCompat2;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.compat.SensorServiceCompat;
import io.github.muntashirakon.AppManager.crypto.auth.ActionAuthGate;
import io.github.muntashirakon.AppManager.debloat.BloatwareDetailsDialog;
import io.github.muntashirakon.AppManager.debloat.DebloatObject;
import io.github.muntashirakon.AppManager.details.AppDetailsActivity;
import io.github.muntashirakon.AppManager.details.AppDetailsFragment;
import io.github.muntashirakon.AppManager.details.AppDetailsViewModel;
import io.github.muntashirakon.AppManager.details.manifest.ManifestViewerActivity;
import io.github.muntashirakon.AppManager.details.struct.AppDetailsItem;
import io.github.muntashirakon.AppManager.fm.FmProvider;
import io.github.muntashirakon.AppManager.fm.dialogs.OpenWithDialogFragment;
import io.github.muntashirakon.AppManager.logcat.LogViewerActivity;
import io.github.muntashirakon.AppManager.logcat.struct.SearchCriteria;
import io.github.muntashirakon.AppManager.history.ops.DestructiveActionConfirmation;
import io.github.muntashirakon.AppManager.history.ops.MutationRecorder;
import io.github.muntashirakon.AppManager.history.ops.MutationState;
import io.github.muntashirakon.AppManager.history.ops.OpHistoryManager;
import io.github.muntashirakon.AppManager.history.ops.OperationJournalMetadata;
import io.github.muntashirakon.AppManager.history.ops.SingleAppActionHistoryItem;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.magisk.MagiskDenyList;
import io.github.muntashirakon.AppManager.magisk.MagiskHide;
import io.github.muntashirakon.AppManager.magisk.MagiskProcess;
import io.github.muntashirakon.AppManager.profiles.AddToProfileDialogFragment;
import io.github.muntashirakon.AppManager.rules.RulesTypeSelectionDialogFragment;
import io.github.muntashirakon.AppManager.rules.compontents.ComponentsBlocker;
import io.github.muntashirakon.AppManager.rules.struct.ComponentRule;
import io.github.muntashirakon.AppManager.runner.Runner;
import io.github.muntashirakon.AppManager.runner.RunnerUtils;
import io.github.muntashirakon.AppManager.scanner.ScannerActivity;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.tags.AppNoteStore;
import io.github.muntashirakon.AppManager.tags.AppTagStore;
import io.github.muntashirakon.AppManager.self.imagecache.ImageLoader;
import io.github.muntashirakon.AppManager.settings.FeatureController;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.settings.SettingsActivity;
import io.github.muntashirakon.AppManager.shizuku.ShizukuBridge;
import io.github.muntashirakon.AppManager.shortcut.AppActionShortcutInfo;
import io.github.muntashirakon.AppManager.shortcut.ForceStopTileController;
import io.github.muntashirakon.AppManager.shortcut.ForceStopTileService;
import io.github.muntashirakon.AppManager.sharedpref.SharedPrefsActivity;
import io.github.muntashirakon.AppManager.shortcut.CreateShortcutDialogFragment;
import io.github.muntashirakon.AppManager.ssaid.ChangeSsaidDialog;
import io.github.muntashirakon.AppManager.types.PackageSizeInfo;
import io.github.muntashirakon.AppManager.types.UserPackagePair;
import io.github.muntashirakon.AppManager.terminal.TermuxBridge;
import io.github.muntashirakon.AppManager.terminal.TermuxDialogs;
import io.github.muntashirakon.AppManager.uri.GrantUriUtils;
import android.app.usage.UsageStatsManager;

import io.github.muntashirakon.AppManager.compat.UsageStatsManagerCompat;
import io.github.muntashirakon.AppManager.usage.AppUsageStatsManager;
import io.github.muntashirakon.AppManager.users.UserInfo;
import io.github.muntashirakon.AppManager.users.Users;
import io.github.muntashirakon.AppManager.utils.ArrayUtils;
import io.github.muntashirakon.AppManager.utils.BetterActivityResult;
import io.github.muntashirakon.AppManager.utils.ClipboardUtils;
import io.github.muntashirakon.AppManager.utils.ContextUtils;
import io.github.muntashirakon.AppManager.utils.DateUtils;
import io.github.muntashirakon.AppManager.utils.DigestUtils;
import io.github.muntashirakon.AppManager.utils.ExUtils;
import io.github.muntashirakon.AppManager.utils.ExportFilenameUtils;
import io.github.muntashirakon.AppManager.utils.FreezeUtils;
import io.github.muntashirakon.AppManager.utils.IntentUtils;
import io.github.muntashirakon.AppManager.utils.KeyStoreUtils;
import io.github.muntashirakon.AppManager.utils.LangUtils;
import io.github.muntashirakon.AppManager.utils.MimeTypeUtils;
import io.github.muntashirakon.AppManager.utils.PackageUtils;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.AppManager.utils.Utils;
import io.github.muntashirakon.AppManager.utils.appearance.ColorCodes;
import io.github.muntashirakon.dialog.DialogTitleBuilder;
import io.github.muntashirakon.dialog.ScrollableDialogBuilder;
import io.github.muntashirakon.dialog.SearchableFlagsDialogBuilder;
import io.github.muntashirakon.dialog.SearchableItemsDialogBuilder;
import io.github.muntashirakon.dialog.SearchableMultiChoiceDialogBuilder;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;
import io.github.muntashirakon.widget.SwipeRefreshLayout;

public class AppInfoFragment extends Fragment implements SwipeRefreshLayout.OnRefreshListener, MenuProvider {
    public static final String TAG = "AppInfoFragment";

    private static final String PACKAGE_NAME_AURORA_STORE = "com.aurora.store";
    private static final String OPERATION_NET_POLICY = "net_policy";

    private PackageManager mPackageManager;
    private String mPackageName;
    private int mUserId;
    @Nullable
    private String mInstallerPackageName;
    private PackageInfo mPackageInfo;
    @Nullable
    private PackageInfo mInstalledPackageInfo;
    private AppDetailsActivity mActivity;
    private ApplicationInfo mApplicationInfo;
    private ViewGroup mHorizontalLayout;
    private ViewGroup mTagCloud;
    private SwipeRefreshLayout mSwipeRefresh;
    private CharSequence mAppLabel;
    @Nullable
    private BroadcastReceiver mUninstallResultReceiver;
    private LinearProgressIndicator mProgressIndicator;
    /** Each request is made once per screen however often the list is rebuilt. Main thread only. */
    private boolean mAskedForUsageAccess;
    private boolean mAskedForPhoneState;
    private AppDetailsViewModel mMainModel;
    private AppInfoViewModel mAppInfoModel;
    private AppInfoRecyclerAdapter mAdapter;
    // Headers
    private TextView mLabelView;
    private TextView mPackageNameView;
    private TextView mVersionView;
    private ImageView mIconView;
    private MaterialCardView mTrackerCtaCard;
    private TextView mTrackerCtaTitle;
    private TextView mTrackerCtaSubtitle;
    private MaterialButton mTrackerCtaAction;
    private MaterialCardView mPermsCtaCard;
    private TextView mPermsCtaTitle;
    private TextView mPermsCtaSubtitle;
    private MaterialButton mPermsCtaAction;
    private MaterialCardView mNoteCard;
    private TextView mNoteBody;
    private MaterialButton mNoteAction;
    private List<MagiskProcess> mMagiskHiddenProcesses;
    private List<MagiskProcess> mMagiskDeniedProcesses;
    private Future<?> mTagCloudFuture;
    private Future<?> mActionsFuture;
    private Future<?> mListFuture;
    // Accessed on the main thread, including when delivering a completed list.
    private int mListGeneration;
    private Future<?> mMenuPreparationResult;

    private boolean mIsExternalApk;
    private boolean mIsDataOnlyPackage;
    private int mLoadedItemCount;
    // The latest App Info, kept so a result that arrives later can redraw the list with it
    @Nullable
    private volatile AppInfoViewModel.AppInfo mLastAppInfo;
    @Nullable
    private volatile AppInfoViewModel.ApkContents mApkContents;
    @Nullable
    private volatile Integer mTvSupport;
    @Nullable
    private volatile AppInfoViewModel.MediaCapture mMediaCapture;

    @GuardedBy("mListItems")
    private final List<ListItem> mListItems = new ArrayList<>();
    private final BetterActivityResult<String, Uri> mExport = BetterActivityResult
            .registerForActivityResult(this, new ActivityResultContracts.CreateDocument("*/*"));
    private final BetterActivityResult<String, Boolean> mRequestPerm = BetterActivityResult
            .registerForActivityResult(this, new ActivityResultContracts.RequestPermission());
    private final BetterActivityResult<Intent, ActivityResult> mActivityLauncher = BetterActivityResult
            .registerActivityForResult(this);

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mAppInfoModel = new ViewModelProvider(this).get(AppInfoViewModel.class);
        mMainModel = new ViewModelProvider(requireActivity()).get(AppDetailsViewModel.class);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.pager_app_info, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mActivity = (AppDetailsActivity) requireActivity();
        mAppInfoModel.setMainModel(mMainModel);
        mPackageManager = mActivity.getPackageManager();
        // Swipe refresh
        mSwipeRefresh = view.findViewById(R.id.swipe_refresh);
        mSwipeRefresh.setOnRefreshListener(this);
        // Recycler view
        RecyclerView recyclerView = view.findViewById(android.R.id.list);
        recyclerView.setLayoutManager(new LinearLayoutManager(mActivity));
        // Horizontal view
        mHorizontalLayout = view.findViewById(R.id.horizontal_layout);
        // Progress indicator
        mProgressIndicator = view.findViewById(R.id.progress_linear);
        mProgressIndicator.setVisibilityAfterHide(View.GONE);
        showProgressIndicator(true);
        // Header
        mTagCloud = view.findViewById(R.id.tag_cloud);
        mLabelView = view.findViewById(R.id.label);
        mPackageNameView = view.findViewById(R.id.packageName);
        mIconView = view.findViewById(R.id.icon);
        mVersionView = view.findViewById(R.id.version);
        mTrackerCtaCard = view.findViewById(R.id.tracker_cta_card);
        mTrackerCtaTitle = view.findViewById(R.id.tracker_cta_title);
        mTrackerCtaSubtitle = view.findViewById(R.id.tracker_cta_subtitle);
        mTrackerCtaAction = view.findViewById(R.id.tracker_cta_action);
        mPermsCtaCard = view.findViewById(R.id.perms_cta_card);
        mPermsCtaTitle = view.findViewById(R.id.perms_cta_title);
        mPermsCtaSubtitle = view.findViewById(R.id.perms_cta_subtitle);
        mPermsCtaAction = view.findViewById(R.id.perms_cta_action);
        mNoteCard = view.findViewById(R.id.app_note_card);
        mNoteBody = view.findViewById(R.id.app_note_body);
        mNoteAction = view.findViewById(R.id.app_note_action);
        mAdapter = new AppInfoRecyclerAdapter(requireContext());
        recyclerView.setAdapter(mAdapter);
        mActivity.addMenuProvider(this, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
        TermuxDialogs.observeRefusals(getViewLifecycleOwner(), mActivity);
        // Set observer
        mMainModel.get(AppDetailsFragment.APP_INFO).observe(getViewLifecycleOwner(), appDetailsItems -> {
            mLoadedItemCount = 0;
            if (appDetailsItems == null || appDetailsItems.isEmpty() || !mMainModel.isPackageExist()) {
                showProgressIndicator(false);
                return;
            }
            ++mLoadedItemCount;
            AppDetailsItem<?> appDetailsItem = appDetailsItems.get(0);
            mPackageInfo = (PackageInfo) appDetailsItem.item;
            mApplicationInfo = mPackageInfo.applicationInfo;
            mPackageName = appDetailsItem.name;
            mUserId = mMainModel.getUserId();
            mInstalledPackageInfo = mMainModel.getInstalledPackageInfo();
            mIsExternalApk = mMainModel.isExternalApk();
            mIsDataOnlyPackage = mMainModel.isDataOnlyPackage();
            if (!mIsExternalApk) {
                mInstallerPackageName = PackageManagerCompat.getInstallerPackageName(mPackageName, mUserId);
            }
            // Set icon
            ImageLoader.getInstance().displayImage(mPackageName, mApplicationInfo, mIconView);
            // Set package name
            mPackageNameView.setText(mPackageName);
            mPackageNameView.setOnClickListener(v ->
                    Utils.copyToClipboard(ContextUtils.getContext(), "Package name", mPackageName));
            // Set App Version
            CharSequence version = getString(R.string.version_name_with_code, mPackageInfo.versionName, PackageInfoCompat.getLongVersionCode(mPackageInfo));
            mVersionView.setText(version);
            setupNoteCard();
            // Load app label
            mAppInfoModel.loadAppLabel(mApplicationInfo);
            // Load tag cloud
            mAppInfoModel.loadTagCloud(mPackageInfo, mIsExternalApk);
            // Load horizontal actions
            setupHorizontalActions();
            // Load other info
            mAppInfoModel.loadAppInfo(mPackageInfo, mIsExternalApk);
            mAppInfoModel.loadApkSha256(mApplicationInfo);
            mAppInfoModel.loadApkContents(mPackageInfo, mIsExternalApk);
            mAppInfoModel.loadTvSupport(mPackageInfo, mIsExternalApk);
            mAppInfoModel.loadMediaCapture(mPackageInfo, mIsExternalApk);
        });
        mAppInfoModel.getAppLabel().observe(getViewLifecycleOwner(), appLabel -> {
            ++mLoadedItemCount;
            if (mLoadedItemCount >= 4) {
                showProgressIndicator(false);
            }
            mAppLabel = appLabel;
            // Set Application Name, aka Label
            mLabelView.setText(mAppLabel);
        });
        mMainModel.getFreezeTypeLiveData().observe(getViewLifecycleOwner(), freezeType -> {
            int freezeTypeN = Optional.ofNullable(freezeType)
                    .orElse(Prefs.Blocking.getDefaultFreezingMethod());
            showFreezeDialog(freezeTypeN, freezeType != null);
        });
        mMainModel.getIsPackageExistLiveData().observe(getViewLifecycleOwner(), isPackageExist -> {
            if (mHorizontalLayout == null) return;
            if (!isPackageExist) {
                mHorizontalLayout.removeAllViews();
                mHorizontalLayout.setVisibility(View.GONE);
            } else if (mHorizontalLayout.getVisibility() == View.GONE) {
                mHorizontalLayout.setVisibility(View.VISIBLE);
                setupHorizontalActions();
            }
        });
        mIconView.setOnClickListener(v -> {
            ThreadUtils.postOnBackgroundThread(() -> {
                String data = ClipboardUtils.readHashValueFromClipboard(ContextUtils.getContext());
                if (data != null) {
                    SignerInfo signerInfo = PackageUtils.getSignerInfo(mPackageInfo, mIsExternalApk);
                    if (signerInfo != null) {
                        X509Certificate[] certs = signerInfo.getCurrentSignerCerts();
                        if (certs != null && certs.length == 1) {
                            try {
                                Pair<String, String>[] digests = DigestUtils.getDigests(certs[0].getEncoded());
                                for (Pair<String, String> digest : digests) {
                                    if (digest.second.equals(data)) {
                                        if (digest.first.equals(DigestUtils.MD5) || digest.first.equals(DigestUtils.SHA_1)) {
                                            ThreadUtils.postOnMainThread(() -> displayLongToast(R.string.verified_using_unreliable_hash));
                                        } else
                                            ThreadUtils.postOnMainThread(() -> displayLongToast(R.string.verified));
                                        return;
                                    }
                                }
                            } catch (CertificateEncodingException ignore) {
                            }
                        }
                    }
                    ThreadUtils.postOnMainThread(() -> displayLongToast(R.string.not_verified));
                }
            });
        });
        mAppInfoModel.getTagCloud().observe(getViewLifecycleOwner(), this::setupTagCloud);
        mAppInfoModel.getAppInfo().observe(getViewLifecycleOwner(), this::setupVerticalView);
        mAppInfoModel.getApkSha256().observe(getViewLifecycleOwner(), this::setApkSha256);
        mAppInfoModel.getApkContents().observe(getViewLifecycleOwner(), apkContents -> {
            mApkContents = apkContents;
            refreshVerticalView();
        });
        mAppInfoModel.getTvSupport().observe(getViewLifecycleOwner(), tvSupport -> {
            mTvSupport = tvSupport;
            refreshVerticalView();
        });
        mAppInfoModel.getMediaCapture().observe(getViewLifecycleOwner(), mediaCapture -> {
            mMediaCapture = mediaCapture;
            refreshVerticalView();
        });
        mAppInfoModel.getInstallExistingResult().observe(getViewLifecycleOwner(), statusMessagePair ->
                new MaterialAlertDialogBuilder(requireActivity())
                        .setTitle(mAppLabel)
                        .setIcon(mApplicationInfo.loadIcon(mPackageManager))
                        .setMessage(statusMessagePair.second)
                        .setNegativeButton(R.string.close, null)
                        .show());
        mMainModel.getTagsAlteredLiveData().observe(getViewLifecycleOwner(), altered -> {
            // Reload tag cloud
            mAppInfoModel.loadTagCloud(mPackageInfo, mIsExternalApk);
            setupNoteCard();
        });
    }

    @Override
    public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
        if (mMainModel != null && !mMainModel.isExternalApk()) {
            inflater.inflate(R.menu.fragment_app_info_actions, menu);
        }
    }

    @Override
    public void onPrepareMenu(@NonNull Menu menu) {
        if (mIsExternalApk) return;
        MenuItem magiskHideMenu = menu.findItem(R.id.action_magisk_hide);
        MenuItem magiskDenyListMenu = menu.findItem(R.id.action_magisk_denylist);
        MenuItem openInTermuxMenu = menu.findItem(R.id.action_open_in_termux);
        MenuItem runInTermuxMenu = menu.findItem(R.id.action_run_in_termux);
        MenuItem batteryOptMenu = menu.findItem(R.id.action_battery_opt);
        MenuItem sensorsMenu = menu.findItem(R.id.action_sensor);
        MenuItem netPolicyMenu = menu.findItem(R.id.action_net_policy);
        MenuItem installMenu = menu.findItem(R.id.action_install);
        MenuItem optimizeMenu = menu.findItem(R.id.action_optimize);
        MenuItem hideMenu = menu.findItem(R.id.action_hide);
        if (hideMenu != null) {
            // The rail offers Unhide for a hidden app; Hide lives here
            hideMenu.setVisible(mApplicationInfo != null && !ApplicationInfoCompat.isStaticSharedLibrary(mApplicationInfo)
                    && !ApplicationInfoCompat.isHidden(mApplicationInfo)
                    && SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.MANAGE_USERS));
        }
        mMenuPreparationResult = ThreadUtils.postOnBackgroundThread(() -> {
            boolean magiskHideAvailable = MagiskHide.available();
            boolean magiskDenyListAvailable = MagiskDenyList.available();
            // Termux asks for root itself, so this only needs to know root is there
            boolean rootAvailable = RunnerUtils.hasRootWithoutAsking();
            if (ThreadUtils.isInterrupted()) {
                return;
            }
            ThreadUtils.postOnMainThread(() -> {
                if (magiskHideMenu != null) {
                    magiskHideMenu.setVisible(magiskHideAvailable);
                }
                if (magiskDenyListMenu != null) {
                    magiskDenyListMenu.setVisible(magiskDenyListAvailable);
                }
                if (openInTermuxMenu != null) {
                    openInTermuxMenu.setVisible(rootAvailable);
                }
            });
        });
        boolean isDebuggable;
        if (mApplicationInfo != null) {
            isDebuggable = (mApplicationInfo.flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        } else isDebuggable = false;
        if (runInTermuxMenu != null) {
            runInTermuxMenu.setVisible(isDebuggable);
        }
        if (batteryOptMenu != null) {
            batteryOptMenu.setVisible(true);
        }
        if (sensorsMenu != null) {
            sensorsMenu.setVisible(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    && SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.MANAGE_SENSORS));
        }
        if (netPolicyMenu != null) {
            netPolicyMenu.setVisible(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N);
        }
        if (installMenu != null) {
            installMenu.setVisible(Users.getUsersIds().length > 1 && SelfPermissions.canInstallExistingPackages());
        }
        if (optimizeMenu != null) {
            optimizeMenu.setVisible(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                    && (SelfPermissions.isSystemOrRootOrShell() || BuildConfig.APPLICATION_ID.equals(mInstallerPackageName)));
        }
    }

    @Override
    public boolean onMenuItemSelected(@NonNull MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == R.id.action_refresh_detail) {
            refreshDetails();
        } else if (itemId == R.id.action_customize_action_rail) {
            showActionRailPreferenceDialog();
        } else if (itemId == R.id.action_share_apk) {
            shareApkWithDeviceSpecificWarning();
        } else if (itemId == R.id.action_backup) {
            if (mMainModel == null) return true;
            BackupRestoreDialogFragment fragment = BackupRestoreDialogFragment.getInstanceWithPref(
                    Collections.singletonList(new UserPackagePair(mPackageName, mUserId)), mUserId);
            fragment.setOnActionBeginListener(mode -> showProgressIndicator(true));
            fragment.setOnActionCompleteListener((mode, failedPackages) -> {
                showProgressIndicator(false);
                mMainModel.getTagsAlteredLiveData().setValue(true);
            });
            fragment.show(getParentFragmentManager(), BackupRestoreDialogFragment.TAG);
        } else if (itemId == R.id.action_per_app_rollback) {
            showPerAppRollbackConfirmation();
        } else if (itemId == R.id.action_view_settings) {
            openAndroidAppInfo();
        } else if (itemId == R.id.action_hide) {
            if (BuildConfig.APPLICATION_ID.equals(mPackageName)) {
                // Hiding this app hides the screen that would unhide it
                new MaterialAlertDialogBuilder(mActivity)
                        .setMessage(R.string.hide_app_confirmation)
                        .setPositiveButton(R.string.yes, (d, w) -> hide(true))
                        .setNegativeButton(R.string.no, null)
                        .show();
            } else hide(true);
        } else if (itemId == R.id.action_edit_tags) {
            showEditTagsDialog();
        } else if (itemId == R.id.action_memory_snapshot) {
            showMemorySnapshot();
        } else if (itemId == R.id.action_export_trace) {
            showPerfettoTraceCapture();
        } else if (itemId == R.id.action_record_cpu_profile) {
            showCpuProfileCapture();
        } else if (itemId == R.id.action_export_blocking_rules) {
            final String fileName = ExportFilenameUtils.buildTimestampedFileName(mActivity,
                    "app_manager_rules_export-", ".am.tsv", System.currentTimeMillis());
            mExport.launch(fileName, uri -> {
                if (uri == null || mMainModel == null) {
                    // Back button pressed.
                    return;
                }
                RulesTypeSelectionDialogFragment dialogFragment = new RulesTypeSelectionDialogFragment();
                Bundle exportArgs = new Bundle();
                ArrayList<String> packages = new ArrayList<>();
                packages.add(mPackageName);
                exportArgs.putInt(RulesTypeSelectionDialogFragment.ARG_MODE, RulesTypeSelectionDialogFragment.MODE_EXPORT);
                exportArgs.putParcelable(RulesTypeSelectionDialogFragment.ARG_URI, uri);
                exportArgs.putStringArrayList(RulesTypeSelectionDialogFragment.ARG_PKG, packages);
                exportArgs.putIntArray(RulesTypeSelectionDialogFragment.ARG_USERS, new int[]{mUserId});
                dialogFragment.setArguments(exportArgs);
                dialogFragment.show(mActivity.getSupportFragmentManager(), RulesTypeSelectionDialogFragment.TAG);
            });
        } else if (itemId == R.id.action_open_in_termux) {
            if (SelfPermissions.checkSelfPermission(TERMUX_RUN_COMMAND)) {
                openInTermux();
            } else {
                mRequestPerm.launch(TERMUX_RUN_COMMAND, granted -> {
                    if (granted) openInTermux();
                    else TermuxDialogs.showSetupSteps(mActivity);
                });
            }
        } else if (itemId == R.id.action_run_in_termux) {
            if (SelfPermissions.checkSelfPermission(TERMUX_RUN_COMMAND)) {
                runInTermux();
            } else {
                mRequestPerm.launch(TERMUX_RUN_COMMAND, granted -> {
                    if (granted) runInTermux();
                    else TermuxDialogs.showSetupSteps(mActivity);
                });
            }
        } else if (itemId == R.id.action_magisk_hide) {
            displayMagiskHideDialog();
        } else if (itemId == R.id.action_magisk_denylist) {
            displayMagiskDenyListDialog();
        } else if (itemId == R.id.action_battery_opt) {
            if (SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.DEVICE_POWER)) {
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.battery_optimization)
                        .setMessage(R.string.choose_what_to_do)
                        .setPositiveButton(R.string.enable, (dialog, which) -> {
                            if (DeviceIdleManagerCompat.enableBatteryOptimization(mPackageName)) {
                                UIUtils.displayShortToast(R.string.done);
                                mMainModel.getTagsAlteredLiveData().setValue(true);
                            } else {
                                UIUtils.displayShortToast(R.string.failed);
                            }
                        })
                        .setNegativeButton(R.string.disable, (dialog, which) -> {
                            if (DeviceIdleManagerCompat.disableBatteryOptimization(mPackageName)) {
                                UIUtils.displayShortToast(R.string.done);
                                mMainModel.getTagsAlteredLiveData().setValue(true);
                            } else {
                                UIUtils.displayShortToast(R.string.failed);
                            }
                        })
                        .show();
            } else {
                try {
                    startActivity(IntentUtils.getBatteryOptSettings(mPackageName));
                } catch (Exception th) {
                    UIUtils.displayShortToast(R.string.no_device_power_permission);
                }
            }
        } else if (itemId == R.id.action_sensor) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.MANAGE_SENSORS)) {
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.sensors)
                        .setMessage(R.string.choose_what_to_do)
                        .setPositiveButton(R.string.enable, (dialog, which) -> ThreadUtils.postOnBackgroundThread(() -> {
                            try {
                                SensorServiceCompat.enableSensor(mPackageName, mUserId, true);
                                mMainModel.getTagsAlteredLiveData().postValue(true);
                                ThreadUtils.postOnMainThread(() ->
                                        UIUtils.displayShortToast(R.string.done));
                            } catch (IOException e) {
                                ThreadUtils.postOnMainThread(() -> UIUtils.displayLongToast(
                                        getString(R.string.failed)
                                                + LangUtils.getSeparatorString()
                                                + e.getMessage()));
                            }
                        }))
                        .setNegativeButton(R.string.disable, (dialog, which) -> ThreadUtils.postOnBackgroundThread(() -> {
                            try {
                                SensorServiceCompat.enableSensor(mPackageName, mUserId, false);
                                mMainModel.getTagsAlteredLiveData().postValue(true);
                                ThreadUtils.postOnMainThread(() ->
                                        UIUtils.displayShortToast(R.string.done));
                            } catch (IOException e) {
                                ThreadUtils.postOnMainThread(() -> UIUtils.displayLongToast(
                                        getString(R.string.failed)
                                                + LangUtils.getSeparatorString()
                                                + e.getMessage()));
                            }
                        }))
                        .show();
            } else {
                Log.e(TAG, getString(R.string.no_sensor_permission));
            }
        } else if (itemId == R.id.action_net_policy) {
            if (!UserHandleHidden.isApp(mApplicationInfo.uid)) {
                UIUtils.displayLongToast(R.string.netpolicy_cannot_be_modified_for_core_apps);
                return true;
            }
            if (!SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.MANAGE_NETWORK_POLICY)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    try {
                        startActivity(IntentUtils.getNetPolicySettings(mPackageName));
                    } catch (Exception th) {
                        UIUtils.displayShortToast(R.string.no_manage_network_policy_permission);
                    }
                }
                return true;
            }
            loadAndShowNetPolicyDialog(mApplicationInfo.uid);
        } else if (itemId == R.id.action_extract_icon) {
            String iconName = ExportFilenameUtils.buildFileName(mAppLabel + "_icon", ".png", "app_icon");
            mExport.launch(iconName, uri -> {
                if (uri == null) {
                    // Back button pressed.
                    return;
                }
                ThreadUtils.postOnBackgroundThread(() -> {
                    try (OutputStream outputStream = Paths.get(uri).openOutputStream()) {
                        if (outputStream == null) {
                            throw new IOException("Unable to open output stream.");
                        }
                        Bitmap bitmap = getBitmapFromDrawable(mApplicationInfo.loadIcon(mPackageManager));
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream);
                        outputStream.flush();
                        ThreadUtils.postOnMainThread(() -> displayShortToast(R.string.saved_successfully));
                    } catch (IOException e) {
                        Log.e(TAG, e);
                        ThreadUtils.postOnMainThread(() -> displayShortToast(R.string.saving_failed));
                    }
                });
            });
        } else if (itemId == R.id.action_install) {
            List<UserInfo> users = Users.getUsers();
            CharSequence[] userNames = new String[users.size()];
            int i = 0;
            for (UserInfo info : users) {
                userNames[i++] = info.toLocalizedString(requireContext());
            }
            new SearchableItemsDialogBuilder<>(mActivity, userNames)
                    .setTitle(R.string.select_user)
                    .setOnItemClickListener((dialog, which, item1) -> {
                        mAppInfoModel.installExisting(mPackageName, users.get(which).id);
                        dialog.dismiss();
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
        } else if (itemId == R.id.action_add_to_profile) {
            AddToProfileDialogFragment dialog = AddToProfileDialogFragment.getInstance(new String[]{mPackageName});
            dialog.show(getChildFragmentManager(), AddToProfileDialogFragment.TAG);
        } else if (itemId == R.id.action_optimize) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                    && (SelfPermissions.isSystemOrRootOrShell() || BuildConfig.APPLICATION_ID.equals(mInstallerPackageName))) {
                DexOptDialog dialog = DexOptDialog.getInstance(new String[]{mPackageName});
                dialog.show(getChildFragmentManager(), DexOptDialog.TAG);
            } else UIUtils.displayShortToast(R.string.only_works_in_root_or_adb_mode);
        } else return false;
        return true;
    }

    private void loadAndShowNetPolicyDialog(int uid) {
        ThreadUtils.postOnBackgroundThread(() -> {
            try {
                ArrayMap<Integer, String> netPolicyMap = NetworkPolicyManagerCompat.getAllReadablePolicies(ContextUtils.getContext());
                int selectedPolicies = NetworkPolicyManagerCompat.getUidPolicy(uid);
                ThreadUtils.postOnMainThread(() -> showNetPolicyDialog(uid, netPolicyMap, selectedPolicies));
            } catch (Exception e) {
                Log.w(TAG, "Could not load network policy for uid " + uid, e);
                ThreadUtils.postOnMainThread(() -> displayShortToast(R.string.failed));
            }
        });
    }

    @UiThread
    private void showNetPolicyDialog(int uid,
                                     @NonNull ArrayMap<Integer, String> netPolicyMap,
                                     int selectedPolicies) {
        if (!isAdded() || mActivity == null || mMainModel == null
                || mApplicationInfo == null || mApplicationInfo.uid != uid) {
            return;
        }
        // The dialog's own app, so a save after the page moved on still images the policy it changes
        String packageName = mApplicationInfo.packageName;
        Integer[] policies = new Integer[netPolicyMap.size()];
        CharSequence[] policyStrings = new String[netPolicyMap.size()];
        for (int i = 0; i < netPolicyMap.size(); ++i) {
            policies[i] = netPolicyMap.keyAt(i);
            policyStrings[i] = netPolicyMap.valueAt(i);
        }
        new SearchableFlagsDialogBuilder<>(mActivity, policies, policyStrings, selectedPolicies)
                .setTitle(R.string.net_policy)
                .showSelectAll(false)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (dialog, which, selections) ->
                        saveNetPolicy(uid, packageName, selections))
                .show();
    }

    private void saveNetPolicy(int uid, @NonNull String packageName, @NonNull List<Integer> selections) {
        int flags = 0;
        for (int flag : selections) {
            flags |= flag;
        }
        int policyFlags = flags;
        Context appContext = ContextUtils.getContext();
        int userId = UserHandleHidden.getUserId(uid);
        ThreadUtils.postOnBackgroundThread(() -> {
            MutationRecorder recorder = MutationRecorder.forSystem(MutationRecorder.newExecutionId(),
                    MutationRecorder.singleOperation(OPERATION_NET_POLICY));
            try {
                saveNetPolicyWithHistory(appContext, recorder, packageName, userId, policyFlags,
                        () -> NetworkPolicyManagerCompat.setUidPolicy(uid, policyFlags));
                ThreadUtils.postOnMainThread(() -> {
                    if (mMainModel != null && mApplicationInfo != null && mApplicationInfo.uid == uid) {
                        mMainModel.getTagsAlteredLiveData().setValue(true);
                    }
                    displayShortToast(R.string.done);
                });
            } catch (Exception e) {
                Log.w(TAG, "Could not save network policy for uid " + uid, e);
                ThreadUtils.postOnMainThread(() -> displayShortToast(R.string.failed));
            }
        });
    }

    /** Writes a UID's network policy with a rollback image and records an Operation History entry (#141). */
    @VisibleForTesting
    @WorkerThread
    static void saveNetPolicyWithHistory(@NonNull Context context, @NonNull MutationRecorder recorder,
                                         @NonNull String packageName, int userId, int policyFlags,
                                         @NonNull MutationRecorder.Write<RuntimeException> write) {
        RuntimeException failure = null;
        try {
            setNetPolicyWithImage(recorder, packageName, userId, policyFlags, write);
        } catch (RuntimeException e) {
            failure = e;
            throw e;
        } finally {
            recordNetPolicyHistory(context, packageName, userId, policyFlags, failure == null, failure,
                    recorder.getExecutionId());
        }
    }

    @WorkerThread
    private static void recordNetPolicyHistory(@NonNull Context context, @NonNull String packageName,
                                               int userId, int policyFlags, boolean success,
                                               @Nullable Throwable failure, @NonNull String executionId) {
        try {
            ArrayMap<Integer, String> readable = NetworkPolicyManagerCompat.getReadablePolicies(context, policyFlags);
            String targetLabel = TextUtils.join(", ", readable.values());
            SingleAppActionHistoryItem item = new SingleAppActionHistoryItem(
                    SingleAppActionHistoryItem.ACTION_NET_POLICY,
                    context.getString(R.string.net_policy),
                    packageName,
                    userId,
                    targetLabel,
                    String.valueOf(policyFlags));
            OperationJournalMetadata metadata = OperationJournalMetadata.forSingleAppAction(
                    context, item, success, OperationJournalMetadata.RISK_MEDIUM, true, failure)
                    .withExecutionId(executionId);
            OpHistoryManager.addHistoryItem(OpHistoryManager.HISTORY_TYPE_SINGLE_APP_ACTION, item, success, metadata);
        } catch (Exception e) {
            Log.e(TAG, "Could not record network policy operation history.", e);
        }
    }

    /** Writes a UID's network policy with an image of it, so per-app rollback can put the old policy back. */
    @VisibleForTesting
    @WorkerThread
    static void setNetPolicyWithImage(@NonNull MutationRecorder recorder, @NonNull String packageName, int userId,
                                      int policyFlags, @NonNull MutationRecorder.Write<RuntimeException> write) {
        MutationRecorder.around(Collections.singletonList(recorder.begin(packageName, userId,
                MutationState.KIND_NET_POLICY, "", String.valueOf(policyFlags))), write);
    }

    @VisibleForTesting
    @NonNull
    static Intent buildApkShareIntent(@NonNull Path apkPath) {
        Uri apkUri = FmProvider.getContentUri(apkPath);
        Intent intent = new Intent(Intent.ACTION_SEND)
                .setType(MimeTypeUtils.normalizeMimeTypeOrDefault(apkPath.getType()))
                .putExtra(Intent.EXTRA_STREAM, apkUri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        // ClipData is required for FLAG_GRANT_READ_URI_PERMISSION to
        // reach the chooser target on Android 18+ (auto-grant removed
        // for SEND/SEND_MULTIPLE/IMAGE_CAPTURE).
        intent.setClipData(ClipData.newRawUri("", apkUri));
        return intent;
    }

    private void shareApkWithDeviceSpecificWarning() {
        ApplicationInfo applicationInfo = mPackageInfo != null ? mPackageInfo.applicationInfo : null;
        if (applicationInfo == null) {
            displayShortToast(R.string.failed);
            return;
        }
        showProgressIndicator(true);
        ThreadUtils.postOnBackgroundThread(() -> {
            try {
                List<String> deviceSpecificSplits = SplitApkExporter.getDeviceSpecificSplitApkNames(applicationInfo);
                ThreadUtils.postOnMainThread(() -> showApkShareWarningOrShare(deviceSpecificSplits));
            } catch (Exception e) {
                Log.w(TAG, "Could not inspect split APKs before sharing " + mPackageName, e);
                ThreadUtils.postOnMainThread(() -> {
                    showProgressIndicator(false);
                    displayShortToast(R.string.failed);
                });
            }
        });
    }

    @UiThread
    private void showApkShareWarningOrShare(@NonNull List<String> deviceSpecificSplits) {
        if (!isAdded()) {
            return;
        }
        showProgressIndicator(false);
        if (deviceSpecificSplits.isEmpty()) {
            shareApk();
            return;
        }
        String abiSummary = TextUtils.join(", ", Build.SUPPORTED_ABIS);
        int densityDpi = getResources().getDisplayMetrics().densityDpi;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.share_apk)
                .setMessage(getString(R.string.share_apk_device_specific_warning,
                        TextUtils.join(", ", deviceSpecificSplits), abiSummary, densityDpi))
                .setPositiveButton(R.string.share, (dialog, which) -> shareApk())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void shareApk() {
        Context context = requireContext().getApplicationContext();
        showProgressIndicator(true);
        ThreadUtils.postOnBackgroundThread(() -> {
            try {
                Path tmpApkSource = ApkUtils.getSharableApkFile(context, mPackageInfo);
                ThreadUtils.postOnMainThread(() -> {
                    showProgressIndicator(false);
                    Context ctx = ContextUtils.getContext();
                    Intent intent = buildApkShareIntent(tmpApkSource);
                    ctx.startActivity(Intent.createChooser(intent, ctx.getString(R.string.share_apk))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                });
            } catch (Exception e) {
                Log.e(TAG, e);
                ThreadUtils.postOnMainThread(() -> {
                    showProgressIndicator(false);
                    displayLongToast(R.string.failed_to_extract_apk_file);
                });
            }
        });
    }

    // NF-08: manage user-authored tags (AppTagStore) for this package.
    private void showEditTagsDialog() {
        if (mPackageName == null) {
            return;
        }
        AppInfoTagAndNoteController.showEditTagsDialog(requireActivity(), mPackageName, mMainModel);
    }

    private void showActionRailPreferenceDialog() {
        newActionRailDialog(requireContext(), this::setupHorizontalActions).show();
    }

    @VisibleForTesting
    @NonNull
    static AlertDialog newActionRailDialog(@NonNull Context context, @NonNull Runnable onChanged) {
        return AppInfoTagAndNoteController.newActionRailDialog(context, onChanged);
    }

    private void setupNoteCard() {
        if (mNoteCard == null || mPackageName == null || !isAdded()) {
            return;
        }
        AppNoteStore store = new AppNoteStore(requireContext());
        String note = store.getNote(mPackageName);
        boolean hasNote = !TextUtils.isEmpty(note);
        mNoteCard.setVisibility(View.VISIBLE);
        mNoteBody.setText(hasNote ? note : getString(R.string.app_note_empty));
        mNoteAction.setText(hasNote ? R.string.edit : R.string.add);
        View.OnClickListener listener = v -> AppInfoTagAndNoteController.showEditNoteDialog(
                requireActivity(), mPackageName, store, note, mMainModel, this::setupNoteCard);
        mNoteCard.setOnClickListener(listener);
        mNoteAction.setOnClickListener(listener);
    }

    // T20-C: capture and show a point-in-time memory snapshot for the target package.
    private void showMemorySnapshot() {
        if (mPackageName == null) {
            return;
        }
        AppInfoDiagnosticsDialogs.showMemorySnapshot(this, mActivity, mPackageName, this::showProgressIndicator);
    }

    // T20-A: capture a duration-bounded Perfetto system trace focused on this app.
    private void showPerfettoTraceCapture() {
        if (mPackageName == null) {
            return;
        }
        AppInfoDiagnosticsDialogs.showPerfettoTraceCapture(this, mActivity, mPackageName, this::showProgressIndicator);
    }

    // T20-B: record a duration-bounded simpleperf CPU profile for this app.
    private void showCpuProfileCapture() {
        if (mPackageName == null) {
            return;
        }
        AppInfoDiagnosticsDialogs.showCpuProfileCapture(this, mActivity, mPackageName, this::showProgressIndicator);
    }

    private void showPerAppRollbackConfirmation() {
        if (mPackageName == null) {
            return;
        }
        CharSequence label = mAppLabel != null ? mAppLabel : mPackageName;
        AppInfoRollbackController.showConfirmation(this, mPackageName, mUserId, label, mMainModel,
                this::showProgressIndicator);
    }

    @Override
    public void onMenuClosed(@NonNull Menu menu) {
        if (mMenuPreparationResult != null) {
            mMenuPreparationResult.cancel(true);
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        if (mActivity.searchView != null) mActivity.searchView.setVisibility(View.GONE);
    }

    @Override
    public void onRefresh() {
        mSwipeRefresh.setRefreshing(false);
        refreshDetails();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (mActivity.searchView != null) mActivity.searchView.setVisibility(View.GONE);
    }

    @Override
    public void onDestroyView() {
        ++mListGeneration;
        if (mListFuture != null) {
            mListFuture.cancel(true);
            mListFuture = null;
        }
        mLastAppInfo = null;
        mAdapter = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        stopWatchingUninstallResult();
        super.onDestroy();
    }

    @Override
    public void onDetach() {
        if (mTagCloudFuture != null) mTagCloudFuture.cancel(true);
        if (mActionsFuture != null) mActionsFuture.cancel(true);
        super.onDetach();
    }

    /**
     * Uninstalls the way the main list does, through the batch operation service: the same privileged path and
     * install-state check, and an Operation History entry. App Info used to call the installer itself, which skipped
     * all three (#81). When it fails, Android's own uninstaller is one tap away.
     */
    @MainThread
    private void uninstallThroughBatchOps(boolean keepData) {
        watchUninstallResult();
        try {
            BatchOpsService.start(mActivity, BatchOpsService.getServiceIntent(mActivity,
                    buildUninstallQueueItem(mPackageName, mUserId, keepData)));
        } catch (RuntimeException e) {
            Log.e(TAG, "Could not start uninstalling %s", e, mPackageName);
            stopWatchingUninstallResult();
            showUninstallFailed();
        }
    }

    @VisibleForTesting
    @NonNull
    static BatchQueueItem buildUninstallQueueItem(@NonNull String packageName, @UserIdInt int userId,
                                                  boolean keepData) {
        // The user confirmed this one app on its own page, so the critical-package guard that stops a batch
        // selection from taking one along doesn't apply, as it didn't before
        return BatchQueueItem.getBatchOpQueue(BatchOpsManager.OP_UNINSTALL,
                new ArrayList<>(Collections.singletonList(packageName)),
                new ArrayList<>(Collections.singletonList(userId)),
                new BatchUninstallOptions(keepData, true));
    }

    /**
     * @return {@code null} if the broadcast isn't an uninstall of {@code packageName}, otherwise whether it worked
     */
    @VisibleForTesting
    @Nullable
    static Boolean readUninstallResult(@NonNull Intent intent, @NonNull String packageName) {
        if (intent.getIntExtra(BatchOpsService.EXTRA_OP, BatchOpsManager.OP_NONE) != BatchOpsManager.OP_UNINSTALL) {
            return null;
        }
        String[] packages = intent.getStringArrayExtra(BatchOpsService.EXTRA_OP_PKG);
        if (packages == null || !Arrays.asList(packages).contains(packageName)) {
            return null;
        }
        List<String> failed = intent.getStringArrayListExtra(BatchOpsService.EXTRA_FAILED_PKG);
        return failed == null || !failed.contains(packageName);
    }

    @MainThread
    private void watchUninstallResult() {
        if (mUninstallResultReceiver != null) {
            return;
        }
        String packageName = mPackageName;
        mUninstallResultReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                Boolean uninstalled = readUninstallResult(intent, packageName);
                if (uninstalled == null) {
                    return;
                }
                stopWatchingUninstallResult();
                if (uninstalled) {
                    displayLongToast(R.string.uninstalled_successfully, mAppLabel);
                    mActivity.finish();
                } else {
                    showUninstallFailed();
                }
            }
        };
        ContextCompat.registerReceiver(mActivity, mUninstallResultReceiver,
                new IntentFilter(BatchOpsService.ACTION_BATCH_OPS_COMPLETED), ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    private void stopWatchingUninstallResult() {
        if (mUninstallResultReceiver != null) {
            try {
                mActivity.unregisterReceiver(mUninstallResultReceiver);
            } catch (IllegalArgumentException ignore) {
                // Already gone with the activity
            }
            mUninstallResultReceiver = null;
        }
    }

    @MainThread
    private void showUninstallFailed() {
        String message = getString(R.string.failed_to_uninstall, mAppLabel);
        View view = getView();
        if (view == null) {
            UIUtils.displayLongToast(message);
            return;
        }
        String packageName = mPackageName;
        int userId = mUserId;
        Snackbar.make(view, message, Snackbar.LENGTH_LONG)
                .setDuration(10_000)
                .setAction(R.string.use_system_uninstaller,
                        v -> SystemUninstallFallback.launch(v.getContext(), packageName, userId))
                .show();
    }

    private void openInTermux() {
        runWithTermux(buildOpenInTermuxIntent(mApplicationInfo.uid));
    }

    private void runInTermux() {
        runWithTermux(buildRunInTermuxIntent(mPackageName));
    }

    /**
     * Termux's {@code login} passes its arguments to {@code $SHELL -l}, so the command goes over as
     * one {@code -c} string. Bare words would make the shell look for a script named {@code su}.
     */
    @VisibleForTesting
    @NonNull
    static Intent buildOpenInTermuxIntent(int uid) {
        return TermuxBridge.buildRunCommandIntent("su - " + uid);
    }

    @VisibleForTesting
    @NonNull
    static Intent buildRunInTermuxIntent(@NonNull String packageName) {
        // A package name is letters, digits, dots and underscores, so single quotes hold it safely
        return TermuxBridge.buildRunCommandIntent("su -c 'run-as " + packageName + "'");
    }

    /**
     * Termux reports back, so a refusal shows here instead of nothing happening, and Termux comes to the
     * front with the session.
     */
    private void runWithTermux(@NonNull Intent command) {
        try {
            TermuxBridge.send(mActivity, command);
        } catch (Exception e) {
            Log.w(TAG, "Could not start Termux command", e);
            UIUtils.displayLongToast(R.string.termux_run_command_failed);
        }
    }

    private void install() {
        ApkSource apkSource = mMainModel != null ? mMainModel.getApkSource() : null;
        if (apkSource == null) return;
        try {
            startActivity(PackageInstallerActivity.getLaunchableInstance(requireContext(), apkSource));
        } catch (Exception e) {
            Log.w(TAG, "Could not launch installer", e);
            UIUtils.displayLongToast(R.string.installer_launch_failed);
        }
    }

    /**
     * Reads the storage totals again only once Android has confirmed the cache is gone, so a
     * failed clear keeps showing the last totals that were actually read.
     */
    @VisibleForTesting
    @UiThread
    static void finishCacheClear(boolean success, @NonNull Runnable reload) {
        if (success) {
            UIUtils.displayShortToast(R.string.done);
            reload.run();
        } else {
            UIUtils.displayShortToast(R.string.failed);
        }
    }

    @UiThread
    private void refreshDetails() {
        if (mMainModel == null || !isAdded()) return;
        showProgressIndicator(true);
        mMainModel.triggerPackageChange();
    }

    @MainThread
    private void setupTagCloud(@NonNull AppInfoViewModel.TagCloud tagCloud) {
        setupTrackerCtaCard(tagCloud);
        setupPermsCtaCard(tagCloud);
        if (mTagCloudFuture != null) mTagCloudFuture.cancel(true);
        mTagCloudFuture = ThreadUtils.postOnBackgroundThread(() -> {
            List<TagItem> tagItems = getTagCloudItems(tagCloud);
            ThreadUtils.postOnMainThread(() -> {
                if (!isAdded()) return;
                ++mLoadedItemCount;
                if (mLoadedItemCount >= 4) {
                    showProgressIndicator(false);
                }
                mTagCloud.removeAllViews();
                for (TagItem tagItem : tagItems) {
                    if (!isAdded()) return;
                    mTagCloud.addView(tagItem.toChip(mTagCloud.getContext(), mTagCloud));
                }
            });
        });
    }

    /**
     * Whether the quick-action rail offers Hide/Unhide. App info takes Hide's place; Unhide stays, since a hidden
     * app can't be reached from the launcher or Android's own settings.
     */
    @VisibleForTesting
    static boolean railShowsHide(boolean isHidden) {
        return isHidden;
    }

    private final AppInfoCtaCardController.Host mCtaCardHost = new AppInfoCtaCardController.Host() {
        @NonNull
        @Override
        public Fragment getFragment() {
            return AppInfoFragment.this;
        }

        @Nullable
        @Override
        public AppDetailsViewModel getMainModel() {
            return mMainModel;
        }

        @Nullable
        @Override
        public String getPackageName() {
            return mPackageName;
        }

        @Override
        public int getUserId() {
            return mUserId;
        }

        @Override
        public boolean isExternalApk() {
            return mIsExternalApk;
        }

        @Override
        public void showProgressIndicator(boolean show) {
            AppInfoFragment.this.showProgressIndicator(show);
        }

        @Override
        public void refreshDetails() {
            AppInfoFragment.this.refreshDetails();
        }

        @Override
        public void openScanner() {
            AppInfoFragment.this.openScanner();
        }

        @Override
        public void openDangerousPermissions() {
            AppInfoFragment.this.openDangerousPermissions();
        }
    };

    @MainThread
    private void setupTrackerCtaCard(@NonNull AppInfoViewModel.TagCloud tagCloud) {
        AppInfoCtaCardController.setupTrackerCtaCard(mCtaCardHost, mTrackerCtaCard,
                mTrackerCtaTitle, mTrackerCtaSubtitle, mTrackerCtaAction, tagCloud);
    }

    /**
     * Opens Android's own App info page for this app.
     */
    @MainThread
    private void openAndroidAppInfo() {
        try {
            ActivityManagerCompat.startActivity(IntentUtils.getAppDetailsSettings(mPackageName), mUserId);
        } catch (Exception th) {
            UIUtils.displayLongToast(getString(R.string.error_with_details, th.getLocalizedMessage()));
        }
    }

    @MainThread
    private void openScanner() {
        Intent intent = new Intent(mActivity, ScannerActivity.class);
        intent.putExtra(ScannerActivity.EXTRA_IS_EXTERNAL, mIsExternalApk);
        startActivityForSplit(intent);
    }

    /**
     * Opens Uses Permissions in this screen, showing only the dangerous permissions.
     */
    @MainThread
    private void openDangerousPermissions() {
        if (mPackageName == null || mActivity == null) return;
        mActivity.showDangerousPermissions();
    }

    @MainThread
    private void setupPermsCtaCard(@NonNull AppInfoViewModel.TagCloud tagCloud) {
        AppInfoCtaCardController.setupPermsCtaCard(mCtaCardHost, mPermsCtaCard,
                mPermsCtaTitle, mPermsCtaSubtitle, mPermsCtaAction, tagCloud);
    }

    @WorkerThread
    @NonNull
    private List<TagItem> getTagCloudItems(@NonNull AppInfoViewModel.TagCloud tagCloud) {
        Objects.requireNonNull(mMainModel);
        Context context = ContextUtils.getContext();
        List<TagItem> tagItems = new LinkedList<>();
        // Add tracker chip. When the trackers row above can block them, it's the one trackers row and opens the
        // checklist, so the chip would only repeat it.
        boolean trackersRowShown = !mIsExternalApk
                && SelfPermissions.canModifyAppComponentStates(mUserId, mPackageName, mMainModel.isTestOnlyApp());
        if (!tagCloud.trackerComponents.isEmpty() && !trackersRowShown) {
            List<ComponentRule> trackers = tagCloud.trackerComponents;
            CharSequence[] trackerComponentNames = AppInfoCtaCardController.trackerChecklistNames(context, trackers);
            String title = TrackerChecklist.title(context, trackers);
            TagItem trackerTag = new TagItem();
            tagItems.add(trackerTag);
            trackerTag.setText(getResources().getQuantityString(R.plurals.no_of_trackers,
                            trackers.size(), trackers.size()))
                    .setColor(tagCloud.areAllTrackersBlocked
                            ? ColorCodes.getComponentTrackerBlockedIndicatorColor(context)
                            : ColorCodes.getTrackerRiskIndicatorColor(context, trackers.size()))
                    .setOnClickListener(v -> new SearchableItemsDialogBuilder<>(v.getContext(), trackerComponentNames)
                            .setTitle(title)
                            .setNegativeButton(R.string.close, null)
                            .show());
        }
        // Dangerous-permission overview chip mirrors the main-list badge: the text
        // exposes granted/total, while the color encodes grant ratio severity.
        if (tagCloud.dangerousPermissionTotal > 0) {
            int grantedColor = ColorCodes.getPermissionRiskIndicatorColor(context,
                    tagCloud.dangerousPermissionGranted, tagCloud.dangerousPermissionTotal);
            String label = getString(R.string.tag_dangerous_perms,
                    tagCloud.dangerousPermissionGranted, tagCloud.dangerousPermissionTotal);
            TagItem permTag = new TagItem();
            permTag.setText(label).setColor(grantedColor)
                    .setOnClickListener(v -> openDangerousPermissions());
            tagItems.add(permTag);
        }
        if (tagCloud.isSystemApp) {
            tagItems.add(new TagItem()
                    .setTextRes(tagCloud.isSystemlessPath ? R.string.systemless_app : R.string.system_app));
            if (tagCloud.isUpdatedSystemApp) {
                tagItems.add(new TagItem().setTextRes(R.string.updated_app));
            }
        } else if (!mIsExternalApk) {
            tagItems.add(new TagItem().setTextRes(R.string.user_app));
        }
        if (tagCloud.splitCount > 0) {
            TagItem splitTag = new TagItem();
            tagItems.add(splitTag);
            splitTag.setText(getResources().getQuantityString(R.plurals.no_of_splits, tagCloud.splitCount,
                            tagCloud.splitCount))
                    .setOnClickListener(v -> {
                        ApkFile apkFile = mMainModel.getApkFile();
                        if (apkFile == null) {
                            return;
                        }
                        // Display a list of apks
                        List<ApkFile.Entry> apkEntries = apkFile.getEntries();
                        CharSequence[] entryNames = new CharSequence[tagCloud.splitCount];
                        for (int i = 0; i < tagCloud.splitCount; ++i) {
                            entryNames[i] = apkEntries.get(i + 1).toLocalizedString(v.getContext());
                        }
                        new SearchableItemsDialogBuilder<>(v.getContext(), entryNames)
                                .setTitle(R.string.splits)
                                .setNegativeButton(R.string.close, null)
                                .show();
                    });
        }
        if (tagCloud.isDebuggable) {
            tagItems.add(new TagItem().setTextRes(R.string.debuggable));
        }
        if (tagCloud.isTestOnly) {
            tagItems.add(new TagItem().setTextRes(R.string.test_only));
        }
        if (tagCloud.isArchived) {
            tagItems.add(new TagItem()
                    .setTextRes(R.string.archived_app)
                    .setColor(ColorCodes.getRemovalCautionIndicatorColor(context)));
        }
        if (!tagCloud.hasCode) {
            tagItems.add(new TagItem().setTextRes(R.string.no_code));
        }
        if (tagCloud.restrictedSettings == RestrictedSettingsDetector.Status.RESTRICTED) {
            // Android greys out accessibility / notification-listener / health toggles for
            // sideloaded apps with no explanation; this is the explanation.
            tagItems.add(new TagItem()
                    .setTextRes(R.string.restricted_settings_blocked)
                    .setColor(ColorCodes.getRemovalCautionIndicatorColor(context))
                    .setOnClickListener(v -> new MaterialAlertDialogBuilder(v.getContext())
                            .setTitle(R.string.restricted_settings_blocked)
                            .setMessage(R.string.restricted_settings_blocked_message)
                            .setNegativeButton(R.string.close, null)
                            .show()));
        }
        // Native-code readiness. Only the "not ready" state is coloured: a chip that shouts on
        // every healthy app teaches users to ignore it.
        for (int labelRes : tagCloud.nativeLibReadiness.getChipLabelResources()) {
            TagItem tagItem = new TagItem().setTextRes(labelRes);
            if (labelRes == R.string.native_lib_readiness_not_ready
                    || labelRes == R.string.native_lib_readiness_32bit_only) {
                tagItem.setColor(ColorCodes.getRemovalCautionIndicatorColor(context));
            }
            tagItems.add(tagItem);
        }
        if (tagCloud.isOverlay) {
            TagItem overlayTag = new TagItem();
            tagItems.add(overlayTag);
            overlayTag.setTextRes(R.string.title_overlay)
                    .setOnClickListener(v -> {
                        Context ctx = v.getContext();
                        String target = Objects.requireNonNull(PackageInfoCompat2.getOverlayTarget(mPackageInfo));
                        String targetName = PackageInfoCompat2.getTargetOverlayableName(mPackageInfo);
                        String category = PackageInfoCompat2.getOverlayCategory(mPackageInfo);
                        int priority = PackageInfoCompat2.getOverlayPriority(mPackageInfo);
                        boolean isStatic = PackageInfoCompat2.isStaticOverlayPackage(mPackageInfo);
                        SpannableStringBuilder spannable = new SpannableStringBuilder();
                        if (targetName != null) {
                            spannable.append(getStyledKeyValue(ctx, R.string.overlay_target, targetName))
                                    .append("\n")
                                    .append(getSmallerText(target));
                        } else {
                            spannable.append(getStyledKeyValue(ctx, R.string.overlay_target, target));
                        }
                        if (category != null) {
                            spannable.append("\n")
                                    .append(getSmallerText(getStyledKeyValue(ctx, R.string.overlay_category, category)));
                        }
                        if (!isStatic) {
                            spannable.append("\n")
                                    .append(getSmallerText(getStyledKeyValue(ctx, R.string.priority, String.valueOf(priority))));
                        } // else static overlays have the highest priority
                        new MaterialAlertDialogBuilder(ctx)
                                .setTitle(R.string.title_overlay)
                                .setMessage(spannable)
                                .setNeutralButton(R.string.app_info, (dialog, which) -> {
                                    Intent appDetailsIntent = AppDetailsActivity.getIntent(ctx, target, mUserId);
                                    startActivity(appDetailsIntent);
                                })
                                .setNegativeButton(R.string.close, null)
                                .show();
                    });
        }
        if (tagCloud.hasRequestedLargeHeap) {
            tagItems.add(new TagItem().setTextRes(R.string.requested_large_heap));
        }
        if (tagCloud.hostsToOpen != null) {
            TagItem openLinksTag = new TagItem();
            tagItems.add(openLinksTag);
            openLinksTag.setTextRes(R.string.app_info_tag_open_links)
                    .setColor(!tagCloud.domainLinkConflicts.isEmpty() ? ColorCodes.getRemovalCautionIndicatorColor(context)
                            : tagCloud.canOpenLinks ? ColorCodes.getFailureColor(context)
                            : ColorCodes.getSuccessColor(context))
                    .setOnClickListener(v -> {
                        SearchableItemsDialogBuilder<CharSequence> builder = new SearchableItemsDialogBuilder<>(
                                v.getContext(), buildDomainDialogRows(v.getContext(), tagCloud))
                                .setTitle(R.string.title_domains_supported_by_the_app)
                                .setNegativeButton(R.string.close, null);
                        if (SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.UPDATE_DOMAIN_VERIFICATION_USER_SELECTION)) {
                            // Enable/disable directly from the app
                            builder.setPositiveButton(tagCloud.canOpenLinks ? R.string.disable : R.string.enable,
                                    (dialog, which) -> ThreadUtils.postOnBackgroundThread(() -> {
                                        try {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                                DomainVerificationManagerCompat.setDomainVerificationLinkHandlingAllowed(
                                                        mPackageName, !tagCloud.canOpenLinks, mUserId);
                                            }
                                            mMainModel.getTagsAlteredLiveData().postValue(true);
                                            ThreadUtils.postOnMainThread(() ->
                                                    UIUtils.displayShortToast(R.string.done));
                                        } catch (Throwable th) {
                                            Log.w(TAG, th);
                                            ThreadUtils.postOnMainThread(() -> UIUtils.displayShortToast(R.string.failed));
                                        }
                                    }));
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            builder.setPositiveButton(R.string.app_settings, (dialog, which) -> {
                                try {
                                    startActivity(IntentUtils.getSettings(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, mPackageName));
                                } catch (Exception th) {
                                    ExUtils.exceptionAsIgnored(() -> startActivity(IntentUtils.getAppDetailsSettings(mPackageName)));
                                }
                            });
                        }
                        builder.show();
                    });
        }
        if (!tagCloud.runningServices.isEmpty()) {
            TagItem runningTag = new TagItem();
            tagItems.add(runningTag);
            runningTag.setTextRes(R.string.running)
                    .setColor(ColorCodes.getComponentRunningIndicatorColor(context))
                    .setOnClickListener(v ->
                            displayRunningServices(tagCloud.runningServices, v.getContext()));
        } else if (tagCloud.isRunning) {
            TagItem runningTag = new TagItem();
            tagItems.add(runningTag);
            runningTag.setTextRes(R.string.running)
                    .setColor(ColorCodes.getComponentRunningIndicatorColor(context));
        }
        if (tagCloud.isForceStopped) {
            tagItems.add(new TagItem()
                    .setTextRes(R.string.stopped)
                    .setColor(ColorCodes.getAppForceStoppedIndicatorColor(context)));
        }
        if (!tagCloud.isAppEnabled) {
            tagItems.add(new TagItem()
                    .setTextRes(R.string.disabled_app)
                    .setColor(ColorCodes.getAppDisabledIndicatorColor(context)));
        }
        if (tagCloud.isAppSuspended) {
            tagItems.add(new TagItem()
                    .setTextRes(tagCloud.isSuspendedByAnotherApp
                            ? R.string.paused_by_another_app : R.string.suspended)
                    .setColor(ColorCodes.getAppSuspendedIndicatorColor(context)));
        }
        if (tagCloud.isAppHidden) {
            tagItems.add(new TagItem()
                    .setTextRes(R.string.hidden)
                    .setColor(ColorCodes.getAppHiddenIndicatorColor(context)));
        }
        mMagiskHiddenProcesses = tagCloud.magiskHiddenProcesses;
        if (tagCloud.isMagiskHideEnabled) {
            tagItems.add(new TagItem()
                    .setTextRes(R.string.magisk_hide_enabled)
                    .setOnClickListener(v -> displayMagiskHideDialog()));
        }
        mMagiskDeniedProcesses = tagCloud.magiskDeniedProcesses;
        if (tagCloud.isMagiskDenyListEnabled) {
            tagItems.add(new TagItem()
                    .setTextRes(R.string.magisk_denylist)
                    .setOnClickListener(v -> displayMagiskDenyListDialog()));
        }
        if (tagCloud.canWriteAndExecute) {
            TagItem wxItem = new TagItem();
            tagItems.add(wxItem);
            wxItem.setText("WX")
                    .setColor(ColorCodes.getAppWriteAndExecuteIndicatorColor(context))
                    .setOnClickListener(v ->
                            new ScrollableDialogBuilder(v.getContext())
                                    .setTitle("WX")
                                    .setMessage(R.string.app_can_write_and_execute_in_same_place)
                                    .enableAnchors()
                                    .setNegativeButton(R.string.close, null)
                                    .show());
        }
        TagItem memoryTaggingTag = new TagItem();
        tagItems.add(memoryTaggingTag);
        memoryTaggingTag.setTextRes(getMemoryTaggingChipTextRes(tagCloud.memoryTaggingInfo))
                .setColor(getMemoryTaggingChipColor(context, tagCloud.memoryTaggingInfo))
                .setOnClickListener(v -> showMemoryTaggingDialog(v.getContext(), tagCloud.memoryTaggingInfo));
        // SDK Runtime and the signing certificate are rows in the App identity group, which open the same dialogs
        // (#62), so the tag cloud doesn't repeat them.
        TagItem healthConnectTag = new TagItem();
        tagItems.add(healthConnectTag);
        if (tagCloud.healthConnectInfo.hasRequestedHealthPermissions()) {
            int permissionCount = tagCloud.healthConnectInfo.requestedPermissions.size();
            healthConnectTag.setText(getResources().getQuantityString(R.plurals.health_connect_chip_count,
                    permissionCount, permissionCount));
        } else {
            healthConnectTag.setTextRes(tagCloud.healthConnectInfo.isSupported()
                    ? R.string.health_connect_chip_none
                    : R.string.health_connect_chip_unsupported);
        }
        healthConnectTag.setColor(getHealthConnectChipColor(context, tagCloud.healthConnectInfo))
                .setOnClickListener(v -> showHealthConnectDialog(v.getContext(), tagCloud.healthConnectInfo));
        TagItem credentialProviderTag = new TagItem();
        tagItems.add(credentialProviderTag);
        if (tagCloud.credentialProviderManifestInfo.hasProviderServices()) {
            int serviceCount = tagCloud.credentialProviderManifestInfo.providerServices.size();
            credentialProviderTag.setText(getResources().getQuantityString(R.plurals.credential_provider_chip_count,
                    serviceCount, serviceCount));
        } else {
            credentialProviderTag.setTextRes(tagCloud.credentialProviderManifestInfo.isSupported()
                    ? R.string.credential_provider_chip_none
                    : R.string.credential_provider_chip_unsupported);
        }
        credentialProviderTag.setColor(getCredentialProviderChipColor(context, tagCloud.credentialProviderManifestInfo))
                .setOnClickListener(v -> showCredentialProviderDialog(v.getContext(),
                        tagCloud.credentialProviderManifestInfo));
        if (tagCloud.appFunctionCount > 0) {
            tagItems.add(new TagItem()
                    .setText(getResources().getQuantityString(R.plurals.app_functions_chip_count,
                            tagCloud.appFunctionCount, tagCloud.appFunctionCount)));
        }
        if (tagCloud.manifestMetadataInfo.hasMetadata()) {
            int metadataCount = tagCloud.manifestMetadataInfo.getMetadataCount();
            TagItem manifestMetadataTag = new TagItem();
            tagItems.add(manifestMetadataTag);
            manifestMetadataTag.setText(getResources().getQuantityString(R.plurals.manifest_metadata_chip_count,
                            metadataCount, metadataCount))
                    .setOnClickListener(v -> showManifestMetadataDialog(v.getContext(),
                            tagCloud.manifestMetadataInfo));
        }
        if (tagCloud.warnsCleartextDeprecation) {
            TagItem cleartextTag = new TagItem();
            tagItems.add(cleartextTag);
            cleartextTag.setTextRes(R.string.app_info_tag_cleartext_deprecated)
                    .setColor(ColorCodes.getRemovalCautionIndicatorColor(context))
                    .setOnClickListener(v -> new ScrollableDialogBuilder(v.getContext())
                            .setTitle(R.string.cleartext_deprecation_android18_title)
                            .setMessage(R.string.cleartext_deprecation_android18_message)
                            .setNegativeButton(R.string.close, null)
                            .show());
        }
        if (tagCloud.bloatwareRemovalType != 0) {
            TagItem bloatwareTag = new TagItem();
            tagItems.add(bloatwareTag);
            String label = getBloatwareSafetyLabel(context, tagCloud.bloatwareRemovalType);
            bloatwareTag.setText(label)
                    .setColor(ColorCodes.getBloatwareIndicatorColor(context, tagCloud.bloatwareRemovalType))
                    .setOnClickListener(v -> {
                        BloatwareDetailsDialog dialog = BloatwareDetailsDialog.getInstance(mPackageName);
                        dialog.show(getChildFragmentManager(), BloatwareDetailsDialog.TAG);
                    });
        }
        // NF-17 — Runtime activity chip. Always surface so the user can sample
        // last-24h screen-time / network use without opening the global usage
        // surface. Backgrounded by RuntimeTelemetryHelper so the chip render
        // stays on the UI thread.
        if (!mIsExternalApk) {
            TagItem runtimeTag = new TagItem();
            tagItems.add(runtimeTag);
            runtimeTag.setTextRes(R.string.runtime_telemetry_chip_label)
                    .setOnClickListener(v -> showRuntimeTelemetryDialog());
        }
        // NF-11 — package-visibility signal. Surfaces only when the app holds
        // QUERY_ALL_PACKAGES or declares a non-empty <queries> manifest block.
        if (tagCloud.packageVisibility != null && tagCloud.packageVisibility.hasSignal()) {
            PackageVisibilityInfo visibility = tagCloud.packageVisibility;
            TagItem visibilityTag = new TagItem();
            tagItems.add(visibilityTag);
            int summaryRes = visibility.holdsQueryAllPackages
                    ? R.string.package_visibility_query_all_chip
                    : R.string.package_visibility_queries_chip;
            visibilityTag.setTextRes(summaryRes)
                    .setOnClickListener(v -> showPackageVisibilityDialog(visibility));
            if (visibility.holdsQueryAllPackages) {
                visibilityTag.setColor(ColorCodes.getFailureColor(context));
            } else {
                visibilityTag.setColor(ColorCodes.getRemovalCautionIndicatorColor(context));
            }
        }
        if (tagCloud.developerVerificationStatus != DeveloperVerificationCompat.STATUS_UNAVAILABLE) {
            TagItem verifierTag = new TagItem();
            tagItems.add(verifierTag);
            switch (tagCloud.developerVerificationStatus) {
                case DeveloperVerificationCompat.STATUS_VERIFIED:
                    verifierTag.setTextRes(R.string.developer_verification_verified)
                            .setColor(ColorCodes.getSuccessColor(context));
                    break;
                case DeveloperVerificationCompat.STATUS_UNVERIFIED:
                    verifierTag.setTextRes(R.string.developer_verification_unverified)
                            .setColor(ColorCodes.getFailureColor(context));
                    break;
                case DeveloperVerificationCompat.STATUS_UNKNOWN:
                default:
                    verifierTag.setTextRes(R.string.developer_verification_unknown)
                            .setColor(ColorCodes.getRemovalCautionIndicatorColor(context));
                    break;
            }
            verifierTag.setOnClickListener(v -> new ScrollableDialogBuilder(mActivity)
                    .setTitle(R.string.developer_verification)
                    .setMessage(R.string.developer_verification_unknown_description)
                    .setNegativeButton(R.string.close, null)
                    .show());
        }
        if (tagCloud.hasKeyStoreItems) {
            TagItem keyStoreTag = new TagItem();
            tagItems.add(keyStoreTag);
            keyStoreTag.setTextRes(R.string.keystore)
                    .setOnClickListener(view -> new SearchableItemsDialogBuilder<>(view.getContext(), KeyStoreUtils
                            .getKeyStoreFiles(mApplicationInfo.uid, mUserId))
                            .setTitle(R.string.keystore)
                            .setNegativeButton(R.string.close, null)
                            .show());
            if (tagCloud.hasMasterKeyInKeyStore) {
                keyStoreTag.setColor(ColorCodes.getAppKeystoreIndicatorColor(context));
            }
        }
        if (!tagCloud.backups.isEmpty()) {
            TagItem backupTag = new TagItem();
            tagItems.add(backupTag);
            backupTag.setTextRes(R.string.backup)
                    .setOnClickListener(v -> {
                        BackupRestoreDialogFragment fragment = BackupRestoreDialogFragment.getInstance(
                                Collections.singletonList(new UserPackagePair(mPackageName, mUserId)),
                                BackupRestoreDialogFragment.MODE_RESTORE | BackupRestoreDialogFragment.MODE_DELETE);
                        fragment.setOnActionBeginListener(mode -> showProgressIndicator(true));
                        fragment.setOnActionCompleteListener((mode, failedPackages) -> showProgressIndicator(false));
                        fragment.show(getParentFragmentManager(), BackupRestoreDialogFragment.TAG);
                    });
        }
        if (!tagCloud.isBatteryOptimized) {
            TagItem batteryOptTag = new TagItem();
            tagItems.add(batteryOptTag);
            batteryOptTag.setTextRes(R.string.no_battery_optimization)
                    .setColor(ColorCodes.getAppNoBatteryOptimizationIndicatorColor(context));
            if (SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.DEVICE_POWER)) {
                batteryOptTag.setOnClickListener(v -> new MaterialAlertDialogBuilder(v.getContext())
                        .setTitle(R.string.battery_optimization)
                        .setMessage(R.string.enable_battery_optimization)
                        .setNegativeButton(R.string.no, null)
                        .setPositiveButton(R.string.yes, (dialog, which) -> {
                            if (DeviceIdleManagerCompat.enableBatteryOptimization(mPackageName)) {
                                UIUtils.displayShortToast(R.string.done);
                                mMainModel.getTagsAlteredLiveData().setValue(true);
                            } else {
                                UIUtils.displayShortToast(R.string.failed);
                            }
                        })
                        .show());
            } else {
                batteryOptTag.setOnClickListener(v -> ExUtils.exceptionAsIgnored(() ->
                        startActivity(IntentUtils.getBatteryOptSettings(mPackageName))));
            }
        }
        if (!tagCloud.sensorsEnabled) {
            TagItem sensorsTag = new TagItem();
            tagItems.add(sensorsTag);
            sensorsTag.setTextRes(R.string.tag_sensors_disabled);
        }
        if (tagCloud.netPolicies > 0) {
            String[] readablePolicies = NetworkPolicyManagerCompat.getReadablePolicies(context, tagCloud.netPolicies)
                    .values().toArray(new String[0]);
            TagItem netPolicyTag = new TagItem();
            tagItems.add(netPolicyTag);
            netPolicyTag.setTextRes(R.string.has_net_policy)
                    .setOnClickListener(v -> new SearchableItemsDialogBuilder<>(v.getContext(), readablePolicies)
                            .setTitle(R.string.net_policy)
                            .setNegativeButton(R.string.ok, null)
                            .show());
        }
        if (tagCloud.ssaid != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            TagItem ssaidTag = new TagItem();
            tagItems.add(ssaidTag);
            ssaidTag.setTextRes(R.string.ssaid)
                    .setColor(ColorCodes.getAppSsaidIndicatorColor(context))
                    .setOnClickListener(v -> {
                        ChangeSsaidDialog changeSsaidDialog = ChangeSsaidDialog.getInstance(mPackageName, mApplicationInfo.uid,
                                tagCloud.ssaid);
                        changeSsaidDialog.setSsaidChangedInterface((newSsaid, isSuccessful) -> {
                            displayLongToast(isSuccessful ? R.string.restart_to_reflect_changes : R.string.failed_to_change_ssaid);
                            if (isSuccessful) tagCloud.ssaid = newSsaid;
                        });
                        changeSsaidDialog.show(getChildFragmentManager(), ChangeSsaidDialog.TAG);
                    });
        }
        if (tagCloud.uriGrants != null) {
            TagItem safTag = new TagItem();
            tagItems.add(safTag);
            safTag.setTextRes(R.string.saf)
                    .setOnClickListener(v -> {
                        CharSequence[] uriGrants = new CharSequence[tagCloud.uriGrants.size()];
                        for (int i = 0; i < tagCloud.uriGrants.size(); ++i) {
                            uriGrants[i] = GrantUriUtils.toLocalisedString(v.getContext(), tagCloud.uriGrants.get(i).uri);
                        }
                        new SearchableItemsDialogBuilder<>(v.getContext(), uriGrants)
                                .setTitle(new DialogTitleBuilder(v.getContext())
                                        .setTitle(R.string.saf)
                                        .setSubtitle(R.string.saf_info)
                                        .build())
                                .setTextSelectable(true)
                                .setListBackgroundColorOdd(ColorCodes.getListItemColor0(mActivity))
                                .setListBackgroundColorEven(ColorCodes.getListItemColor1(mActivity))
                                .setNegativeButton(R.string.close, null)
                                .show();
                    });
        }
        if (tagCloud.usesPlayAppSigning) {
            TagItem playAppSigningTag = new TagItem();
            tagItems.add(playAppSigningTag);
            playAppSigningTag.setTextRes(R.string.uses_play_app_signing)
                    .setColor(ColorCodes.getAppPlayAppSigningIndicatorColor(context))
                    .setOnClickListener(v ->
                            new ScrollableDialogBuilder(mActivity)
                                    .setTitle(R.string.uses_play_app_signing)
                                    .setMessage(R.string.uses_play_app_signing_description)
                                    .setNegativeButton(R.string.close, null)
                                    .show());
        }
        if (tagCloud.xposedModuleInfo != null) {
            TagItem xposedItem = new TagItem();
            tagItems.add(xposedItem);
            xposedItem.setText("Xposed")
                    .setOnClickListener(v -> new ScrollableDialogBuilder(v.getContext())
                            .setTitle(R.string.xposed_module_info)
                            .setMessage(tagCloud.xposedModuleInfo.toLocalizedString(v.getContext()))
                            .setNegativeButton(R.string.close, null)
                            .show());
        }
        if (tagCloud.staticSharedLibraryNames != null) {
            TagItem staticSharedLibraryTag = new TagItem();
            tagItems.add(staticSharedLibraryTag);
            staticSharedLibraryTag.setTextRes(R.string.static_shared_library)
                    .setOnClickListener(v -> new SearchableMultiChoiceDialogBuilder<>(v.getContext(), tagCloud.staticSharedLibraryNames, tagCloud.staticSharedLibraryNames)
                            .setTitle(R.string.shared_libs)
                            .setPositiveButton(R.string.close, null)
                            .setNeutralButton(R.string.uninstall, (dialog, which, selectedItems) -> {
                                int userId = mUserId;
                                final boolean isSystemApp = ApplicationInfoCompat.isSystemApp(mApplicationInfo);
                                new ScrollableDialogBuilder(mActivity,
                                        isSystemApp ? R.string.uninstall_system_app_message : R.string.uninstall_app_message)
                                        .setTitle(mAppLabel)
                                        .setPositiveButton(R.string.uninstall, (dialog1, which1, keepData) -> {
                                            if (selectedItems.size() == 1) {
                                                ThreadUtils.postOnBackgroundThread(() -> {
                                                    PackageInstallerCompat installer = PackageInstallerCompat.getNewInstance();
                                                    installer.setAppLabel(mAppLabel);
                                                    boolean uninstalled = installer.uninstall(selectedItems.get(0), userId, false);
                                                    ThreadUtils.postOnMainThread(() -> {
                                                        if (uninstalled) {
                                                            displayLongToast(R.string.uninstalled_successfully, mAppLabel);
                                                            mActivity.finish();
                                                        } else {
                                                            displayLongToast(R.string.failed_to_uninstall, mAppLabel);
                                                        }
                                                    });
                                                });
                                            } else {
                                                ArrayList<Integer> userIds = new ArrayList<>(selectedItems.size());
                                                for (int i = 0; i < selectedItems.size(); ++i) {
                                                    userIds.add(userId);
                                                }
                                                BatchQueueItem item = BatchQueueItem.getBatchOpQueue(
                                                        BatchOpsManager.OP_UNINSTALL, selectedItems, userIds, null);
                                                Intent intent = BatchOpsService.getServiceIntent(mActivity, item);
                                                ContextCompat.startForegroundService(mActivity, intent);
                                            }
                                        })
                                        .setNegativeButton(R.string.cancel, (dialog1, which1, keepData) -> {
                                            if (dialog != null) dialog.cancel();
                                        })
                                        .show();
                            })
                            .show());
        }
        // NF-08: surface user-authored tags (AppTagStore) in the cloud so tags
        // assigned via "Edit tags" are visible, not just filterable in Finder.
        // Tapping one opens the editor.
        if (mPackageName != null) {
            for (String userTag : new AppTagStore(requireContext()).getTags(mPackageName)) {
                tagItems.add(new TagItem()
                        .setText(userTag)
                        .setOnClickListener(v -> showEditTagsDialog()));
            }
        }
        return tagItems;
    }

    @NonNull
    private List<CharSequence> buildDomainDialogRows(@NonNull Context context,
                                                     @NonNull AppInfoViewModel.TagCloud tagCloud) {
        List<CharSequence> rows = new ArrayList<>(tagCloud.hostsToOpen.size());
        for (Map.Entry<String, Integer> entry : tagCloud.hostsToOpen.entrySet()) {
            String host = entry.getKey();
            SpannableStringBuilder row = new SpannableStringBuilder(host)
                    .append(getSmallerText("\n" + getString(R.string.domain_verification_state,
                            getDomainStateLabel(context, entry.getValue()))));
            List<DomainLinkConflictDetector.Conflict> conflicts = tagCloud.domainLinkConflicts.get(normalizeDomainHost(host));
            if (conflicts != null && !conflicts.isEmpty()) {
                row.append(getSmallerText("\n" + context.getResources().getQuantityString(
                        R.plurals.domain_link_conflict_count, conflicts.size(), conflicts.size())
                        + ": " + summarizeDomainConflicts(conflicts)));
            }
            rows.add(row);
        }
        return rows;
    }

    @NonNull
    private String normalizeDomainHost(@NonNull String host) {
        return AppInfoPlatformDialogs.normalizeDomainHost(host);
    }

    @NonNull
    private String getDomainStateLabel(@NonNull Context context, int state) {
        return AppInfoPlatformDialogs.getDomainStateLabel(context, state);
    }

    @NonNull
    private String summarizeDomainConflicts(@NonNull List<DomainLinkConflictDetector.Conflict> conflicts) {
        return AppInfoPlatformDialogs.summarizeDomainConflicts(conflicts);
    }

    @NonNull
    private String getBloatwareSafetyLabel(@NonNull Context context,
                                           @DebloatObject.Removal int removalType) {
        return AppInfoPlatformDialogs.getBloatwareSafetyLabel(context, removalType);
    }

    @NonNull
    private static String shortFingerprint(@NonNull String fingerprint) {
        return AppInfoPlatformDialogs.shortFingerprint(fingerprint);
    }

    @StringRes
    private int getMemoryTaggingChipTextRes(@NonNull MemoryTaggingInfo info) {
        return AppInfoPlatformDialogs.getMemoryTaggingChipTextRes(info);
    }

    private int getMemoryTaggingChipColor(@NonNull Context context, @NonNull MemoryTaggingInfo info) {
        return AppInfoPlatformDialogs.getMemoryTaggingChipColor(context, info);
    }

    private void showMemoryTaggingDialog(@NonNull Context context, @NonNull MemoryTaggingInfo info) {
        AppInfoPlatformDialogs.showMemoryTaggingDialog(context, info);
    }

    private void showSdkSandboxDialog(@NonNull Context context, @NonNull SdkSandboxInfo info) {
        AppInfoPlatformDialogs.showSdkSandboxDialog(context, info);
    }

    private int getHealthConnectChipColor(@NonNull Context context, @NonNull HealthConnectInfo info) {
        return AppInfoPlatformDialogs.getHealthConnectChipColor(context, info);
    }

    private void showHealthConnectDialog(@NonNull Context context, @NonNull HealthConnectInfo info) {
        AppInfoPlatformDialogs.showHealthConnectDialog(context, info, mPackageName);
    }

    private int getCredentialProviderChipColor(@NonNull Context context,
                                               @NonNull CredentialProviderManifestInfo info) {
        return AppInfoPlatformDialogs.getCredentialProviderChipColor(context, info);
    }

    private void showCredentialProviderDialog(@NonNull Context context,
                                              @NonNull CredentialProviderManifestInfo info) {
        AppInfoPlatformDialogs.showCredentialProviderDialog(context, info);
    }

    private void showManifestMetadataDialog(@NonNull Context context, @NonNull ManifestMetadataInfo info) {
        AppInfoPlatformDialogs.showManifestMetadataDialog(context, info);
    }

    private void showCertFingerprintDialog(@NonNull Context context, @NonNull String fingerprint,
                                           @Nullable String subject, @Nullable String issuer) {
        AppInfoPlatformDialogs.showCertFingerprintDialog(context, mPackageName, fingerprint, subject, issuer);
    }

    private void showPackageVisibilityDialog(@NonNull PackageVisibilityInfo visibility) {
        AppInfoPlatformDialogs.showPackageVisibilityDialog(this, mActivity, mPackageName, visibility);
    }

    private void showRuntimeTelemetryDialog() {
        AppInfoPlatformDialogs.showRuntimeTelemetryDialog(this, mActivity, mPackageName, mUserId);
    }

    private void displayRunningServices(
            @NonNull List<ActivityManager.RunningServiceInfo> runningServices,
            @NonNull Context ctx) {
        showProgressIndicator(true);
        ThreadUtils.postOnBackgroundThread(() -> {
            CharSequence[] runningServiceNames = new CharSequence[runningServices.size()];
            for (int i = 0; i < runningServiceNames.length; ++i) {
                ActivityManager.RunningServiceInfo serviceInfo = runningServices.get(i);
                String title = serviceInfo.service.getShortClassName();
                Spannable description = new SpannableStringBuilder()
                        .append(getStyledKeyValue(ctx, R.string.process_name, serviceInfo.process))
                        .append("\n")
                        .append(getStyledKeyValue(ctx, R.string.pid, String.valueOf(serviceInfo.pid)));
                runningServiceNames[i] = new SpannableStringBuilder()
                        .append(title)
                        .append("\n")
                        .append(getSmallerText(description));
            }
            boolean logViewerAvailable = FeatureController.isLogViewerEnabled()
                    && SelfPermissions.checkSelfOrRemotePermission(Manifest.permission.DUMP);
            DialogTitleBuilder titleBuilder = new DialogTitleBuilder(ctx)
                    .setTitle(R.string.running_services);
            if (logViewerAvailable) {
                titleBuilder.setSubtitle(R.string.running_services_logcat_hint);
            }
            ThreadUtils.postOnMainThread(() -> {
                if (!isAdded()) return;
                showProgressIndicator(false);
                SearchableItemsDialogBuilder<CharSequence> builder = new SearchableItemsDialogBuilder<>(mActivity, runningServiceNames)
                        .setTitle(titleBuilder.build());
                if (logViewerAvailable) {
                    builder.setOnItemClickListener((dialog, which, item) -> {
                        Intent logViewerIntent = new Intent(mActivity.getApplicationContext(), LogViewerActivity.class)
                                .putExtra(LogViewerActivity.EXTRA_FILTER, SearchCriteria.PID_KEYWORD + runningServices.get(which).pid)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        mActivity.startActivity(logViewerIntent);
                    });
                }
                if (SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.FORCE_STOP_PACKAGES)) {
                    builder.setNeutralButton(R.string.force_stop, (dialog, which) -> ThreadUtils.postOnBackgroundThread(() -> {
                        try {
                            PackageManagerCompat.forceStopPackage(mPackageName, mUserId);
                        } catch (SecurityException e) {
                            Log.e(TAG, e);
                            ThreadUtils.postOnMainThread(() -> displayLongToast(R.string.failed_to_stop, mAppLabel));
                        }
                    }));
                }
                builder.setNegativeButton(R.string.close, null);
                if (!isAdded()) return;
                builder.show();
            });
        });
    }

    @UiThread
    private void displayMagiskHideDialog() {
        SearchableMultiChoiceDialogBuilder<MagiskProcess> builder;
        builder = getMagiskProcessDialog(mMagiskHiddenProcesses, (dialog, which, mp, isChecked) ->
                ThreadUtils.postOnBackgroundThread(() -> {
                    mp.setEnabled(isChecked);
                    if (MagiskHide.apply(mp, true)) {
                        try (ComponentsBlocker cb = ComponentsBlocker.getMutableInstance(mPackageName, mUserId)) {
                            cb.setMagiskHide(mp);
                            mMainModel.getTagsAlteredLiveData().postValue(true);
                        }
                    } else {
                        mp.setEnabled(!isChecked);
                        ThreadUtils.postOnMainThread(() -> displayLongToast(isChecked ? R.string.failed_to_enable_magisk_hide
                                : R.string.failed_to_disable_magisk_hide));
                    }
                }));
        if (builder != null) {
            builder.setTitle(R.string.magisk_hide_enabled).show();
        }
    }

    @UiThread
    private void displayMagiskDenyListDialog() {
        SearchableMultiChoiceDialogBuilder<MagiskProcess> builder;
        builder = getMagiskProcessDialog(mMagiskDeniedProcesses, (dialog, which, mp, isChecked) ->
                ThreadUtils.postOnBackgroundThread(() -> {
                    mp.setEnabled(isChecked);
                    if (MagiskDenyList.apply(mp, true)) {
                        try (ComponentsBlocker cb = ComponentsBlocker.getMutableInstance(mPackageName, mUserId)) {
                            cb.setMagiskDenyList(mp);
                            mMainModel.getTagsAlteredLiveData().postValue(true);
                        }
                    } else {
                        mp.setEnabled(!isChecked);
                        ThreadUtils.postOnMainThread(() -> displayLongToast(isChecked
                                ? R.string.failed_to_enable_magisk_deny_list
                                : R.string.failed_to_disable_magisk_deny_list));
                    }
                }));
        if (builder != null) {
            builder.setTitle(R.string.magisk_denylist).show();
        }
    }

    @Nullable
    public SearchableMultiChoiceDialogBuilder<MagiskProcess> getMagiskProcessDialog(
            @Nullable List<MagiskProcess> magiskProcesses,
            SearchableMultiChoiceDialogBuilder.OnMultiChoiceClickListener<MagiskProcess> multiChoiceClickListener) {
        if (magiskProcesses == null || magiskProcesses.isEmpty()) {
            return null;
        }
        List<Integer> selectedIndexes = new ArrayList<>();
        CharSequence[] processes = new CharSequence[magiskProcesses.size()];
        int i = 0;
        for (MagiskProcess mp : magiskProcesses) {
            SpannableStringBuilder sb = new SpannableStringBuilder();
            if (mp.isIsolatedProcess()) {
                sb.append("\n").append(UIUtils.getSecondaryText(mActivity, getString(R.string.isolated)));
                if (mp.isRunning()) {
                    sb.append(", ").append(UIUtils.getSecondaryText(mActivity, getString(R.string.running)));
                }
            } else if (mp.isRunning()) {
                sb.append("\n").append(UIUtils.getSecondaryText(mActivity, getString(R.string.running)));
            }
            processes[i] = new SpannableStringBuilder(mp.name).append(UIUtils.getSmallerText(sb));
            if (mp.isEnabled()) {
                selectedIndexes.add(i);
            }
            i++;
        }
        return new SearchableMultiChoiceDialogBuilder<>(mActivity, magiskProcesses, processes)
                .addSelections(ArrayUtils.convertToIntArray(selectedIndexes))
                .setTextSelectable(true)
                .setOnMultiChoiceClickListener(multiChoiceClickListener)
                .setNegativeButton(R.string.close, null);
    }

    @MainThread
    private void setupHorizontalActions() {
        if (mActionsFuture != null) {
            mActionsFuture.cancel(true);
        }
        mActionsFuture = ThreadUtils.postOnBackgroundThread(() -> {
            List<ActionItem> actionItems = getHorizontalActions();
            ThreadUtils.postOnMainThread(() -> {
                if (!isAdded()) return;
                ++mLoadedItemCount;
                if (mLoadedItemCount >= 4) {
                    showProgressIndicator(false);
                }
                mHorizontalLayout.removeAllViews();
                for (ActionItem actionItem : actionItems) {
                    if (!isAdded()) return;
                    mHorizontalLayout.addView(actionItem.toActionButton(mHorizontalLayout.getContext(), mHorizontalLayout));
                }
                if (!isAdded()) return;
                View v = mHorizontalLayout.getChildAt(0);
                if (v != null) v.requestFocus();
            });
        });
    }

    @WorkerThread
    private List<ActionItem> getHorizontalActions() {
        Objects.requireNonNull(mMainModel);
        List<ActionItem> actionItems = new LinkedList<>();
        if (!mIsExternalApk && mIsDataOnlyPackage) {
            ActionItem clearDataAction = new ActionItem(AppInfoActionOrderResolver.ACTION_CLEAR_DATA,
                    R.string.clear_data, R.drawable.ic_clear_data);
            actionItems.add(clearDataAction);
            clearDataAction.setOnClickListener(v -> DestructiveActionConfirmation
                    .forDataOnlyPackageClear(mActivity, mAppLabel, 1, (dialog, which) ->
                            ActionAuthGate.authenticate(mActivity,
                                    R.string.authenticate_to_clear_data, this::clearDataOnlyPackage))
                    .show());
            return AppInfoActionOrderResolver.resolve(actionItems, Prefs.AppDetailsPage.getActionRailPriorityIds());
        }
        if (!mIsExternalApk) {
            boolean isStaticSharedLib = ApplicationInfoCompat.isStaticSharedLibrary(mApplicationInfo);
            boolean isFrozen = FreezeUtils.isFrozen(mApplicationInfo);
            boolean isHidden = ApplicationInfoCompat.isHidden(mApplicationInfo);
            boolean isArchived = AppArchiveManager.isArchived(mPackageInfo);
            boolean canFreeze = !isStaticSharedLib && SelfPermissions.canFreezeUnfreezePackages();
            boolean canHide = !isStaticSharedLib
                    && SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.MANAGE_USERS);
            // Set open
            Intent launchIntent = PackageManagerCompat.getLaunchIntentForPackage(mPackageName, mUserId);
            if (launchIntent != null && !isFrozen) {
                ActionItem launchAction = new ActionItem(AppInfoActionOrderResolver.ACTION_LAUNCH,
                        R.string.launch_app, R.drawable.ic_open_in_new);
                actionItems.add(launchAction);
                launchAction.setOnClickListener(v -> {
                    try {
                        ActivityManagerCompat.startActivity(launchIntent, mUserId);
                    } catch (Exception th) {
                        UIUtils.displayLongToast(getString(R.string.error_with_details, th.getLocalizedMessage()));
                    }
                });
            }
            // Set freeze/unfreeze
            if (canFreeze && !isFrozen) {
                ActionItem freezeAction = new ActionItem(AppInfoActionOrderResolver.ACTION_FREEZE,
                        R.string.freeze, R.drawable.ic_snowflake);
                actionItems.add(freezeAction);
                freezeAction.setOnClickListener(v -> {
                            if (BuildConfig.APPLICATION_ID.equals(mPackageName)) {
                                new MaterialAlertDialogBuilder(mActivity)
                                        .setMessage(R.string.are_you_sure)
                                        .setPositiveButton(R.string.yes, (d, w) -> freeze(true))
                                        .setNegativeButton(R.string.no, null)
                                        .show();
                            } else freeze(true);
                        })
                        .setOnLongClickListener(v -> {
                            createFreezeShortcut(false);
                            return true;
                        });
            }
            // Unhide using pm hide, independent of the saved freeze method. Hide itself moved to the overflow menu:
            // App info takes its place here, and a hidden app keeps its one-tap way back.
            if (canHide && railShowsHide(isHidden)) {
                ActionItem hideAction = new ActionItem(AppInfoActionOrderResolver.ACTION_HIDE,
                        R.string.quick_unhide_app, R.drawable.ic_eye);
                actionItems.add(hideAction);
                hideAction.setOnClickListener(v -> hide(false));
            }
            // Android's own App info page for the app
            ActionItem settingAction = new ActionItem(AppInfoActionOrderResolver.ACTION_SETTINGS,
                    R.string.app_info, R.drawable.ic_settings);
            actionItems.add(settingAction);
            settingAction.setOnClickListener(v -> openAndroidAppInfo());
            boolean isSystemOrUpdatedSystemApp = (mApplicationInfo.flags
                    & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
            if (AppArchiveManager.canShowArchiveAction(Build.VERSION.SDK_INT, mUserId, UserHandleHidden.myUserId(),
                    mIsExternalApk, isStaticSharedLib, isSystemOrUpdatedSystemApp, mPackageName)) {
                ActionItem archiveAction = new ActionItem(AppInfoActionOrderResolver.ACTION_ARCHIVE,
                        isArchived ? R.string.unarchive_app : R.string.archive_app,
                        R.drawable.ic_archive);
                actionItems.add(archiveAction);
                archiveAction.setOnClickListener(v -> new MaterialAlertDialogBuilder(mActivity)
                        .setTitle(mAppLabel)
                        .setMessage(isArchived ? R.string.unarchive_app_message : R.string.archive_app_message)
                        .setPositiveButton(isArchived ? R.string.unarchive_app : R.string.archive_app,
                                (dialog, which) -> requestAppArchive(!isArchived))
                        .setNegativeButton(R.string.cancel, null)
                        .show());
            }
            // Set uninstall
            ActionItem uninstallAction = new ActionItem(AppInfoActionOrderResolver.ACTION_UNINSTALL,
                    R.string.uninstall, R.drawable.ic_trash_can);
            actionItems.add(uninstallAction);
            uninstallAction.setOnClickListener(v -> {
                if (PackageInstallerCompat.requiresPrivilegeForCrossUserUninstall(
                        mUserId, UserHandleHidden.myUserId(), SelfPermissions.checkCrossUserPermission(mUserId, true))) {
                    UIUtils.displayLongToast(getString(
                            R.string.batch_uninstall_other_user_requires_privilege, mPackageName, mUserId));
                    return;
                }
                if (mUserId != UserHandleHidden.myUserId() && !SelfPermissions.checkSelfOrRemotePermission(Manifest.permission.DELETE_PACKAGES)) {
                    // Could be for work profile
                    ActionAuthGate.authenticate(mActivity, R.string.authenticate_to_uninstall, () -> {
                        try {
                            Intent uninstallIntent = new Intent(Intent.ACTION_DELETE);
                            uninstallIntent.setData(Uri.parse("package:" + mPackageName));
                            ActivityManagerCompat.startActivity(uninstallIntent, mUserId);
                            // TODO: 19/8/24 Watch for uninstallation
                        } catch (Exception th) {
                            UIUtils.displayLongToast(getString(R.string.error_with_details, th.getLocalizedMessage()));
                        }
                    });
                    return;
                }
                final boolean isSystemApp = (mApplicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                ScrollableDialogBuilder builder = DestructiveActionConfirmation
                        .forUninstall(mActivity, mAppLabel, isSystemApp)
                        .setPositiveButton(R.string.uninstall, (dialog, which, keepData) ->
                                ActionAuthGate.authenticate(mActivity, R.string.authenticate_to_uninstall,
                                        () -> uninstallThroughBatchOps(keepData)))
                        .setNegativeButton(R.string.cancel, (dialog, which, keepData) -> {
                            if (dialog != null) dialog.cancel();
                        });
                if ((mApplicationInfo.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0) {
                    builder.setNeutralButton(R.string.uninstall_updates, (dialog, which, keepData) ->
                            ActionAuthGate.authenticate(mActivity, R.string.authenticate_to_uninstall,
                                    () -> ThreadUtils.postOnBackgroundThread(() -> {
                                        PackageInstallerCompat installer = PackageInstallerCompat.getNewInstance();
                                        installer.setAppLabel(mAppLabel);
                                        boolean isSuccessful = installer.uninstall(mPackageName, UserHandleHidden.USER_ALL, keepData);
                                        if (isSuccessful) {
                                            ThreadUtils.postOnMainThread(() -> displayLongToast(R.string.update_uninstalled_successfully, mAppLabel));
                                        } else {
                                            ThreadUtils.postOnMainThread(() -> displayLongToast(R.string.failed_to_uninstall_updates, mAppLabel));
                                        }
                                    })));
                }
                builder.show();
            });
            // Enable/disable app (root/ADB only)
            boolean suspendedByAnotherApp = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                    && mApplicationInfo != null
                    && ApplicationInfoCompat.isSuspended(mApplicationInfo)
                    && !io.github.muntashirakon.AppManager.utils.OwnSuspensionStore.isOwnedByAppManager(
                            mActivity, mPackageName, mUserId);
            boolean frozenByAppManagerOrNonSuspension = mApplicationInfo != null
                    && (!mApplicationInfo.enabled
                    || ApplicationInfoCompat.isHidden(mApplicationInfo)
                    || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                    && ApplicationInfoCompat.isSuspended(mApplicationInfo)
                    && io.github.muntashirakon.AppManager.utils.OwnSuspensionStore.isOwnedByAppManager(
                            mActivity, mPackageName, mUserId)));
            if (canFreeze && frozenByAppManagerOrNonSuspension) {
                // Enable app
                ActionItem unfreezeAction = new ActionItem(AppInfoActionOrderResolver.ACTION_FREEZE,
                        R.string.unfreeze, R.drawable.ic_snowflake_off);
                actionItems.add(unfreezeAction);
                unfreezeAction.setOnClickListener(v -> freeze(false))
                        .setOnLongClickListener(v -> {
                            createFreezeShortcut(true);
                            return true;
                        });
            }
            if (canFreeze && suspendedByAnotherApp) {
                ActionItem liftPauseAction = new ActionItem(AppInfoActionOrderResolver.ACTION_FREEZE,
                        R.string.lift_external_pause, R.drawable.ic_snowflake_off);
                actionItems.add(liftPauseAction);
                liftPauseAction.setOnClickListener(v -> new MaterialAlertDialogBuilder(mActivity)
                        .setTitle(R.string.lift_external_pause)
                        .setMessage(getString(R.string.lift_external_pause_confirm, mAppLabel))
                        .setPositiveButton(R.string.lift_external_pause, (dialog, which) ->
                                ThreadUtils.postOnBackgroundThread(this::doLiftExternalPause))
                        .setNegativeButton(R.string.cancel, null)
                        .show());
            }
            boolean accessibilityServiceRunning = UserHandleHidden.myUserId() == mUserId
                    && BaseAccessibilityService.isAccessibilityEnabled(mActivity);
            if (!isStaticSharedLib && (SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.FORCE_STOP_PACKAGES)
                    || accessibilityServiceRunning)) {
                // Force stop
                if (!ApplicationInfoCompat.isStopped(mApplicationInfo) &&
                        (SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.FORCE_STOP_PACKAGES)
                                || accessibilityServiceRunning)) {
                    ActionItem forceStopAction = new ActionItem(AppInfoActionOrderResolver.ACTION_FORCE_STOP,
                            R.string.force_stop, R.drawable.ic_power_settings);
                    actionItems.add(forceStopAction);
                    forceStopAction.setOnClickListener(v -> {
                        if (SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.FORCE_STOP_PACKAGES)) {
                            ThreadUtils.postOnBackgroundThread(() -> {
                                try {
                                    PackageManagerCompat.forceStopPackage(mPackageName, mUserId);
                                } catch (SecurityException e) {
                                    Log.e(TAG, e);
                                    displayLongToast(R.string.failed_to_stop, mAppLabel);
                                }
                            });
                        } else {
                            // Use accessibility
                            AccessibilityMultiplexer.getInstance().enableForceStop(true);
                            mActivityLauncher.launch(IntentUtils.getAppDetailsSettings(mPackageName),
                                    result -> {
                                        AccessibilityMultiplexer.getInstance().enableForceStop(false);
                                        refreshDetails();
                                    });
                        }
                    }).setOnLongClickListener(v -> {
                        showForceStopShortcutOptions();
                        return true;
                    });
                }
            }
            if (!isStaticSharedLib && (SelfPermissions.canClearAppUserData(mUserId)
                    || accessibilityServiceRunning)) {
                // Clear data
                ActionItem clearDataAction = new ActionItem(AppInfoActionOrderResolver.ACTION_CLEAR_DATA,
                        R.string.clear_data, R.drawable.ic_clear_data);
                actionItems.add(clearDataAction);
                clearDataAction.setOnClickListener(v -> DestructiveActionConfirmation
                        .forClearData(mActivity, mAppLabel, getClearDataConfirmationMessage(),
                                (dialog, which) -> ActionAuthGate.authenticate(mActivity,
                                R.string.authenticate_to_clear_data, () -> {
                            if (SelfPermissions.canClearAppUserData(mUserId)) {
                                ThreadUtils.postOnBackgroundThread(() -> {
                                    boolean hadShizukuPermission = ShizukuBridge.hasPermission();
                                    boolean success = PackageManagerCompat
                                            .clearApplicationUserData(mPackageName, mUserId);
                                    boolean shizukuPermissionRevoked = success
                                            && ShizukuBridge.wasPermissionRevokedAfterClearData(hadShizukuPermission);
                                    ThreadUtils.postOnMainThread(() -> {
                                        if (success) {
                                            UIUtils.displayShortToast(R.string.done);
                                            // Clearing data also resets the app's runtime permissions (#103)
                                            refreshDetails();
                                        } else UIUtils.displayShortToast(R.string.failed);
                                        if (shizukuPermissionRevoked) {
                                            showShizukuPermissionRevokedDialog();
                                        }
                                    });
                                });
                            } else {
                                // Use accessibility
                                AccessibilityMultiplexer.getInstance().enableNavigateToStorageAndCache(true);
                                AccessibilityMultiplexer.getInstance().enableClearData(true);
                                mActivityLauncher.launch(IntentUtils.getAppDetailsSettings(mPackageName),
                                        result -> {
                                            AccessibilityMultiplexer.getInstance().enableNavigateToStorageAndCache(false);
                                            AccessibilityMultiplexer.getInstance().enableClearData(false);
                                            refreshDetails();
                                        });
                            }
                        }))
                        .show());
            }
            if (!isStaticSharedLib && (SelfPermissions.canClearAppCache() || accessibilityServiceRunning)) {
                // Clear cache
                ActionItem clearCacheAction = new ActionItem(AppInfoActionOrderResolver.ACTION_CLEAR_CACHE,
                        R.string.clear_cache, R.drawable.ic_clear_cache);
                actionItems.add(clearCacheAction);
                clearCacheAction.setOnClickListener(v -> {
                    if (SelfPermissions.canClearAppCache()) {
                        ThreadUtils.postOnBackgroundThread(() -> {
                            boolean success = PackageManagerCompat
                                    .deleteApplicationCacheFilesAsUser(mPackageName, mUserId);
                            ThreadUtils.postOnMainThread(() -> finishCacheClear(success, this::refreshDetails));
                        });
                    } else {
                        // Use accessibility
                        AccessibilityMultiplexer.getInstance().enableNavigateToStorageAndCache(true);
                        AccessibilityMultiplexer.getInstance().enableClearCache(true);
                        mActivityLauncher.launch(IntentUtils.getAppDetailsSettings(mPackageName),
                                result -> {
                                    AccessibilityMultiplexer.getInstance().enableNavigateToStorageAndCache(false);
                                    AccessibilityMultiplexer.getInstance().enableClearCache(false);
                                    refreshDetails();
                                });
                    }
                }).setOnLongClickListener(v -> {
                    createAppActionShortcut(AppActionShortcutInfo.ACTION_CLEAR_CACHE,
                            R.string.shortcut_clear_cache_app, R.drawable.ic_clear_cache);
                    return true;
                });
            }
        } else if (FeatureController.isInstallerEnabled()) {
            if (mInstalledPackageInfo == null) {
                // App not installed
                ActionItem installAction = new ActionItem(AppInfoActionOrderResolver.ACTION_INSTALL,
                        R.string.install, R.drawable.ic_get_app);
                actionItems.add(installAction);
                installAction.setOnClickListener(v -> install());
            } else {
                // App is installed
                long installedVersionCode = PackageInfoCompat.getLongVersionCode(mInstalledPackageInfo);
                long thisVersionCode = PackageInfoCompat.getLongVersionCode(mPackageInfo);
                if (installedVersionCode < thisVersionCode) {
                    // Needs update
                    ActionItem whatsNewAction = new ActionItem(AppInfoActionOrderResolver.ACTION_WHATS_NEW,
                            R.string.whats_new, io.github.muntashirakon.ui.R.drawable.ic_information);
                    actionItems.add(whatsNewAction);
                    whatsNewAction.setOnClickListener(v -> {
                        WhatsNewDialogFragment dialogFragment = WhatsNewDialogFragment
                                .getInstance(mPackageInfo, mInstalledPackageInfo);
                        dialogFragment.show(getChildFragmentManager(), WhatsNewDialogFragment.TAG);
                    });
                    ActionItem updateAction = new ActionItem(AppInfoActionOrderResolver.ACTION_INSTALL,
                            R.string.update, R.drawable.ic_get_app);
                    actionItems.add(updateAction);
                    updateAction.setOnClickListener(v -> install());
                } else if (installedVersionCode == thisVersionCode) {
                    // Needs reinstall
                    ActionItem reinstallAction = new ActionItem(AppInfoActionOrderResolver.ACTION_INSTALL,
                            R.string.reinstall, R.drawable.ic_get_app);
                    actionItems.add(reinstallAction);
                    reinstallAction.setOnClickListener(v -> install());
                } else if (SelfPermissions.checkSelfOrRemotePermission(Manifest.permission.INSTALL_PACKAGES)) {
                    // Needs downgrade
                    ActionItem downgradeAction = new ActionItem(AppInfoActionOrderResolver.ACTION_INSTALL,
                            R.string.downgrade, R.drawable.ic_get_app);
                    actionItems.add(downgradeAction);
                    downgradeAction.setOnClickListener(v -> install());
                }
            }
        }
        // Set manifest
        if (FeatureController.isManifestEnabled()) {
            ActionItem manifestAction = new ActionItem(AppInfoActionOrderResolver.ACTION_MANIFEST,
                    R.string.manifest, R.drawable.ic_package);
            actionItems.add(manifestAction);
            manifestAction.setOnClickListener(v -> {
                Intent intent = new Intent(mActivity, ManifestViewerActivity.class);
                startActivityForSplit(intent);
            });
        }
        // Set scanner
        if (FeatureController.isScannerEnabled()) {
            ActionItem scannerAction = new ActionItem(AppInfoActionOrderResolver.ACTION_SCANNER,
                    R.string.scanner, R.drawable.ic_security);
            actionItems.add(scannerAction);
            scannerAction.setOnClickListener(v -> openScanner());
        }
        // Root only features
        if (!mIsExternalApk) {
            // Shared prefs (root only)
            final List<Path> sharedPrefs = new ArrayList<>();
            Path[] tmpPaths = getSharedPrefs(mApplicationInfo.dataDir);
            if (tmpPaths != null) sharedPrefs.addAll(Arrays.asList(tmpPaths));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                tmpPaths = getSharedPrefs(mApplicationInfo.deviceProtectedDataDir);
                if (tmpPaths != null) sharedPrefs.addAll(Arrays.asList(tmpPaths));
            }
            if (!sharedPrefs.isEmpty()) {
                CharSequence[] sharedPrefNames = new CharSequence[sharedPrefs.size()];
                for (int i = 0; i < sharedPrefs.size(); ++i) {
                    sharedPrefNames[i] = sharedPrefs.get(i).getName();
                }
                ActionItem sharedPrefsAction = new ActionItem(AppInfoActionOrderResolver.ACTION_SHARED_PREFS,
                        R.string.shared_prefs, R.drawable.ic_view_list);
                actionItems.add(sharedPrefsAction);
                sharedPrefsAction.setOnClickListener(v -> new SearchableItemsDialogBuilder<>(mActivity, sharedPrefNames)
                        .setTitle(R.string.shared_prefs)
                        .setOnItemClickListener((dialog, which, item) -> {
                            Intent intent = new Intent(mActivity, SharedPrefsActivity.class);
                            intent.putExtra(SharedPrefsActivity.EXTRA_PREF_LOCATION, sharedPrefs.get(which).getUri());
                            intent.putExtra(SharedPrefsActivity.EXTRA_PREF_LABEL, mAppLabel);
                            startActivity(intent);
                        })
                        .setNegativeButton(R.string.ok, null)
                        .show());
            }
            // Databases (root only)
            final List<Path> databases = new ArrayList<>();
            tmpPaths = getDatabases(mApplicationInfo.dataDir);
            if (tmpPaths != null) databases.addAll(Arrays.asList(tmpPaths));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                tmpPaths = getDatabases(mApplicationInfo.deviceProtectedDataDir);
                if (tmpPaths != null) databases.addAll(Arrays.asList(tmpPaths));
            }
            if (!databases.isEmpty()) {
                CharSequence[] databases2 = new CharSequence[databases.size()];
                for (int i = 0; i < databases.size(); ++i) {
                    databases2[i] = databases.get(i).getName();
                }
                ActionItem dbAction = new ActionItem(AppInfoActionOrderResolver.ACTION_DATABASES,
                        R.string.databases, R.drawable.ic_database);
                actionItems.add(dbAction);
                dbAction.setOnClickListener(v -> new SearchableItemsDialogBuilder<>(v.getContext(), databases2)
                        .setTitle(R.string.databases)
                        .setOnItemClickListener((dialog, which, item) -> ThreadUtils.postOnBackgroundThread(() -> {
                            // Vacuum database
                            Runner.runCommand(new String[]{"sqlite3", databases.get(which).getFilePath(), "vacuum"});
                            ThreadUtils.postOnMainThread(() -> {
                                OpenWithDialogFragment fragment = OpenWithDialogFragment.getInstance(databases.get(which), "application/vnd.sqlite3");
                                if (!isAdded()) return;
                                fragment.show(getChildFragmentManager(), OpenWithDialogFragment.TAG);
                            });
                        }))
                        .setNegativeButton(R.string.close, null)
                        .show());
            }
        }  // End root only features
        // Set F-Droid
        Intent fdroidIntent = new Intent(Intent.ACTION_VIEW);
        fdroidIntent.setData(Uri.parse("https://f-droid.org/packages/" + mPackageName));
        List<ResolveInfo> resolvedActivities = mPackageManager.queryIntentActivities(fdroidIntent, 0);
        if (!resolvedActivities.isEmpty()) {
            ActionItem fdroidItem = new ActionItem(AppInfoActionOrderResolver.ACTION_FDROID,
                    R.string.fdroid, R.drawable.ic_frost_fdroid);
            actionItems.add(fdroidItem);
            fdroidItem.setOnClickListener(v -> {
                try {
                    startActivity(fdroidIntent);
                } catch (Exception ignored) {
                }
            });
        }
        // Set Aurora Store
        try {
            PackageInfo auroraInfo = mPackageManager.getPackageInfo(PACKAGE_NAME_AURORA_STORE, 0);
            if (PackageInfoCompat.getLongVersionCode(auroraInfo) == 36L || !auroraInfo.applicationInfo.enabled) {
                // Aurora Store is disabled or the installed version has promotional apps
                throw new PackageManager.NameNotFoundException();
            }
            ActionItem auroraStoreAction = new ActionItem(AppInfoActionOrderResolver.ACTION_AURORA_STORE,
                    R.string.open_in_aurora_store, R.drawable.ic_frost_aurorastore);
            actionItems.add(auroraStoreAction);
            auroraStoreAction.setOnClickListener(v -> {
                Intent intent = new Intent(Intent.ACTION_VIEW);
                intent.setPackage(PACKAGE_NAME_AURORA_STORE);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                intent.setData(Uri.parse("https://play.google.com/store/apps/details?id=" + mPackageName));
                try {
                    startActivity(intent);
                } catch (Exception ignored) {
                }
            });
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        return AppInfoActionOrderResolver.resolve(actionItems, Prefs.AppDetailsPage.getActionRailPriorityIds());
    }

    private void clearDataOnlyPackage() {
        ThreadUtils.postOnBackgroundThread(() -> {
            PackageInstallerCompat installer = PackageInstallerCompat.getNewInstance();
            installer.setAppLabel(mAppLabel);
            boolean uninstalled = installer.uninstall(mPackageName, mUserId, false);
            ThreadUtils.postOnMainThread(() -> {
                if (uninstalled) {
                    displayLongToast(R.string.uninstalled_successfully, mAppLabel);
                    mActivity.finish();
                } else {
                    displayLongToast(R.string.failed_to_uninstall, mAppLabel);
                }
            });
        });
    }

    private void requestAppArchive(boolean archive) {
        String packageName = mPackageName;
        CharSequence appLabel = mAppLabel;
        Context appContext = mActivity.getApplicationContext();
        @AppArchiveManager.Operation int operation = archive
                ? AppArchiveManager.OP_ARCHIVE
                : AppArchiveManager.OP_UNARCHIVE;
        ThreadUtils.postOnBackgroundThread(() -> {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    AppArchiveManager.request(appContext, packageName, appLabel, operation);
                }
                ThreadUtils.postOnMainThread(() -> UIUtils.displayShortToast(archive
                        ? R.string.archive_app_requested
                        : R.string.unarchive_app_requested, appLabel));
            } catch (Exception th) {
                Log.e(TAG, "Could not request app archive operation.", th);
                ThreadUtils.postOnMainThread(() -> displayLongToast(archive
                        ? R.string.failed_to_archive_app
                        : R.string.failed_to_unarchive_app, appLabel));
            }
        });
    }

    @NonNull
    private String getClearDataConfirmationMessage() {
        String message = getString(R.string.clear_data_message);
        @StringRes int warning = ShizukuBridge.getClearDataAuthorizationWarning(requireContext(), mPackageName,
                mPackageInfo);
        if (warning == 0) {
            return message;
        }
        return message + "\n\n" + getString(warning);
    }

    private void showShizukuPermissionRevokedDialog() {
        if (!isAdded()) {
            return;
        }
        new MaterialAlertDialogBuilder(mActivity)
                .setTitle(R.string.shizuku_permission_revoked_after_clear_data_title)
                .setMessage(R.string.shizuku_permission_revoked_after_clear_data_message)
                .setPositiveButton(R.string.pref_mode_of_operations, (dialog, which) ->
                        startActivity(SettingsActivity.getSettingsIntent(mActivity, "mode_of_operations")))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @UiThread
    private void startActivityForSplit(Intent intent) {
        if (mMainModel == null) return;
        ApkFile apkFile = mMainModel.getApkFile();
        if (apkFile != null && apkFile.isSplit()) {
            // Display a list of apks
            List<ApkFile.Entry> apkEntries = apkFile.getEntries();
            CharSequence[] entryNames = new CharSequence[apkEntries.size()];
            for (int i = 0; i < apkEntries.size(); ++i) {
                entryNames[i] = apkEntries.get(i).toShortLocalizedString(requireActivity());
            }
            new SearchableItemsDialogBuilder<>(mActivity, entryNames)
                    .setTitle(R.string.select_apk)
                    .setOnItemClickListener((dialog, which, item) -> ThreadUtils.postOnBackgroundThread(() -> {
                        try {
                            File file = apkEntries.get(which).getFile(false);
                            intent.setDataAndType(Uri.fromFile(file), MimeTypeMap.getSingleton()
                                    .getMimeTypeFromExtension("apk"));
                            ThreadUtils.postOnMainThread(() -> {
                                if (!isAdded()) return;
                                startActivity(intent);
                            });
                        } catch (IOException e) {
                            UIUtils.displayLongToast(getString(R.string.error_with_details, e.getMessage()));
                        }
                    }))
                    .setNegativeButton(R.string.cancel, null)
                    .show();
        } else {
            // Open directly
            File file = new File(mApplicationInfo.publicSourceDir);
            intent.setDataAndType(Uri.fromFile(file), MimeTypeMap.getSingleton().getMimeTypeFromExtension("apk"));
            startActivity(intent);
        }
    }

    @GuardedBy("mListItems")
    private void setAppIdentity(@NonNull Context appContext, @NonNull AppInfoViewModel.AppInfo appInfo) {
        synchronized (mListItems) {
            mListItems.add(ListItem.newGroupStart(appContext.getString(R.string.app_identity)));
            mListItems.add(ListItem.newSelectableRegularItem(appContext.getString(R.string.sdk),
                    getSdkSummary(appContext)));

            ListItem sdkRuntimeItem = ListItem.newSelectableRegularItem(
                    appContext.getString(R.string.sdk_sandbox_dialog_title),
                    getSdkSandboxSummary(appContext, appInfo.sdkSandboxInfo),
                    v -> showSdkSandboxDialog(v.getContext(), appInfo.sdkSandboxInfo));
            sdkRuntimeItem.setActionIcon(R.drawable.ic_information_circle);
            sdkRuntimeItem.setActionContentDescription(R.string.more_info);
            mListItems.add(sdkRuntimeItem);

            String signingCertSha256 = appInfo.signingCertSha256;
            if (signingCertSha256 != null) {
                ListItem certItem = ListItem.newSelectableRegularItem(
                        appContext.getString(R.string.app_info_signing_certificate),
                        getSigningCertificateSummary(appContext, appInfo),
                        v -> showCertFingerprintDialog(v.getContext(), signingCertSha256,
                                appInfo.signingCertSubject, appInfo.signingCertIssuer));
                certItem.setActionIcon(R.drawable.ic_information_circle);
                certItem.setActionContentDescription(R.string.more_info);
                mListItems.add(certItem);
            }
        }
    }

    @NonNull
    private CharSequence getSdkSummary(@NonNull Context appContext) {
        StringBuilder sdk = new StringBuilder();
        sdk.append(appContext.getString(R.string.sdk_max)).append(LangUtils.getSeparatorString()).append(String.format(Locale.getDefault(), "%d",
                mApplicationInfo.targetSdkVersion));
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.M) {
            sdk.append(", ").append(appContext.getString(R.string.sdk_min)).append(LangUtils.getSeparatorString())
                    .append(String.format(Locale.getDefault(), "%d", mApplicationInfo.minSdkVersion));
        }
        return sdk;
    }

    @NonNull
    private CharSequence getSdkSandboxSummary(@NonNull Context appContext, @NonNull SdkSandboxInfo info) {
        if (info.hasDeclaredSdkLibraries()) {
            int sdkLibraryCount = info.declaredSdkLibraries.size();
            return appContext.getResources().getQuantityString(R.plurals.sdk_sandbox_chip_count,
                    sdkLibraryCount, sdkLibraryCount);
        }
        return appContext.getString(info.isSupported()
                ? R.string.sdk_sandbox_chip_none
                : R.string.sdk_sandbox_chip_unsupported);
    }

    @NonNull
    private CharSequence getSigningCertificateSummary(@NonNull Context appContext,
                                                      @NonNull AppInfoViewModel.AppInfo appInfo) {
        String fingerprint = Objects.requireNonNull(appInfo.signingCertSha256);
        StringBuilder builder = new StringBuilder();
        builder.append(appContext.getString(R.string.cert_fingerprint_dialog_sha256_header))
                .append(LangUtils.getSeparatorString())
                .append(shortFingerprint(fingerprint));
        if (appInfo.signingCertSubject != null) {
            builder.append('\n')
                    .append(appContext.getString(R.string.cert_fingerprint_dialog_subject_header))
                    .append(LangUtils.getSeparatorString())
                    .append(appInfo.signingCertSubject);
        }
        if (appInfo.signingCertIssuer != null) {
            builder.append('\n')
                    .append(appContext.getString(R.string.cert_fingerprint_dialog_issuer_header))
                    .append(LangUtils.getSeparatorString())
                    .append(appInfo.signingCertIssuer);
        }
        return builder;
    }

    @GuardedBy("mListItems")
    private void setPathsAndDirectories(@NonNull Context appContext, @NonNull AppInfoViewModel.AppInfo appInfo) {
        synchronized (mListItems) {
            // Paths and directories
            mListItems.add(ListItem.newGroupStart(appContext.getString(R.string.paths_and_directories)));
            // Source directory (apk path)
            if (appInfo.sourceDir != null) {
                ListItem listItem = ListItem.newSelectableRegularItem(appContext.getString(R.string.source_dir),
                        appInfo.sourceDir, openAsFolderInFM(appContext, appInfo.sourceDir));
                listItem.setActionContentDescription(R.string.open);
                mListItems.add(listItem);
            }
            // Data dir
            if (appInfo.dataDir != null) {
                ListItem listItem = ListItem.newSelectableRegularItem(appContext.getString(R.string.data_dir),
                        appInfo.dataDir, openAsFolderInFM(appContext, appInfo.dataDir));
                listItem.setActionContentDescription(R.string.open);
                mListItems.add(listItem);
            }
            // Device-protected data dir
            if (appInfo.dataDeDir != null) {
                ListItem listItem = ListItem.newSelectableRegularItem(appContext.getString(R.string.dev_protected_data_dir),
                        appInfo.dataDeDir, openAsFolderInFM(appContext, appInfo.dataDeDir));
                listItem.setActionContentDescription(R.string.open);
                mListItems.add(listItem);
            }
            // External data dirs
            if (appInfo.extDataDirs.size() == 1) {
                ListItem listItem = ListItem.newSelectableRegularItem(appContext.getString(R.string.external_data_dir),
                        appInfo.extDataDirs.get(0), openAsFolderInFM(appContext,
                                appInfo.extDataDirs.get(0)));
                listItem.setActionContentDescription(R.string.open);
                mListItems.add(listItem);
            } else {
                for (int i = 0; i < appInfo.extDataDirs.size(); ++i) {
                    ListItem listItem = ListItem.newSelectableRegularItem(appContext.getString(R.string.external_multiple_data_dir, i),
                            appInfo.extDataDirs.get(i), openAsFolderInFM(appContext,
                                    appInfo.extDataDirs.get(i)));
                    listItem.setActionContentDescription(R.string.open);
                    mListItems.add(listItem);
                }
            }
            // Native JNI library dir
            if (appInfo.jniDir != null) {
                ListItem listItem = ListItem.newSelectableRegularItem(appContext.getString(R.string.native_library_dir), appInfo.jniDir,
                        openAsFolderInFM(appContext, appInfo.jniDir));
                listItem.setActionContentDescription(R.string.open);
                mListItems.add(listItem);
            }
        }
    }

    @GuardedBy("mListItems")
    private void setMoreInfo(@NonNull Context appContext, AppInfoViewModel.AppInfo appInfo) {
        synchronized (mListItems) {
            // Set more info
            mListItems.add(ListItem.newGroupStart(appContext.getString(R.string.more_info)));

            // Set installed version info
            if (mIsExternalApk && mInstalledPackageInfo != null) {
                ListItem listItem = ListItem.newSelectableRegularItem(appContext.getString(R.string.installed_version),
                        appContext.getString(R.string.version_name_with_code, mInstalledPackageInfo.versionName,
                                PackageInfoCompat.getLongVersionCode(mInstalledPackageInfo)), v -> {
                            Intent intent = AppDetailsActivity.getIntent(mActivity, mPackageName,
                                    UserHandleHidden.myUserId());
                            mActivity.startActivity(intent);
                        });
                listItem.setActionIcon(io.github.muntashirakon.ui.R.drawable.ic_information);
                listItem.setActionContentDescription(R.string.app_info);
                mListItems.add(listItem);
            }

            // Set Flags
            final StringBuilder flags = new StringBuilder();
            if ((mPackageInfo.applicationInfo.flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0)
                flags.append("FLAG_DEBUGGABLE");
            if ((mPackageInfo.applicationInfo.flags & ApplicationInfo.FLAG_TEST_ONLY) != 0)
                flags.append(flags.length() == 0 ? "" : "|").append("FLAG_TEST_ONLY");
            if ((mPackageInfo.applicationInfo.flags & ApplicationInfo.FLAG_MULTIARCH) != 0)
                flags.append(flags.length() == 0 ? "" : "|").append("FLAG_MULTIARCH");
            if ((mPackageInfo.applicationInfo.flags & ApplicationInfo.FLAG_HARDWARE_ACCELERATED) != 0)
                flags.append(flags.length() == 0 ? "" : "|").append("FLAG_HARDWARE_ACCELERATED");

            if (flags.length() != 0) {
                ListItem flagsItem = ListItem.newSelectableRegularItem(appContext.getString(R.string.sdk_flags), flags.toString());
                flagsItem.setMonospace(true);
                mListItems.add(flagsItem);
            }
            if (mIsExternalApk) return;

            mListItems.add(ListItem.newRegularItem(appContext.getString(R.string.date_installed),
                    getTime(appContext, mPackageInfo.firstInstallTime)));
            mListItems.add(ListItem.newRegularItem(appContext.getString(R.string.date_updated),
                    getTime(appContext, mPackageInfo.lastUpdateTime)));
            if (!mPackageName.equals(mApplicationInfo.processName)) {
                mListItems.add(ListItem.newSelectableRegularItem(appContext.getString(R.string.process_name), mApplicationInfo.processName));
            }
            if (appInfo.installerApp != null) {
                ListItem installerItem = ListItem.newSelectableRegularItem(
                        appContext.getString(R.string.installer_app), appInfo.installerApp,
                        v -> displayInstallerDialog(Objects.requireNonNull(appInfo.installSource)));
                installerItem.setActionIcon(R.drawable.ic_information_circle);
                installerItem.setActionContentDescription(R.string.more_info);
                mListItems.add(installerItem);
            }
            mListItems.add(ListItem.newSelectableRegularItem(appContext.getString(R.string.user_id), String.format(Locale.getDefault(), "%d",
                    mApplicationInfo.uid)));
            if (mPackageInfo.sharedUserId != null)
                mListItems.add(ListItem.newSelectableRegularItem(appContext.getString(R.string.shared_user_id), mPackageInfo.sharedUserId));
            addApplicationLocaleInfo(appContext, appInfo);
            if (appInfo.primaryCpuAbi != null) {
                mListItems.add(ListItem.newSelectableRegularItem(appContext.getString(R.string.primary_abi),
                        appInfo.primaryCpuAbi));
                mListItems.add(ListItem.newSelectableRegularItem(appContext.getString(R.string.device_page_size),
                        getDevicePageSizeLabel(appContext)));
            }
            if (appInfo.zygotePreloadName != null) {
                mListItems.add(ListItem.newSelectableRegularItem(appContext.getString(R.string.zygote_preload_name),
                        appInfo.zygotePreloadName));
            }
            if (!mIsExternalApk) {
                mListItems.add(ListItem.newRegularItem(appContext.getString(R.string.hidden_api_enforcement_policy),
                        getHiddenApiEnforcementPolicy(appContext, appInfo.hiddenApiEnforcementPolicy)));
            }
            addStandbyBucketInfo(appContext, appInfo);
            addSelinuxInfo(appContext, appInfo);
            // Main activity
            if (appInfo.mainActivity != null) {
                final ComponentName launchComponentName = appInfo.mainActivity.getComponent();
                if (launchComponentName != null) {
                    final String mainActivity = launchComponentName.getClassName();
                    ListItem listItem = ListItem.newSelectableRegularItem(appContext.getString(R.string.main_activity),
                            mainActivity, view -> startActivity(appInfo.mainActivity));
                    listItem.setActionContentDescription(R.string.open);
                    mListItems.add(listItem);
                }
            }
        }
    }

    @GuardedBy("mListItems")
    private void addApplicationLocaleInfo(@NonNull Context appContext, @NonNull AppInfoViewModel.AppInfo appInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || !AppLocaleManagerCompat.canReadApplicationLocales()) {
            return;
        }
        CharSequence localeSummary = AppLocaleOptions.describeLanguageTags(appInfo.applicationLocaleTags,
                appContext.getString(R.string.system_default), Locale.getDefault());
        ListItem localeItem;
        if (AppLocaleManagerCompat.canSetApplicationLocales()) {
            localeItem = ListItem.newSelectableRegularItem(appContext.getString(R.string.app_language), localeSummary,
                    v -> showAppLocalePicker(appInfo.applicationLocaleTags));
            localeItem.setActionIcon(R.drawable.ic_translate);
            localeItem.setActionContentDescription(R.string.change_app_language);
        } else {
            localeItem = ListItem.newSelectableRegularItem(appContext.getString(R.string.app_language), localeSummary);
        }
        mListItems.add(localeItem);
    }

    @MainThread
    private void showAppLocalePicker(@Nullable String currentLocaleTags) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || !AppLocaleManagerCompat.canSetApplicationLocales()) {
            UIUtils.displayShortToast(R.string.only_works_in_root_or_adb_mode);
            return;
        }
        List<AppLocaleOptions.Option> options = AppLocaleOptions.buildOptions(Locale.getAvailableLocales(),
                Locale.getDefault(), getString(R.string.system_default));
        CharSequence[] languageLabels = new CharSequence[options.size()];
        for (int i = 0; i < options.size(); ++i) {
            languageLabels[i] = options.get(i).label;
        }
        new SearchableItemsDialogBuilder<>(mActivity, languageLabels)
                .setTitle(R.string.change_app_language)
                .setOnItemClickListener((dialog, which, item) -> {
                    dialog.dismiss();
                    String languageTag = options.get(which).languageTag;
                    String currentLanguageTags = currentLocaleTags != null ? currentLocaleTags.trim() : "";
                    if (!languageTag.equals(currentLanguageTags)) {
                        setAppLocale(languageTag);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .setNeutralButton(R.string.app_language_several, (dialog, which) ->
                        showAppLocalesPicker(options, currentLocaleTags))
                .show();
    }

    /** More than one language, which the app tries in the order they were picked (#31). */
    @MainThread
    private void showAppLocalesPicker(@NonNull List<AppLocaleOptions.Option> options,
                                      @Nullable String currentLocaleTags) {
        List<String> tags = new ArrayList<>(options.size());
        List<CharSequence> labels = new ArrayList<>(options.size());
        for (AppLocaleOptions.Option option : options) {
            // Picking nothing is the system default
            if (!option.languageTag.equals(AppLocaleOptions.SYSTEM_DEFAULT_LANGUAGE_TAG)) {
                tags.add(option.languageTag);
                labels.add(option.label);
            }
        }
        List<String> current = AppLocaleOptions.splitTags(currentLocaleTags);
        List<String> pickOrder = new ArrayList<>(current);
        new SearchableMultiChoiceDialogBuilder<>(mActivity, tags, labels)
                .setTitle(R.string.app_languages_in_order)
                .addSelections(current)
                .setOnMultiChoiceClickListener((dialog, which, tag, isChecked) -> {
                    pickOrder.remove(tag);
                    if (isChecked) {
                        pickOrder.add(tag);
                    }
                })
                .setPositiveButton(R.string.apply, (dialog, which, picked) -> {
                    List<String> ordered = AppLocaleOptions.inPickedOrder(pickOrder, picked);
                    if (!ordered.equals(current)) {
                        setAppLocale(String.join(",", ordered));
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @MainThread
    private void setAppLocale(@Nullable String languageTags) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        ThreadUtils.postOnBackgroundThread(() -> {
            try {
                AppLocaleManagerCompat.setApplicationLocaleTags(mPackageName, mUserId, languageTags);
                ThreadUtils.postOnMainThread(() -> {
                    UIUtils.displayShortToast(R.string.done);
                    refreshDetails();
                });
            } catch (Throwable th) {
                Log.e(TAG, th);
                ThreadUtils.postOnMainThread(() -> displayLongToast(R.string.failed_to_set_app_language, mAppLabel));
            }
        });
    }

    @GuardedBy("mListItems")
    private void addStandbyBucketInfo(@NonNull Context appContext, @NonNull AppInfoViewModel.AppInfo appInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || mIsExternalApk) {
            return;
        }
        int bucket = appInfo.standbyBucket;
        if (bucket == UsageStatsManagerCompat.STANDBY_BUCKET_UNKNOWN) {
            return;
        }
        String bucketLabel = getStandbyBucketLabel(appContext, bucket);
        if (SelfPermissions.checkUsageStatsPermission()) {
            ListItem item = ListItem.newSelectableRegularItem(
                    appContext.getString(R.string.standby_bucket), bucketLabel,
                    v -> showStandbyBucketPicker(bucket));
            item.setActionIcon(R.drawable.ic_edit);
            item.setActionContentDescription(R.string.standby_bucket_change);
            mListItems.add(item);
        } else {
            mListItems.add(ListItem.newRegularItem(
                    appContext.getString(R.string.standby_bucket), bucketLabel));
        }
    }

    @MainThread
    private void showStandbyBucketPicker(int currentBucket) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return;
        List<Integer> bucketList = new ArrayList<>(5);
        List<Integer> labelResList = new ArrayList<>(5);
        bucketList.add(UsageStatsManager.STANDBY_BUCKET_ACTIVE);
        labelResList.add(R.string.standby_bucket_active);
        bucketList.add(UsageStatsManager.STANDBY_BUCKET_WORKING_SET);
        labelResList.add(R.string.standby_bucket_working_set);
        bucketList.add(UsageStatsManager.STANDBY_BUCKET_FREQUENT);
        labelResList.add(R.string.standby_bucket_frequent);
        bucketList.add(UsageStatsManager.STANDBY_BUCKET_RARE);
        labelResList.add(R.string.standby_bucket_rare);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            addRestrictedStandbyBucket(bucketList, labelResList);
        }
        Integer[] buckets = bucketList.toArray(new Integer[0]);
        CharSequence[] labels = new CharSequence[buckets.length];
        int checkedItem = -1;
        for (int i = 0; i < buckets.length; i++) {
            labels[i] = getString(labelResList.get(i));
            if (buckets[i] == currentBucket) {
                checkedItem = i;
            }
        }
        new MaterialAlertDialogBuilder(mActivity)
                .setTitle(R.string.standby_bucket_change)
                .setSingleChoiceItems(labels, checkedItem, (dialog, which) -> {
                    dialog.dismiss();
                    setStandbyBucket(buckets[which]);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private static void addRestrictedStandbyBucket(@NonNull List<Integer> buckets,
                                                   @NonNull List<Integer> labelRes) {
        buckets.add(UsageStatsManager.STANDBY_BUCKET_RESTRICTED);
        labelRes.add(R.string.standby_bucket_restricted);
    }

    @MainThread
    private void setStandbyBucket(int bucket) {
        ThreadUtils.postOnBackgroundThread(() -> {
            try {
                UsageStatsManagerCompat.setAppStandbyBucket(mPackageName, bucket, mUserId);
                ThreadUtils.postOnMainThread(() -> {
                    UIUtils.displayShortToast(R.string.done);
                    refreshDetails();
                });
            } catch (Throwable th) {
                Log.e(TAG, th);
                ThreadUtils.postOnMainThread(() -> UIUtils.displayShortToast(R.string.failed));
            }
        });
    }

    @NonNull
    private static String getStandbyBucketLabel(@NonNull Context context, int bucket) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return String.valueOf(bucket);
        }
        if (bucket <= UsageStatsManager.STANDBY_BUCKET_ACTIVE) {
            return context.getString(R.string.standby_bucket_active);
        } else if (bucket <= UsageStatsManager.STANDBY_BUCKET_WORKING_SET) {
            return context.getString(R.string.standby_bucket_working_set);
        } else if (bucket <= UsageStatsManager.STANDBY_BUCKET_FREQUENT) {
            return context.getString(R.string.standby_bucket_frequent);
        } else if (bucket <= UsageStatsManager.STANDBY_BUCKET_RARE) {
            return context.getString(R.string.standby_bucket_rare);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && bucket <= getRestrictedStandbyBucket()) {
            return context.getString(R.string.standby_bucket_restricted);
        }
        return context.getString(R.string.standby_bucket_unknown, bucket);
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private static int getRestrictedStandbyBucket() {
        return UsageStatsManager.STANDBY_BUCKET_RESTRICTED;
    }

    @GuardedBy("mListItems")
    private void addStartHistoryInfo(@NonNull Context appContext, @NonNull AppInfoViewModel.AppInfo appInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM || mIsExternalApk) {
            return;
        }
        List<ApplicationStartInfo> starts = appInfo.recentStarts;
        if (starts.isEmpty()) {
            return;
        }
        synchronized (mListItems) {
            mListItems.add(ListItem.newGroupStart(appContext.getString(R.string.start_history)));
            for (ApplicationStartInfo info : starts) {
                String reasonLabel = ProcessStartReasonFormatter.reasonLabel(appContext, info.getReason());
                String detail = ProcessStartReasonFormatter.formatDetail(appContext, info);
                mListItems.add(ListItem.newSelectableRegularItem(reasonLabel, detail));
            }
        }
    }

    @GuardedBy("mListItems")
    private void addExitHistoryInfo(@NonNull Context appContext, @NonNull AppInfoViewModel.AppInfo appInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || mIsExternalApk) {
            return;
        }
        List<ApplicationExitInfo> exits = appInfo.recentExits;
        if (exits.isEmpty()) {
            return;
        }
        synchronized (mListItems) {
            mListItems.add(ListItem.newGroupStart(appContext.getString(R.string.exit_history)));
            for (ApplicationExitInfo info : exits) {
                String reasonLabel = ExitHistoryDiagnostics.isMemoryLimiterExit(info.getReason(), info.getDescription())
                        ? appContext.getString(R.string.exit_reason_memory_limiter)
                        : getExitReasonLabel(appContext, info.getReason());
                String timestamp = getTime(appContext, info.getTimestamp());
                String description = ExitHistoryDiagnostics.localizeDescription(appContext, info.getDescription());
                String subtitle;
                if (description != null && !description.isEmpty()) {
                    subtitle = timestamp + ProcessStartReasonFormatter.SEPARATOR + description;
                } else {
                    subtitle = timestamp;
                }
                mListItems.add(ListItem.newSelectableRegularItem(reasonLabel, subtitle));
            }
        }
    }

    @GuardedBy("mListItems")
    private void addPendingJobInfo(@NonNull Context appContext, @NonNull AppInfoViewModel.AppInfo appInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA || mIsExternalApk
                || appInfo.pendingJobs.isEmpty()) {
            return;
        }
        synchronized (mListItems) {
            mListItems.add(ListItem.newGroupStart(appContext.getString(R.string.pending_jobs)));
            for (JobSchedulerCompat.PendingJob job : appInfo.pendingJobs) {
                String service = job.getService();
                String title = appContext.getString(R.string.pending_job, job.getJobId());
                String reasons = TextUtils.join(", ", job.getReasons());
                String detail = service.isEmpty()
                        ? appContext.getString(R.string.pending_job_reasons, reasons)
                        : appContext.getString(R.string.pending_job_details, service, reasons);
                mListItems.add(ListItem.newSelectableRegularItem(title, detail));
            }
        }
    }

    @VisibleForTesting
    @NonNull
    static String getExitReasonLabel(@NonNull Context context, int reason) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return String.valueOf(reason);
        }
        switch (reason) {
            case ApplicationExitInfo.REASON_EXIT_SELF:
                return context.getString(R.string.exit_reason_exit_self);
            case ApplicationExitInfo.REASON_SIGNALED:
                return context.getString(R.string.exit_reason_signaled);
            case ApplicationExitInfo.REASON_LOW_MEMORY:
                return context.getString(R.string.exit_reason_low_memory);
            case ApplicationExitInfo.REASON_CRASH:
                return context.getString(R.string.exit_reason_crash);
            case ApplicationExitInfo.REASON_CRASH_NATIVE:
                return context.getString(R.string.exit_reason_crash_native);
            case ApplicationExitInfo.REASON_ANR:
                return context.getString(R.string.exit_reason_anr);
            case ApplicationExitInfo.REASON_INITIALIZATION_FAILURE:
                return context.getString(R.string.exit_reason_initialization_failure);
            case ApplicationExitInfo.REASON_PERMISSION_CHANGE:
                return context.getString(R.string.exit_reason_permission_change);
            case ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE:
                return context.getString(R.string.exit_reason_excessive_resource);
            case ApplicationExitInfo.REASON_USER_REQUESTED:
                return context.getString(R.string.exit_reason_user_requested);
            case ApplicationExitInfo.REASON_USER_STOPPED:
                return context.getString(R.string.exit_reason_user_stopped);
            case ApplicationExitInfo.REASON_DEPENDENCY_DIED:
                return context.getString(R.string.exit_reason_dependency_died);
            case ApplicationExitInfo.REASON_OTHER:
                return context.getString(R.string.exit_reason_other);
            case 14: // REASON_FREEZER (API 33)
                return context.getString(R.string.exit_reason_freezer);
            case 15: // REASON_PACKAGE_STATE_CHANGE (API 34)
                return context.getString(R.string.exit_reason_package_state_change);
            case 16: // REASON_PACKAGE_UPDATED (API 34)
                return context.getString(R.string.exit_reason_package_updated);
            case ExitHistoryDiagnostics.REASON_MEMORY_LIMITER: // REASON_MEMORY_LIMITER (API 37.2)
                return context.getString(R.string.exit_reason_memory_limiter);
            default:
                return context.getString(R.string.exit_reason_unknown, reason);
        }
    }

    @GuardedBy("mListItems")
    private void addSelinuxInfo(@NonNull Context appContext, @NonNull AppInfoViewModel.AppInfo appInfo) {
        if (appInfo.seInfo != null) {
            mListItems.add(ListItem.newSelectableRegularItem(appContext.getString(R.string.selinux_policy_info),
                    appInfo.seInfo));
        }
        CharSequence fileContexts = getSelinuxFileContexts(appContext, appInfo);
        if (fileContexts != null) {
            ListItem fileContextsItem = ListItem.newSelectableRegularItem(appContext.getString(R.string.selinux_file_contexts),
                    fileContexts);
            fileContextsItem.setMonospace(true);
            mListItems.add(fileContextsItem);
        }
        CharSequence processContexts = getSelinuxProcessContexts(appInfo);
        if (processContexts != null) {
            ListItem processContextsItem = ListItem.newSelectableRegularItem(appContext.getString(R.string.selinux_process_contexts),
                    processContexts);
            processContextsItem.setMonospace(true);
            mListItems.add(processContextsItem);
        }
    }

    @Nullable
    private CharSequence getSelinuxFileContexts(@NonNull Context appContext,
                                                @NonNull AppInfoViewModel.AppInfo appInfo) {
        StringBuilder fileContexts = new StringBuilder();
        appendSelinuxContext(fileContexts, appContext.getString(R.string.data_dir), appInfo.dataDirSelinuxContext);
        appendSelinuxContext(fileContexts, appContext.getString(R.string.source_dir), appInfo.sourceFileSelinuxContext);
        return fileContexts.length() == 0 ? null : fileContexts;
    }

    @Nullable
    private CharSequence getSelinuxProcessContexts(@NonNull AppInfoViewModel.AppInfo appInfo) {
        if (appInfo.processSelinuxContexts.isEmpty()) {
            return null;
        }
        StringBuilder processContexts = new StringBuilder();
        for (AppSelinuxContexts.ProcessContext processContext : appInfo.processSelinuxContexts) {
            if (processContexts.length() > 0) {
                processContexts.append('\n');
            }
            processContexts.append(processContext.processName)
                    .append(" (")
                    .append(processContext.pid)
                    .append("): ")
                    .append(processContext.context);
        }
        return processContexts;
    }

    private static void appendSelinuxContext(@NonNull StringBuilder builder, @NonNull CharSequence label,
                                             @Nullable String context) {
        if (context == null) {
            return;
        }
        if (builder.length() > 0) {
            builder.append('\n');
        }
        builder.append(label).append(": ").append(context);
    }

    @NonNull
    private String getDevicePageSizeLabel(@NonNull Context appContext) {
        long pageSize;
        try {
            pageSize = Os.sysconf(OsConstants._SC_PAGESIZE);
        } catch (Exception t) {
            return appContext.getString(R.string.device_page_size_unknown);
        }
        if (pageSize == 16384L) {
            return appContext.getString(R.string.device_page_size_16k);
        }
        if (pageSize == 4096L) {
            return appContext.getString(R.string.device_page_size_4k);
        }
        return appContext.getString(R.string.device_page_size_other, pageSize);
    }

    @NonNull
    private String getHiddenApiEnforcementPolicy(@NonNull Context appContext, int policy) {
        switch (policy) {
            case HIDDEN_API_ENFORCEMENT_DEFAULT:
                return appContext.getString(R.string.hidden_api_enf_default_policy);
            default:
            case HIDDEN_API_ENFORCEMENT_DISABLED:
                return appContext.getString(R.string.hidden_api_enf_policy_none);
            case HIDDEN_API_ENFORCEMENT_JUST_WARN:
                return appContext.getString(R.string.hidden_api_enf_policy_warn);
            case HIDDEN_API_ENFORCEMENT_ENABLED:
                return appContext.getString(R.string.hidden_api_enf_policy_dark_grey_and_black);
            case HIDDEN_API_ENFORCEMENT_BLACK:
                return appContext.getString(R.string.hidden_api_enf_policy_black);
        }
    }

    private void setDataUsage(@NonNull Context appContext, @NonNull AppInfoViewModel.AppInfo appInfo) {
        AppUsageStatsManager.DataUsage dataUsage = appInfo.dataUsage;
        if (dataUsage == null) {
            // No permission
            return;
        }
        // Hide data usage if:
        // 1. The user is not the current user, AND
        // 2. Remote UID is not system UID
        if (mUserId != UserHandleHidden.myUserId()
                && !SelfPermissions.isSystem()) {
            return;
        }
        synchronized (mListItems) {
            if (!isAdded()) return;
            mListItems.add(ListItem.newGroupStart(appContext.getString(R.string.data_usage_msg)));
            mListItems.add(ListItem.newInlineItem(appContext.getString(R.string.data_transmitted),
                    getReadableSize(appContext, dataUsage.getTx())));
            mListItems.add(ListItem.newInlineItem(appContext.getString(R.string.data_received),
                    getReadableSize(appContext, dataUsage.getRx())));
        }
    }

    @MainThread
    private void setupVerticalView(AppInfoViewModel.AppInfo appInfo) {
        mLastAppInfo = appInfo;
        Context appContext = requireContext().getApplicationContext();
        int generation = ++mListGeneration;
        if (mListFuture != null) mListFuture.cancel(true);
        mListFuture = ThreadUtils.postOnBackgroundThread(() -> {
            synchronized (mListItems) {
                mListItems.clear();
                setAppIdentity(appContext, appInfo);
                if (!mIsExternalApk) {
                    setPathsAndDirectories(appContext, appInfo);
                    setDataUsage(appContext, appInfo);
                    // Storage and Cache
                    if (FeatureController.isUsageAccessEnabled()) {
                        setStorageAndCache(appContext, appInfo);
                    }
                }
                setMoreInfo(appContext, appInfo);
                addApkContents(appContext);
                addMediaCapture(appContext);
                addPendingJobInfo(appContext, appInfo);
                addStartHistoryInfo(appContext, appInfo);
                addExitHistoryInfo(appContext, appInfo);
                postVerticalListUpdate(generation);
            }
        });
    }

    @GuardedBy("mListItems")
    private void postVerticalListUpdate(int generation) {
        // DiffUtil must see a stable list even if another refresh clears the builder.
        List<ListItem> snapshot = new ArrayList<>(mListItems);
        ThreadUtils.postOnMainThread(() -> {
            if (generation != mListGeneration || mAdapter == null) return;
            ++mLoadedItemCount;
            if (mLoadedItemCount >= 4) {
                showProgressIndicator(false);
            }
            mAdapter.setAdapterList(snapshot);
        });
    }

    /**
     * Redraws the list with the latest App Info once a result that came separately is in.
     */
    private void refreshVerticalView() {
        AppInfoViewModel.AppInfo appInfo = mLastAppInfo;
        if (appInfo != null && isAdded()) {
            setupVerticalView(appInfo);
        }
    }

    /**
     * Adds the base APK's short SHA-256 to the version line. A long press copies the whole hash.
     */
    private void setApkSha256(@Nullable String sha256) {
        if (mPackageInfo == null) {
            return;
        }
        CharSequence version = getString(R.string.version_name_with_code, mPackageInfo.versionName,
                PackageInfoCompat.getLongVersionCode(mPackageInfo));
        mVersionView.setText(ApkHashCache.versionWithShortSha(requireContext(), version, sha256));
        if (sha256 != null) {
            mVersionView.setOnLongClickListener(v -> {
                Utils.copyToClipboard(ContextUtils.getContext(), "SHA-256", sha256);
                return true;
            });
        } else {
            mVersionView.setOnLongClickListener(null);
            mVersionView.setLongClickable(false);
        }
    }

    @GuardedBy("mListItems")
    private void addApkContents(@NonNull Context appContext) {
        AppInfoSectionsBuilder.addApkContents(appContext, mListItems, mApkContents, mTvSupport, this::showLicenseFiles);
    }

    private void showLicenseFiles(@NonNull LicenseDetector.Result license) {
        AppInfoSectionsBuilder.showLicenseFiles(requireActivity(), license);
    }

    @GuardedBy("mListItems")
    private void addMediaCapture(@NonNull Context appContext) {
        AppInfoSectionsBuilder.addMediaCapture(appContext, mListItems, mMediaCapture);
    }

    @Nullable
    private Path[] getSharedPrefs(@Nullable String sourceDir) {
        return AppInfoSectionsBuilder.getSharedPrefs(sourceDir);
    }

    @Nullable
    private Path[] getDatabases(@Nullable String sourceDir) {
        return AppInfoSectionsBuilder.getDatabases(sourceDir);
    }

    @GuardedBy("mListItems")
    private void setStorageAndCache(@NonNull Context appContext, AppInfoViewModel.AppInfo appInfo) {
        if (FeatureController.isUsageAccessEnabled()) {
            // Grant optional READ_PHONE_STATE permission
            if (AppUsageStatsManager.requireReadPhoneStatePermission()) {
                ThreadUtils.postOnMainThread(() -> {
                    if (mAskedForPhoneState || !isAdded()) return;
                    mAskedForPhoneState = true;
                    mRequestPerm.launch(Manifest.permission.READ_PHONE_STATE, granted -> {
                        if (granted) {
                            mAppInfoModel.loadAppInfo(mPackageInfo, mIsExternalApk);
                        }
                    });
                });
            }
        }
        // The Usage Access screen changes only AppManagerNG's own grant, so that grant alone decides
        // whether to send the user there; a privileged identity's grant is irrelevant (issue #16).
        if (!SelfPermissions.hasAppUsageAccessGrant()) {
            ThreadUtils.postOnMainThread(() -> {
                // This list is rebuilt each time App details posts its data, often twice while it
                // opens, so ask once per screen
                if (mAskedForUsageAccess || !isAdded()) return;
                mAskedForUsageAccess = true;
                new MaterialAlertDialogBuilder(mActivity)
                        .setTitle(R.string.grant_usage_access)
                        .setMessage(R.string.grant_usage_acess_message)
                        .setPositiveButton(R.string.go, (dialog, which) -> {
                            try {
                                mActivityLauncher.launch(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS), result -> {
                                    if (SelfPermissions.hasAppUsageAccessGrant()) {
                                        FeatureController.getInstance().modifyState(FeatureController
                                                .FEAT_USAGE_ACCESS, true);
                                        // Reload app info
                                        mAppInfoModel.loadAppInfo(mPackageInfo, mIsExternalApk);
                                    }
                                });
                            } catch (SecurityException ignore) {
                            }
                        })
                        .setNegativeButton(R.string.cancel, null)
                        .setNeutralButton(R.string.never_ask, (dialog, which) -> FeatureController.getInstance()
                                .modifyState(FeatureController.FEAT_USAGE_ACCESS, false))
                        .setCancelable(false)
                        .show();
            });
            return;
        }
        PackageSizeInfo sizeInfo = appInfo.sizeInfo;
        if (sizeInfo == null) return;
        AppInfoSectionsBuilder.addStorageAndCacheItems(appContext, mListItems, sizeInfo);
    }

    @MainThread
    private void freeze(boolean freeze) {
        if (mMainModel == null) return;
        if (freeze) {
            mMainModel.loadFreezeType();
        } else {
            // Unfreeze
            ThreadUtils.postOnBackgroundThread(this::doUnfreeze);
        }
    }

    private void showFreezeDialog(int freezeType, boolean isCustom) {
        View view = View.inflate(mActivity, R.layout.item_checkbox, null);
        MaterialCheckBox checkBox = view.findViewById(R.id.checkbox);
        checkBox.setText(R.string.remember_option_for_this_app);
        checkBox.setChecked(isCustom);
        FreezeUnfreeze.getFreezeDialog(mActivity, freezeType)
                .setIcon(R.drawable.ic_snowflake)
                .setTitle(R.string.freeze)
                .setView(view)
                .setPositiveButton(R.string.freeze, (dialog, which, selectedItem) -> {
                    if (selectedItem == null) {
                        return;
                    }
                    ThreadUtils.postOnBackgroundThread(() -> doFreeze(selectedItem, checkBox.isChecked()));
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @WorkerThread
    private void doFreeze(@FreezeUtils.FreezeMethod int freezeType, boolean remember) {
        Context context = mActivity != null ? mActivity : ContextUtils.getContext();
        if (!AppInfoPackageActions.freeze(context, mPackageName, mUserId, freezeType, remember)) {
            ThreadUtils.postOnMainThread(() -> displayLongToast(R.string.failed_to_freeze, mAppLabel));
        }
    }

    @WorkerThread
    private void doUnfreeze() {
        Context context = mActivity != null ? mActivity : ContextUtils.getContext();
        if (!AppInfoPackageActions.unfreeze(context, mPackageName, mUserId)) {
            ThreadUtils.postOnMainThread(() -> displayLongToast(R.string.failed_to_unfreeze, mAppLabel));
        }
    }

    @WorkerThread
    private void doLiftExternalPause() {
        Context context = mActivity != null ? mActivity : ContextUtils.getContext();
        if (!AppInfoPackageActions.liftExternalSuspension(context, mPackageName, mUserId)) {
            ThreadUtils.postOnMainThread(() -> displayLongToast(R.string.failed_to_unfreeze, mAppLabel));
        } else {
            ThreadUtils.postOnMainThread(this::refreshDetails);
        }
    }

    @MainThread
    private void hide(boolean hide) {
        ThreadUtils.postOnBackgroundThread(() -> doHide(hide));
    }

    @WorkerThread
    private void doHide(boolean hide) {
        if (AppInfoPackageActions.hide(mPackageName, mUserId, hide)) {
            ThreadUtils.postOnMainThread(() -> {
                UIUtils.displayShortToast(R.string.done);
                refreshDetails();
            });
        } else {
            ThreadUtils.postOnMainThread(() -> displayLongToast(hide
                    ? R.string.failed_to_hide
                    : R.string.failed_to_unhide, mAppLabel));
        }
    }

    private void createFreezeShortcut(boolean isFrozen) {
        if (mMainModel == null) return;
        List<Integer> allFlags = new ArrayList<>(3);
        for (int i = 0; i < 3; ++i) {
            allFlags.add(1 << i);
        }
        new SearchableMultiChoiceDialogBuilder<>(mActivity, allFlags, R.array.freeze_unfreeze_flags)
                .setTitle(R.string.freeze_unfreeze)
                .setPositiveButton(R.string.create_shortcut, (dialog, which, selections) -> {
                    int flags = 0;
                    for (int flag : selections) {
                        flags |= flag;
                    }
                    Bitmap icon = getBitmapFromDrawable(mIconView.getDrawable());
                    FreezeUnfreezeShortcutInfo shortcutInfo = new FreezeUnfreezeShortcutInfo(mPackageName, mUserId, flags);
                    shortcutInfo.setName(getString(isFrozen ? R.string.shortcut_unfreeze_app
                            : R.string.shortcut_freeze_app, mAppLabel));
                    shortcutInfo.setIcon(isFrozen ? getDimmedBitmap(icon) : icon);
                    CreateShortcutDialogFragment dialog1 = CreateShortcutDialogFragment.getInstance(shortcutInfo);
                    dialog1.show(getChildFragmentManager(), CreateShortcutDialogFragment.TAG);
                })
                .show();
    }

    private void createAppActionShortcut(@NonNull @AppActionShortcutInfo.ShortcutAction String action,
                                         @StringRes int labelRes,
                                         @DrawableRes int iconRes) {
        AppActionShortcutInfo shortcutInfo = new AppActionShortcutInfo(mPackageName, mUserId, action);
        shortcutInfo.setName(getString(labelRes, mAppLabel));
        Drawable icon = ContextCompat.getDrawable(requireContext(), iconRes);
        shortcutInfo.setIcon(icon != null ? getBitmapFromDrawable(icon) : getBitmapFromDrawable(mIconView.getDrawable()));
        CreateShortcutDialogFragment dialog = CreateShortcutDialogFragment.getInstance(shortcutInfo);
        dialog.show(getChildFragmentManager(), CreateShortcutDialogFragment.TAG);
    }

    private void showForceStopShortcutOptions() {
        new MaterialAlertDialogBuilder(mActivity)
                .setTitle(getString(R.string.shortcut_force_stop_app, mAppLabel))
                .setItems(new CharSequence[]{
                        getString(R.string.create_shortcut),
                        getString(R.string.force_stop_tile_set_app)
                }, (dialog, which) -> {
                    if (which == 0) {
                        createAppActionShortcut(AppActionShortcutInfo.ACTION_FORCE_STOP,
                                R.string.shortcut_force_stop_app, R.drawable.ic_stop);
                    } else {
                        ForceStopTileController.setSelectedTarget(mPackageName, mUserId);
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            ForceStopTileService.requestAddTile(mActivity);
                        }
                        UIUtils.displayShortToast(R.string.force_stop_tile_app_set, mAppLabel);
                    }
                })
                .show();
    }

    private void displayInstallerDialog(@NonNull InstallSourceInfoCompat installSource) {
        AppInfoSectionsBuilder.displayInstallerDialog(requireContext(), installSource, mUserId);
    }

    /**
     * Get Unix time to formatted time.
     *
     * @param time Unix time
     * @return Formatted time
     */
    @NonNull
    private String getTime(@NonNull Context context, long time) {
        return DateUtils.formatLongDateTime(context, time);
    }

    /**
     * Format sizes (bytes to B, KB, MB etc.).
     *
     * @param size Size in Bytes
     * @return Formatted size
     */
    private String getReadableSize(@NonNull Context context, long size) {
        return Formatter.formatFileSize(context, size);
    }

    private void showProgressIndicator(boolean show) {
        if (mProgressIndicator == null) return;
        if (show) mProgressIndicator.show();
        else mProgressIndicator.hide();
    }
}
