// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class AppLocaleOptions {
    static final String SYSTEM_DEFAULT_LANGUAGE_TAG = "";

    private AppLocaleOptions() {
    }

    @NonNull
    static List<Option> buildOptions(@NonNull Locale[] availableLocales,
                                     @NonNull Locale displayLocale,
                                     @NonNull String systemDefaultLabel) {
        Map<String, Option> optionsByTag = new LinkedHashMap<>();
        for (Locale locale : availableLocales) {
            if (locale == null || locale.getLanguage().isEmpty()) {
                continue;
            }
            String languageTag = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? locale.stripExtensions() : locale).toLanguageTag();
            if (languageTag.isEmpty() || "und".equals(languageTag) || optionsByTag.containsKey(languageTag)) {
                continue;
            }
            String displayName = locale.getDisplayName(displayLocale);
            if (displayName == null || displayName.trim().isEmpty()) {
                displayName = languageTag;
            }
            optionsByTag.put(languageTag, new Option(languageTag, displayName + " (" + languageTag + ")"));
        }
        List<Option> options = new ArrayList<>(optionsByTag.values());
        Collator collator = Collator.getInstance(displayLocale);
        options.sort((option1, option2) -> collator.compare(option1.label, option2.label));
        options.add(0, new Option(SYSTEM_DEFAULT_LANGUAGE_TAG, systemDefaultLabel));
        return options;
    }

    @NonNull
    static CharSequence describeLanguageTags(@Nullable String languageTags,
                                             @NonNull String systemDefaultLabel,
                                             @NonNull Locale displayLocale) {
        if (languageTags == null || languageTags.trim().isEmpty()) {
            return systemDefaultLabel;
        }
        String[] tags = languageTags.split(",");
        List<String> labels = new ArrayList<>(tags.length);
        for (String rawTag : tags) {
            String tag = rawTag.trim();
            if (tag.isEmpty()) {
                continue;
            }
            Locale locale = Locale.forLanguageTag(tag);
            String displayName = locale.getDisplayName(displayLocale);
            labels.add((displayName == null || displayName.trim().isEmpty() ? tag : displayName)
                    + " (" + locale.toLanguageTag() + ")");
        }
        return labels.isEmpty() ? systemDefaultLabel : String.join(", ", labels);
    }

    /** The tags of a comma-separated list such as {@code LocaleList.toLanguageTags()}, in order, without repeats. */
    @NonNull
    static List<String> splitTags(@Nullable String languageTags) {
        List<String> tags = new ArrayList<>();
        if (languageTags == null) {
            return tags;
        }
        for (String rawTag : languageTags.split(",")) {
            String tag = rawTag.trim();
            if (!tag.isEmpty() && !tags.contains(tag)) {
                tags.add(tag);
            }
        }
        return tags;
    }

    /**
     * Several languages in order of preference (#31). {@code pickOrder} holds the languages the
     * app had, then each one checked in the picker in the order it was checked. The picked ones
     * keep that order, and any other picked language follows.
     */
    @NonNull
    static List<String> inPickedOrder(@NonNull List<String> pickOrder, @NonNull Collection<String> picked) {
        List<String> ordered = new ArrayList<>(picked.size());
        for (String tag : pickOrder) {
            if (picked.contains(tag) && !ordered.contains(tag)) {
                ordered.add(tag);
            }
        }
        for (String tag : picked) {
            if (!ordered.contains(tag)) {
                ordered.add(tag);
            }
        }
        return ordered;
    }

    static final class Option {
        @NonNull
        final String languageTag;
        @NonNull
        final CharSequence label;

        Option(@NonNull String languageTag, @NonNull CharSequence label) {
            this.languageTag = languageTag;
            this.label = label;
        }
    }
}
