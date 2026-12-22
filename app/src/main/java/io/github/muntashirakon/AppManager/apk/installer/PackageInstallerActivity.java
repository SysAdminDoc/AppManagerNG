// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.installer;

import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_ABORTED;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_BLOCKED;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_CONFLICT;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_INCOMPATIBLE;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_INCOMPATIBLE_ROM;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_INVALID;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_SECURITY;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_SESSION_ABANDON;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_SESSION_COMMIT;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_SESSION_CREATE;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_SESSION_WRITE;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_SIGNER_PIN;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_FAILURE_STORAGE;
import static io.github.muntashirakon.AppManager.apk.installer.PackageInstallerCompat.STATUS_SUCCESS;

import android.Manifest;
import android.annotation.UserIdInt;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.UserHandleHidden;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.text.style.RelativeSizeSpan;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.UiThread;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.content.pm.PackageInfoCompat;
import androidx.core.os.BundleCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;

import io.github.muntashirakon.AppManager.BaseActivity;
import io.github.muntashirakon.AppManager.BuildConfig;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.StaticDataset;
import io.github.muntashirakon.AppManager.accessibility.AccessibilityMultiplexer;
import io.github.muntashirakon.AppManager.adb.AdbUtils;
import io.github.muntashirakon.AppManager.apk.ApkFile;
import io.github.muntashirakon.AppManager.apk.ApkSource;
import io.github.muntashirakon.AppManager.apk.CachedApkSource;
import io.github.muntashirakon.AppManager.apk.installer.sandbox.InstallSandboxes;
import io.github.muntashirakon.AppManager.apk.splitapk.SplitApkChooser;
import io.github.muntashirakon.AppManager.apk.whatsnew.WhatsNewFragment;
import io.github.muntashirakon.AppManager.compat.ApplicationInfoCompat;
import io.github.muntashirakon.AppManager.compat.AdvancedProtectionCompat;
import io.github.muntashirakon.AppManager.compat.DeveloperVerificationCompat;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.crypto.auth.ActionAuthGate;
import io.github.muntashirakon.AppManager.details.AppDetailsActivity;
import io.github.muntashirakon.AppManager.intercept.IntentCompat;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.misc.ReportLocale;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.settings.Ops;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.types.ForegroundService;
import io.github.muntashirakon.AppManager.users.Users;
import io.github.muntashirakon.AppManager.utils.ClipboardUtils;
import io.github.muntashirakon.AppManager.utils.NotificationUtils;
import io.github.muntashirakon.AppManager.utils.PackageUtils;
import io.github.muntashirakon.AppManager.utils.StoragePermission;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.AppManager.utils.Utils;
import io.github.muntashirakon.io.Paths;

/**
 * Activity that manages installing and confirming package installation. Actual installation is done by
 * {@link PackageInstallerService}.
 * <p>
 * How the installer works:
 * <ol>
 * <li>When the installation of a package is requested, it is either stored in queue or loaded directly if the queue is
 * empty.
 * <li>Then, it is checked whether there's an already installed package by the same name. If there exists any, the user
 * is offered to reinstall, upgrade or downgrade the package depending on the features supported by the present mode of
 * operation. Otherwise, the user is asked to confirm installation. Before doing so, however, a changelog may be
 * listed if it is enabled in settings.
 * <li>Next, if it is a split app, the user is asked to choose the splits to be installed. Otherwise, the installer
 * proceeds to the next phase directly.
 * <li>If display options is enabled, the options are displayed so that the user can tweak the present installer.
 * Otherwise, the installed proceeds to the next phase.
 * <li>Installer takes necessary steps to launch a installer service to initiate the installation.
 * </ol>
 */
public class PackageInstallerActivity extends BaseActivity implements InstallerDialogHelper.OnClickButtonsListener {
    public static final String TAG = PackageInstallerActivity.class.getSimpleName();

    @NonNull
    public static Intent getLaunchableInstance(@NonNull Context context, @NonNull Uri uri) {
        Intent intent = new Intent(context, PackageInstallerActivity.class);
        intent.setData(uri);
        return intent;
    }

    @NonNull
    public static Intent getLaunchableInstance(@NonNull Context context, ApkSource apkSource) {
        Intent intent = new Intent(context, PackageInstallerActivity.class);
        IntentCompat.putWrappedParcelableExtra(intent, EXTRA_APK_FILE_LINK, apkSource);
        return intent;
    }

    @NonNull
    public static Intent getLaunchableInstance(@NonNull Context context, @NonNull String packageName) {
        Intent intent = new Intent(context, PackageInstallerActivity.class);
        intent.setData(Uri.parse("package:" + packageName));
        return intent;
    }

    private static final String EXTRA_APK_FILE_LINK = "link";
    static final String EXTRA_BATCH_INSTALL = BuildConfig.APPLICATION_ID + ".extra.BATCH_INSTALL";
    // Batch mode skips this app's own install prompt, and the activity is exported, so only an
    // intent built in this process may ask for it. The token never leaves the process; an intent
    // redelivered after a restart carries a stale one and simply gets the usual prompt.
    private static final String BATCH_INSTALL_TOKEN = UUID.randomUUID().toString();
    public static final String ACTION_PACKAGE_INSTALLED = BuildConfig.APPLICATION_ID + ".action.PACKAGE_INSTALLED";
    private static final String STATE_HELD_INTENTS = "held_intents";
    private static final String STATE_HELD_SENDERS = "held_senders";
    private static final String STATE_POST_AUTH_BUNDLE = "post_auth_bundle";
    private static final String STATE_INSTALLER_UI_ACTIVE = "installer_ui_active";
    private static final String STATE_CURRENT_ITEM = "current_item";
    private static final String STATE_CURRENT_BATCH = "current_batch";
    private static final String STATE_QUEUED_ITEMS = "queued_items";
    private static final String STATE_QUEUED_BATCH_FLAGS = "queued_batch_flags";
    private static final String STATE_BATCH_TOKEN = "batch_token";
    private static final String STATE_INSTALLING_CURRENT = "installing_current";
    private static final String STATE_FINISHED_DIALOG_SHOWN = "finished_dialog_shown";
    private static final String STATE_FINISHED_PACKAGE = "finished_package";
    private static final String STATE_FINISHED_MESSAGE = "finished_message";
    private static final String STATE_FINISHED_STATUS_MESSAGE = "finished_status_message";
    private static final String STATE_FINISHED_DISPLAY_OPEN = "finished_display_open";
    private static final String STATE_FINISHED_STATUS_CODE = "finished_status_code";
    private static final String STATE_SESSION_ID = "session_id";
    private static final String STATE_PACKAGE_NAME = "package_name";
    private static final String STATE_CALLER_WANTS_RESULT = "caller_wants_result";
    private static final String STATE_LAST_USER_ID = "last_user_id";
    private static final String STATE_LAST_INSTALL_STATUS = "last_install_status";
    private static final String STATE_LAST_INSTALLED_PACKAGE = "last_installed_package";
    private static final String STATE_INSTALLER_OPTIONS = "installer_options";
    private static final String STATE_PENDING_CHECKSUM_INTENT = "pending_checksum_intent";
    private static final String STATE_PENDING_CHECKSUM_SHA256 = "pending_checksum_sha256";

    /** An intent sent while the lock screen was up, with the app that sent it. */
    private static final class HeldIntent {
        @NonNull
        final Intent intent;
        @Nullable
        final String sender;

        HeldIntent(@NonNull Intent intent, @Nullable String sender) {
            this.intent = intent;
            this.sender = sender;
        }
    }

    @NonNull
    public static Intent getBatchInstallInstance(@NonNull Context context, @NonNull ArrayList<Uri> uris) {
        if (uris.isEmpty()) {
            throw new IllegalArgumentException("At least one APK URI is required.");
        }
        ArrayList<Uri> safeUris = new ArrayList<>(uris.size());
        for (Uri uri : uris) {
            if (uri == null) {
                throw new IllegalArgumentException("APK URI must not be null.");
            }
            safeUris.add(uri);
        }
        Intent intent = new Intent(context, PackageInstallerActivity.class)
                .setAction(Intent.ACTION_SEND_MULTIPLE)
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, safeUris)
                .putExtra(EXTRA_BATCH_INSTALL, BATCH_INSTALL_TOKEN)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        ClipData clipData = ClipData.newRawUri("", safeUris.get(0));
        for (int i = 1; i < safeUris.size(); ++i) {
            clipData.addItem(new ClipData.Item(safeUris.get(i)));
        }
        intent.setClipData(clipData);
        return intent;
    }

    /**
     * Queues one source for installing without the per-app prompt, like the multi-URI batch
     * instance. Sending several of these in a row queues them all.
     */
    @NonNull
    public static Intent getBatchInstallInstance(@NonNull Context context, @NonNull ApkSource apkSource) {
        return getLaunchableInstance(context, apkSource).putExtra(EXTRA_BATCH_INSTALL, BATCH_INSTALL_TOKEN);
    }

    /**
     * Whether an intent asks to install without the per-app prompt. Only the batch instances
     * built above can.
     */
    @VisibleForTesting
    public static boolean isBatchRequest(@NonNull Intent intent) {
        return BATCH_INSTALL_TOKEN.equals(intent.getStringExtra(EXTRA_BATCH_INSTALL));
    }

    /**
     * For each queued item in order, whether it'll install without the per-app prompt.
     */
    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    @NonNull
    List<Boolean> queuedItemsSkippingPrompt() {
        synchronized (mApkQueue) {
            List<Boolean> skips = new ArrayList<>(mApkQueue.size());
            for (ApkQueueItem item : mApkQueue) {
                skips.add(mBatchItems.contains(item));
            }
            return skips;
        }
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    @NonNull
    List<ApkQueueItem> queuedItems() {
        synchronized (mApkQueue) {
            return new ArrayList<>(mApkQueue);
        }
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    @Nullable
    ApkQueueItem currentItem() {
        return mCurrentItem;
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    boolean isCurrentItemBatch() {
        return mBatchInstall;
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    int currentSessionId() {
        return mSessionId;
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    @Nullable
    String currentPackageName() {
        return mPackageName;
    }

    /**
     * @param sender The app that sent the intent, worked out while it was being delivered
     * @return how many items the intent added
     */
    private int enqueue(@NonNull Intent intent, @Nullable String sender) {
        List<ApkQueueItem> items = queueItemsFrom(intent, sender);
        synchronized (mApkQueue) {
            mApkQueue.addAll(items);
            if (isBatchRequest(intent)) {
                mBatchItems.addAll(items);
            }
        }
        return items.size();
    }

    /**
     * Everything an intent asks to install: its data URIs plus a wrapped {@link ApkSource}.
     */
    @VisibleForTesting
    @NonNull
    static List<ApkQueueItem> queueItemsFrom(@NonNull Intent intent, @Nullable String originatingPackage) {
        List<ApkQueueItem> items = new ArrayList<>(ApkQueueItem.fromIntent(intent, originatingPackage));
        ApkSource apkSource = IntentCompat.getUnwrappedParcelableExtra(intent, EXTRA_APK_FILE_LINK, ApkSource.class);
        if (apkSource != null) {
            items.add(ApkQueueItem.fromApkSource(apkSource));
        }
        return items;
    }

    private int mSessionId = -1;
    @Nullable
    private ApkQueueItem mCurrentItem;
    private String mPackageName;
    /**
     * Whether this activity is currently dealing with an apk
     */
    private boolean mIsDealingWithApk = false;
    @UserIdInt
    private int mLastUserId;
    private InstallerDialogHelper mDialogHelper;
    private PackageInstallerViewModel mModel;
    @Nullable
    private PackageInstallerService mService;
    private InstallerDialogFragment mInstallerDialogFragment;
    private boolean initiated = false;
    private boolean mBatchInstall;
    private boolean mInstallerUiActive;
    private boolean mServiceBound;
    private boolean mInstallingCurrentItem;
    private boolean mFinishedDialogShown;
    @Nullable
    private String mFinishedPackageName;
    @Nullable
    private CharSequence mFinishedMessage;
    @Nullable
    private String mFinishedStatusMessage;
    private boolean mFinishedDisplayOpenAndAppInfo;
    private int mFinishedStatusCode = STATUS_FAILURE_INVALID;
    @Nullable
    private Intent mPendingChecksumConfirmIntent;
    @Nullable
    private String mPendingChecksumSha256;
    @NonNull
    private List<InstallDependencyChecker.Issue> mPendingDependencyIssues = Collections.emptyList();
    private boolean mDeveloperVerificationWarningShown;
    private boolean mInstallActionAuthenticated;
    private boolean mBatchDowngradeWarningShown;
    private boolean mSplitCertMismatchDialogShown;
    private boolean mSplitCertMismatchCheckInProgress;
    private boolean mSplitCompatibilityWarningShown;
    private boolean mStoragePreflightDone;
    private boolean mCallerWantsResult;
    private int mLastInstallStatusCode = PackageInstallerCompat.STATUS_FAILURE_INVALID;
    @Nullable
    private String mLastInstalledPackage;
    private final View.OnClickListener mAppInfoClickListener = v -> {
        assert mCurrentItem != null;
        try {
            ApkSource apkSource = mCurrentItem.getApkSource();
            if (apkSource == null) {
                apkSource = mModel.getApkSource();
            }
            Intent appDetailsIntent = AppDetailsActivity.getIntent(this, apkSource, true);
            appDetailsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(appDetailsIntent);
        } finally {
            // We cannot trigger cancel here because the cached file will be deleted
            goToNext();
        }
    };
    private final InstallerOptions mInstallerOptions = InstallerOptions.getDefault();
    private final Queue<ApkQueueItem> mApkQueue = new LinkedList<>();
    // Queued items that came in a batch built by this app. Batch mode follows the item, so an APK
    // another app sends while a batch is running still gets the prompt. Guarded by mApkQueue.
    private final Set<ApkQueueItem> mBatchItems = Collections.newSetFromMap(new IdentityHashMap<>());
    // Intents sent while the app lock screen was up, in order, each with the app that sent it.
    // They're handled after the one that launched the installer, once onAuthenticated has queued
    // it, and they're kept in the saved state if the activity is recreated before that.
    private final List<HeldIntent> mIntentsWhileLocked = new ArrayList<>();
    private boolean mHeldIntentsRestored;
    /** Saved post-auth bundle carried through lock-screen recreations before onAuthenticated runs. */
    @Nullable
    private Bundle mPendingPostAuthState;
    private boolean mAuthenticated;
    private final ActivityResultLauncher<Intent> mConfirmIntentLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                // User did some interaction and the installer screen is closed now
                Intent broadcastIntent = new Intent(PackageInstallerCompat.ACTION_INSTALL_INTERACTION_END);
                broadcastIntent.setPackage(getPackageName());
                broadcastIntent.putExtra(PackageInstaller.EXTRA_PACKAGE_NAME, mPackageName);
                broadcastIntent.putExtra(PackageInstaller.EXTRA_SESSION_ID, mSessionId);
                getApplicationContext().sendBroadcast(broadcastIntent);
                if (!hasNext() && !mIsDealingWithApk) {
                    // No APKs left, this maybe a solo call
                    finish();
                } // else let the original activity decide what to do
            });

    private final AccessibilityMultiplexer mMultiplexer = AccessibilityMultiplexer.getInstance();
    private final StoragePermission mStoragePermission = StoragePermission.init(this);
    private final ServiceConnection mServiceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            if (!(service instanceof ForegroundService.Binder)) {
                return;
            }
            mService = ((ForegroundService.Binder) service).getService();
            if (mInstallingCurrentItem) {
                reconcileInProgressInstallWithService();
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            mService = null;
        }
    };

    @Override
    public boolean getTransparentBackground() {
        return true;
    }

    @Override
    protected void onAuthenticated(@Nullable Bundle savedInstanceState) {
        mAuthenticated = true;
        restoreIntentsSentWhileLocked(savedInstanceState);
        Bundle postAuthState = savedInstanceState != null
                ? savedInstanceState.getBundle(STATE_POST_AUTH_BUNDLE) : null;
        if (postAuthState == null) {
            postAuthState = mPendingPostAuthState;
        }
        mPendingPostAuthState = null;
        if (postAuthState != null) {
            restorePostAuthState(postAuthState);
            if (!mInstallerUiActive && mCurrentItem == null && !hasNext() && !heldIntentsAskToInstall()) {
                if (mPendingChecksumConfirmIntent != null && mPendingChecksumSha256 != null) {
                    showInstallChecksumDialog(mPendingChecksumConfirmIntent, mPendingChecksumSha256);
                }
                handleIntentsSentWhileLocked();
                return;
            }
            if (!mInstallerUiActive && mCurrentItem == null && !hasNext() && heldIntentsAskToInstall()) {
                // Enqueue held APK intents before setupInstallerUi() so init() -> goToNext() sees them
                mInstallerUiActive = true;
                handleIntentsSentWhileLocked();
                setupInstallerUi();
            } else {
                setupInstallerUi();
                handleIntentsSentWhileLocked();
            }
            if (mPendingChecksumConfirmIntent != null && mPendingChecksumSha256 != null) {
                showInstallChecksumDialog(mPendingChecksumConfirmIntent, mPendingChecksumSha256);
            }
            return;
        }
        final Intent intent = getIntent();
        if (intent == null) {
            triggerCancel();
            return;
        }
        Log.d(TAG, "On create, intent: %s", intent);
        boolean launchedForConfirmation = ACTION_PACKAGE_INSTALLED.equals(intent.getAction());
        if (launchedForConfirmation && !heldIntentsAskToInstall()) {
            handleNewIntent(intent, null);
            handleIntentsSentWhileLocked();
            return;
        }
        mCallerWantsResult = intent.getBooleanExtra(Intent.EXTRA_RETURN_RESULT, false);
        mInstallerUiActive = true;
        if (launchedForConfirmation) {
            // APKs sent while the lock screen was up still need the rest of the installer. Queue
            // them first: a confirmation that can't be shown closes an installer with nothing queued.
            handleIntentsSentWhileLocked();
            handleNewIntent(intent, null);
        } else {
            enqueue(intent, Utils.getRealReferrer(this));
            handleIntentsSentWhileLocked();
        }
        setupInstallerUi();
    }

    private void setupInstallerUi() {
        if (mModel != null && mInstallerDialogFragment != null) {
            return;
        }
        mInstallerUiActive = true;
        if (mModel == null) {
            mModel = new ViewModelProvider(this).get(PackageInstallerViewModel.class);
        }
        if (!mServiceBound) {
            if (!bindService(
                    new Intent(this, PackageInstallerService.class), mServiceConnection, BIND_AUTO_CREATE)) {
                throw new RuntimeException("Unable to bind PackageInstallerService");
            }
            mServiceBound = true;
        }
        Fragment existing = getSupportFragmentManager().findFragmentByTag(InstallerDialogFragment.TAG);
        if (existing instanceof InstallerDialogFragment) {
            mInstallerDialogFragment = (InstallerDialogFragment) existing;
            mInstallerDialogFragment.setCancelable(false);
            mInstallerDialogFragment.setFragmentStartedCallback(this::init);
            if (mInstallerDialogFragment.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)
                    && mInstallerDialogFragment.getDialog() instanceof AlertDialog) {
                init(mInstallerDialogFragment, (AlertDialog) mInstallerDialogFragment.getDialog());
            }
        } else {
            mInstallerDialogFragment = new InstallerDialogFragment();
            mInstallerDialogFragment.setCancelable(false);
            mInstallerDialogFragment.setFragmentStartedCallback(this::init);
            mInstallerDialogFragment.showNow(getSupportFragmentManager(), InstallerDialogFragment.TAG);
        }
    }

    private void observeViewModel() {
        mModel.packageInfoLiveData().observe(this, newPackageInfo -> {
            if (mInstallingCurrentItem || mFinishedDialogShown) {
                return;
            }
            if (newPackageInfo == null) {
                if (mBatchInstall) {
                    UIUtils.displayShortToast(R.string.failed_to_fetch_package_info);
                    goToNext();
                    return;
                }
                mDialogHelper.showParseFailedDialog(mModel.getLoadFailureName(), mModel.getLoadFailureReason(),
                        v -> triggerCancel());
                return;
            }
            mPendingDependencyIssues = collectDependencyIssues(newPackageInfo, false);
            String versionInfo = getVersionInfoWithTrackers(newPackageInfo);
            mDialogHelper.onParseSuccess(mModel.getAppLabel(), versionInfo,
                    mModel.getAppIcon(), v -> displayInstallerOptions((dialog1, which, options) -> {
                        if (options != null) {
                            mInstallerOptions.copy(options);
                        }
                    }));
            if (mBatchInstall) {
                triggerBatchInstall();
                return;
            }
            showFileNameChecksumAsync(versionInfo, mModel.getApkFile(), mCurrentItem);
            displayChangesOrInstallationPrompt();
        });
        mModel.packageUninstalledLiveData().observe(this, success -> {
            if (mInstallingCurrentItem || mFinishedDialogShown || mCurrentItem == null) {
                return;
            }
            if (success) {
                install();
            } else {
                // Uninstall failures live on the same dialog but have no PackageInstaller status
                // code; pass STATUS_SUCCESS so the install-specific "Copy diagnostic info" button
                // stays hidden (App Info is also hidden because displayOpenAndAppInfo = false).
                showInstallationFinishedDialog(mModel.getPackageName(), getString(R.string.failed_to_uninstall_app),
                        null, false, STATUS_SUCCESS);
            }
        });
        // A reinstall a signer pin refuses never uninstalls the app; this is the dialog the install
        // would have ended with
        mModel.signerPinRefusalLiveData().observe(this, refusal -> {
            if (SelfReplaceGuard.refuses(this, mModel.getPackageName())) {
                // Not a signer pin: this app never uninstalls itself (#45)
                showSelfReplaceExplanation();
                return;
            }
            showInstallationFinishedDialog(mModel.getPackageName(), STATUS_FAILURE_SIGNER_PIN, null,
                    "STATUS_FAILURE_SIGNER_PIN: " + refusal);
        });
    }

    @Override
    protected void onDestroy() {
        if (mServiceBound) {
            mServiceBound = false;
            unbindService(mServiceConnection);
        }
        unsetInstallFinishedListener();
        // Only delete the cached file when finishing without handing ownership to the service;
        // configuration changes and background recreation still need it.
        if (isFinishing() && !mInstallingCurrentItem
                && mCurrentItem != null && (mCurrentItem.getApkSource() instanceof CachedApkSource)) {
            ((CachedApkSource) mCurrentItem.getApkSource()).cleanup();
        }
        super.onDestroy();
    }

    private void init(@NonNull InstallerDialogFragment fragment, @NonNull AlertDialog dialog) {
        // Make sure that it's only initiated once
        if (initiated) {
            return;
        }
        initiated = true;
        mDialogHelper = new InstallerDialogHelper(fragment, dialog);
        if (mCurrentItem != null) {
            mIsDealingWithApk = true;
            if (mFinishedDialogShown) {
                observeViewModel();
                showInstallationFinishedDialog(mFinishedPackageName, mFinishedMessage,
                        mFinishedStatusMessage, mFinishedDisplayOpenAndAppInfo, mFinishedStatusCode);
            } else if (mInstallingCurrentItem) {
                observeViewModel();
                boolean canDisplayNotification = Utils.canDisplayNotification(this);
                mDialogHelper.showInstallProgressDialog(canDisplayNotification ? v -> {
                    mInstallingCurrentItem = false;
                    unsetInstallFinishedListener();
                    goToNext();
                } : null);
                if (mService != null) {
                    reconcileInProgressInstallWithService();
                }
            } else {
                // Initialize progress chrome BEFORE attaching observers so a synchronously
                // delivered cached PackageInfo on configuration change is not wiped out.
                mDialogHelper.initProgress(v -> triggerCancel());
                observeViewModel();
                if (!mModel.hasLoadStarted()) {
                    mModel.getPackageInfo(mCurrentItem);
                }
            }
            return;
        }
        mDialogHelper.initProgress(v -> triggerCancel());
        observeViewModel();
        goToNext();
    }

    @UiThread
    private void reconcileInProgressInstallWithService() {
        if (mDialogHelper == null || !(mService instanceof PackageInstallerService)) {
            return;
        }
        PackageInstallerService service = (PackageInstallerService) mService;
        String expectedPkg = mPackageName != null ? mPackageName
                : (mCurrentItem != null ? mCurrentItem.getPackageName() : null);
        PackageInstallerService.FinishedResult pending = service.consumeLastUnobservedResult(expectedPkg);
        if (pending != null) {
            mInstallingCurrentItem = false;
            showInstallationFinishedDialog(pending.packageName, pending.status,
                    pending.blockingPackage, pending.statusMessage);
            return;
        }
        if (service.isInstallActive()) {
            setInstallFinishedListener();
            return;
        }
        // Service is idle (e.g. finished across process death); avoid hanging on progress dialog.
        mInstallingCurrentItem = false;
        unsetInstallFinishedListener();
        goToNext();
    }

    @UiThread
    private void displayChangesOrInstallationPrompt() {
        // This dialog either calls triggerInstall() or triggerCancel()
        PackageInfo installedPackageInfo = mModel.getInstalledPackageInfo();
        // Not installed, or installed (also uninstalled with data kept, or an uninstalled system app)
        boolean displayChanges = installedPackageInfo != null && Prefs.Installer.displayChanges();
        int actionRes = installAction(mModel.getNewPackageInfo()).labelRes;
        if (displayChanges) {
            WhatsNewFragment dialogFragment = WhatsNewFragment.getInstance(mModel.getNewPackageInfo(),
                    mModel.getInstalledPackageInfo());
            mDialogHelper.showWhatsNewDialog(actionRes, dialogFragment, new InstallerDialogHelper.OnClickButtonsListener() {
                @Override
                public void triggerInstall() {
                    displayInstallationPrompt(actionRes, true);
                }

                @Override
                public void triggerCancel() {
                    PackageInstallerActivity.this.triggerCancel();
                }
            }, mAppInfoClickListener);
            return;
        }
        displayInstallationPrompt(actionRes, false);
    }

    private void displayInstallationPrompt(int actionRes, boolean splitOnly) {
        if (mModel.getApkFile().isSplit()) {
            SplitApkChooser fragment = SplitApkChooser.getNewInstance(getVersionInfoWithTrackers(
                    mModel.getNewPackageInfo()), getString(actionRes));
            mDialogHelper.showApkChooserDialog(actionRes, fragment, this, mAppInfoClickListener);
            return;
        }
        if (!splitOnly) {
            // In unprivileged mode, a dialog is generated by the system. But we need to display it nonetheless in order
            // to provide additional features.
            showInstallConfirmationDialogAsync(actionRes, R.string.cancel, this, mModel.getTrackerCount(),
                    new ArrayList<>(mPendingDependencyIssues), mCurrentItem);
        } else triggerInstall();
    }

    @UiThread
    private void showInstallConfirmationDialogAsync(@StringRes int installButtonRes,
                                                    @StringRes int cancelButtonRes,
                                                    @NonNull InstallerDialogHelper.OnClickButtonsListener listener,
                                                    int trackers,
                                                    @NonNull List<InstallDependencyChecker.Issue> dependencyIssues,
                                                    @Nullable ApkQueueItem checkedItem) {
        Context appContext = getApplicationContext();
        ThreadUtils.postOnBackgroundThread(() -> {
            InstallerPrivilegeCascade.Plan computedPrivilegePlan;
            try {
                computedPrivilegePlan = InstallerPrivilegeCascade.getPreviewPlan(appContext);
            } catch (Exception e) {
                Log.w(TAG, "Could not build installer privilege preview plan.", e);
                computedPrivilegePlan = InstallerPrivilegeCascade.buildPlan(false, false, false, false, false, false);
            }
            InstallerPrivilegeCascade.Plan privilegePlan = computedPrivilegePlan;
            ThreadUtils.postOnMainThread(() -> {
                if (isFinishing() || checkedItem != mCurrentItem) {
                    return;
                }
                CharSequence callout = composeInstallCallout(trackers, dependencyIssues, privilegePlan);
                mDialogHelper.showInstallConfirmationDialog(installButtonRes, cancelButtonRes, listener,
                        mAppInfoClickListener, callout, privilegePlan.getChipLabels(this));
            });
        });
    }

    /**
     * When the file name ends with a checksum (#44), adds a line saying whether it matches the
     * file. Hashing a large file takes a while, so the prompt doesn't wait for it.
     */
    @UiThread
    private void showFileNameChecksumAsync(@NonNull String versionInfo, @Nullable ApkFile apkFile,
                                           @Nullable ApkQueueItem checkedItem) {
        if (apkFile == null || checkedItem == null) {
            return;
        }
        ApkSource source = checkedItem.getApkSource() != null ? checkedItem.getApkSource() : mModel.getApkSource();
        ThreadUtils.postOnBackgroundThread(() -> {
            FileNameChecksum.Verdict verdict = fileNameChecksumVerdict(source, apkFile);
            if (verdict == null) {
                return;
            }
            ThreadUtils.postOnMainThread(() -> {
                if (isFinishing() || checkedItem != mCurrentItem) {
                    return;
                }
                mDialogHelper.showFileNameChecksum(versionInfo, verdict == FileNameChecksum.Verdict.MATCHES);
            });
        });
    }

    /**
     * The file as opened is what the name speaks for. Its SHA-256 was taken while staging it, except
     * for an encrypted APKM, which was decrypted into another file and is hashed here.
     *
     * @return {@code null} when the name carries no checksum or the file can't be read
     */
    @WorkerThread
    @Nullable
    static FileNameChecksum.Verdict fileNameChecksumVerdict(@Nullable ApkSource source, @NonNull ApkFile apkFile) {
        String name = InstallSessionDetails.apkNameOf(source);
        String claimed = FileNameChecksum.parse(name);
        if (claimed == null || source == null) {
            return null;
        }
        String staged = apkFile.getPayloadSha256();
        if (staged != null && !ApkFile.CONTAINER_APKM_ENCRYPTED.equals(apkFile.getContainerType())) {
            return FileNameChecksum.matches(claimed, staged) ? FileNameChecksum.Verdict.MATCHES
                    : FileNameChecksum.Verdict.DIFFERS;
        }
        Uri uri = source.getUri();
        if (uri == null) {
            return null;
        }
        try (InputStream in = Paths.get(uri).openInputStream()) {
            return FileNameChecksum.check(name, in);
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "Could not hash %s", e, name);
            return null;
        }
    }

    private void displayInstallerOptions(InstallerOptionsFragment.OnClickListener clickListener) {
        PackageInfo packageInfo = mModel.getNewPackageInfo();
        InstallerOptionsFragment dialog = InstallerOptionsFragment.getInstance(packageInfo.packageName,
                ApplicationInfoCompat.isTestOnly(packageInfo.applicationInfo), mInstallerOptions, clickListener);
        dialog.show(getSupportFragmentManager(), InstallerOptionsFragment.TAG);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        outState.clear();
        super.onSaveInstanceState(outState);
        if (!mIntentsWhileLocked.isEmpty()) {
            ArrayList<Intent> intents = new ArrayList<>(mIntentsWhileLocked.size());
            ArrayList<String> senders = new ArrayList<>(mIntentsWhileLocked.size());
            for (HeldIntent held : mIntentsWhileLocked) {
                intents.add(held.intent);
                senders.add(held.sender);
            }
            outState.putParcelableArrayList(STATE_HELD_INTENTS, intents);
            outState.putStringArrayList(STATE_HELD_SENDERS, senders);
        }
        if (mAuthenticated) {
            Bundle postAuth = new Bundle();
            writePostAuthState(postAuth);
            outState.putBundle(STATE_POST_AUTH_BUNDLE, postAuth);
        } else if (mPendingPostAuthState != null) {
            // Preserve post-auth state across rotations while still behind the lock screen.
            outState.putBundle(STATE_POST_AUTH_BUNDLE, new Bundle(mPendingPostAuthState));
        }
    }

    private void writePostAuthState(@NonNull Bundle outState) {
        outState.putBoolean(STATE_INSTALLER_UI_ACTIVE, mInstallerUiActive);
        outState.putParcelable(STATE_CURRENT_ITEM, mCurrentItem);
        outState.putBoolean(STATE_CURRENT_BATCH, mBatchInstall);
        outState.putString(STATE_BATCH_TOKEN, BATCH_INSTALL_TOKEN);
        ArrayList<ApkQueueItem> queued;
        boolean[] batchFlags;
        synchronized (mApkQueue) {
            queued = new ArrayList<>(mApkQueue);
            batchFlags = new boolean[queued.size()];
            for (int i = 0; i < queued.size(); ++i) {
                batchFlags[i] = mBatchItems.contains(queued.get(i));
            }
        }
        outState.putParcelableArrayList(STATE_QUEUED_ITEMS, queued);
        outState.putBooleanArray(STATE_QUEUED_BATCH_FLAGS, batchFlags);
        outState.putBoolean(STATE_INSTALLING_CURRENT, mInstallingCurrentItem);
        outState.putBoolean(STATE_FINISHED_DIALOG_SHOWN, mFinishedDialogShown);
        if (mFinishedDialogShown) {
            outState.putString(STATE_FINISHED_PACKAGE, mFinishedPackageName);
            outState.putCharSequence(STATE_FINISHED_MESSAGE, mFinishedMessage);
            outState.putString(STATE_FINISHED_STATUS_MESSAGE, mFinishedStatusMessage);
            outState.putBoolean(STATE_FINISHED_DISPLAY_OPEN, mFinishedDisplayOpenAndAppInfo);
            outState.putInt(STATE_FINISHED_STATUS_CODE, mFinishedStatusCode);
        }
        outState.putInt(STATE_SESSION_ID, mSessionId);
        outState.putString(STATE_PACKAGE_NAME, mPackageName);
        outState.putBoolean(STATE_CALLER_WANTS_RESULT, mCallerWantsResult);
        outState.putInt(STATE_LAST_USER_ID, mLastUserId);
        outState.putInt(STATE_LAST_INSTALL_STATUS, mLastInstallStatusCode);
        outState.putString(STATE_LAST_INSTALLED_PACKAGE, mLastInstalledPackage);
        outState.putParcelable(STATE_INSTALLER_OPTIONS, mInstallerOptions);
        if (mPendingChecksumConfirmIntent != null && mPendingChecksumSha256 != null) {
            outState.putParcelable(STATE_PENDING_CHECKSUM_INTENT, mPendingChecksumConfirmIntent);
            outState.putString(STATE_PENDING_CHECKSUM_SHA256, mPendingChecksumSha256);
        }
    }

    private void restorePostAuthState(@NonNull Bundle savedInstanceState) {
        savedInstanceState.setClassLoader(getClassLoader());
        boolean sameProcessBatchToken = BATCH_INSTALL_TOKEN.equals(
                savedInstanceState.getString(STATE_BATCH_TOKEN));
        mInstallerUiActive = savedInstanceState.getBoolean(STATE_INSTALLER_UI_ACTIVE, false);
        mCurrentItem = BundleCompat.getParcelable(savedInstanceState, STATE_CURRENT_ITEM, ApkQueueItem.class);
        mBatchInstall = sameProcessBatchToken && savedInstanceState.getBoolean(STATE_CURRENT_BATCH, false);
        mIsDealingWithApk = mCurrentItem != null;
        List<ApkQueueItem> queued = BundleCompat.getParcelableArrayList(
                savedInstanceState, STATE_QUEUED_ITEMS, ApkQueueItem.class);
        boolean[] batchFlags = savedInstanceState.getBooleanArray(STATE_QUEUED_BATCH_FLAGS);
        synchronized (mApkQueue) {
            mApkQueue.clear();
            mBatchItems.clear();
            if (queued != null) {
                for (int i = 0; i < queued.size(); ++i) {
                    ApkQueueItem item = queued.get(i);
                    if (item == null) {
                        continue;
                    }
                    mApkQueue.add(item);
                    if (sameProcessBatchToken && batchFlags != null && i < batchFlags.length && batchFlags[i]) {
                        mBatchItems.add(item);
                    }
                }
            }
        }
        mInstallingCurrentItem = savedInstanceState.getBoolean(STATE_INSTALLING_CURRENT, false);
        mFinishedDialogShown = savedInstanceState.getBoolean(STATE_FINISHED_DIALOG_SHOWN, false);
        if (mFinishedDialogShown) {
            mFinishedPackageName = savedInstanceState.getString(STATE_FINISHED_PACKAGE);
            mFinishedMessage = savedInstanceState.getCharSequence(STATE_FINISHED_MESSAGE);
            mFinishedStatusMessage = savedInstanceState.getString(STATE_FINISHED_STATUS_MESSAGE);
            mFinishedDisplayOpenAndAppInfo = savedInstanceState.getBoolean(STATE_FINISHED_DISPLAY_OPEN, false);
            mFinishedStatusCode = savedInstanceState.getInt(STATE_FINISHED_STATUS_CODE, STATUS_FAILURE_INVALID);
        }
        mSessionId = savedInstanceState.getInt(STATE_SESSION_ID, -1);
        mPackageName = savedInstanceState.getString(STATE_PACKAGE_NAME);
        mCallerWantsResult = savedInstanceState.getBoolean(STATE_CALLER_WANTS_RESULT, false);
        mLastUserId = savedInstanceState.getInt(STATE_LAST_USER_ID, 0);
        mLastInstallStatusCode = savedInstanceState.getInt(STATE_LAST_INSTALL_STATUS, STATUS_FAILURE_INVALID);
        mLastInstalledPackage = savedInstanceState.getString(STATE_LAST_INSTALLED_PACKAGE);
        InstallerOptions savedOptions = BundleCompat.getParcelable(
                savedInstanceState, STATE_INSTALLER_OPTIONS, InstallerOptions.class);
        if (savedOptions != null) {
            mInstallerOptions.copy(savedOptions);
        }
        mPendingChecksumConfirmIntent = BundleCompat.getParcelable(
                savedInstanceState, STATE_PENDING_CHECKSUM_INTENT, Intent.class);
        mPendingChecksumSha256 = savedInstanceState.getString(STATE_PENDING_CHECKSUM_SHA256);
    }

    @Override
    protected void onRestoreInstanceState(@NonNull Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        // Still locked, the activity may be saved again before onAuthenticated gets to them
        restoreIntentsSentWhileLocked(savedInstanceState);
        if (!mAuthenticated) {
            Bundle pending = savedInstanceState.getBundle(STATE_POST_AUTH_BUNDLE);
            if (pending != null) {
                mPendingPostAuthState = new Bundle(pending);
            }
        }
    }

    private void restoreIntentsSentWhileLocked(@Nullable Bundle savedInstanceState) {
        if (savedInstanceState == null || mHeldIntentsRestored) {
            return;
        }
        mHeldIntentsRestored = true;
        savedInstanceState.setClassLoader(getClassLoader());
        List<Intent> intents = BundleCompat.getParcelableArrayList(savedInstanceState, STATE_HELD_INTENTS,
                Intent.class);
        List<String> senders = savedInstanceState.getStringArrayList(STATE_HELD_SENDERS);
        if (intents == null || senders == null || intents.size() != senders.size()) {
            return;
        }
        List<HeldIntent> restored = new ArrayList<>(intents.size());
        for (int i = 0; i < intents.size(); ++i) {
            Intent intent = intents.get(i);
            intent.setExtrasClassLoader(getClassLoader());
            restored.add(new HeldIntent(intent, senders.get(i)));
        }
        // They were sent before anything that arrived since the activity was recreated
        mIntentsWhileLocked.addAll(0, restored);
    }

    @UiThread
    private void install() {
        if (!mStoragePreflightDone) {
            // Ask off-main whether the selection can even fit; the installer refuses a provably
            // impossible install anyway, so tell the user before the session is created rather
            // than after a long copy fails.
            mStoragePreflightDone = true;
            ApkFile apkFile = mModel.getApkFile();
            List<String> selectedSplits = mModel.getSelectedSplitsForInstallation();
            int userCount = mInstallerOptions.getUserId() == UserHandleHidden.USER_ALL
                    ? Users.getAllUserIds().length : 1;
            ThreadUtils.postOnBackgroundThread(() -> {
                InstallStorageCheck.Result result;
                try {
                    result = InstallStorageCheck.check(
                            InstallStorageCheck.estimateFor(apkFile, selectedSplits, false, userCount),
                            InstallStorageCheck.getAllocatableBytesForInstall(getApplicationContext()));
                } catch (Throwable th) {
                    Log.w(TAG, "Could not run the installer storage preflight.", th);
                    result = null;
                }
                InstallStorageCheck.Result finalResult = result;
                ThreadUtils.postOnMainThread(() -> {
                    if (isDestroyed()) {
                        return;
                    }
                    if (finalResult != null && finalResult.isBlocking()) {
                        showInsufficientStorageDialog(finalResult);
                    } else {
                        install();
                    }
                });
            });
            return;
        }
        if (mModel.getApkFile().hasObb() && !SelfPermissions.checkSelfOrRemotePermission(Manifest.permission.INSTALL_PACKAGES)) {
            // Need to request permissions if not given
            mStoragePermission.request(granted -> {
                if (granted) requestInstallerNotificationsAndLaunch();
            });
        } else requestInstallerNotificationsAndLaunch();
    }

    @UiThread
    private void showInsufficientStorageDialog(@NonNull InstallStorageCheck.Result result) {
        String required = result.estimate.isOverflow()
                ? getString(R.string.state_unknown)
                : Formatter.formatShortFileSize(this, result.getRequiredBytes());
        String free = result.freeBytes == InstallStorageCheck.UNKNOWN
                ? getString(R.string.state_unknown)
                : Formatter.formatShortFileSize(this, result.freeBytes);
        com.google.android.material.dialog.MaterialAlertDialogBuilder builder =
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.installer_insufficient_storage_title)
                .setMessage(getString(R.string.installer_insufficient_storage_message,
                        mModel.getAppLabel(), required, free))
                .setCancelable(false)
                .setNegativeButton(R.string.cancel, (dialog, which) -> triggerCancel())
                .setNeutralButton(R.string.installer_split_cert_install_anyway,
                        (dialog, which) -> install());
        Intent manageStorage = InstallStorageCheck.buildManageStorageIntent(this, result.getRequiredBytes());
        if (manageStorage != null) {
            builder.setPositiveButton(R.string.installer_insufficient_storage_free_up, (dialog, which) -> {
                try {
                    startActivity(manageStorage);
                } catch (Throwable th) {
                    Log.w(TAG, "No storage manager available.", th);
                    UIUtils.displayLongToast(R.string.no_apps_to_handle);
                }
                // The install is not retried automatically: the user has to come back and confirm
                // once space has actually been freed.
                triggerCancel();
            });
        }
        InstallerDialogHelper.pressNegativeOnBack(builder.show());
    }

    @UiThread
    private void requestInstallerNotificationsAndLaunch() {
        if (!Utils.canDisplayNotification(this)) {
            launchInstallerService();
            return;
        }
        NotificationUtils.requestPostNotificationsForWorkflow(this,
                R.string.installer_notification_permission_title,
                R.string.installer_notification_permission_message,
                this::launchInstallerService);
    }

    @UiThread
    private void launchInstallerService() {
        assert mCurrentItem != null;
        int userId = mInstallerOptions.getUserId();
        mCurrentItem.setInstallerOptions(mInstallerOptions);
        mCurrentItem.setSelectedSplits(mModel.getSelectedSplitsForInstallation());
        ApkFile reviewedApkFile = mModel.getApkFile();
        boolean holdsReviewedFile = false;
        if (!mCurrentItem.isInstallExisting() && reviewedApkFile != null) {
            // The service installs only the bytes reviewed here and refuses a package that changed since
            mCurrentItem.setReviewedPayload(reviewedApkFile.getPayloadSha256(), reviewedApkFile.getPayloadSize());
            // This screen moves to the next item and closes its file; the service keeps it open until done
            holdsReviewedFile = reviewedApkFile.acquire();
        }
        mCurrentItem.setHoldsReviewedFile(holdsReviewedFile);
        // A new sandbox gets its user ID only in the service; the result screen stays with this user
        mLastUserId = userId == UserHandleHidden.USER_ALL || userId == InstallSandboxes.NEW_SANDBOX_USER
                ? UserHandleHidden.myUserId() : userId;
        boolean canDisplayNotification = Utils.canDisplayNotification(this);
        boolean alwaysOnBackground = canDisplayNotification && Prefs.Installer.installInBackground();
        Intent intent = new Intent(this, PackageInstallerService.class);
        IntentCompat.putWrappedParcelableExtra(intent, PackageInstallerService.EXTRA_QUEUE_ITEM, mCurrentItem);
        if (!SelfPermissions.checkSelfOrRemotePermission(Manifest.permission.INSTALL_PACKAGES)) {
            // For unprivileged mode, use accessibility service if enabled
            mMultiplexer.enableInstall(true);
        }
        mFinishedDialogShown = false;
        ContextCompat.startForegroundService(this, intent);
        if (!alwaysOnBackground && mService != null) {
            mInstallingCurrentItem = true;
            setInstallFinishedListener();
            mDialogHelper.showInstallProgressDialog(canDisplayNotification ? v -> {
                mInstallingCurrentItem = false;
                unsetInstallFinishedListener();
                goToNext();
            } : null);
        } else {
            mInstallingCurrentItem = false;
            unsetInstallFinishedListener();
            // For some reason, the service is empty
            // Install next app instead
            goToNext();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        Log.d(TAG, "New intent called: %s", intent);
        // Android names the app that sent a new intent only while onNewIntent runs
        String sender = Utils.getRealReferrer(this);
        if (!mAuthenticated && isAuthenticationPending()) {
            // setIntent would replace the launch intent before onAuthenticated queues it
            mIntentsWhileLocked.add(new HeldIntent(intent, sender));
            return;
        }
        handleNewIntent(intent, sender);
    }

    private boolean heldIntentsAskToInstall() {
        for (HeldIntent held : mIntentsWhileLocked) {
            Intent intent = held.intent;
            if (ACTION_PACKAGE_INSTALLED.equals(intent.getAction())) {
                continue;
            }
            List<Uri> uris = IntentCompat.getDataUris(intent);
            if ((uris != null && !uris.isEmpty()) || IntentCompat.getUnwrappedParcelableExtra(intent,
                    EXTRA_APK_FILE_LINK, ApkSource.class) != null) {
                return true;
            }
        }
        return false;
    }

    private void handleIntentsSentWhileLocked() {
        List<HeldIntent> intents = new ArrayList<>(mIntentsWhileLocked);
        mIntentsWhileLocked.clear();
        for (HeldIntent held : intents) {
            handleNewIntent(held.intent, held.sender);
        }
    }

    private void handleNewIntent(@NonNull Intent intent, @Nullable String sender) {
        // Check for action first
        if (ACTION_PACKAGE_INSTALLED.equals(intent.getAction())) {
            mSessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1);
            mPackageName = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME);
            // The payload arrives through a mutable PendingIntent; never launch it verbatim.
            InstallerConfirmIntentGuard.Decision decision = InstallerConfirmIntentGuard.decide(
                    IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent.class),
                    getPackageName(), getPackageManager());
            Intent confirmIntent = decision.intent;
            String sessionSha256 = intent.getStringExtra(PackageInstallerBroadcastReceiver.EXTRA_SESSION_SHA256);
            try {
                if (mPackageName == null || confirmIntent == null) {
                    throw new Exception("Empty confirmation intent (" + decision + ").");
                }
                Log.d(TAG, "Requesting user confirmation for package %s", mPackageName);
                if (sessionSha256 != null) {
                    showInstallChecksumDialog(confirmIntent, sessionSha256);
                } else {
                    launchInstallConfirmation(confirmIntent);
                }
            } catch (Exception e) {
                Log.w(TAG, e);
                String packageName = mPackageName != null ? mPackageName : "";
                PackageInstallerCompat.sendCompletedBroadcast(this, packageName,
                        PackageInstallerCompat.STATUS_FAILURE_INCOMPATIBLE_ROM, mSessionId,
                        "STATUS_FAILURE_INCOMPATIBLE_ROM: Could not show Android's confirmation ("
                                + e.getMessage() + ")");
                if (!hasNext() && !mIsDealingWithApk) {
                    // No APKs left, this maybe a solo call
                    finish();
                } // else let the original activity decide what to do
            }
            return;
        }
        // New APK files added, or nothing at all when the installer is just brought back
        if (enqueue(intent, sender) > 0) {
            if (mAuthenticated && !mInstallerUiActive) {
                setupInstallerUi();
            } else {
                UIUtils.displayShortToast(R.string.added_to_queue);
            }
        }
    }

    private void showInstallChecksumDialog(@NonNull Intent confirmIntent, @NonNull String sessionSha256) {
        mPendingChecksumConfirmIntent = confirmIntent;
        mPendingChecksumSha256 = sessionSha256;
        String packageName = mPackageName != null ? mPackageName : "";
        InstallSessionDetails details = InstallSessionDetails.get(mSessionId);
        View body = InstallSessionPrompt.inflate(this, details, packageName, sessionSha256);
        File baseApk = details != null ? details.baseApk : null;
        PackageManager pm = getPackageManager();
        InstallSessionPrompt.bindChanges(body, packageName, baseApk == null ? null
                        : () -> InstallerManifestSummary.load(pm, baseApk),
                ThreadUtils::postOnBackgroundThread);
        InstallerDialogHelper.pressNegativeOnBack(new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.installer_session_sha256_title)
                .setView(body)
                .setCancelable(false)
                .setPositiveButton(R.string.action_continue, (dialog, which) -> {
                    mPendingChecksumConfirmIntent = null;
                    mPendingChecksumSha256 = null;
                    launchInstallConfirmation(confirmIntent);
                })
                .setNegativeButton(R.string.cancel, (dialog, which) -> {
                    mPendingChecksumConfirmIntent = null;
                    mPendingChecksumSha256 = null;
                    PackageInstallerCompat.sendCompletedBroadcast(this, packageName,
                            PackageInstallerCompat.STATUS_FAILURE_ABORTED, mSessionId);
                    if (!hasNext() && !mIsDealingWithApk) {
                        finish();
                    }
                })
                .show());
    }

    private void launchInstallConfirmation(@NonNull Intent confirmIntent) {
        mConfirmIntentLauncher.launch(confirmIntent);
    }

    @NonNull
    static String formatSha256ForDisplay(@NonNull String sha256) {
        String compact = sha256.replace(" ", "");
        StringBuilder out = new StringBuilder(compact.length() + compact.length() / 8);
        for (int i = 0; i < compact.length(); ++i) {
            if (i > 0 && i % 8 == 0) {
                out.append(' ');
            }
            out.append(compact.charAt(i));
        }
        return out.toString();
    }

    @VisibleForTesting
    static boolean isDowngrade(@Nullable PackageInfo installedPackageInfo,
                               @Nullable PackageInfo newPackageInfo) {
        return installedPackageInfo != null
                && newPackageInfo != null
                && PackageInfoCompat.getLongVersionCode(installedPackageInfo)
                > PackageInfoCompat.getLongVersionCode(newPackageInfo);
    }

    /**
     * What the installer offers for an APK of an app that's already installed.
     */
    @VisibleForTesting
    enum InstalledAppOffer {
        INSTALL,
        UNINSTALL_TO_DOWNGRADE,
        UNINSTALL_FOR_OTHER_SIGNER,
        INSTALL_ONLY,
        EXPLAIN_SELF_DOWNGRADE,
        EXPLAIN_SELF_OTHER_SIGNER
    }

    /**
     * Android takes an APK over the installed copy only when the keys match and, without
     * INSTALL_PACKAGES, it isn't older. Anything else needs an uninstall first, which this app
     * never does to itself ({@code self}): it would end partway, leaving neither copy (#45).
     */
    @VisibleForTesting
    @NonNull
    static InstalledAppOffer offerFor(boolean self, long installedVersionCode, long newVersionCode,
                                      boolean canInstallPackages, boolean signatureDifferent, boolean system) {
        if (self && signatureDifferent) {
            return InstalledAppOffer.EXPLAIN_SELF_OTHER_SIGNER;
        }
        if (installedVersionCode > newVersionCode && !canInstallPackages) {
            return self ? InstalledAppOffer.EXPLAIN_SELF_DOWNGRADE : InstalledAppOffer.UNINSTALL_TO_DOWNGRADE;
        }
        if (!signatureDifferent) {
            return InstalledAppOffer.INSTALL;
        }
        return system ? InstalledAppOffer.INSTALL_ONLY : InstalledAppOffer.UNINSTALL_FOR_OTHER_SIGNER;
    }

    @UiThread
    private boolean maybeShowSplitCertMismatchDialog() {
        if (mSplitCertMismatchDialogShown
                || !mModel.getApkFile().isSplit()
                || mInstallerOptions.isSignApkFiles()) {
            return false;
        }
        if (mSplitCertMismatchCheckInProgress) {
            return true;
        }
        ArrayList<String> selectedSplits;
        try {
            selectedSplits = mModel.getSelectedSplitsForInstallation();
        } catch (RuntimeException e) {
            Log.e(TAG, "Could not prepare selected splits for signature check.", e);
            UIUtils.displayShortToast(R.string.failed_to_fetch_package_info);
            triggerCancel();
            return true;
        }
        mSplitCertMismatchCheckInProgress = true;
        // Keep the app's name and icon: nothing sets them again before the install result (#118)
        mDialogHelper.showProgress(v -> triggerCancel());
        ApkQueueItem checkedItem = mCurrentItem;
        ApkFile apkFile = mModel.getApkFile();
        ThreadUtils.postOnBackgroundThread(() -> {
            List<SplitApkSignatureMismatch.Mismatch> mismatches = SplitApkSignatureMismatch.find(
                    getPackageManager(), apkFile, selectedSplits);
            ThreadUtils.postOnMainThread(() -> {
                mSplitCertMismatchCheckInProgress = false;
                if (isFinishing() || checkedItem != mCurrentItem) {
                    return;
                }
                if (mismatches.isEmpty()) {
                    mSplitCertMismatchDialogShown = true;
                    triggerInstall();
                    return;
                }
                showSplitCertMismatchDialog(mismatches);
            });
        });
        return true;
    }

    @UiThread
    private void showSplitCertMismatchDialog(@NonNull List<SplitApkSignatureMismatch.Mismatch> mismatches) {
        CharSequence[] labels = new CharSequence[mismatches.size()];
        boolean[] checked = new boolean[mismatches.size()];
        for (int i = 0; i < mismatches.size(); ++i) {
            SplitApkSignatureMismatch.Mismatch mismatch = mismatches.get(i);
            labels[i] = formatSplitCertMismatchLabel(mismatch);
            checked[i] = mismatch.canRemove();
        }
        AlertDialog dialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.installer_split_cert_mismatch_title)
                .setMessage(R.string.installer_split_cert_mismatch_message)
                .setMultiChoiceItems(labels, checked, (dialogInterface, which, isChecked) -> {
                    SplitApkSignatureMismatch.Mismatch mismatch = mismatches.get(which);
                    if (!mismatch.canRemove() && isChecked) {
                        checked[which] = false;
                        AlertDialog alertDialog = (AlertDialog) dialogInterface;
                        alertDialog.getListView().setItemChecked(which, false);
                        UIUtils.displayShortToast(R.string.installer_split_cert_required_split);
                        return;
                    }
                    checked[which] = isChecked;
                })
                .setPositiveButton(R.string.installer_split_cert_remove_checked, null)
                .setNeutralButton(R.string.installer_split_cert_install_anyway, (dialogInterface, which) -> {
                    mSplitCertMismatchDialogShown = true;
                    triggerInstall();
                })
                .setNegativeButton(R.string.cancel, (dialogInterface, which) -> triggerCancel())
                .setCancelable(false)
                .create();
        InstallerDialogHelper.pressNegativeOnBack(dialog);
        dialog.setOnShowListener(dialogInterface -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    List<String> removeIds = new ArrayList<>();
                    for (int i = 0; i < mismatches.size(); ++i) {
                        if (checked[i] && mismatches.get(i).canRemove()) {
                            removeIds.add(mismatches.get(i).entry.id);
                        }
                    }
                    if (removeIds.isEmpty()) {
                        UIUtils.displayShortToast(R.string.installer_split_cert_no_removable_selection);
                        return;
                    }
                    mModel.getSelectedSplits().removeAll(removeIds);
                    mSplitCertMismatchDialogShown = false;
                    UIUtils.displayShortToast(getResources().getQuantityString(
                            R.plurals.installer_split_cert_removed, removeIds.size(), removeIds.size()));
                    dialog.dismiss();
                    triggerInstall();
                }));
        dialog.show();
    }

    @NonNull
    private CharSequence formatSplitCertMismatchLabel(@NonNull SplitApkSignatureMismatch.Mismatch mismatch) {
        return new StringBuilder()
                .append(mismatch.entry.name)
                .append('\n')
                .append(getString(R.string.installer_split_cert_version, mismatch.entry.version))
                .append('\n')
                .append(getString(R.string.installer_split_cert_sha256,
                        formatSplitCertSha256Display(mismatch.entry.certSha256)))
                .append('\n')
                .append(getString(R.string.installer_split_cert_reason,
                        getSplitCertMismatchReason(mismatch.reason)));
    }

    @NonNull
    private String formatSplitCertSha256Display(@NonNull List<String> certSha256) {
        if (certSha256.isEmpty()) {
            return getString(R.string._undefined);
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < certSha256.size(); ++i) {
            if (i > 0) {
                builder.append(", ");
            }
            builder.append(formatSha256ForDisplay(certSha256.get(i)));
        }
        return builder.toString();
    }

    @NonNull
    private String getSplitCertMismatchReason(@SplitApkSignatureMismatch.Reason int reason) {
        switch (reason) {
            case SplitApkSignatureMismatch.REASON_BASE_CERT_UNREADABLE:
                return getString(R.string.installer_split_cert_reason_base_unreadable);
            case SplitApkSignatureMismatch.REASON_SPLIT_CERT_UNREADABLE:
                return getString(R.string.installer_split_cert_reason_split_unreadable);
            case SplitApkSignatureMismatch.REASON_SIGNER_COUNT_DIFFERS:
                return getString(R.string.installer_split_cert_reason_signer_count);
            case SplitApkSignatureMismatch.REASON_CERT_DIFFERS:
            default:
                return getString(R.string.installer_split_cert_reason_cert_differs);
        }
    }

    @UiThread
    @Override
    public void triggerInstall() {
        if (!mInstallActionAuthenticated) {
            ActionAuthGate.authenticate(this, R.string.authenticate_to_install, () -> {
                mInstallActionAuthenticated = true;
                triggerInstall();
            });
            return;
        }
        if (AdvancedProtectionCompat.isAdvancedProtectionEnabled(this)) {
            InstallerDialogHelper.pressNegativeOnBack(new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.advanced_protection)
                    .setMessage(R.string.installer_advanced_protection_blocked)
                    .setCancelable(false)
                    .setNegativeButton(R.string.cancel, (dialog, which) -> triggerCancel())
                    .show());
            return;
        }
        if (!mDeveloperVerificationWarningShown
                && DeveloperVerificationCompat.isVerifierServiceAvailable(this)) {
            InstallerDialogHelper.pressNegativeOnBack(new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.developer_verification)
                    .setMessage(R.string.installer_developer_verification_warning)
                    .setCancelable(false)
                    .setNegativeButton(R.string.cancel, (dialog, which) -> triggerCancel())
                    .setPositiveButton(R.string.action_continue, (dialog, which) -> {
                        mDeveloperVerificationWarningShown = true;
                        triggerInstall();
                    })
                    .show());
            return;
        }
        if (maybeShowCompatibilityWarning()) {
            return;
        }
        if (maybeShowSplitCertMismatchDialog()) {
            return;
        }
        // Calls install(), reinstall() (which in terms called install()) and triggerCancel()
        if (mModel.getInstalledPackageInfo() == null) {
            // App not installed
            install();
            return;
        }
        InstallerDialogHelper.OnClickButtonsListener reinstallListener = new InstallerDialogHelper.OnClickButtonsListener() {
            @Override
            public void triggerInstall() {
                // Uninstall and then install again
                reinstall();
            }

            @Override
            public void triggerCancel() {
                PackageInstallerActivity.this.triggerCancel();
            }
        };
        long installedVersionCode = PackageInfoCompat.getLongVersionCode(mModel.getInstalledPackageInfo());
        long thisVersionCode = PackageInfoCompat.getLongVersionCode(mModel.getNewPackageInfo());
        // Installed package info is never null here
        ApplicationInfo info = mModel.getInstalledPackageInfo().applicationInfo;
        InstalledAppOffer offer = offerFor(SelfReplaceGuard.refuses(this, mModel.getPackageName()),
                installedVersionCode, thisVersionCode,
                SelfPermissions.checkSelfOrRemotePermission(Manifest.permission.INSTALL_PACKAGES),
                mModel.isSignatureDifferent(), ApplicationInfoCompat.isSystemApp(info));
        switch (offer) {
            case INSTALL:
                // Signature is either matched or the app isn't installed
                install();
                return;
            case UNINSTALL_TO_DOWNGRADE: {
                // Need to uninstall and install again
                SpannableStringBuilder builder = new SpannableStringBuilder()
                        .append(getString(R.string.do_you_want_to_uninstall_and_install)).append(" ")
                        .append(UIUtils.getItalicString(getString(R.string.app_data_will_be_lost)))
                        .append("\n\n");
                mDialogHelper.showDowngradeReinstallWarning(builder, reinstallListener, mAppInfoClickListener);
                return;
            }
            case EXPLAIN_SELF_DOWNGRADE:
                // Android won't take it in place, and this app can't uninstall itself (#45)
                showSelfReplaceExplanation();
                return;
            case EXPLAIN_SELF_OTHER_SIGNER:
            case INSTALL_ONLY:
            case UNINSTALL_FOR_OTHER_SIGNER:
            default: {
                // Signature is different
                boolean offerUninstall = offer == InstalledAppOffer.UNINSTALL_FOR_OTHER_SIGNER;
                SpannableStringBuilder builder = new SpannableStringBuilder();
                if (offer == InstalledAppOffer.EXPLAIN_SELF_OTHER_SIGNER) {
                    builder.append(SelfReplaceGuard.explanation(this));
                } else if (!offerUninstall) {
                    // Cannot reinstall a system app with a different signature
                    builder.append(getString(R.string.app_signing_signature_mismatch_for_system_apps));
                } else {
                    // Offer user to uninstall and then install the app again
                    builder.append(getString(R.string.do_you_want_to_uninstall_and_install)).append(" ")
                            .append(UIUtils.getItalicString(getString(R.string.app_data_will_be_lost)));
                }
                builder.append("\n\n");
                int start = builder.length();
                builder.append(getText(R.string.app_signing_install_without_data_loss));
                builder.setSpan(new RelativeSizeSpan(0.8f), start, builder.length(), Spanned.SPAN_INCLUSIVE_EXCLUSIVE);
                // Without the uninstall offer only Install only and Cancel are left
                mDialogHelper.showSignatureMismatchReinstallWarning(builder, reinstallListener, v -> install(),
                        !offerUninstall);
            }
        }
    }

    /**
     * Says why this app can't put another copy of itself in place and what to do instead. Nothing
     * is uninstalled.
     */
    @UiThread
    private void showSelfReplaceExplanation() {
        mDialogHelper.showInstallFinishedDialog(SelfReplaceGuard.explanation(this),
                hasNext() ? R.string.next : R.string.close, v -> triggerCancel(), null, mAppInfoClickListener,
                R.string.app_info);
    }

    private void triggerBatchInstall() {
        try {
            mModel.selectDefaultSplitsForInstallation();
            mPendingDependencyIssues = collectDependencyIssues(mModel.getNewPackageInfo(), true);
            if (!mBatchDowngradeWarningShown
                    && isDowngrade(mModel.getInstalledPackageInfo(), mModel.getNewPackageInfo())) {
                showInstallConfirmationDialogAsync(R.string.downgrade, R.string.skip,
                        new InstallerDialogHelper.OnClickButtonsListener() {
                            @Override
                            public void triggerInstall() {
                                mBatchDowngradeWarningShown = true;
                                // This dialog listed every issue already
                                mSplitCompatibilityWarningShown = true;
                                PackageInstallerActivity.this.triggerInstall();
                            }

                            @Override
                            public void triggerCancel() {
                                PackageInstallerActivity.this.triggerCancel();
                            }
                        }, mModel.getTrackerCount(), new ArrayList<>(mPendingDependencyIssues), mCurrentItem);
                return;
            }
            mDeveloperVerificationWarningShown = true;
            triggerInstall();
        } catch (RuntimeException e) {
            Log.e(TAG, "Could not prepare batch install item.", e);
            UIUtils.displayShortToast(R.string.failed_to_fetch_package_info);
            goToNext();
        }
    }

    @Override
    public void triggerCancel() {
        // Run cleanup
        if (mCurrentItem != null && mCurrentItem.getApkSource() instanceof CachedApkSource) {
            ((CachedApkSource) mCurrentItem.getApkSource()).cleanup();
        }
        goToNext();
    }

    private void reinstall() {
        if (SelfReplaceGuard.refuses(this, mModel.getPackageName())) {
            // The uninstall would end this app before the install (#45)
            showSelfReplaceExplanation();
            return;
        }
        if (!SelfPermissions.checkSelfOrRemotePermission(Manifest.permission.DELETE_PACKAGES)) {
            mMultiplexer.enableUninstall(true);
        }
        mModel.uninstallPackage(mInstallerOptions.isSignApkFiles());
    }

    /**
     * Closes the current APK and start the next
     */
    private void goToNext() {
        mInstallerOptions.setForceAdbInstall(false);
        mCurrentItem = null;
        mInstallingCurrentItem = false;
        mFinishedDialogShown = false;
        mFinishedPackageName = null;
        mFinishedMessage = null;
        mFinishedStatusMessage = null;
        mFinishedDisplayOpenAndAppInfo = false;
        mFinishedStatusCode = STATUS_FAILURE_INVALID;
        mMultiplexer.enableInstall(false);
        mMultiplexer.enableUninstall(false);
        if (hasNext()) {
            mIsDealingWithApk = true;
            mDeveloperVerificationWarningShown = false;
            mBatchDowngradeWarningShown = false;
            mSplitCertMismatchDialogShown = false;
            mSplitCertMismatchCheckInProgress = false;
            mSplitCompatibilityWarningShown = false;
            mDialogHelper.initProgress(v -> goToNext());
            synchronized (mApkQueue) {
                mCurrentItem = Objects.requireNonNull(mApkQueue.poll());
                mBatchInstall = mBatchItems.remove(mCurrentItem);
                mModel.getPackageInfo(mCurrentItem);
            }
        } else {
            mIsDealingWithApk = false;
            mDialogHelper.dismiss();
            if (mCallerWantsResult) {
                int resultCode = mLastInstallStatusCode == STATUS_SUCCESS
                        ? RESULT_OK : RESULT_FIRST_USER;
                Intent resultData = new Intent();
                resultData.putExtra(PackageInstaller.EXTRA_PACKAGE_NAME,
                        mLastInstalledPackage != null ? mLastInstalledPackage : "");
                resultData.putExtra(PackageInstaller.EXTRA_STATUS, mLastInstallStatusCode);
                setResult(resultCode, resultData);
            }
            finish();
        }
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    boolean hasNext() {
        synchronized (mApkQueue) {
            return !mApkQueue.isEmpty();
        }
    }

    /**
     * What installing this APK does to the copy installed now (#47).
     */
    @NonNull
    private InstallAction installAction(@NonNull PackageInfo newPackageInfo) {
        PackageInfo installed = mModel.getInstalledPackageInfo();
        return InstallAction.of(installed != null,
                installed != null ? PackageInfoCompat.getLongVersionCode(installed) : 0,
                installed != null ? installed.versionName : null,
                PackageInfoCompat.getLongVersionCode(newPackageInfo), newPackageInfo.versionName,
                mModel.isSignatureDifferent());
    }

    @NonNull
    private String getVersionInfoWithTrackers(@NonNull final PackageInfo newPackageInfo) {
        Resources res = getApplication().getResources();
        long newVersionCode = PackageInfoCompat.getLongVersionCode(newPackageInfo);
        String newVersionName = newPackageInfo.versionName;
        int trackers = mModel.getTrackerCount();
        PackageInfo installed = mModel.getInstalledPackageInfo();
        StringBuilder sb = new StringBuilder(installAction(newPackageInfo).versionLine(this,
                installed != null ? installed.versionName : null, newVersionName, newVersionCode));
        if (trackers > 0) {
            sb.append(", ").append(res.getQuantityString(R.plurals.no_of_trackers, trackers, trackers));
        }
        return sb.toString();
    }

    /** The app's label when this screen loaded that package, otherwise its package name. */
    @NonNull
    private CharSequence getResultTitle(@Nullable String packageName) {
        if (packageName == null) {
            return getString(R.string.package_installer);
        }
        String label = packageName.equals(mModel.getPackageName()) ? mModel.getAppLabel() : null;
        if (TextUtils.isEmpty(label) && mCurrentItem != null && packageName.equals(mCurrentItem.getPackageName())) {
            label = mCurrentItem.getAppLabel();
        }
        return TextUtils.isEmpty(label) ? packageName : label;
    }

    public void showInstallationFinishedDialog(String packageName, int result, @Nullable String blockingPackage,
                                               @Nullable String statusMessage) {
        showInstallationFinishedDialog(packageName, getStringFromStatus(this, result, blockingPackage), statusMessage,
                result == STATUS_SUCCESS, result);
    }

    public void showInstallationFinishedDialog(String packageName, CharSequence message,
                                               @Nullable String statusMessage, boolean displayOpenAndAppInfo,
                                               int statusCode) {
        mInstallingCurrentItem = false;
        mFinishedDialogShown = true;
        mFinishedPackageName = packageName;
        mFinishedMessage = message;
        mFinishedStatusMessage = statusMessage;
        mFinishedDisplayOpenAndAppInfo = displayOpenAndAppInfo;
        mFinishedStatusCode = statusCode;
        mLastInstallStatusCode = statusCode;
        mLastInstalledPackage = packageName;
        // Whatever the screen showed before, the result names the app it's about (#118)
        mDialogHelper.setTitle(getResultTitle(packageName));
        SpannableStringBuilder ssb = new SpannableStringBuilder(message);
        if (statusCode != STATUS_SUCCESS) {
            ssb.append("\n\n").append(PackageInstallerService.getRecoveryHintFromStatus(this, statusCode));
            String screenLockTip = PackageInstallerService.getScreenLockTip(this, statusCode);
            if (screenLockTip != null) {
                ssb.append("\n\n").append(screenLockTip);
            }
        }
        if (statusMessage != null) {
            ssb.append("\n\n").append(UIUtils.getItalicString(InstallerStatusMessages.describe(this, statusMessage)));
        }
        Intent intent = PackageManagerCompat.getLaunchIntentForPackage(packageName, UserHandleHidden.myUserId());
        boolean isFailure = statusCode != STATUS_SUCCESS;
        View.OnClickListener neutralListener;
        int neutralLabelRes;
        if (displayOpenAndAppInfo) {
            // Success: keep the historical "App info" affordance.
            neutralListener = v -> {
                try {
                    Intent appDetailsIntent = AppDetailsActivity.getIntent(this, packageName, mLastUserId, true);
                    appDetailsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(appDetailsIntent);
                } finally {
                    goToNext();
                }
            };
            neutralLabelRes = R.string.app_info;
        } else if (isFailure) {
            if (canRetryDeveloperVerificationFailureViaAdb(statusMessage)) {
                neutralListener = v -> retryCurrentInstallViaAdb();
                neutralLabelRes = R.string.installer_retry_with_adb;
            } else {
                // Failure: surface a copyable install transcript so users can paste the relevant
                // diagnostic context into a support request without re-typing the install path.
                InstallTranscript transcript = buildInstallTranscript(packageName, statusCode, statusMessage);
                neutralListener = v -> {
                    ClipboardUtils.copyToClipboard(this, getString(R.string.installer_copy_diagnostic_info),
                            transcript.toShareableText());
                    UIUtils.displayShortToast(R.string.installer_diagnostic_info_copied);
                };
                neutralLabelRes = R.string.installer_copy_diagnostic_info;
            }
        } else {
            neutralListener = null;
            neutralLabelRes = 0;
        }
        mDialogHelper.showInstallFinishedDialog(ssb, hasNext() ? R.string.next : R.string.close, v -> goToNext(),
                displayOpenAndAppInfo && intent != null ? v -> {
                    try {
                        startActivity(intent);
                    } catch (Exception th) {
                        UIUtils.displayLongToast(R.string.installer_open_app_failed);
                    } finally {
                        goToNext();
                    }
                } : null, neutralListener, neutralLabelRes);
    }

    private boolean canRetryDeveloperVerificationFailureViaAdb(@Nullable String statusMessage) {
        return canRetryDeveloperVerificationFailureViaAdb(statusMessage, mCurrentItem,
                SelfPermissions.checkSelfPermission(Manifest.permission.INTERNET) && AdbUtils.isAdbdRunning());
    }

    @VisibleForTesting
    static boolean canRetryDeveloperVerificationFailureViaAdb(@Nullable String statusMessage,
                                                              @Nullable ApkQueueItem currentItem,
                                                              boolean adbAvailable) {
        return adbAvailable
                && statusMessage != null
                && statusMessage.contains("Developer verification:")
                && currentItem != null
                && !currentItem.isInstallExisting()
                && currentItem.getApkSource() != null;
    }

    private void retryCurrentInstallViaAdb() {
        mFinishedDialogShown = false;
        mDeveloperVerificationWarningShown = true;
        mInstallerOptions.setForceAdbInstall(true);
        if (mCurrentItem != null && mModel != null && mModel.getApkFile() == null) {
            // After process death on a finished Developer Verification dialog, reload the APK
            // before launching the service so selected splits and payload metadata are populated.
            mBatchInstall = true;
            if (mDialogHelper != null) {
                mDialogHelper.initProgress(v -> triggerCancel());
            }
            mModel.getPackageInfo(mCurrentItem);
            return;
        }
        launchInstallerService();
    }

    @NonNull
    private List<InstallDependencyChecker.Issue> collectDependencyIssues(@NonNull PackageInfo newPackageInfo,
                                                                         boolean prepareSelectedSplits) {
        ApplicationInfo applicationInfo = newPackageInfo.applicationInfo;
        int apkMinSdk = 0;
        if (applicationInfo != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            apkMinSdk = applicationInfo.minSdkVersion;
        }
        List<String> requiredLibraries = null;
        if (newPackageInfo.reqFeatures != null || newPackageInfo.applicationInfo != null) {
            // <uses-library> declarations from the APK manifest; only available when the apk
            // was parsed with PackageManager.GET_SHARED_LIBRARY_FILES (or via NG's ApkFile).
            if (newPackageInfo.applicationInfo != null
                    && newPackageInfo.applicationInfo.sharedLibraryFiles != null) {
                requiredLibraries = new ArrayList<>(java.util.Arrays.asList(
                        newPackageInfo.applicationInfo.sharedLibraryFiles));
            }
        }
        List<String> installedLibraries = null;
        try {
            String[] systemLibs = getPackageManager().getSystemSharedLibraryNames();
            if (systemLibs != null) {
                installedLibraries = new ArrayList<>(java.util.Arrays.asList(systemLibs));
            }
        } catch (Exception th) {
            Log.w(TAG, "Could not fetch system shared library names.", th);
        }
        return InstallDependencyChecker.check(apkMinSdk, Build.VERSION.SDK_INT,
                requiredLibraries, installedLibraries, collectSplitInfos(prepareSelectedSplits),
                java.util.Arrays.asList(Build.SUPPORTED_ABIS), StaticDataset.DEVICE_DENSITY,
                collectNativeAbis(prepareSelectedSplits));
    }

    @Nullable
    private Set<String> collectNativeAbis(boolean prepareSelectedSplits) {
        if (mModel == null || mModel.getApkFile() == null) {
            return null;
        }
        return mModel.getNativeAbis(prepareSelectedSplits
                ? mModel.getSelectedSplitsForInstallation()
                : mModel.getSelectedSplits());
    }

    @Nullable
    private List<InstallDependencyChecker.SplitInfo> collectSplitInfos(boolean prepareSelectedSplits) {
        if (mModel == null || mModel.getApkFile() == null || !mModel.getApkFile().isSplit()) {
            return null;
        }
        Set<String> selectedSplits;
        if (prepareSelectedSplits) {
            selectedSplits = new HashSet<>(mModel.getSelectedSplitsForInstallation());
        } else {
            selectedSplits = new HashSet<>(mModel.getSelectedSplits());
        }
        List<InstallDependencyChecker.SplitInfo> splitInfos = new ArrayList<>();
        for (ApkFile.Entry entry : mModel.getApkFile().getEntries()) {
            boolean selected = selectedSplits.contains(entry.id);
            if (entry.type == ApkFile.APK_SPLIT_ABI) {
                splitInfos.add(InstallDependencyChecker.SplitInfo.abi(
                        entry.id, entry.name, entry.getFeature(), selected, entry.getAbi()));
            } else if (entry.type == ApkFile.APK_SPLIT_DENSITY) {
                splitInfos.add(InstallDependencyChecker.SplitInfo.density(
                        entry.id, entry.name, entry.getFeature(), selected, entry.getDensity()));
            }
        }
        return splitInfos;
    }

    @Nullable
    private CharSequence composeInstallCallout(int trackers,
                                               @NonNull List<InstallDependencyChecker.Issue> issues,
                                               @NonNull InstallerPrivilegeCascade.Plan privilegePlan) {
        List<CharSequence> lines = new ArrayList<>(issues.size() + 4);
        if (AdvancedProtectionCompat.isAdvancedProtectionEnabled(this)) {
            lines.add(getText(R.string.installer_advanced_protection_blocked));
        }
        if (DeveloperVerificationCompat.isVerifierServiceAvailable(this)) {
            lines.add(getText(R.string.installer_developer_verification_warning));
            mDeveloperVerificationWarningShown = true;
        }
        if (trackers > 0) {
            lines.add(getResources().getQuantityString(
                    R.plurals.installer_tracker_callout, trackers, trackers));
        }
        // What the APK asks for and what it targets — the two facts that decide whether an install
        // is reasonable, and the last point at which the user can still decline.
        CharSequence sdkLine = formatSdkLevels(mModel.getNewPackageInfo());
        if (sdkLine != null) {
            lines.add(sdkLine);
        }
        lines.add(formatRequestedPermissions(mModel.getNewPackageInfo()));
        for (InstallDependencyChecker.Issue issue : issues) {
            CharSequence line = formatDependencyIssue(issue);
            if (line != null) {
                lines.add(line);
            }
        }
        lines.add(getString(privilegePlan.getSummaryRes()));
        if (lines.isEmpty()) {
            return null;
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                out.append('\n');
            }
            out.append(lines.get(i));
        }
        return out;
    }

    /** {@code null} when the manifest declared neither SDK level, so nothing is claimed. */
    @Nullable
    private CharSequence formatSdkLevels(@Nullable PackageInfo packageInfo) {
        int targetSdk = InstallerManifestSummary.getTargetSdk(packageInfo);
        int minSdk = InstallerManifestSummary.getMinSdk(packageInfo);
        if (targetSdk != InstallerManifestSummary.SDK_UNKNOWN
                && minSdk != InstallerManifestSummary.SDK_UNKNOWN) {
            return getString(R.string.installer_sdk_levels, targetSdk, minSdk);
        }
        if (targetSdk != InstallerManifestSummary.SDK_UNKNOWN) {
            return getString(R.string.installer_sdk_levels_target_only, targetSdk);
        }
        if (minSdk != InstallerManifestSummary.SDK_UNKNOWN) {
            return getString(R.string.installer_sdk_levels_min_only, minSdk);
        }
        return null;
    }

    @NonNull
    private CharSequence formatRequestedPermissions(@Nullable PackageInfo packageInfo) {
        InstallerManifestSummary.Permissions permissions =
                InstallerManifestSummary.summarizePermissions(getPackageManager(), packageInfo);
        if (permissions.isEmpty()) {
            return getString(R.string.installer_permissions_none);
        }
        int total = permissions.getTotal();
        if (permissions.dangerous.isEmpty()) {
            return getResources().getQuantityString(R.plurals.installer_permissions_plain, total, total);
        }
        return getResources().getQuantityString(R.plurals.installer_permissions_dangerous, total,
                total, permissions.dangerous.size(),
                TextUtils.join(", ", shortenPermissionNames(permissions.dangerous)));
    }

    /** Strips the {@code android.permission.} prefix so the prompt stays readable. */
    @VisibleForTesting
    @NonNull
    static List<String> shortenPermissionNames(@NonNull List<String> permissions) {
        List<String> shortened = new ArrayList<>(permissions.size());
        for (String permission : permissions) {
            int lastDot = permission.lastIndexOf('.');
            shortened.add(lastDot >= 0 && lastDot < permission.length() - 1
                    ? permission.substring(lastDot + 1) : permission);
        }
        return shortened;
    }

    @Nullable
    private CharSequence formatDependencyIssue(@NonNull InstallDependencyChecker.Issue issue) {
        switch (issue.kind) {
            case MIN_SDK_TOO_HIGH:
                return getString(R.string.installer_dependency_min_sdk_too_high,
                        issue.requiredVersion, issue.actualVersion);
            case MISSING_SHARED_LIBRARY:
                return getString(R.string.installer_dependency_missing_shared_library,
                        InstallDependencyChecker.joinMissingNames(issue.missingNames));
            case INCOMPATIBLE_ABI_SPLIT:
                return getString(R.string.installer_dependency_incompatible_abi_split,
                        InstallDependencyChecker.joinMissingNames(issue.missingNames));
            case MISMATCHED_DENSITY_SPLIT:
                return getString(R.string.installer_dependency_mismatched_density_split,
                        InstallDependencyChecker.joinMissingNames(issue.missingNames));
            case INCOMPATIBLE_NATIVE_ABI:
                return getString(R.string.installer_dependency_incompatible_native_abi,
                        InstallDependencyChecker.joinMissingNames(issue.missingNames),
                        InstallDependencyChecker.joinMissingNames(issue.availableNames));
            default:
                return null;
        }
    }

    @UiThread
    private boolean maybeShowCompatibilityWarning() {
        if (mSplitCompatibilityWarningShown || mModel.getApkFile() == null) {
            return false;
        }
        boolean split = mModel.getApkFile().isSplit();
        if (!split && !mBatchInstall) {
            // A single APK's issues were in its install confirmation
            return false;
        }
        try {
            mPendingDependencyIssues = collectDependencyIssues(mModel.getNewPackageInfo(), true);
        } catch (RuntimeException e) {
            Log.e(TAG, "Could not prepare selected splits for compatibility check.", e);
            UIUtils.displayShortToast(R.string.failed_to_fetch_package_info);
            triggerCancel();
            return true;
        }
        List<CharSequence> splitWarnings = new ArrayList<>();
        for (InstallDependencyChecker.Issue issue : selectCompatibilityWarnings(mPendingDependencyIssues,
                split, mBatchInstall)) {
            CharSequence line = formatDependencyIssue(issue);
            if (line != null) {
                splitWarnings.add(line);
            }
        }
        if (splitWarnings.isEmpty()) {
            mSplitCompatibilityWarningShown = true;
            return false;
        }
        StringBuilder message = new StringBuilder();
        for (int i = 0; i < splitWarnings.size(); i++) {
            if (i > 0) {
                message.append("\n\n");
            }
            message.append(splitWarnings.get(i));
        }
        InstallerDialogHelper.pressNegativeOnBack(new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.installer_split_dependency_warning_title)
                .setMessage(message)
                .setCancelable(false)
                .setNegativeButton(R.string.cancel, (dialog, which) -> triggerCancel())
                .setPositiveButton(R.string.action_continue, (dialog, which) -> {
                    mSplitCompatibilityWarningShown = true;
                    triggerInstall();
                })
                .show());
        return true;
    }

    /**
     * The issues to stop on before the install goes ahead. A single APK's issues were in its install
     * confirmation, but a batch only asks about a downgrade, so there an APK with no native code for
     * this device has to be caught here.
     */
    @VisibleForTesting
    @NonNull
    static List<InstallDependencyChecker.Issue> selectCompatibilityWarnings(
            @NonNull List<InstallDependencyChecker.Issue> issues, boolean split, boolean batch) {
        List<InstallDependencyChecker.Issue> warnings = new ArrayList<>();
        if (!split && !batch) {
            return warnings;
        }
        for (InstallDependencyChecker.Issue issue : issues) {
            boolean splitIssue = issue.kind == InstallDependencyChecker.IssueKind.INCOMPATIBLE_ABI_SPLIT
                    || issue.kind == InstallDependencyChecker.IssueKind.MISMATCHED_DENSITY_SPLIT;
            if (issue.kind == InstallDependencyChecker.IssueKind.INCOMPATIBLE_NATIVE_ABI || (split && splitIssue)) {
                warnings.add(issue);
            }
        }
        return warnings;
    }

    @NonNull
    private InstallTranscript buildInstallTranscript(@NonNull String packageName, int statusCode,
                                                     @Nullable String statusMessage) {
        String sourceUri = null;
        ApkQueueItem currentItem = mCurrentItem;
        if (currentItem != null && currentItem.getApkSource() != null) {
            Uri rawUri = currentItem.getApkSource().getUri();
            if (rawUri != null) {
                sourceUri = rawUri.toString();
            }
        }
        return newInstallTranscript(this, packageName, statusCode, statusMessage, sourceUri);
    }

    /**
     * The transcript is pasted into issues for the maintainer, so its explanation and hint are English whatever
     * language the app shows (issue #31).
     */
    @VisibleForTesting
    @NonNull
    static InstallTranscript newInstallTranscript(@NonNull Context context, @NonNull String packageName,
                                                  int statusCode, @Nullable String statusMessage,
                                                  @Nullable String sourceUri) {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        String timestamp = fmt.format(new Date());
        String version = String.format(Locale.ROOT, "%s (%d)", BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE);
        String device = String.format(Locale.ROOT, "%s %s (%s)", Build.MANUFACTURER, Build.MODEL, Build.DEVICE);
        String patch = Build.VERSION.SECURITY_PATCH != null ? Build.VERSION.SECURITY_PATCH : "";
        String abi = Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "";
        String mode = Ops.getMode();
        Context english = ReportLocale.english(context);
        return new InstallTranscript(timestamp, version, device, Build.VERSION.RELEASE, Build.VERSION.SDK_INT,
                patch, abi, mode, packageName, statusCode, InstallTranscript.statusName(statusCode),
                getStringFromStatus(english, statusCode, null),
                PackageInstallerService.getRecoveryHintFromStatus(english, statusCode),
                statusMessage, sourceUri, true);
    }

    @NonNull
    private static String getStringFromStatus(@NonNull Context context, @PackageInstallerCompat.Status int status,
                                              @Nullable String blockingPackage) {
        switch (status) {
            case STATUS_SUCCESS:
                return context.getString(R.string.installer_app_installed);
            case STATUS_FAILURE_ABORTED:
                return context.getString(R.string.installer_error_aborted);
            case STATUS_FAILURE_BLOCKED:
                String blocker = context.getString(R.string.installer_error_blocked_device);
                if (blockingPackage != null) {
                    blocker = PackageUtils.getPackageLabel(context.getPackageManager(), blockingPackage);
                }
                return context.getString(R.string.installer_error_blocked, blocker);
            case STATUS_FAILURE_CONFLICT:
                return context.getString(R.string.installer_error_conflict);
            case STATUS_FAILURE_INCOMPATIBLE:
                return context.getString(R.string.installer_error_incompatible);
            case STATUS_FAILURE_INVALID:
                return context.getString(R.string.installer_error_bad_apks);
            case STATUS_FAILURE_STORAGE:
                return context.getString(R.string.installer_error_storage);
            case STATUS_FAILURE_SECURITY:
                return context.getString(R.string.installer_error_security);
            case STATUS_FAILURE_SESSION_CREATE:
                return context.getString(R.string.installer_error_session_create);
            case STATUS_FAILURE_SESSION_WRITE:
                return context.getString(R.string.installer_error_session_write);
            case STATUS_FAILURE_SESSION_COMMIT:
                return context.getString(R.string.installer_error_session_commit);
            case STATUS_FAILURE_SESSION_ABANDON:
                return context.getString(R.string.installer_error_session_abandon);
            case STATUS_FAILURE_INCOMPATIBLE_ROM:
                return context.getString(R.string.installer_error_lidl_rom);
            case STATUS_FAILURE_SIGNER_PIN:
                return context.getString(R.string.installer_error_signer_pin);
        }
        return context.getString(R.string.installer_error_generic);
    }

    public void setInstallFinishedListener() {
        if (mService != null) {
            mService.setOnInstallFinished((packageName, status, blockingPackage, statusMessage) -> {
                if (isFinishing()) return;
                showInstallationFinishedDialog(packageName, status, blockingPackage, statusMessage);
            });
        }
    }

    public void unsetInstallFinishedListener() {
        if (mService != null) {
            mService.setOnInstallFinished(null);
        }
    }
}
