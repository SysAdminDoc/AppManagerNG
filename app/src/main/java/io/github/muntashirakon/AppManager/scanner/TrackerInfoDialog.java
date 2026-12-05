// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.scanner;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.method.LinkMovementMethod;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.rules.compontents.ComponentUtils;
import io.github.muntashirakon.AppManager.rules.compontents.TrackerCategory;
import io.github.muntashirakon.AppManager.utils.LangUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.dialog.BottomSheetAlertDialogFragment;
import io.github.muntashirakon.util.UiUtils;
import io.github.muntashirakon.widget.MaterialAlertView;

public class TrackerInfoDialog extends BottomSheetAlertDialogFragment {
    public static final String TAG = TrackerInfoDialog.class.getSimpleName();

    private static final String ARG_HAS_SECOND_DEGREE = "sec_deg";
    private static final String ARG_FILTER_LABELS = "filter_labels";
    private static final String ARG_FILTER_MESSAGES = "filter_messages";
    private static final String ARG_PACKAGE_NAME = "pkg";

    @NonNull
    public static TrackerInfoDialog getInstance(@NonNull CharSequence subtitle, @NonNull CharSequence message,
                                                boolean hasSecondDegree, @Nullable CharSequence[] filterLabels,
                                                @Nullable CharSequence[] filterMessages) {
        TrackerInfoDialog dialog = new TrackerInfoDialog();
        Bundle args = getArgs(null, subtitle, message);
        args.putBoolean(ARG_HAS_SECOND_DEGREE, hasSecondDegree);
        args.putCharSequenceArray(ARG_FILTER_LABELS, filterLabels);
        args.putCharSequenceArray(ARG_FILTER_MESSAGES, filterMessages);
        dialog.setArguments(args);
        return dialog;
    }

    /**
     * The tracker details for one component row in App Details: the tracker, its category, the database signature
     * that matched and the component's class name, with the Exodus link for the app. Nothing is fetched; the link
     * only opens when tapped.
     */
    @NonNull
    public static TrackerInfoDialog getInstanceForComponent(@NonNull Context context, @NonNull String packageName,
                                                            @NonNull String componentName) {
        TrackerInfoDialog dialog = new TrackerInfoDialog();
        Bundle args = getArgs(null, null, buildComponentMessage(context, componentName));
        args.putString(ARG_PACKAGE_NAME, packageName);
        dialog.setArguments(args);
        return dialog;
    }

    @VisibleForTesting
    @NonNull
    static CharSequence buildComponentMessage(@NonNull Context context, @NonNull String componentName) {
        String label = ComponentUtils.getTrackerLabel(componentName);
        String signature = ComponentUtils.getTrackerSignature(componentName);
        SpannableStringBuilder message = new SpannableStringBuilder(UIUtils.getPrimaryText(context,
                label != null ? label : context.getString(R.string.tracker)));
        if (label != null) {
            TrackerCategory category = TrackerCategory.categorize(label);
            if (category != TrackerCategory.OTHER) {
                message.append("\n").append(context.getString(category.getLabelRes()));
            }
        }
        if (signature != null) {
            message.append("\n").append(UIUtils.getMonospacedText(signature));
        }
        message.append("\n").append(UIUtils.getStyledKeyValue(context, R.string.class_name, componentName));
        message.append("\n\n").append(ScannerFragment.getTrackerDatabaseSummary(context));
        message.append("\n").append(UIUtils.getSmallerText(context.getString(R.string.scanner_detection_method)));
        return message;
    }

    /** Report languages the Exodus Privacy site serves. Anything else gets the English report. */
    private static final Set<String> EXODUS_LANGUAGES = new HashSet<>(Arrays.asList("cs", "de", "el", "en", "es",
            "et", "fr", "id", "it", "ja", "nl", "no", "pl", "pt", "pt-br", "ro", "ru", "sv", "tr", "uk", "zh-hans"));

    /** The Exodus Privacy report for the package, in the app's language when Exodus has it. */
    @NonNull
    static String getExodusReportUrl(@NonNull Locale appLocale, @NonNull String packageName) {
        return String.format(Locale.ROOT, "https://reports.exodus-privacy.eu.org/%s/reports/%s/latest/",
                getExodusLanguage(appLocale), packageName);
    }

    @NonNull
    static String getExodusLanguage(@NonNull Locale locale) {
        String language = locale.getLanguage().toLowerCase(Locale.ROOT);
        String country = locale.getCountry().toUpperCase(Locale.ROOT);
        String code;
        switch (language) {
            case "in":
                // Older Android versions report Indonesian with its legacy code
                code = "id";
                break;
            case "nb":
                code = "no";
                break;
            case "pt":
                code = "BR".equals(country) ? "pt-br" : "pt";
                break;
            case "zh": {
                String script = locale.getScript();
                boolean simplified = "Hans".equalsIgnoreCase(script) || (script.isEmpty()
                        && (country.isEmpty() || "CN".equals(country) || "SG".equals(country)));
                code = simplified ? "zh-hans" : "en";
                break;
            }
            default:
                code = language;
        }
        return EXODUS_LANGUAGES.contains(code) ? code : "en";
    }

    @Override
    public void onBodyInitialized(@NonNull View bodyView, @Nullable Bundle savedInstanceState) {
        super.onBodyInitialized(bodyView, savedInstanceState);
        Bundle args = requireArguments();
        // App Details passes the package; the Scanner has it in its view model
        String packageName = args.containsKey(ARG_PACKAGE_NAME) ? args.getString(ARG_PACKAGE_NAME)
                : new ViewModelProvider(requireActivity()).get(ScannerViewModel.class).getPackageName();
        boolean hasSecondDegree = requireArguments().getBoolean(ARG_HAS_SECOND_DEGREE, false);

        setTitle(R.string.tracker_details);
        if (packageName != null) {
            setEndIcon(R.drawable.ic_exodusprivacy, R.string.exodus_link, v -> {
                Uri exodus_link = Uri.parse(getExodusReportUrl(LangUtils.getFromPreference(requireContext()),
                        packageName));
                Intent intent = new Intent(Intent.ACTION_VIEW, exodus_link);
                if (intent.resolveActivity(requireContext().getPackageManager()) != null) {
                    startActivity(intent);
                }
            });
        }
        setMessageIsSelectable(true);
        setMessageMovementMethod(LinkMovementMethod.getInstance());
        if (hasSecondDegree) {
            MaterialAlertView alertView = new MaterialAlertView(bodyView.getContext());
            alertView.setAlertType(MaterialAlertView.ALERT_TYPE_INFO);
            alertView.setText(R.string.second_degree_tracker_note);
            alertView.setMovementMethod(LinkMovementMethod.getInstance());
            LinearLayoutCompat.LayoutParams layoutParams = new LinearLayoutCompat.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            layoutParams.bottomMargin = layoutParams.topMargin = UiUtils.dpToPx(bodyView.getContext(), 8);
            layoutParams.leftMargin = layoutParams.rightMargin = UiUtils.dpToPx(bodyView.getContext(), 16);
            prependView(alertView, layoutParams);
        }
        CharSequence[] filterLabels = args.getCharSequenceArray(ARG_FILTER_LABELS);
        CharSequence[] filterMessages = args.getCharSequenceArray(ARG_FILTER_MESSAGES);
        if (filterLabels != null && filterMessages != null && filterLabels.length == filterMessages.length
                && filterLabels.length > 1) {
            prependView(createFilterChips(bodyView.getContext(), filterLabels, filterMessages),
                    createFilterChipLayoutParams(bodyView.getContext()));
        }
    }

    @NonNull
    private ChipGroup createFilterChips(@NonNull Context context, @NonNull CharSequence[] labels,
                                        @NonNull CharSequence[] messages) {
        ChipGroup chipGroup = new ChipGroup(context);
        chipGroup.setSingleSelection(true);
        chipGroup.setSelectionRequired(true);
        for (int i = 0; i < labels.length; ++i) {
            Chip chip = (Chip) LayoutInflater.from(context).inflate(R.layout.item_chip, chipGroup, false);
            chip.setId(View.generateViewId());
            chip.setCheckable(true);
            chip.setText(labels[i]);
            int index = i;
            chip.setOnClickListener(v -> {
                chip.setChecked(true);
                setMessage(messages[index]);
            });
            chipGroup.addView(chip);
            if (i == 0) {
                chip.setChecked(true);
            }
        }
        return chipGroup;
    }

    @NonNull
    private LinearLayoutCompat.LayoutParams createFilterChipLayoutParams(@NonNull Context context) {
        LinearLayoutCompat.LayoutParams layoutParams = new LinearLayoutCompat.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        layoutParams.bottomMargin = UiUtils.dpToPx(context, 8);
        layoutParams.leftMargin = layoutParams.rightMargin = UiUtils.dpToPx(context, 16);
        return layoutParams;
    }
}
