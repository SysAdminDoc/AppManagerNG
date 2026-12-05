// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.utils;

import androidx.annotation.NonNull;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Search that reads Cyrillic and Latin names across the two alphabets (#31), for when it's turned on in settings.
 * A name and a query each have a few forms: as written, spelled out in Latin letters by sound (телеграм gives
 * telegram, Госуслуги gives gosuslugi), and with Cyrillic letters that look like Latin ones read as those (a
 * Cyrillic р typed for a Latin p). A query matches when any of its forms is in any of the name's forms.
 */
public final class CrossScriptSearch {
    /** Lower-case Cyrillic letters and how each is spelled in Latin letters, by sound. */
    private static final String CYRILLIC = "абвгдеёжзийклмнопрстуфхцчшщъыьэюяіїєґў";
    private static final String[] LATIN = {"a", "b", "v", "g", "d", "e", "e", "zh", "z", "i", "y", "k", "l", "m",
            "n", "o", "p", "r", "s", "t", "u", "f", "h", "ts", "ch", "sh", "shch", "", "y", "", "e", "yu", "ya",
            "i", "yi", "ye", "g", "u"};
    /** Lower-case Cyrillic letters drawn like a Latin one, and that letter. */
    private static final String LOOKS_CYRILLIC = "аеорсухіјѕ";
    private static final String LOOKS_LATIN = "aeopcyxijs";

    private CrossScriptSearch() {
    }

    /** Every form of {@code text} a match is looked for in, lower-cased, the text as written first. */
    @NonNull
    public static String[] forms(@NonNull String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        Set<String> forms = new LinkedHashSet<>(4);
        forms.add(lower);
        String spelled = spellInLatin(lower);
        forms.add(spelled);
        // Яндекс is spelled yandeks, the app is Yandex
        forms.add(spelled.replace("ks", "x"));
        forms.add(lookAlikesAsLatin(lower));
        return forms.toArray(new String[0]);
    }

    /** Whether one of {@code queryForms} (from {@link #forms}) is in {@code text} read any of its ways. */
    public static boolean matches(@NonNull String[] queryForms, @NonNull String text) {
        String[] textForms = forms(text);
        for (String query : queryForms) {
            if (query.isEmpty()) {
                continue;
            }
            for (String form : textForms) {
                if (form.contains(query)) {
                    return true;
                }
            }
        }
        return false;
    }

    @NonNull
    static String spellInLatin(@NonNull String lower) {
        StringBuilder sb = null;
        for (int i = 0; i < lower.length(); ++i) {
            char c = lower.charAt(i);
            int index = CYRILLIC.indexOf(c);
            if (index < 0) {
                if (sb != null) {
                    sb.append(c);
                }
                continue;
            }
            if (sb == null) {
                sb = new StringBuilder(lower.length() + 8).append(lower, 0, i);
            }
            sb.append(LATIN[index]);
        }
        return sb != null ? sb.toString() : lower;
    }

    @NonNull
    static String lookAlikesAsLatin(@NonNull String lower) {
        char[] chars = null;
        for (int i = 0; i < lower.length(); ++i) {
            int index = LOOKS_CYRILLIC.indexOf(lower.charAt(i));
            if (index >= 0) {
                if (chars == null) {
                    chars = lower.toCharArray();
                }
                chars[i] = LOOKS_LATIN.charAt(index);
            }
        }
        return chars != null ? new String(chars) : lower;
    }
}
