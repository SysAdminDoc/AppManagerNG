// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.settings;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.util.Log;
import android.view.View;
import android.widget.BaseAdapter;
import android.widget.ListView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;
import androidx.appcompat.app.AlertDialog;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceScreen;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.BaseTransientBottomBar;
import com.google.android.material.snackbar.Snackbar;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.i18n.LanguageFileArchive;
import io.github.muntashirakon.AppManager.i18n.LanguagePackException;
import io.github.muntashirakon.AppManager.i18n.LanguagePackManager;
import io.github.muntashirakon.AppManager.i18n.LanguagePackWriter;
import io.github.muntashirakon.AppManager.utils.LangUtils;
import io.github.muntashirakon.AppManager.utils.MotionUtils;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;

/** Import, export, use and remove the language files people make to translate the app. */
public class LanguagePacksPreferences extends PreferenceFragment {
    private static final String MIME_JSON = "application/json";
    private static final String STATE_TEMPLATE_TAG = "template_tag";
    private static final String STATE_EXPORT_CODE = "export_code";
    private static final String STATE_EXPORT_DEBLOAT = "export_debloat";
    /** A template that starts empty rather than from a built-in translation. */
    private static final String TEMPLATE_SCRATCH = "";
    /** A file with only the Debloater's descriptions. */
    private static final String TEMPLATE_DEBLOAT = "debloat";

    /**
     * Removing the file in use switches the app's language, which rebuilds this screen. The undo
     * bar is shown on the new one.
     */
    @Nullable
    private static LanguagePackManager.Removal sUndoAfterRecreate;

    private LanguagePackManager mManager;
    @Nullable
    private String mTemplateTag;
    @Nullable
    private String mExportCode;
    private boolean mExportDebloat;

    private final ActivityResultLauncher<String> mImport = registerForActivityResult(
            new ImportContract(), uri -> {
                if (uri != null) {
                    importPack(uri);
                }
            });
    private final ActivityResultLauncher<String> mSaveTemplate = registerForActivityResult(
            new ActivityResultContracts.CreateDocument(MIME_JSON), uri -> {
                String tag = mTemplateTag;
                mTemplateTag = null;
                if (uri != null && tag != null) {
                    LanguagePackWriter.LocalInstructions local = localInstructions();
                    if (TEMPLATE_DEBLOAT.equals(tag)) {
                        save(() -> mManager.exportDebloatTemplate(uri, null, local));
                    } else {
                        String builtIn = TEMPLATE_SCRATCH.equals(tag) ? null : tag;
                        save(() -> mManager.exportTemplate(uri, builtIn, local));
                    }
                }
            });
    private final ActivityResultLauncher<String> mSavePack = registerForActivityResult(
            new ActivityResultContracts.CreateDocument(MIME_JSON), uri -> {
                String code = mExportCode;
                mExportCode = null;
                mExportDebloat = false;
                if (uri != null && code != null) {
                    LanguagePackWriter.LocalInstructions local = localInstructions();
                    save(() -> mManager.exportPack(code, uri, false, false, local));
                }
            });
    /** A zip with the app strings, and with the Debloater's descriptions as a file of their own when asked (#31). */
    private final ActivityResultLauncher<String> mSaveZip = registerForActivityResult(
            new ActivityResultContracts.CreateDocument(LanguageFileArchive.MIME_ZIP), uri -> {
                String code = mExportCode;
                boolean withDebloat = mExportDebloat;
                mExportCode = null;
                mExportDebloat = false;
                if (uri != null && code != null) {
                    LanguagePackWriter.LocalInstructions local = localInstructions();
                    save(() -> mManager.exportPack(code, uri, true, withDebloat, local));
                }
            });

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        MotionUtils.applySharedAxisZTransition(this);
        if (savedInstanceState != null) {
            mTemplateTag = savedInstanceState.getString(STATE_TEMPLATE_TAG);
            mExportCode = savedInstanceState.getString(STATE_EXPORT_CODE);
            mExportDebloat = savedInstanceState.getBoolean(STATE_EXPORT_DEBLOAT);
        }
    }

    @Override
    public void onCreatePreferences(@Nullable Bundle savedInstanceState, @Nullable String rootKey) {
        mManager = LanguagePackManager.getInstance(requireContext());
        setPreferenceScreen(getPreferenceManager().createPreferenceScreen(requireContext()));
        bindStatic();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        LanguagePackManager.Removal pending = sUndoAfterRecreate;
        sUndoAfterRecreate = null;
        if (pending != null) {
            view.post(() -> showUndo(pending));
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        reload();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_TEMPLATE_TAG, mTemplateTag);
        outState.putString(STATE_EXPORT_CODE, mExportCode);
        outState.putBoolean(STATE_EXPORT_DEBLOAT, mExportDebloat);
    }

    @Override
    public int getTitle() {
        return R.string.language_files;
    }

    private void bindStatic() {
        PreferenceScreen screen = getPreferenceScreen();
        screen.removeAll();
        if (!LanguagePackManager.hasResourcesLoader()) {
            Preference note = new Preference(requireContext());
            note.setSelectable(false);
            note.setIconSpaceReserved(false);
            note.setSummary(R.string.language_files_compat_note);
            screen.addPreference(note);
        }
        Preference importRow = new Preference(requireContext());
        importRow.setIconSpaceReserved(false);
        importRow.setTitle(R.string.language_files_import);
        importRow.setSummary(R.string.language_files_import_summary);
        importRow.setOnPreferenceClickListener(p -> {
            mImport.launch("*/*");
            return true;
        });
        screen.addPreference(importRow);

        Preference start = new Preference(requireContext());
        start.setIconSpaceReserved(false);
        start.setTitle(R.string.language_files_start);
        start.setSummary(R.string.language_files_start_summary);
        start.setOnPreferenceClickListener(p -> {
            chooseTemplate();
            return true;
        });
        screen.addPreference(start);

        PreferenceCategory installed = new PreferenceCategory(requireContext());
        installed.setKey("installed");
        installed.setIconSpaceReserved(false);
        installed.setTitle(R.string.language_files_yours);
        screen.addPreference(installed);
    }

    private void reload() {
        ThreadUtils.postOnBackgroundThread(() -> {
            List<LanguagePackManager.Installed> packs;
            try {
                packs = mManager.list();
            } catch (Exception e) {
                Log.w(LanguagePackManager.TAG, "Couldn't list language files", e);
                packs = new ArrayList<>();
            }
            List<LanguagePackManager.Installed> result = packs;
            ThreadUtils.postOnMainThread(() -> {
                if (isAdded()) {
                    showInstalled(result);
                }
            });
        });
    }

    private void showInstalled(@NonNull List<LanguagePackManager.Installed> packs) {
        PreferenceCategory category = findPreference("installed");
        if (category == null) {
            return;
        }
        category.removeAll();
        if (packs.isEmpty()) {
            Preference empty = new Preference(requireContext());
            empty.setSelectable(false);
            empty.setIconSpaceReserved(false);
            empty.setSummary(R.string.language_files_none);
            category.addPreference(empty);
            return;
        }
        for (LanguagePackManager.Installed pack : packs) {
            Preference row = new Preference(requireContext());
            row.setIconSpaceReserved(false);
            row.setTitle(pack.name + " (" + pack.code + ")");
            row.setSummary(describe(pack));
            row.setOnPreferenceClickListener(p -> {
                showActions(pack);
                return true;
            });
            category.addPreference(row);
        }
    }

    @NonNull
    private CharSequence describe(@NonNull LanguagePackManager.Installed pack) {
        List<String> parts = new ArrayList<>(4);
        if (pack.inUse) {
            parts.add(getString(R.string.language_files_in_use));
        }
        parts.add(getResources().getQuantityString(R.plurals.language_files_translated, pack.total, pack.translated,
                pack.total));
        if (pack.debloatTotal > 0) {
            parts.add(getResources().getQuantityString(R.plurals.language_files_debloat_translated,
                    pack.debloatTotal, pack.debloatTranslated, pack.debloatTotal));
        }
        if (pack.outdated > 0) {
            parts.add(getResources().getQuantityString(R.plurals.language_files_outdated, pack.outdated, pack.outdated));
        }
        if (pack.needsFix > 0) {
            parts.add(getResources().getQuantityString(R.plurals.language_files_need_fixing, pack.needsFix, pack.needsFix));
        }
        return android.text.TextUtils.join(" · ", parts);
    }

    private void showActions(@NonNull LanguagePackManager.Installed pack) {
        List<String> labels = new ArrayList<>(5);
        List<Runnable> actions = new ArrayList<>(5);
        if (pack.inUse) {
            labels.add(getString(R.string.language_files_stop_using));
            actions.add(() -> mManager.stop());
        } else {
            labels.add(getString(R.string.language_files_use));
            actions.add(() -> use(pack.code));
        }
        labels.add(getString(R.string.language_files_export));
        actions.add(() -> {
            mExportCode = pack.code;
            mExportDebloat = false;
            mSavePack.launch(exportName(pack, ".json"));
        });
        labels.add(getString(R.string.language_files_export_zip));
        actions.add(() -> {
            mExportCode = pack.code;
            mExportDebloat = false;
            mSaveZip.launch(exportName(pack, LanguageFileArchive.ZIP_SUFFIX));
        });
        labels.add(getString(R.string.language_files_export_debloat));
        actions.add(() -> {
            mExportCode = pack.code;
            mExportDebloat = true;
            mSaveZip.launch(exportName(pack, LanguageFileArchive.ZIP_SUFFIX));
        });
        labels.add(getString(R.string.item_remove));
        actions.add(() -> remove(pack));
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(pack.name)
                .setItems(labels.toArray(new String[0]), (dialog, which) -> actions.get(which).run())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void chooseTemplate() {
        List<String> tags = new ArrayList<>();
        List<String> names = new ArrayList<>();
        tags.add(TEMPLATE_SCRATCH);
        names.add(getString(R.string.language_files_start_scratch));
        for (Map.Entry<String, Locale> e : LangUtils.getAppLanguages(requireContext()).entrySet()) {
            String tag = e.getKey();
            Locale locale = e.getValue();
            if (locale == null || LangUtils.LANG_AUTO.equals(tag) || "en".equals(tag)) {
                continue;
            }
            tags.add(tag);
            names.add(LanguagePackManager.displayName(locale));
        }
        // Large, so it's a file of its own, imported after the language file it adds to
        tags.add(TEMPLATE_DEBLOAT);
        names.add(getString(R.string.language_files_start_debloat));
        CharSequence[] labels = names.toArray(new CharSequence[0]);
        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.language_files_start_from)
                .setItems(labels, (d, which) -> {
                    String tag = tags.get(which);
                    mTemplateTag = tag;
                    mSaveTemplate.launch(LanguagePackManager.jsonFileName(TEMPLATE_SCRATCH.equals(tag) ? "template"
                            : TEMPLATE_DEBLOAT.equals(tag) ? "debloat" : tag));
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
        showTemplateProgress(requireContext(), mManager, dialog, tags, labels);
    }

    /**
     * Adds how far each built-in translation is under its name, as "Your language files" shows it, and how many
     * strings the Debloater's file adds to a language file (#95). Counting a translation reads all of its strings,
     * so the list opens at once and each line fills in when it's counted. {@code labels} is the array the dialog's
     * list was made from.
     */
    @VisibleForTesting
    @MainThread
    static void showTemplateProgress(@NonNull Context context, @NonNull LanguagePackManager manager,
                                     @NonNull AlertDialog dialog, @NonNull List<String> tags,
                                     @NonNull CharSequence[] labels) {
        CharSequence[] names = labels.clone();
        ThreadUtils.postOnBackgroundThread(() -> {
            for (int i = 0; i < tags.size(); ++i) {
                if (!dialog.isShowing()) {
                    return;
                }
                CharSequence progress = templateProgress(context, manager, tags.get(i));
                if (progress == null) {
                    continue;
                }
                int index = i;
                CharSequence label = templateLabel(context, names[i], progress);
                ThreadUtils.postOnMainThread(() -> {
                    if (!dialog.isShowing()) {
                        return;
                    }
                    // The dialog's list reads the array it was given
                    labels[index] = label;
                    ListView list = dialog.getListView();
                    if (list != null && list.getAdapter() instanceof BaseAdapter) {
                        ((BaseAdapter) list.getAdapter()).notifyDataSetChanged();
                    }
                });
            }
        });
    }

    /** The line under a "Start from" choice, or {@code null} for starting from nothing. */
    @VisibleForTesting
    @WorkerThread
    @Nullable
    static CharSequence templateProgress(@NonNull Context context, @NonNull LanguagePackManager manager,
                                         @NonNull String tag) {
        if (TEMPLATE_SCRATCH.equals(tag)) {
            return null;
        }
        if (TEMPLATE_DEBLOAT.equals(tag)) {
            int count = manager.debloatStringCount();
            return context.getResources().getQuantityString(R.plurals.language_files_start_debloat_count, count,
                    count);
        }
        try {
            LanguagePackManager.Progress progress = manager.builtInProgress(tag);
            return context.getResources().getQuantityString(R.plurals.language_files_translated, progress.total,
                    progress.translated, progress.total);
        } catch (IOException | RuntimeException e) {
            // The choice still works, it just goes without a count
            Log.w(LanguagePackManager.TAG, "Couldn't count the strings of " + tag, e);
            return null;
        }
    }

    @NonNull
    private static CharSequence templateLabel(@NonNull Context context, @NonNull CharSequence name,
                                              @NonNull CharSequence progress) {
        return new SpannableStringBuilder(name).append('\n')
                .append(UIUtils.getSmallerText(UIUtils.getSecondaryText(context, progress)));
    }

    @NonNull
    private static String exportName(@NonNull LanguagePackManager.Installed pack, @NonNull String suffix) {
        return LanguagePackManager.exportName(pack.code, pack.translators, System.currentTimeMillis(), false, suffix);
    }

    private void importPack(@NonNull Uri uri) {
        ThreadUtils.postOnBackgroundThread(() -> {
            List<LanguagePackManager.ImportFile> files;
            try {
                files = mManager.readImport(uri);
            } catch (LanguagePackException e) {
                Log.w(LanguagePackManager.TAG, "Import rejected", e);
                failImport(reasonText(e.reason));
                return;
            } catch (Exception e) {
                Log.w(LanguagePackManager.TAG, "Import failed", e);
                failImport(R.string.language_files_error_read);
                return;
            }
            if (files.size() == 1) {
                importOne(files.get(0), false);
            } else {
                ThreadUtils.postOnMainThread(() -> {
                    if (isAdded()) {
                        chooseFromZip(files);
                    }
                });
            }
        });
    }

    /** A zip with several language files: every one is ticked, so importing all of them is one tap (#31). */
    @MainThread
    private void chooseFromZip(@NonNull List<LanguagePackManager.ImportFile> files) {
        CharSequence[] labels = new CharSequence[files.size()];
        boolean[] checked = new boolean[files.size()];
        for (int i = 0; i < labels.length; ++i) {
            LanguagePackManager.ImportFile file = files.get(i);
            String part = getString(file.debloatOnly ? R.string.language_files_zip_part_debloat
                    : R.string.language_files_zip_part_app, file.name);
            labels[i] = templateLabel(requireContext(), part, file.entryName != null ? file.entryName : file.code);
            checked[i] = true;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.language_files_zip_choose)
                .setMultiChoiceItems(labels, checked, (dialog, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton(R.string.action_import, (dialog, which) -> {
                    List<LanguagePackManager.ImportFile> chosen = new ArrayList<>(files.size());
                    for (int i = 0; i < checked.length; ++i) {
                        if (checked[i]) {
                            chosen.add(files.get(i));
                        }
                    }
                    if (chosen.size() == 1) {
                        ThreadUtils.postOnBackgroundThread(() -> importOne(chosen.get(0), true));
                    } else if (!chosen.isEmpty()) {
                        ThreadUtils.postOnBackgroundThread(() -> importSeveral(chosen));
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @WorkerThread
    private void importSeveral(@NonNull List<LanguagePackManager.ImportFile> files) {
        LanguagePackManager.BatchResult batch = mManager.importFiles(files);
        String inUse = null;
        for (LanguagePackManager.ImportResult result : batch.imported) {
            if (result.inUse) {
                inUse = result.code;
            }
        }
        ThreadUtils.postOnMainThread(() -> {
            if (!isAdded()) {
                return;
            }
            if (!batch.imported.isEmpty()) {
                // A toast, since switching to a file in use rebuilds the screen
                int count = batch.imported.size();
                UIUtils.displayLongToastPl(R.plurals.language_files_zip_imported, count, count);
            }
            for (LanguagePackManager.Failure failure : batch.failed) {
                String file = failure.file.entryName != null ? failure.file.entryName : failure.file.name;
                UIUtils.displayLongToast(getString(R.string.language_files_zip_file_failed, file,
                        getString(problemText(failure.problem))));
            }
            reload();
        });
        if (inUse != null) {
            // A file the app is showing changed, so load the new text right away
            use(inUse);
        }
    }

    /**
     * Imports one file. {@code picked} is true when the user ticked it in {@link #chooseFromZip}, so there's no
     * need to say which of the zip's files was used.
     */
    @WorkerThread
    private void importOne(@NonNull LanguagePackManager.ImportFile file, boolean picked) {
        LanguagePackManager.BatchResult batch = mManager.importFiles(Collections.singletonList(file));
        if (batch.imported.isEmpty()) {
            failImport(problemText(batch.failed.get(0).problem));
            return;
        }
        LanguagePackManager.ImportResult result = batch.imported.get(0);
        if (result.inUse) {
            // The file the app is showing changed, so load the new text right away
            ThreadUtils.postOnMainThread(() -> showArchiveChoice(result, picked));
            use(result.code);
            return;
        }
        ThreadUtils.postOnMainThread(() -> {
            if (!isAdded()) {
                return;
            }
            reload();
            showArchiveChoice(result, picked);
            String message = result.debloatEntries > 0 && result.replaced
                    ? getResources().getQuantityString(R.plurals.language_files_debloat_added,
                    result.debloatEntries, result.debloatEntries, result.name)
                    : getString(result.replaced ? R.string.language_files_updated
                    : R.string.language_files_added, result.name);
            Snackbar.make(requireView(), message, Snackbar.LENGTH_LONG)
                    .setAction(R.string.language_files_use, v -> use(result.code))
                    .show();
        });
    }

    @StringRes
    private static int problemText(@NonNull Exception problem) {
        return problem instanceof LanguagePackException ? reasonText(((LanguagePackException) problem).reason)
                : R.string.language_files_error_read;
    }

    /** A zip with more than one language file: say which one was taken. */
    private void showArchiveChoice(@NonNull LanguagePackManager.ImportResult result, boolean picked) {
        if (!picked && result.archiveEntry != null && result.archiveJsonFiles > 1) {
            UIUtils.displayLongToastPl(R.plurals.language_files_zip_picked, result.archiveJsonFiles,
                    result.archiveEntry, result.archiveJsonFiles);
        }
    }

    private void failImport(@StringRes int reason) {
        ThreadUtils.postOnMainThread(() -> {
            if (isAdded()) {
                UIUtils.displayLongToast(getString(R.string.language_files_import_failed, getString(reason)));
            }
        });
    }

    @StringRes
    private static int reasonText(@NonNull LanguagePackException.Reason reason) {
        switch (reason) {
            case TOO_LARGE:
                return R.string.language_files_error_too_large;
            case NEWER_SCHEMA:
                return R.string.language_files_error_newer;
            case BAD_CODE:
                return R.string.language_files_error_bad_code;
            case BAD_NAME:
                return R.string.language_files_error_bad_name;
            case ENGLISH:
                return R.string.language_files_error_english;
            case NOTHING_USABLE:
                return R.string.language_files_error_nothing_usable;
            case NO_FILE_IN_ZIP:
                return R.string.language_files_error_no_file_in_zip;
            case NOT_A_PACK:
            default:
                return R.string.language_files_error_not_a_pack;
        }
    }

    /** Compiles the file off the main thread, then switches the app to it. */
    private void use(@NonNull String code) {
        ThreadUtils.postOnBackgroundThread(() -> {
            File table;
            try {
                table = mManager.prepare(code);
            } catch (Exception e) {
                Log.w(LanguagePackManager.TAG, "Couldn't prepare " + code, e);
                ThreadUtils.postOnMainThread(() -> UIUtils.displayLongToast(R.string.language_files_use_failed));
                return;
            }
            ThreadUtils.postOnMainThread(() -> {
                try {
                    mManager.use(code, table);
                } catch (Exception e) {
                    Log.w(LanguagePackManager.TAG, "Couldn't use " + code, e);
                    UIUtils.displayLongToast(R.string.language_files_use_failed);
                }
            });
        });
    }

    private void remove(@NonNull LanguagePackManager.Installed pack) {
        LanguagePackManager.Removal removal;
        try {
            removal = mManager.remove(pack.code, pack.name);
        } catch (Exception e) {
            Log.w(LanguagePackManager.TAG, "Couldn't remove " + pack.code, e);
            UIUtils.displayShortToast(R.string.failed);
            return;
        }
        if (removal.wasInUse) {
            // The language just changed and this screen is about to be rebuilt
            sUndoAfterRecreate = removal;
            return;
        }
        reload();
        showUndo(removal);
    }

    private void showUndo(@NonNull LanguagePackManager.Removal removal) {
        if (!isAdded()) {
            ThreadUtils.postOnBackgroundThread(() -> mManager.finishRemove(removal));
            return;
        }
        Snackbar.make(requireView(), getString(R.string.language_files_removed, removal.name), Snackbar.LENGTH_LONG)
                .setAction(R.string.undo, v -> undoRemove(removal))
                .addCallback(new BaseTransientBottomBar.BaseCallback<Snackbar>() {
                    @Override
                    public void onDismissed(Snackbar bar, int event) {
                        if (event != DISMISS_EVENT_ACTION) {
                            ThreadUtils.postOnBackgroundThread(() -> mManager.finishRemove(removal));
                        }
                    }
                })
                .show();
    }

    private void undoRemove(@NonNull LanguagePackManager.Removal removal) {
        ThreadUtils.postOnBackgroundThread(() -> {
            try {
                mManager.undoRemove(removal);
            } catch (Exception e) {
                Log.w(LanguagePackManager.TAG, "Couldn't restore " + removal.code, e);
                ThreadUtils.postOnMainThread(() -> UIUtils.displayShortToast(R.string.failed));
                return;
            }
            if (removal.wasInUse) {
                use(removal.code);
            } else {
                ThreadUtils.postOnMainThread(() -> {
                    if (isAdded()) {
                        reload();
                    }
                });
            }
        });
    }

    /**
     * Picks a language file or a zip with one in it. Chat apps often hand files over as
     * text/plain or octet-stream, so everything stays pickable and the reader decides.
     */
    public static class ImportContract extends ActivityResultContracts.GetContent {
        @NonNull
        @Override
        public Intent createIntent(@NonNull Context context, @NonNull String input) {
            return super.createIntent(context, input).putExtra(Intent.EXTRA_MIME_TYPES, new String[]{MIME_JSON,
                    LanguageFileArchive.MIME_ZIP, "application/x-zip-compressed", "text/plain",
                    "application/octet-stream"});
        }
    }

    /**
     * The file instructions in the language this screen shows, read here because the activity's resources are
     * the ones a language file in use translates. The manager drops them when they're the English text.
     */
    @NonNull
    private LanguagePackWriter.LocalInstructions localInstructions() {
        return new LanguagePackWriter.LocalInstructions(getString(R.string.language_files_instructions),
                getString(R.string.language_files_instructions_debloat));
    }

    private interface Save {
        void run() throws Exception;
    }

    private void save(@NonNull Save save) {
        ThreadUtils.postOnBackgroundThread(() -> {
            boolean ok;
            try {
                save.run();
                ok = true;
            } catch (Exception e) {
                Log.w(LanguagePackManager.TAG, "Export failed", e);
                ok = false;
            }
            boolean saved = ok;
            ThreadUtils.postOnMainThread(() -> UIUtils.displayShortToast(saved
                    ? R.string.saved_successfully : R.string.language_files_save_failed));
        });
    }
}
