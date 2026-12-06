// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.settings;

import android.content.Context;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.StyleSpan;
import android.text.style.URLSpan;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;
import androidx.core.os.ConfigurationCompat;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.muntashirakon.AppManager.R;

/**
 * Settings > About > Credits (#31): the people who helped, supporters first, then translators,
 * code, and bug reports and ideas, followed by the original App Manager and the projects the app
 * builds on. The people come from {@code assets/credits.json}, so adding someone is a small edit.
 */
public final class Credits {
    public static final String ASSET = "credits.json";

    public static final String ROLE_SUPPORTER = "supporter";
    public static final String ROLE_TRANSLATION = "translation";
    public static final String ROLE_CODE = "code";
    public static final String ROLE_IDEAS = "ideas";

    /** Sections in the order they're shown. */
    @VisibleForTesting
    static final String[] ROLES = {ROLE_SUPPORTER, ROLE_TRANSLATION, ROLE_CODE, ROLE_IDEAS};

    /** Stands in for a name while the line around it is formatted; a private use character. */
    private static final String NAME_SLOT = String.valueOf((char) 0xE000);

    public static final class Person {
        @NonNull
        public final String name;
        @Nullable
        public final String link;
        /**
         * Each role with what was done in it: language tags for a translation, issue or pull
         * request numbers for the rest. The list can be empty.
         */
        @NonNull
        public final Map<String, List<String>> roles;

        Person(@NonNull String name, @Nullable String link, @NonNull Map<String, List<String>> roles) {
            this.name = name;
            this.link = link;
            this.roles = roles;
        }
    }

    private Credits() {
    }

    @WorkerThread
    @NonNull
    public static List<Person> load(@NonNull Context context) throws IOException, JSONException {
        try (InputStream is = context.getAssets().open(ASSET)) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = is.read(buffer)) != -1) {
                bytes.write(buffer, 0, read);
            }
            return parse(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
        }
    }

    @VisibleForTesting
    @NonNull
    static List<Person> parse(@NonNull String json) throws JSONException {
        JSONArray people = new JSONObject(json).getJSONArray("people");
        List<Person> list = new ArrayList<>(people.length());
        for (int i = 0; i < people.length(); ++i) {
            JSONObject person = people.getJSONObject(i);
            String name = person.getString("name").trim();
            if (name.isEmpty()) {
                throw new JSONException("Person " + i + " has no name");
            }
            String link = person.optString("link").trim();
            if (!link.isEmpty() && !link.startsWith("https://")) {
                throw new JSONException(name + ": a link must start with https://");
            }
            JSONObject roles = person.getJSONObject("roles");
            Map<String, List<String>> roleMap = new LinkedHashMap<>();
            for (Iterator<String> it = roles.keys(); it.hasNext(); ) {
                String role = it.next();
                if (titleOf(role) == 0) {
                    throw new JSONException(name + ": unknown role " + role);
                }
                JSONArray what = roles.getJSONArray(role);
                List<String> items = new ArrayList<>(what.length());
                for (int j = 0; j < what.length(); ++j) {
                    items.add(what.getString(j).trim());
                }
                roleMap.put(role, Collections.unmodifiableList(items));
            }
            if (roleMap.isEmpty()) {
                throw new JSONException(name + ": no role");
            }
            list.add(new Person(name, link.isEmpty() ? null : link, Collections.unmodifiableMap(roleMap)));
        }
        return list;
    }

    /** The whole credits text, with each name linked to its profile. */
    @NonNull
    public static CharSequence build(@NonNull Context context, @NonNull List<Person> people) {
        Locale locale = ConfigurationCompat.getLocales(context.getResources().getConfiguration()).get(0);
        SpannableStringBuilder text = new SpannableStringBuilder();
        for (String role : ROLES) {
            boolean titled = false;
            for (Person person : people) {
                List<String> what = person.roles.get(role);
                if (what == null) {
                    continue;
                }
                if (!titled) {
                    title(text, context.getString(titleOf(role)));
                    titled = true;
                }
                text.append("\n- ");
                int start = text.length();
                text.append(person.name);
                if (person.link != null) {
                    text.setSpan(new URLSpan(person.link), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (!what.isEmpty()) {
                    List<String> shown = new ArrayList<>(what.size());
                    for (String item : what) {
                        shown.add(ROLE_TRANSLATION.equals(role) ? languageName(item, locale) : item);
                    }
                    // The name keeps its link, so only the text around it is formatted
                    String withDetail = context.getString(R.string.credits_person_detail, NAME_SLOT,
                            TextUtils.join(", ", shown));
                    int at = withDetail.indexOf(NAME_SLOT);
                    if (at < 0) {
                        text.append(' ').append(withDetail);
                    } else {
                        text.insert(start, withDetail.substring(0, at));
                        text.append(withDetail.substring(at + NAME_SLOT.length()));
                    }
                }
            }
        }
        title(text, context.getString(R.string.credits_upstream_title));
        text.append('\n').append(context.getText(R.string.credits_upstream));
        title(text, context.getString(R.string.credits_projects_title));
        text.append('\n').append(context.getText(R.string.credits_message));
        return text;
    }

    @StringRes
    private static int titleOf(@NonNull String role) {
        switch (role) {
            case ROLE_SUPPORTER:
                return R.string.credits_supporters;
            case ROLE_TRANSLATION:
                return R.string.credits_translations;
            case ROLE_CODE:
                return R.string.credits_code;
            case ROLE_IDEAS:
                return R.string.credits_reports_and_ideas;
            default:
                return 0;
        }
    }

    private static void title(@NonNull SpannableStringBuilder text, @NonNull String title) {
        if (text.length() > 0) {
            text.append("\n\n");
        }
        int start = text.length();
        text.append(title);
        text.setSpan(new StyleSpan(Typeface.BOLD), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    @NonNull
    private static String languageName(@NonNull String tag, @NonNull Locale in) {
        String name = Locale.forLanguageTag(tag).getDisplayName(in);
        return name.isEmpty() ? tag : name;
    }
}
