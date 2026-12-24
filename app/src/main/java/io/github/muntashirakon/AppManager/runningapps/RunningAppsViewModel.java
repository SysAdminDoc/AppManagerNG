// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.runningapps;

import android.annotation.SuppressLint;
import android.app.AppOpsManager;
import android.app.Application;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.os.RemoteException;
import android.os.UserHandleHidden;
import android.text.TextUtils;

import androidx.annotation.AnyThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;
import androidx.core.util.Pair;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.compat.AppOpsManagerCompat;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.history.ops.MutationRecorder;
import io.github.muntashirakon.AppManager.history.ops.MutationState;
import io.github.muntashirakon.AppManager.history.ops.OpHistoryManager;
import io.github.muntashirakon.AppManager.history.ops.OperationJournalMetadata;
import io.github.muntashirakon.AppManager.history.ops.SingleAppActionHistoryItem;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.misc.AdvancedSearchView;
import io.github.muntashirakon.AppManager.runner.Runner;
import io.github.muntashirakon.AppManager.rules.compontents.ComponentsBlocker;
import io.github.muntashirakon.AppManager.safety.AppOpsUidGuard;
import io.github.muntashirakon.AppManager.scanner.vt.VirusTotal;
import io.github.muntashirakon.AppManager.scanner.vt.VtFileReport;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.types.UserPackagePair;
import io.github.muntashirakon.AppManager.utils.DigestUtils;
import io.github.muntashirakon.AppManager.utils.MultithreadedExecutor;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;
import io.github.muntashirakon.proc.ProcFs;
import io.github.muntashirakon.proc.ProcMemoryInfo;

public class RunningAppsViewModel extends AndroidViewModel {
    private static final String TAG = RunningAppsViewModel.class.getSimpleName();
    /** Names the images "prevent background run" stores; it writes no history row of its own. */
    private static final String OPERATION_PREVENT_BACKGROUND_RUN = "prevent_background_run";

    @RunningAppsActivity.SortOrder
    private int mSortOrder;
    @RunningAppsActivity.Filter
    private int mFilter;
    private final MultithreadedExecutor mExecutor = MultithreadedExecutor.getNewInstance();
    @Nullable
    private final VirusTotal mVt;

    public RunningAppsViewModel(@NonNull Application application) {
        super(application);
        mSortOrder = Prefs.RunningApps.getSortOrder();
        mFilter = Prefs.RunningApps.getFilters();
        mVt = VirusTotal.getInstance();
    }

    @Override
    protected void onCleared() {
        mExecutor.shutdownNow();
        super.onCleared();
    }

    public boolean isVirusTotalAvailable() {
        return mVt != null;
    }

    // Null = Uploading, NonNull = Queued
    private final MutableLiveData<Pair<ProcessItem, String>> mVtFileUpload = new MutableLiveData<>();
    // Null = Failed, NonNull = Result generated
    private final MutableLiveData<Pair<ProcessItem, VtFileReport>> mVtFileReport = new MutableLiveData<>();

    public MutableLiveData<Pair<ProcessItem, VtFileReport>> getVtFileReport() {
        return mVtFileReport;
    }

    public MutableLiveData<Pair<ProcessItem, String>> getVtFileUpload() {
        return mVtFileUpload;
    }

    @AnyThread
    public void scanWithVt(@NonNull ProcessItem processItem) {
        if (mVt == null) {
            mVtFileReport.postValue(new Pair<>(processItem, null));
            return;
        }
        mExecutor.submit(() -> {
            String file;
            if (processItem instanceof AppProcessItem) {
                file = ((AppProcessItem) processItem).packageInfo.applicationInfo.publicSourceDir;
            } else {
                file = getReadableCommandlineFile(processItem.getCommandlineArgs());
            }
            if (file == null) {
                mVtFileReport.postValue(new Pair<>(processItem, null));
                return;
            }
            Path proxyFile = Paths.get(file);
            if (!proxyFile.canRead()) {
                mVtFileReport.postValue(new Pair<>(processItem, null));
                return;
            }
            String sha256 = DigestUtils.getHexDigest(DigestUtils.SHA_256, proxyFile);
            try {
                mVt.fetchFileReportOrScan(proxyFile, sha256, new VirusTotal.FullScanResponseInterface() {
                    @Override
                    public boolean uploadFile() {
                        mUploadingEnabled = false;
                        mUploadingEnabledWatcher = new CountDownLatch(1);
                        mVtFileUpload.postValue(new Pair<>(processItem, null));
                        try {
                            mUploadingEnabledWatcher.await(2, TimeUnit.MINUTES);
                        } catch (InterruptedException ignore) {
                        }
                        return mUploadingEnabled;
                    }

                    @Override
                    public void onUploadInitiated() {
                    }

                    @Override
                    public void onUploadCompleted(@NonNull String permalink) {
                        mVtFileUpload.postValue(new Pair<>(processItem, permalink));
                    }

                    @Override
                    public void onReportReceived(@NonNull VtFileReport report) {
                        mVtFileReport.postValue(new Pair<>(processItem, report));
                    }
                });
            } catch (IOException e) {
                Log.w(TAG, e);
                mVtFileReport.postValue(new Pair<>(processItem, null));
            }
        });
    }

    @Nullable
    static String getReadableCommandlineFile(@NonNull String[] commandlineArgs) {
        for (String arg : commandlineArgs) {
            if (TextUtils.isEmpty(arg)) {
                continue;
            }
            if (Paths.get(arg).canRead()) {
                return arg;
            }
        }
        return null;
    }

    @NonNull
    private final MutableLiveData<List<ProcessItem>> mProcessLiveData = new MutableLiveData<>();

    @NonNull
    public LiveData<List<ProcessItem>> getProcessLiveData() {
        return mProcessLiveData;
    }

    @NonNull
    private final MutableLiveData<ProcessItem> mProcessItemLiveData = new MutableLiveData<>();

    @NonNull
    public LiveData<ProcessItem> observeProcessDetails() {
        return mProcessItemLiveData;
    }

    @AnyThread
    public void requestDisplayProcessDetails(@NonNull ProcessItem processItem) {
        mProcessItemLiveData.postValue(processItem);
    }

    @NonNull
    private final List<ProcessItem> mProcessList = new ArrayList<>();

    @AnyThread
    public void loadProcesses() {
        mExecutor.submit(() -> {
            synchronized (mProcessList) {
                try {
                    mProcessList.clear();
                    mProcessList.addAll(new ProcessParser().parse());
                    filterAndSort();
                } catch (Exception e) {
                    Log.e("RunningApps", e);
                    // Still emit a (now-empty) list so the observer hides the progress indicator
                    // and shows the empty state — otherwise a parse failure leaves it spinning
                    // forever with no feedback.
                    mProcessList.clear();
                    filterAndSort();
                }
            }
        });
    }

    @NonNull
    private final MutableLiveData<ProcMemoryInfo> mDeviceMemoryInfo = new MutableLiveData<>();

    @NonNull
    public MutableLiveData<ProcMemoryInfo> getDeviceMemoryInfo() {
        return mDeviceMemoryInfo;
    }

    @AnyThread
    public void loadMemoryInfo() {
        mExecutor.submit(() -> mDeviceMemoryInfo.postValue(ProcFs.getInstance().getMemoryInfo()));
    }

    private final MutableLiveData<Pair<ProcessItem, Boolean>> mKillProcessResult = new MutableLiveData<>();
    private final MutableLiveData<List<ProcessItem>> mKillSelectedProcessesResult = new MutableLiveData<>();

    public void killProcess(ProcessItem processItem) {
        mExecutor.submit(() -> {
            boolean success = Runner.runCommand(
                    new String[]{"kill", "-9", String.valueOf(processItem.pid)}).isSuccessful();
            recordKillHistory(processItem, success);
            mKillProcessResult.postValue(new Pair<>(processItem, success));
        });
    }

    public LiveData<Pair<ProcessItem, Boolean>> observeKillProcess() {
        return mKillProcessResult;
    }

    public void killSelectedProcesses() {
        mExecutor.submit(() -> {
            List<ProcessItem> failedProcesses = new ArrayList<>();
            for (ProcessItem processItem : mSelectedItems) {
                boolean success = Runner.runCommand(new String[]{"kill", "-9", String.valueOf(processItem.pid)}).isSuccessful();
                if (!success) {
                    failedProcesses.add(processItem);
                }
                recordKillHistory(processItem, success);
            }
            mKillSelectedProcessesResult.postValue(failedProcesses);
        });
    }

    public LiveData<List<ProcessItem>> observeKillSelectedProcess() {
        return mKillSelectedProcessesResult;
    }

    private final MutableLiveData<Pair<ApplicationInfo, Boolean>> mForceStopAppResult = new MutableLiveData<>();

    public void forceStop(@NonNull ApplicationInfo info) {
        mExecutor.submit(() -> {
            boolean success = false;
            Throwable failure = null;
            try {
                PackageManagerCompat.forceStopPackage(info.packageName, UserHandleHidden.getUserId(info.uid));
                success = true;
            } catch (SecurityException e) {
                failure = e;
                Log.w(TAG, e);
            }
            recordForceStopHistory(info, success, failure);
            mForceStopAppResult.postValue(new Pair<>(info, success));
        });
    }

    public LiveData<Pair<ApplicationInfo, Boolean>> observeForceStop() {
        return mForceStopAppResult;
    }

    public static final class BackgroundRunResult {
        @NonNull
        public final ApplicationInfo applicationInfo;
        public final boolean success;
        @Nullable
        public final AppOpsUidGuard.Impact uidImpact;

        private BackgroundRunResult(@NonNull ApplicationInfo applicationInfo, boolean success,
                                    @Nullable AppOpsUidGuard.Impact uidImpact) {
            this.applicationInfo = applicationInfo;
            this.success = success;
            this.uidImpact = uidImpact;
        }
    }

    private final MutableLiveData<BackgroundRunResult> mPreventBackgroundRunResult = new MutableLiveData<>();
    private final MutableLiveData<BackgroundRunResult> mRestoreBackgroundRunResult = new MutableLiveData<>();

    public boolean canRunInBackground(@NonNull ApplicationInfo info) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return true;
        }
        try {
            AppOpsManagerCompat appOpsManager = new AppOpsManagerCompat();
            int[] appOps = getBackgroundRunAppOpsForSdk(Build.VERSION.SDK_INT);
            return BackgroundRunAppOpPlan.canRunInBackground(readAppOpModes(appOpsManager, appOps, info));
        } catch (RemoteException | SecurityException e) {
            return true;
        }
    }

    public boolean hasBackgroundRunRestriction(@NonNull ApplicationInfo info) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return false;
        }
        try {
            AppOpsManagerCompat appOpsManager = new AppOpsManagerCompat();
            int[] appOps = getBackgroundRunAppOpsForSdk(Build.VERSION.SDK_INT);
            return BackgroundRunAppOpPlan.hasBackgroundRestriction(readAppOpModes(appOpsManager, appOps, info));
        } catch (RemoteException | SecurityException e) {
            return false;
        }
    }

    public void preventBackgroundRun(@NonNull ApplicationInfo info) {
        mExecutor.submit(() -> {
            Throwable failure = null;
            try {
                int[] appOps = getBackgroundRunAppOpsForSdk(Build.VERSION.SDK_INT);
                if (appOps.length > 0) {
                    requireBackgroundRunAppOpsAllowed(info.uid, info.packageName, appOps,
                            AppOpsUidGuard.MutationSource.IGNORE_DANGEROUS);
                }
                AppOpsManagerCompat appOpsService = new AppOpsManagerCompat();
                int userId = UserHandleHidden.getUserId(info.uid);
                MutationRecorder recorder = MutationRecorder.forSystem(MutationRecorder.newExecutionId(),
                        MutationRecorder.singleOperation(OPERATION_PREVENT_BACKGROUND_RUN));
                for (int op : appOps) {
                    MutationRecorder.Pending image = recorder.begin(info.packageName, userId,
                            MutationState.KIND_APP_OP, String.valueOf(op), String.valueOf(AppOpsManager.MODE_IGNORED));
                    boolean written = false;
                    try {
                        appOpsService.setMode(op, info.uid, info.packageName, AppOpsManager.MODE_IGNORED,
                                AppOpsUidGuard.MutationSource.IGNORE_DANGEROUS, null);
                        written = true;
                    } finally {
                        image.finish(written);
                    }
                }
                if (appOps.length > 0) {
                    try (ComponentsBlocker cb = ComponentsBlocker.getMutableInstance(info.packageName, userId)) {
                        for (int op : appOps) {
                            cb.setAppOp(op, AppOpsManager.MODE_IGNORED);
                        }
                    }
                }
            } catch (RemoteException | SecurityException e) {
                failure = e;
                Log.w(TAG, e);
            }
            mPreventBackgroundRunResult.postValue(new BackgroundRunResult(info, failure == null,
                    AppOpsUidGuard.findImpact(failure)));
        });
    }

    public void restoreBackgroundRun(@NonNull ApplicationInfo info) {
        mExecutor.submit(() -> {
            List<BackgroundRunAppOpPlan.OpModeChange> plan = Collections.emptyList();
            List<BackgroundRunAppOpPlan.OpModeChange> appliedChanges = new ArrayList<>();
            Throwable failure = null;
            MutationRecorder recorder = MutationRecorder.forSystem(MutationRecorder.newExecutionId(),
                    MutationRecorder.singleOperation(SingleAppActionHistoryItem.ACTION_APP_OP_SET));
            try {
                int[] appOps = getBackgroundRunAppOpsForSdk(Build.VERSION.SDK_INT);
                int userId = UserHandleHidden.getUserId(info.uid);
                AppOpsManagerCompat appOpsService = new AppOpsManagerCompat();
                int[] currentModes = readAppOpModes(appOpsService, appOps, info);
                plan = BackgroundRunAppOpPlan.createRestorePlan(appOps, currentModes, null);
                int[] plannedOperations = new int[plan.size()];
                for (int i = 0; i < plan.size(); ++i) {
                    plannedOperations[i] = plan.get(i).op;
                }
                if (plannedOperations.length > 0) {
                    requireBackgroundRunAppOpsAllowed(info.uid, info.packageName, plannedOperations,
                            AppOpsUidGuard.MutationSource.DIRECT);
                }
                for (BackgroundRunAppOpPlan.OpModeChange change : plan) {
                    MutationRecorder.Pending image = recorder.begin(info.packageName, userId,
                            MutationState.KIND_APP_OP, String.valueOf(change.op), String.valueOf(change.restoreMode));
                    boolean written = false;
                    try {
                        appOpsService.setMode(change.op, info.uid, info.packageName, change.restoreMode,
                                AppOpsUidGuard.MutationSource.DIRECT, null);
                        appliedChanges.add(change);
                        written = true;
                    } catch (RemoteException | SecurityException e) {
                        failure = e;
                        Log.e("RunningApps", "Could not restore background app-op " + change.op, e);
                    } finally {
                        image.finish(written);
                    }
                }
                if (!appliedChanges.isEmpty()) {
                    persistBackgroundRunRestore(info, appliedChanges);
                }
            } catch (RemoteException | SecurityException e) {
                failure = e;
                Log.e("RunningApps", "Could not read background app-op modes.", e);
            } catch (Exception e) {
                failure = e;
                Log.e("RunningApps", "Could not restore background operation.", e);
            }
            boolean success = failure == null && appliedChanges.size() == plan.size();
            recordBackgroundRunRestoreHistory(info, appliedChanges, success, failure, recorder.getExecutionId());
            mRestoreBackgroundRunResult.postValue(new BackgroundRunResult(info, success,
                    AppOpsUidGuard.findImpact(failure)));
        });
    }

    @VisibleForTesting
    @NonNull
    static int[] getBackgroundRunAppOpsForSdk(int sdkInt) {
        return BackgroundRunAppOpPlan.getAppOpsForSdk(sdkInt);
    }

    @NonNull
    public LiveData<BackgroundRunResult> observePreventBackgroundRun() {
        return mPreventBackgroundRunResult;
    }

    @NonNull
    public LiveData<BackgroundRunResult> observeRestoreBackgroundRun() {
        return mRestoreBackgroundRunResult;
    }

    private static void requireBackgroundRunAppOpsAllowed(int uid, @NonNull String packageName,
                                                          @NonNull int[] operations,
                                                          @NonNull AppOpsUidGuard.MutationSource source) {
        AppOpsUidGuard.requireAllowed(uid, packageName, operations, source, null);
    }

    @VisibleForTesting
    static void requireBackgroundRunAppOpsAllowed(int uid, @NonNull String packageName,
                                                  @NonNull int[] operations,
                                                  @NonNull AppOpsUidGuard.MutationSource source,
                                                  @NonNull AppOpsUidGuard.PackageResolver resolver) {
        AppOpsUidGuard.requireAllowed(uid, packageName, operations, source, null, resolver);
    }

    @NonNull
    private static int[] readAppOpModes(@NonNull AppOpsManagerCompat appOpsManager, @NonNull int[] appOps,
                                        @NonNull ApplicationInfo info) throws RemoteException {
        int[] modes = new int[appOps.length];
        for (int i = 0; i < appOps.length; ++i) {
            modes[i] = appOpsManager.checkOperation(appOps[i], info.uid, info.packageName);
        }
        return modes;
    }

    private static void persistBackgroundRunRestore(@NonNull ApplicationInfo info,
                                                    @NonNull List<BackgroundRunAppOpPlan.OpModeChange> changes) {
        int userId = UserHandleHidden.getUserId(info.uid);
        try (ComponentsBlocker cb = ComponentsBlocker.getMutableInstance(info.packageName, userId)) {
            for (BackgroundRunAppOpPlan.OpModeChange change : changes) {
                if (change.restoreMode == AppOpsManager.MODE_DEFAULT) {
                    cb.deleteAppOp(change.op);
                } else {
                    cb.setAppOp(change.op, change.restoreMode);
                }
            }
        }
    }

    @WorkerThread
    private void recordBackgroundRunRestoreHistory(@NonNull ApplicationInfo info,
                                                   @NonNull List<BackgroundRunAppOpPlan.OpModeChange> changes,
                                                   boolean success,
                                                   @Nullable Throwable failure,
                                                   @NonNull String executionId) {
        try {
            int userId = UserHandleHidden.getUserId(info.uid);
            SingleAppActionHistoryItem item = new SingleAppActionHistoryItem(
                    SingleAppActionHistoryItem.ACTION_APP_OP_SET,
                    getApplication().getString(R.string.restore_background_run),
                    info.packageName,
                    userId,
                    getApplication().getString(R.string.background),
                    formatBackgroundRunRestoreDetail(changes));
            OpHistoryManager.addHistoryItem(OpHistoryManager.HISTORY_TYPE_SINGLE_APP_ACTION, item, success,
                    OperationJournalMetadata.forSingleAppAction(getApplication(), item, success,
                            OperationJournalMetadata.RISK_MEDIUM, false, failure).withExecutionId(executionId));
        } catch (Exception e) {
            Log.e("RunningApps", "Could not record background-run restore history.", e);
        }
    }

    @NonNull
    @WorkerThread
    private void recordKillHistory(@NonNull ProcessItem processItem, boolean success) {
        try {
            String packageName = processItem instanceof AppProcessItem
                    ? ((AppProcessItem) processItem).packageInfo.packageName
                    : "pid:" + processItem.pid;
            SingleAppActionHistoryItem item = new SingleAppActionHistoryItem(
                    SingleAppActionHistoryItem.ACTION_KILL,
                    getApplication().getString(R.string.kill_process),
                    packageName,
                    0,
                    processItem.name,
                    "PID " + processItem.pid);
            OpHistoryManager.addHistoryItem(OpHistoryManager.HISTORY_TYPE_SINGLE_APP_ACTION, item, success,
                    OperationJournalMetadata.forSingleAppAction(getApplication(), item, success,
                            OperationJournalMetadata.RISK_HIGH, false, null));
        } catch (Exception e) {
            Log.e("RunningApps", "Could not record kill history.", e);
        }
    }

    @WorkerThread
    private void recordForceStopHistory(@NonNull ApplicationInfo info, boolean success,
                                        @Nullable Throwable failure) {
        try {
            int userId = UserHandleHidden.getUserId(info.uid);
            SingleAppActionHistoryItem item = new SingleAppActionHistoryItem(
                    SingleAppActionHistoryItem.ACTION_FORCE_STOP,
                    getApplication().getString(R.string.force_stop),
                    info.packageName,
                    userId,
                    info.packageName,
                    null);
            OpHistoryManager.addHistoryItem(OpHistoryManager.HISTORY_TYPE_SINGLE_APP_ACTION, item, success,
                    OperationJournalMetadata.forSingleAppAction(getApplication(), item, success,
                            OperationJournalMetadata.RISK_MEDIUM, false, failure));
        } catch (Exception e) {
            Log.e("RunningApps", "Could not record force-stop history.", e);
        }
    }

    @VisibleForTesting
    static String formatBackgroundRunRestoreDetail(@NonNull List<BackgroundRunAppOpPlan.OpModeChange> changes) {
        if (changes.isEmpty()) {
            return "";
        }
        List<String> labels = new ArrayList<>(changes.size());
        for (BackgroundRunAppOpPlan.OpModeChange change : changes) {
            labels.add(String.format(Locale.ROOT, "%s: %s -> %s",
                    AppOpsManagerCompat.opToName(change.op),
                    AppOpsManagerCompat.modeToName(change.previousMode),
                    AppOpsManagerCompat.modeToName(change.restoreMode)));
        }
        return TextUtils.join("; ", labels);
    }

    public int getTotalCount() {
        return mProcessList.size();
    }

    private String mQuery;
    @AdvancedSearchView.SearchType
    private int mQueryType;

    public void setQuery(@Nullable String query, int searchType) {
        if (query == null) {
            mQuery = null;
        } else if (searchType == AdvancedSearchView.SEARCH_TYPE_PREFIX) {
            mQuery = query;
        } else {
            mQuery = query.toLowerCase(Locale.ROOT);
        }
        mQueryType = searchType;
        mExecutor.submit(this::filterAndSort);
    }

    public String getQuery() {
        return mQuery;
    }

    public void setSortOrder(int sortOrder) {
        mSortOrder = sortOrder;
        Prefs.RunningApps.setSortOrder(mSortOrder);
        mExecutor.submit(this::filterAndSort);
    }

    public int getSortOrder() {
        return mSortOrder;
    }

    public void addFilter(int filter) {
        mFilter |= filter;
        Prefs.RunningApps.setFilters(mFilter);
        mExecutor.submit(this::filterAndSort);
    }

    public void removeFilter(int filter) {
        mFilter &= ~filter;
        Prefs.RunningApps.setFilters(mFilter);
        mExecutor.submit(this::filterAndSort);
    }

    public void clearFilters() {
        mFilter = RunningAppsActivity.FILTER_NONE;
        Prefs.RunningApps.setFilters(mFilter);
        mExecutor.submit(this::filterAndSort);
    }

    public void clearFiltersAndQuery() {
        mFilter = RunningAppsActivity.FILTER_NONE;
        mQuery = null;
        Prefs.RunningApps.setFilters(mFilter);
        mExecutor.submit(this::filterAndSort);
    }

    public int getFilter() {
        return mFilter;
    }

    @SuppressLint("WrongThreadInterprocedural") // AdvancedSearchView's matcher is pure and does not touch the widget.
    @WorkerThread
    public void filterAndSort() {
        List<ProcessItem> filteredProcessList = new ArrayList<>();
        // Apply filters
        // There are 3 filters with “and” relations: apps > user apps > query
        boolean filterUserApps = (mFilter & RunningAppsActivity.FILTER_USER_APPS) != 0;
        // If user apps filter is enabled, disable it since it'll be just an overhead
        boolean filterApps = !filterUserApps && (mFilter & RunningAppsActivity.FILTER_APPS) != 0;
        ApplicationInfo info;
        for (ProcessItem item : mProcessList) {
            // Filter by apps
            if (filterApps && !(item instanceof AppProcessItem)) {
                continue;
            }
            // Filter by user apps
            if (filterUserApps) {
                if (item instanceof AppProcessItem) {
                    info = ((AppProcessItem) item).packageInfo.applicationInfo;
                    if ((info.flags & ApplicationInfo.FLAG_SYSTEM) != 0) continue;
                    // else it's an user app
                } else continue;
            }
            filteredProcessList.add(item);
        }
        // Apply searching
        if (!TextUtils.isEmpty(mQuery)) {
            filteredProcessList = AdvancedSearchView.matches(mQuery, filteredProcessList,
                    (AdvancedSearchView.ChoicesGenerator<ProcessItem>) item -> {
                        if (item instanceof AppProcessItem) {
                            return Arrays.asList(item.name.toLowerCase(Locale.getDefault()),
                                    ((AppProcessItem) item).packageInfo.packageName.toLowerCase(Locale.getDefault()));
                        }
                        return Collections.singletonList(item.name.toLowerCase(Locale.getDefault()));
                    }, mQueryType);
        }
        // Apply sorts
        // Sort by pid first
        //noinspection ComparatorCombinators
        Collections.sort(filteredProcessList, (o1, o2) -> Integer.compare(o1.pid, o2.pid));
        if (mSortOrder != RunningAppsActivity.SORT_BY_PID) {
            Collections.sort(filteredProcessList, (o1, o2) -> {
                ProcessItem p1 = Objects.requireNonNull(o1);
                ProcessItem p2 = Objects.requireNonNull(o2);
                switch (mSortOrder) {
                    case RunningAppsActivity.SORT_BY_APPS_FIRST:
                        return -Boolean.compare(p1 instanceof AppProcessItem, p2 instanceof AppProcessItem);
                    case RunningAppsActivity.SORT_BY_MEMORY_USAGE:
                        return -Long.compare(p1.rss, p2.rss);
                    case RunningAppsActivity.SORT_BY_PROCESS_NAME:
                        return p1.name.compareToIgnoreCase(p2.name);
                    case RunningAppsActivity.SORT_BY_CPU_TIME:
                        return -Long.compare(p1.getCpuTimeInMillis(), p2.getCpuTimeInMillis());
                    case RunningAppsActivity.SORT_BY_PID:
                    default:
                        return Integer.compare(p1.pid, p2.pid);
                }
            });
        }
        mProcessLiveData.postValue(filteredProcessList);
    }

    private final Set<ProcessItem> mSelectedItems = new LinkedHashSet<>();

    @Nullable
    public ProcessItem getLastSelectedItem() {
        // Last selected package is the same as the last added package.
        Iterator<ProcessItem> it = mSelectedItems.iterator();
        ProcessItem lastItem = null;
        while (it.hasNext()) {
            lastItem = it.next();
        }
        return lastItem;
    }

    public int getSelectionCount() {
        return mSelectedItems.size();
    }

    public boolean isSelected(@NonNull ProcessItem processItem) {
        return mSelectedItems.contains(processItem);
    }

    public void select(@Nullable ProcessItem processItem) {
        if (processItem != null) {
            mSelectedItems.add(processItem);
        }
    }

    public void deselect(@Nullable ProcessItem processItem) {
        if (processItem != null) {
            mSelectedItems.remove(processItem);
        }
    }

    public ArrayList<ProcessItem> getSelections() {
        return new ArrayList<>(mSelectedItems);
    }

    @NonNull
    public ArrayList<UserPackagePair> getSelectedPackagesWithUsers() {
        java.util.LinkedHashSet<UserPackagePair> uniquePairs = new java.util.LinkedHashSet<>();
        for (ProcessItem processItem : mSelectedItems) {
            if (processItem instanceof AppProcessItem) {
                ApplicationInfo applicationInfo = ((AppProcessItem) processItem).packageInfo.applicationInfo;
                uniquePairs.add(new UserPackagePair(applicationInfo.packageName,
                        UserHandleHidden.getUserId(applicationInfo.uid)));
            }
        }
        return new ArrayList<>(uniquePairs);
    }

    public void clearSelections() {
        mSelectedItems.clear();
    }

    private boolean mUploadingEnabled;
    private CountDownLatch mUploadingEnabledWatcher;

    public void enableUploading() {
        mUploadingEnabled = true;
        if (mUploadingEnabledWatcher != null) {
            mUploadingEnabledWatcher.countDown();
        }
    }

    public void disableUploading() {
        mUploadingEnabled = false;
        if (mUploadingEnabledWatcher != null) {
            mUploadingEnabledWatcher.countDown();
        }
    }
}
