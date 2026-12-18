// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.logcat;

import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.CheckBox;
import android.widget.Filter;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.CallSuper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.util.Consumer;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.logcat.helper.LogcatStructuredExporter;
import io.github.muntashirakon.AppManager.logcat.helper.PreferenceHelper;
import io.github.muntashirakon.AppManager.logcat.helper.SaveLogHelper;
import io.github.muntashirakon.AppManager.logcat.struct.LogLine;
import io.github.muntashirakon.AppManager.logcat.struct.SearchCriteria;
import io.github.muntashirakon.AppManager.settings.LogViewerPreferences;
import io.github.muntashirakon.AppManager.utils.StoragePermission;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.dialog.SearchableItemsDialogBuilder;
import io.github.muntashirakon.dialog.SearchableMultiChoiceDialogBuilder;
import io.github.muntashirakon.dialog.SearchableSingleChoiceDialogBuilder;
import io.github.muntashirakon.dialog.TextInputDialogBuilder;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.multiselection.MultiSelectionActionsView;
import io.github.muntashirakon.util.AdapterUtils;
import io.github.muntashirakon.widget.MultiSelectionView;

public abstract class AbsLogViewerFragment extends Fragment implements MenuProvider,
        LogViewerViewModel.LogLinesAvailableInterface,
        MultiSelectionActionsView.OnItemSelectedListener,
        MultiSelectionView.OnSelectionModeChangeListener,
        LogViewerActivity.SearchingInterface, Filter.FilterListener{
    public static final String TAG = AbsLogViewerFragment.class.getSimpleName();

    protected io.github.muntashirakon.widget.RecyclerView mRecyclerView;
    protected MultiSelectionView mMultiSelectionView;
    protected LogViewerViewModel mViewModel;
    protected LogViewerActivity mActivity;
    protected LogViewerRecyclerAdapter mLogListAdapter;
    @Nullable
    private View mEmptyView;
    @Nullable
    private TextView mEmptyStateTitle;
    @Nullable
    private TextView mEmptyStateSummary;
    @Nullable
    private MaterialButton mEmptyStateAction;
    @Nullable
    private TextView mLogCountSummary;

    protected boolean mAutoscrollToBottom = true;
    @Nullable
    protected volatile SearchCriteria mSearchCriteria;

    protected final StoragePermission mStoragePermission = StoragePermission.init(this);
    protected final RecyclerView.OnScrollListener mRecyclerViewScrollListener = new RecyclerView.OnScrollListener() {
        @Override
        public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
            super.onScrollStateChanged(recyclerView, newState);
        }

        @Override
        public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
            super.onScrolled(recyclerView, dx, dy);
            // Update what the first viewable item is
            final LinearLayoutManager layoutManager = (LinearLayoutManager) recyclerView.getLayoutManager();
            if (layoutManager != null) {
                // Stop autoscroll if the bottom of the list isn't visible anymore
                mAutoscrollToBottom = layoutManager.findLastCompletelyVisibleItemPosition() ==
                        (mLogListAdapter.getItemCount() - 1);
            }
        }
    };
    private final OnBackPressedCallback mOnBackPressedCallback = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            if (mLogListAdapter.isInSelectionMode()) {
                mMultiSelectionView.cancel();
            } else {
                setEnabled(false);
                requireActivity().getOnBackPressedDispatcher().onBackPressed();
            }
        }
    };

    @Nullable
    @Override
    public final View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_logcat, container, false);
    }

    @CallSuper
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        mViewModel = new ViewModelProvider(requireActivity()).get(LogViewerViewModel.class);
        mActivity = (LogViewerActivity) requireActivity();
        mActivity.setSearchingInterface(this);
        mRecyclerView = view.findViewById(R.id.list);
        mRecyclerView.setLayoutManager(new LinearLayoutManager(mActivity));
        mRecyclerView.setItemAnimator(null);
        // Check for query string
        mSearchCriteria = mActivity.getSearchQuery();
        if (mSearchCriteria != null) {
            // Guard the delayed search: a rotation within 1s would otherwise fire it against the
            // destroyed activity. isAdded() ensures we run against the live fragment/activity.
            mRecyclerView.postDelayed(() -> {
                if (isAdded() && mSearchCriteria != null) {
                    mActivity.search(mSearchCriteria);
                }
            }, 1000);
        }
        mLogListAdapter = new LogViewerRecyclerAdapter();
        mLogListAdapter.setClickListener(mActivity);
        mMultiSelectionView = view.findViewById(R.id.selection_view);
        mMultiSelectionView.setAdapter(mLogListAdapter);
        mMultiSelectionView.setOnItemSelectedListener(this);
        mMultiSelectionView.setOnSelectionModeChangeListener(this);
        mMultiSelectionView.hide();
        mRecyclerView.setAdapter(mLogListAdapter);
        bindEmptyState(view);
        mRecyclerView.addOnScrollListener(mRecyclerViewScrollListener);
        mActivity.addMenuProvider(this, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
        // Observers
        mViewModel.getExpandLogsLiveData().observe(getViewLifecycleOwner(), expanded -> {
            int oldFirstVisibleItem = ((LinearLayoutManager) Objects.requireNonNull(mRecyclerView.getLayoutManager())).findFirstVisibleItemPosition();
            mLogListAdapter.setCollapseMode(!expanded);
            mLogListAdapter.notifyItemRangeChanged(0, mLogListAdapter.getItemCount(), AdapterUtils.STUB);
            // Scroll to bottom or the first visible item
            if (mAutoscrollToBottom) {
                mRecyclerView.scrollToPosition(mLogListAdapter.getItemCount() - 1);
            } else if (oldFirstVisibleItem != -1) {
                mRecyclerView.scrollToPosition(oldFirstVisibleItem);
            }
            mActivity.supportInvalidateOptionsMenu();
        });
        mViewModel.observeLogLevelLiveData().observe(getViewLifecycleOwner(), logLevel -> {
            mLogListAdapter.setLogLevelLimit(logLevel);
            updateEmptyState();
            updateLogCountSummary();
        });
    }

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        requireActivity().getOnBackPressedDispatcher().addCallback(this, mOnBackPressedCallback);
    }

    @CallSuper
    @Override
    public void onDestroyView() {
        if (mRecyclerView != null) {
            mRecyclerView.removeOnScrollListener(mRecyclerViewScrollListener);
        }
        super.onDestroyView();
    }

    @Override
    public final boolean isLogViewActive() {
        LifecycleOwner viewLifecycleOwner = getViewLifecycleOwnerLiveData().getValue();
        return getView() != null
                && viewLifecycleOwner != null
                && viewLifecycleOwner.getLifecycle().getCurrentState() != Lifecycle.State.DESTROYED;
    }

    public abstract void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater);

    @CallSuper
    @Override
    public void onPrepareMenu(@NonNull Menu menu) {
        MenuItem expandMenu = menu.findItem(R.id.action_expand_collapse);
        if (expandMenu != null) {
            if (mViewModel.isCollapsedMode()) {
                expandMenu.setIcon(R.drawable.ic_expand_more);
                expandMenu.setTitle(R.string.expand_all);
            } else {
                expandMenu.setIcon(R.drawable.ic_expand_less);
                expandMenu.setTitle(R.string.collapse_all);
            }
        }
    }

    @CallSuper
    @Override
    public boolean onMenuItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_expand_collapse) {
            mViewModel.setCollapsedMode(!mViewModel.isCollapsedMode());
        } else if (id == R.id.action_open) {
            mStoragePermission.request(granted -> {
                if (granted) {
                    displayOpenLogFileDialog();
                }
            });
        } else if (id == R.id.action_save) {
            mStoragePermission.request(granted -> {
                if (granted) {
                    displaySaveLogDialog(false);
                }
            });
        } else if (id == R.id.action_delete) {
            displayDeleteSavedLogsDialog();
        } else if (id == R.id.action_change_log_level) {
            CharSequence[] logLevelsLocalised = getResources().getStringArray(R.array.log_levels);
            new SearchableSingleChoiceDialogBuilder<>(mActivity, LogViewerPreferences.LOG_LEVEL_VALUES, logLevelsLocalised)
                    .setTitle(R.string.log_level)
                    .setSelection(mViewModel.getLogLevel())
                    .setOnSingleChoiceClickListener((dialog, which, selectedLogLevel, isChecked) -> {
                        mViewModel.setLogLevel(selectedLogLevel);
                        // Search again
                        mActivity.search(mSearchCriteria);
                    })
                    .setNegativeButton(R.string.close, null)
                    .show();
        } else if (id == R.id.action_settings) {
            mActivity.displayLogViewerSettings();
        } else if (id == R.id.action_show_saved_filters) {
            mViewModel.loadFilters();
        }  else if (id == R.id.action_share) {
            displaySaveDebugLogsDialog(true, false);
        } else if (id == R.id.action_export) {
            displayExportLogDialog(false);
            return true;
        } else return false;
        return true;
    }

    @Override
    public void onSelectionModeEnabled() {
        mOnBackPressedCallback.setEnabled(true);
    }

    @Override
    public void onSelectionModeDisabled() {
        mOnBackPressedCallback.setEnabled(false);
    }

    @CallSuper
    @Override
    public void onQuery(@Nullable SearchCriteria searchCriteria) {
        mSearchCriteria = searchCriteria;
        updateEmptyState();
        Filter filter = mLogListAdapter.getFilter();
        filter.filter(searchCriteria != null ? searchCriteria.query : null, this);
    }

    @Override
    public final void onFilterComplete(int count) {
        if (count > 0) {
            mRecyclerView.scrollToPosition(count - 1);
        }
        updateEmptyState();
        updateLogCountSummary();
    }

    protected void updateEmptyState() {
        if (mEmptyView == null || mEmptyStateTitle == null || mEmptyStateSummary == null || mEmptyStateAction == null) {
            return;
        }
        if (isFilterHidingLogs()) {
            mEmptyStateTitle.setText(R.string.log_viewer_empty_filtered_title);
            mEmptyStateSummary.setText(R.string.log_viewer_empty_filtered_message);
            mEmptyStateAction.setText(R.string.clear_filters);
            mEmptyStateAction.setVisibility(View.VISIBLE);
        } else {
            mEmptyStateTitle.setText(getDefaultEmptyStateTitleRes());
            mEmptyStateSummary.setText(getDefaultEmptyStateMessageRes());
            mEmptyStateAction.setVisibility(View.GONE);
        }
        updateLogCountSummary();
    }

    protected int getDefaultEmptyStateTitleRes() {
        return R.string.log_viewer_empty_live_title;
    }

    protected int getDefaultEmptyStateMessageRes() {
        return R.string.log_viewer_empty_live_message;
    }

    private void bindEmptyState(@NonNull View view) {
        mLogCountSummary = view.findViewById(R.id.log_count_summary);
        mEmptyView = view.findViewById(android.R.id.empty);
        if (mEmptyView == null) {
            return;
        }
        mEmptyStateTitle = mEmptyView.findViewById(R.id.empty_state_title);
        mEmptyStateSummary = mEmptyView.findViewById(R.id.empty_state_summary);
        mEmptyStateAction = mEmptyView.findViewById(R.id.empty_state_action);
        if (mEmptyStateAction != null) {
            mEmptyStateAction.setOnClickListener(v -> clearLogFilters());
        }
        mRecyclerView.setEmptyView(mEmptyView);
        updateEmptyState();
    }

    protected void updateLogCountSummary() {
        if (mLogCountSummary == null || mLogListAdapter == null) {
            return;
        }
        int visibleCount = mLogListAdapter.getItemCount();
        int totalCount = mLogListAdapter.getRealSize();
        if (hasActiveSearch() || mLogListAdapter.getLogLevelLimit() > Log.VERBOSE) {
            mLogCountSummary.setText(getString(R.string.log_viewer_count_filtered, visibleCount, totalCount));
        } else {
            mLogCountSummary.setText(getResources().getQuantityString(
                    R.plurals.log_viewer_count_total, totalCount, totalCount));
        }
    }

    private boolean isFilterHidingLogs() {
        return mLogListAdapter != null
                && mLogListAdapter.getItemCount() == 0
                && mLogListAdapter.getRealSize() > 0
                && (hasActiveSearch() || mLogListAdapter.getLogLevelLimit() > Log.VERBOSE);
    }

    private boolean hasActiveSearch() {
        return mSearchCriteria != null && !mSearchCriteria.isEmpty();
    }

    private void clearLogFilters() {
        mLogListAdapter.setLogLevelLimit(Log.VERBOSE);
        mViewModel.setLogLevel(Log.VERBOSE);
        mActivity.clearSearchQuery();
        updateEmptyState();
    }

    @NonNull
    protected final List<String> getCurrentLogsAsListOfStrings() {
        List<String> result = new ArrayList<>(mLogListAdapter.getItemCount());
        for (int i = 0; i < mLogListAdapter.getItemCount(); i++) {
            result.add(mLogListAdapter.getItem(i).getOriginalLine());
        }
        return result;
    }

    @NonNull
    protected final List<LogLine> getCurrentLogLines() {
        List<LogLine> result = new ArrayList<>(mLogListAdapter.getItemCount());
        for (int i = 0; i < mLogListAdapter.getItemCount(); i++) {
            result.add(mLogListAdapter.getItem(i));
        }
        return result;
    }

    @NonNull
    protected final List<String> getSelectedLogsAsStrings() {
        List<String> result = new ArrayList<>();
        for (LogLine logLine : mLogListAdapter.getSelectedLogLines()) {
            result.add(logLine.getOriginalLine());
        }
        return result;
    }

    @NonNull
    protected final List<LogLine> getSelectedLogLines() {
        return new ArrayList<>(mLogListAdapter.getSelectedLogLines());
    }

    protected final void displaySaveLogDialog(boolean onlySelected) {
        saveLogDialog(mActivity, filename ->
                mViewModel.saveLogs(filename, onlySelected ? getSelectedLogsAsStrings() : getCurrentLogsAsListOfStrings()))
                .show();
    }

    /**
     * Asks for the file name to save the log under. A name that can't be used keeps the dialog
     * open with the typed text and says why under the field.
     */
    @VisibleForTesting
    @NonNull
    static TextInputDialogBuilder saveLogDialog(@NonNull Context context, @NonNull Consumer<String> onFilename) {
        return new TextInputDialogBuilder(context, R.string.filename)
                .setTitle(R.string.save_log)
                .setInputText(SaveLogHelper.createLogFilename())
                .setInputInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
                .setInputImeOptions(EditorInfo.IME_ACTION_DONE)
                .setValidatedPositiveButton(R.string.ok, (dialog, which, inputText, isChecked) -> {
                    if (SaveLogHelper.isInvalidFilename(inputText)) {
                        return context.getText(R.string.enter_good_filename);
                    }
                    //noinspection ConstantConditions
                    onFilename.accept(inputText.toString());
                    return null;
                })
                .setNegativeButton(R.string.cancel, null);
    }

    protected final void displayExportLogDialog(boolean onlySelected) {
        String[] exportChoices = new String[]{
                getString(R.string.log_export_diagnostic_bundle),
                getString(R.string.log_export_json),
                getString(R.string.log_export_csv)
        };
        new MaterialAlertDialogBuilder(mActivity)
                .setTitle(R.string.pref_export)
                .setItems(exportChoices, (dialog, which) -> {
                    if (which == 0) {
                        displaySaveDebugLogsDialog(false, onlySelected);
                    } else if (which == 1) {
                        displayStructuredExportLogDialog(LogcatStructuredExporter.Format.JSON, onlySelected);
                    } else {
                        displayStructuredExportLogDialog(LogcatStructuredExporter.Format.CSV, onlySelected);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void displayStructuredExportLogDialog(@NonNull LogcatStructuredExporter.Format format, boolean onlySelected) {
        mActivity.setLogsToBeShared(false, true);
        mViewModel.prepareStructuredLogsToBeSent(format,
                onlySelected ? getSelectedLogLines() : getCurrentLogLines());
    }

    protected final void displaySaveDebugLogsDialog(boolean share, boolean onlySelected) {
        View view = View.inflate(mActivity, R.layout.dialog_send_log, null);
        CheckBox includeDeviceInfoCheckBox = view.findViewById(android.R.id.checkbox);
        CheckBox includeDmesgCheckBox = view.findViewById(R.id.checkbox_dmesg);

        includeDeviceInfoCheckBox.setChecked(PreferenceHelper.getIncludeDeviceInfoPreference(mActivity));
        includeDeviceInfoCheckBox.setOnCheckedChangeListener((buttonView, isChecked) ->
                PreferenceHelper.setIncludeDeviceInfoPreference(mActivity, isChecked));

        includeDmesgCheckBox.setChecked(PreferenceHelper.getIncludeDmesgPreference(mActivity));
        includeDmesgCheckBox.setOnCheckedChangeListener((buttonView, isChecked) ->
                PreferenceHelper.setIncludeDmesgPreference(mActivity, isChecked));

        new MaterialAlertDialogBuilder(mActivity)
                .setTitle(share ? R.string.share : R.string.pref_export)
                .setView(view)
                .setPositiveButton(R.string.ok, (dialog, which) ->
                        shareOrSaveLogs(share, onlySelected, includeDeviceInfoCheckBox.isChecked(), includeDmesgCheckBox.isChecked()))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void shareOrSaveLogs(boolean share, boolean onlySelected, boolean includeDeviceInfo, boolean includeDmesg) {
        mActivity.setLogsToBeShared(share, includeDeviceInfo || includeDmesg);
        mViewModel.prepareLogsToBeSent(includeDeviceInfo, includeDmesg, onlySelected ? getSelectedLogsAsStrings() : getCurrentLogsAsListOfStrings());
    }

    private void displayOpenLogFileDialog() {
        ThreadUtils.postOnBackgroundThread(() -> {
            List<Path> logFiles = SaveLogHelper.getLogFiles();
            CharSequence[] formattedFilenames = logFiles.isEmpty()
                    ? null
                    : SaveLogHelper.getFormattedFilenames(mActivity, logFiles);
            ThreadUtils.postOnMainThread(() -> {
                if (!isAdded() || mActivity == null || mActivity.isFinishing()) {
                    return;
                }
                if (logFiles.isEmpty() || formattedFilenames == null) {
                    UIUtils.displayShortToast(R.string.no_saved_logs);
                    return;
                }
                new SearchableItemsDialogBuilder<>(mActivity, formattedFilenames)
                        .setTitle(R.string.open)
                        .setOnItemClickListener((dialog, which, item) -> mActivity.openLogFile(logFiles.get(which)))
                        .setNegativeButton(R.string.close, null)
                        .show();
            });
        });
    }

    private void displayDeleteSavedLogsDialog() {
        ThreadUtils.postOnBackgroundThread(() -> {
            List<Path> logFiles = SaveLogHelper.getLogFiles();
            CharSequence[] filenameArray = logFiles.isEmpty()
                    ? null
                    : SaveLogHelper.getFormattedFilenames(mActivity, logFiles);
            ThreadUtils.postOnMainThread(() -> {
                if (!isAdded() || mActivity == null || mActivity.isFinishing()) {
                    return;
                }
                if (logFiles.isEmpty() || filenameArray == null) {
                    UIUtils.displayShortToast(R.string.no_saved_logs);
                    return;
                }
                new SearchableMultiChoiceDialogBuilder<>(mActivity, logFiles, filenameArray)
                        .setTitle(R.string.manage_saved_logs)
                        .setPositiveButton(R.string.delete, (dialog, which, selectedFiles) -> {
                            final int deleteCount = selectedFiles.size();
                            if (deleteCount == 0) return;
                            new MaterialAlertDialogBuilder(mActivity)
                                    .setTitle(R.string.delete_saved_log)
                                    .setCancelable(true)
                                    .setMessage(getResources().getQuantityString(R.plurals.file_deletion_confirmation,
                                            deleteCount, deleteCount))
                                    .setPositiveButton(android.R.string.ok, (dialog1, which1) ->
                                            ThreadUtils.postOnBackgroundThread(() -> {
                                                for (Path selectedFile : selectedFiles) {
                                                    SaveLogHelper.deleteLogIfExists(selectedFile.getName());
                                                }
                                                ThreadUtils.postOnMainThread(() ->
                                                        UIUtils.displayShortToast(R.string.deleted_successfully));
                                            }))
                                    .setNegativeButton(android.R.string.cancel, null)
                                    .show();
                        })
                        .setNegativeButton(R.string.cancel, null)
                        .show();
            });
        });
    }
}
