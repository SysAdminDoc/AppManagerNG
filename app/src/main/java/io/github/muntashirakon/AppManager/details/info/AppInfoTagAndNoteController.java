// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static io.github.muntashirakon.AppManager.utils.UIUtils.displayShortToast;

import android.content.Context;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.EditorInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.util.Consumer;
import androidx.fragment.app.FragmentActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.details.AppDetailsViewModel;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.tags.AppNoteStore;
import io.github.muntashirakon.AppManager.tags.AppTagStore;
import io.github.muntashirakon.dialog.DialogTitleBuilder;
import io.github.muntashirakon.dialog.SearchableMultiChoiceDialogBuilder;
import io.github.muntashirakon.dialog.TextInputDialogBuilder;

/**
 * Tag picker, per-app notes, and action-rail customization dialogs extracted from {@link AppInfoFragment}.
 */
final class AppInfoTagAndNoteController {
    private AppInfoTagAndNoteController() {
    }

    static void showEditTagsDialog(@NonNull FragmentActivity activity,
                                   @NonNull String packageName,
                                   @Nullable AppDetailsViewModel mainModel) {
        AppTagStore store = new AppTagStore(activity);
        Set<String> current = store.getTags(packageName);
        LinkedHashSet<String> all = new LinkedHashSet<>(store.getAllKnownTags());
        all.addAll(current);
        if (all.isEmpty()) {
            promptNewTag(activity, packageName, store, mainModel);
            return;
        }
        ArrayList<String> items = new ArrayList<>(all);
        List<CharSequence> itemNames = new ArrayList<>(items);
        new SearchableMultiChoiceDialogBuilder<String>(activity, items, itemNames)
                .setTitle(R.string.edit_tags)
                .addSelections(new ArrayList<>(current))
                .setPositiveButton(R.string.save, (dialog, which, selectedItems) -> {
                    Set<String> selected = new HashSet<>(selectedItems);
                    for (String tag : items) {
                        boolean want = selected.contains(tag);
                        boolean had = current.contains(tag);
                        if (want && !had) {
                            store.addTag(packageName, tag);
                        } else if (!want && had) {
                            store.removeTag(packageName, tag);
                        }
                    }
                    if (mainModel != null) {
                        mainModel.getTagsAlteredLiveData().setValue(true);
                    }
                })
                .setNeutralButton(R.string.new_tag, (dialog, which, selectedItems) ->
                        promptNewTag(activity, packageName, store, mainModel))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @NonNull
    static AlertDialog newActionRailDialog(@NonNull Context context, @NonNull Runnable onChanged) {
        String[] actionIds = AppInfoActionOrderResolver.getCustomizableActionIds();
        CharSequence[] actionLabels = new CharSequence[actionIds.length];
        boolean[] prioritized = new boolean[actionIds.length];
        Set<String> prioritySet = new HashSet<>(Prefs.AppDetailsPage.getActionRailPriorityIds());
        for (int i = 0; i < actionIds.length; ++i) {
            actionLabels[i] = context.getString(AppInfoActionOrderResolver.getLabelRes(actionIds[i]));
            prioritized[i] = prioritySet.contains(actionIds[i]);
        }
        View title = new DialogTitleBuilder(context)
                .setTitle(R.string.app_info_action_rail_customize)
                .setSubtitle(R.string.app_info_action_rail_customize_message)
                .build();
        return new MaterialAlertDialogBuilder(context)
                .setCustomTitle(title)
                .setMultiChoiceItems(actionLabels, prioritized,
                        (dialog, which, isChecked) -> prioritized[which] = isChecked)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    ArrayList<String> selectedPriority = new ArrayList<>();
                    for (int i = 0; i < actionIds.length; ++i) {
                        if (prioritized[i]) {
                            selectedPriority.add(actionIds[i]);
                        }
                    }
                    Prefs.AppDetailsPage.setActionRailPriorityIds(selectedPriority);
                    onChanged.run();
                    displayShortToast(R.string.done);
                })
                .setNeutralButton(R.string.reset_to_default, (dialog, which) -> {
                    Prefs.AppDetailsPage.setActionRailPriorityIds(Collections.emptyList());
                    onChanged.run();
                    displayShortToast(R.string.done);
                })
                .setNegativeButton(R.string.cancel, null)
                .create();
    }

    static void showEditNoteDialog(@NonNull FragmentActivity activity,
                                   @NonNull String packageName,
                                   @NonNull AppNoteStore store,
                                   @Nullable String currentNote,
                                   @Nullable AppDetailsViewModel mainModel,
                                   @NonNull Runnable onUpdated) {
        new TextInputDialogBuilder(activity, R.string.app_note_input_hint)
                .setTitle(R.string.app_note_title)
                .setInputText(currentNote != null ? currentNote : "")
                .setInputInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
                .setHelperText(R.string.app_note_helper)
                .setPositiveButton(R.string.save, (dialog, which, inputText, isChecked) -> {
                    store.setNote(packageName, inputText);
                    onUpdated.run();
                    if (mainModel != null) {
                        mainModel.getTagsAlteredLiveData().setValue(true);
                    }
                })
                .setNeutralButton(R.string.clear, (dialog, which, inputText, isChecked) -> {
                    store.clear(packageName);
                    onUpdated.run();
                    if (mainModel != null) {
                        mainModel.getTagsAlteredLiveData().setValue(true);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static void promptNewTag(@NonNull FragmentActivity activity,
                                     @NonNull String packageName,
                                     @NonNull AppTagStore store,
                                     @Nullable AppDetailsViewModel mainModel) {
        newTagDialog(activity, tag -> {
            store.addTag(packageName, tag);
            if (mainModel != null) {
                mainModel.getTagsAlteredLiveData().setValue(true);
            }
            showEditTagsDialog(activity, packageName, mainModel);
        }).show();
    }

    @NonNull
    static TextInputDialogBuilder newTagDialog(@NonNull Context context, @NonNull Consumer<String> onTag) {
        return new TextInputDialogBuilder(context, R.string.tag_name)
                .setTitle(R.string.new_tag)
                .setInputInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
                .setInputImeOptions(EditorInfo.IME_ACTION_DONE)
                .setValidatedPositiveButton(R.string.add, (dialog, which, inputText, isChecked) -> {
                    String tag = inputText != null ? inputText.toString().trim() : "";
                    if (!AppTagStore.isValidTag(tag)) {
                        return context.getText(R.string.invalid_tag);
                    }
                    onTag.accept(tag);
                    return null;
                })
                .setNegativeButton(R.string.cancel, null);
    }
}
