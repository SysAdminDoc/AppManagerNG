// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.settings;

import android.content.ComponentCallbacks;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.util.Log;

import androidx.annotation.AnyThread;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.XmlRes;
import androidx.annotation.WorkerThread;
import androidx.core.os.ConfigurationCompat;
import androidx.core.os.LocaleListCompat;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.muntashirakon.AppManager.R;

/**
 * In-memory index of every searchable {@code app:title} / {@code app:summary}
 * declared in {@code res/xml/preferences_*.xml}, built by walking the static
 * XML at runtime (no PreferenceManager inflation, no fragment instantiation).
 *
 * <p>The index is consumed by {@link SettingsActivity}'s toolbar SearchView.
 * On result tap, the activity is restarted with a deep link
 * {@code am://settings/<parentKey>/<targetKey>} so the user lands on the
 * matching preference row through the existing key-stack navigation.</p>
 *
 * <p>Sub-screens that load XML via {@link io.github.muntashirakon.AppManager.settings.PreferenceFragment#setPreferencesFromResource}
 * are enumerated here by their parent-preference key in {@code preferences_main.xml}.
 * Dynamic / runtime-built preferences (e.g. {@link ComponentRulesPreferences},
 * {@link ModeOfOpsPreference}) are not indexed because their rows do not exist
 * until the fragment is created.</p>
 */
public final class SettingsSearchIndex {
    private static final String TAG = SettingsSearchIndex.class.getSimpleName();

    /** A row that can appear in a search-result list. */
    public static final class Entry {
        @NonNull public final CharSequence title;
        @Nullable public final CharSequence summary;
        /** The {@code app:key} of the matching preference (used for scrollToPreference). */
        @Nullable public final String targetKey;
        /** The immediate parent preference key that owns this row, or {@code ""} for root rows. */
        @NonNull public final String parentKey;
        /** Complete ordered key path from Settings root to this preference row. */
        @NonNull public final List<String> routeKeys;
        /** Human-readable parent breadcrumb (e.g. "About › Glossary & how-to"). */
        @NonNull public final CharSequence parentLabel;

        @VisibleForTesting
        public Entry(@NonNull CharSequence title, @Nullable CharSequence summary,
                     @Nullable String targetKey, @NonNull String parentKey,
                     @NonNull CharSequence parentLabel) {
            this(title, summary, targetKey, parentKey,
                    buildRoute(parentKey.isEmpty() ? Collections.emptyList() : Collections.singletonList(parentKey),
                            targetKey),
                    parentLabel);
        }

        public Entry(@NonNull CharSequence title, @Nullable CharSequence summary,
                     @Nullable String targetKey, @NonNull List<String> routeKeys,
                     @NonNull CharSequence parentLabel) {
            this(title, summary, targetKey, deriveParentKey(routeKeys, targetKey), routeKeys, parentLabel);
        }

        private Entry(@NonNull CharSequence title, @Nullable CharSequence summary,
                      @Nullable String targetKey, @NonNull String parentKey,
                      @NonNull List<String> routeKeys, @NonNull CharSequence parentLabel) {
            this.title = title;
            this.summary = summary;
            this.targetKey = targetKey;
            this.parentKey = parentKey;
            this.routeKeys = Collections.unmodifiableList(new ArrayList<>(routeKeys));
            this.parentLabel = parentLabel;
        }

        @NonNull
        private static String deriveParentKey(@NonNull List<String> routeKeys, @Nullable String targetKey) {
            if (routeKeys.isEmpty()) {
                return "";
            }
            if (targetKey == null) {
                return routeKeys.get(routeKeys.size() - 1);
            }
            return routeKeys.size() >= 2 ? routeKeys.get(routeKeys.size() - 2) : "";
        }
    }

    private static final class Source {
        @NonNull final List<String> parentPath;
        @XmlRes final int xmlRes;
        @NonNull final int[] parentLabelRes;

        Source(@NonNull String[] parentPath, @XmlRes int xmlRes, @StringRes int... parentLabelRes) {
            this.parentPath = Collections.unmodifiableList(Arrays.asList(parentPath));
            this.xmlRes = xmlRes;
            this.parentLabelRes = parentLabelRes;
        }
    }

    private static final String BREADCRUMB_SEPARATOR = " \u203A ";

    // Mirrors preferences_main.xml and every static preferences_*.xml screen reachable from it.
    // ComponentRulesPreferences, ModeOfOpsPreference, ChangeLanguageFragment, AboutDeviceFragment,
    // LanguagePacksPreferences, BackupTagPoliciesPreferences, and ModeDoctorPreferences build their
    // rows dynamically, so their parent entries are indexed from their parent XML instead.
    private static final Source[] SOURCES = new Source[] {
            new Source(new String[] {}, R.xml.preferences_main, R.string.settings),
            new Source(new String[] {"appearance_prefs"}, R.xml.preferences_appearance, R.string.pref_cat_appearance),
            new Source(new String[] {"privacy_prefs"}, R.xml.preferences_privacy, R.string.pref_privacy),
            new Source(new String[] {"privilege_health"}, R.xml.preferences_privilege_health, R.string.privilege_health_title),
            new Source(new String[] {"apk_signing_prefs"}, R.xml.preferences_signature, R.string.apk_signing),
            new Source(new String[] {"installer"}, R.xml.preferences_installer, R.string.installer),
            new Source(new String[] {"backup_restore_prefs"}, R.xml.preferences_backup_restore, R.string.backup_restore),
            new Source(new String[] {"vt"}, R.xml.preferences_virus_total, R.string.virus_total),
            new Source(new String[] {"log_viewer_prefs"}, R.xml.preferences_log_viewer, R.string.log_viewer),
            new Source(new String[] {"files_prefs"}, R.xml.preferences_file_manager, R.string.files),
            new Source(new String[] {"rules_prefs"}, R.xml.preferences_rules, R.string.rules),
            new Source(new String[] {"rules_prefs", "import_export_rules"},
                    R.xml.preferences_rules_import_export,
                    R.string.rules, R.string.pref_import_export_blocking_rules),
            new Source(new String[] {"advanced_prefs"}, R.xml.preferences_advanced, R.string.pref_cat_advanced),
            new Source(new String[] {"about"}, R.xml.preferences_about, R.string.about),
            new Source(new String[] {"about", "glossary"},
                    R.xml.preferences_glossary,
                    R.string.about, R.string.pref_glossary_title),
            new Source(new String[] {"troubleshooting_prefs"}, R.xml.preferences_troubleshooting, R.string.troubleshooting),
    };

    private static final String ANDROID_NS = "http://schemas.android.com/apk/res/android";
    private static final String APP_NS = "http://schemas.android.com/apk/res-auto";

    @Nullable
    private static volatile SettingsSearchIndex sInstance;
    /**
     * Moves on with every configuration change and every {@link #invalidate()}. On a configuration
     * change Android first puts the app's resources back in the system language and only then does
     * the app reapply its own, so text read across one can be in two languages under unchanged tags.
     */
    private static final AtomicInteger sGeneration = new AtomicInteger();
    @Nullable
    private static WeakReference<Context> sWatchedContextRef;
    private static final ComponentCallbacks CONFIGURATION_WATCHER = new ComponentCallbacks() {
        @Override
        public void onConfigurationChanged(@NonNull Configuration newConfig) {
            sGeneration.incrementAndGet();
        }

        @Override
        public void onLowMemory() {
        }
    };

    @NonNull
    private final List<Entry> mEntries;
    /** The app's locales when the text was read, as language tags */
    @NonNull
    private final String mLocaleTags;
    /** Lowercases both the text and the query, so they follow the same language's rules */
    @NonNull
    private final Locale mLocale;
    private final int mGeneration;

    private SettingsSearchIndex(@NonNull List<Entry> entries, @NonNull LocaleListCompat locales, int generation) {
        mEntries = Collections.unmodifiableList(entries);
        mLocaleTags = locales.toLanguageTags();
        Locale first = locales.get(0);
        mLocale = first != null ? first : Locale.getDefault();
        mGeneration = generation;
    }

    private boolean isCurrent(@NonNull LocaleListCompat locales, int generation) {
        return mGeneration == generation && mLocaleTags.equals(locales.toLanguageTags());
    }

    /**
     * Lazily build (or return) the singleton index for {@code context}. The
     * harvest walks ~15 small XML files and resolves their string references,
     * which is cheap enough to run on a background thread on first use.
     *
     * <p>The index is rebuilt when the app's language has changed since it was read, so a
     * language picked in this process is searched in that language.</p>
     */
    @AnyThread
    @NonNull
    public static SettingsSearchIndex get(@NonNull Context context) {
        Context appContext = context.getApplicationContext();
        watchConfiguration(appContext);
        // Both read before the text, so a change made while it's being read leaves an index that
        // looks stale and is read again next time
        int generation = sGeneration.get();
        LocaleListCompat locales = ConfigurationCompat.getLocales(appContext.getResources().getConfiguration());
        SettingsSearchIndex local = sInstance;
        if (local != null && local.isCurrent(locales, generation)) {
            return local;
        }
        synchronized (SettingsSearchIndex.class) {
            local = sInstance;
            if (local == null || !local.isCurrent(locales, generation)) {
                local = new SettingsSearchIndex(buildEntries(appContext), locales, generation);
                sInstance = local;
            }
            return local;
        }
    }

    private static synchronized void watchConfiguration(@NonNull Context appContext) {
        Context watched = sWatchedContextRef != null ? sWatchedContextRef.get() : null;
        if (watched != appContext) {
            appContext.registerComponentCallbacks(CONFIGURATION_WATCHER);
            sWatchedContextRef = new WeakReference<>(appContext);
        }
    }

    /**
     * Clear the cache. A change of language is noticed on its own; call this when the app's text
     * changes without one, such as a language file being used or stopped.
     */
    public static void invalidate() {
        sGeneration.incrementAndGet();
        synchronized (SettingsSearchIndex.class) {
            sInstance = null;
        }
    }

    @NonNull
    public List<Entry> all() {
        return mEntries;
    }

    /**
     * Case-insensitive substring match against title, summary, or parent
     * label. Empty or whitespace queries return an empty list. Caller is
     * responsible for deciding the result-limit; this method returns all
     * matches.
     *
     * <p>Parent-label matching is what lets a user type a section name
     * ("About", "Backup", "Privileges") and surface every row inside that
     * section, instead of returning empty just because no individual
     * preference title repeated the section name.
     */
    @AnyThread
    @NonNull
    public List<Entry> search(@Nullable CharSequence query) {
        if (query == null) return Collections.emptyList();
        String needle = query.toString().trim().toLowerCase(mLocale);
        if (needle.isEmpty()) return Collections.emptyList();
        List<Entry> matches = new ArrayList<>();
        for (Entry entry : mEntries) {
            if (matches(entry.title, needle)
                    || matches(entry.summary, needle)
                    || matches(entry.parentLabel, needle)) {
                matches.add(entry);
            }
        }
        return matches;
    }

    private boolean matches(@Nullable CharSequence haystack, @NonNull String needle) {
        if (haystack == null) return false;
        return haystack.toString().toLowerCase(mLocale).contains(needle);
    }

    /** Validates that a single preference route key segment is non-empty and safe for URI paths. */
    public static boolean isValidSegment(@Nullable String segment) {
        if (segment == null) return false;
        int len = segment.length();
        if (len == 0 || !segment.trim().equals(segment)) {
            return false;
        }
        for (int i = 0; i < len; ++i) {
            char c = segment.charAt(i);
            if (c == '/' || Character.isISOControl(c)) {
                return false;
            }
        }
        return true;
    }

    /** Validates that {@code routeKeys} is non-empty and every segment passes {@link #isValidSegment}. */
    public static boolean isValidRoute(@Nullable List<String> routeKeys) {
        if (routeKeys == null || routeKeys.isEmpty()) {
            return false;
        }
        for (String segment : routeKeys) {
            if (!isValidSegment(segment)) {
                return false;
            }
        }
        return true;
    }

    @NonNull
    private static List<String> buildRoute(@NonNull List<String> parentPath, @Nullable String targetKey) {
        List<String> route = new ArrayList<>(parentPath.size() + 1);
        for (String segment : parentPath) {
            if (!isValidSegment(segment)) {
                return Collections.emptyList();
            }
            route.add(segment);
        }
        if (targetKey != null) {
            if (!isValidSegment(targetKey)) {
                return Collections.emptyList();
            }
            route.add(targetKey);
        }
        return route;
    }

    @NonNull
    private static String buildParentLabel(@NonNull Context context, @NonNull int[] labelResIds) {
        if (labelResIds.length == 0) {
            return "";
        }
        if (labelResIds.length == 1) {
            return context.getString(labelResIds[0]);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < labelResIds.length; ++i) {
            if (i > 0) {
                sb.append(BREADCRUMB_SEPARATOR);
            }
            sb.append(context.getString(labelResIds[i]));
        }
        return sb.toString();
    }

    @WorkerThread
    @NonNull
    private static List<Entry> buildEntries(@NonNull Context appContext) {
        Resources res = appContext.getResources();
        List<Entry> entries = new ArrayList<>();
        for (Source source : SOURCES) {
            String parentLabel = buildParentLabel(appContext, source.parentLabelRes);
            try (XmlResourceParser parser = res.getXml(source.xmlRes)) {
                harvest(parser, appContext, source.parentPath, parentLabel, entries);
            } catch (XmlPullParserException | IOException e) {
                Log.w(TAG, "Failed to harvest " + appContext.getResources().getResourceEntryName(source.xmlRes), e);
            }
        }
        return entries;
    }

    @VisibleForTesting
    static void harvest(@NonNull XmlPullParser parser, @NonNull Context context,
                         @NonNull String parentKey, @NonNull CharSequence parentLabel,
                         @NonNull List<Entry> out)
            throws XmlPullParserException, IOException {
        List<String> parentPath = parentKey.isEmpty()
                ? Collections.emptyList()
                : Collections.singletonList(parentKey);
        harvest(parser, context, parentPath, parentLabel, out);
    }

    @VisibleForTesting
    static void harvest(@NonNull XmlPullParser parser, @NonNull Context context,
                         @NonNull List<String> parentPath, @NonNull CharSequence parentLabel,
                         @NonNull List<Entry> out)
            throws XmlPullParserException, IOException {
        int event = parser.getEventType();
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                String tag = parser.getName();
                if (tag == null || "PreferenceScreen".equals(tag) || "PreferenceCategory".equals(tag)) {
                    event = parser.next();
                    continue;
                }
                CharSequence title = readStringAttr(parser, context, "title");
                if (title == null || title.length() == 0) {
                    event = parser.next();
                    continue;
                }
                CharSequence summary = readStringAttr(parser, context, "summary");
                String key = readRawAttr(parser, "key");
                List<String> routeKeys = buildRoute(parentPath, key);
                if (!isValidRoute(routeKeys)) {
                    event = parser.next();
                    continue;
                }
                out.add(new Entry(title, summary, key, routeKeys, parentLabel));
            }
            event = parser.next();
        }
    }

    @Nullable
    private static CharSequence readStringAttr(@NonNull XmlPullParser parser, @NonNull Context context,
                                                @NonNull String attribute) {
        int resId = getResourceAttr(parser, attribute);
        if (resId != 0) {
            try {
                return context.getText(resId);
            } catch (Resources.NotFoundException e) {
                return null;
            }
        }
        // Inline string fallback (rare in this project but allowed by AndroidX preference XML)
        return readRawAttr(parser, attribute);
    }

    private static int getResourceAttr(@NonNull XmlPullParser parser, @NonNull String attribute) {
        for (int i = 0; i < parser.getAttributeCount(); ++i) {
            if (!attribute.equals(parser.getAttributeName(i))) continue;
            String ns = parser.getAttributeNamespace(i);
            if (!APP_NS.equals(ns) && !ANDROID_NS.equals(ns)) continue;
            String raw = parser.getAttributeValue(i);
            if (raw != null && raw.startsWith("@") && raw.length() > 1) {
                try {
                    return Integer.parseInt(raw.substring(1));
                } catch (NumberFormatException ignored) {
                    return 0;
                }
            }
        }
        return 0;
    }

    @Nullable
    private static String readRawAttr(@NonNull XmlPullParser parser, @NonNull String attribute) {
        for (int i = 0; i < parser.getAttributeCount(); ++i) {
            if (!attribute.equals(parser.getAttributeName(i))) continue;
            String ns = parser.getAttributeNamespace(i);
            if (!APP_NS.equals(ns) && !ANDROID_NS.equals(ns) && ns != null && !ns.isEmpty()) continue;
            String raw = parser.getAttributeValue(i);
            if (raw != null && raw.startsWith("@")) {
                // Resource reference; the typed reader handles it.
                return null;
            }
            return raw;
        }
        return null;
    }
}
