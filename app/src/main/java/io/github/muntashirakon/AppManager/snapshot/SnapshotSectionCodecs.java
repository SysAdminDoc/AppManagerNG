// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.snapshot;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.muntashirakon.AppManager.apk.signing.SignerPin;
import io.github.muntashirakon.AppManager.apk.signing.SignerPinEditor;
import io.github.muntashirakon.AppManager.apk.signing.SignerPinStore;
import io.github.muntashirakon.AppManager.db.AppsDb;
import io.github.muntashirakon.AppManager.db.dao.FmFavoriteDao;
import io.github.muntashirakon.AppManager.db.dao.FreezeTypeDao;
import io.github.muntashirakon.AppManager.db.dao.LogFilterDao;
import io.github.muntashirakon.AppManager.db.entity.FmFavorite;
import io.github.muntashirakon.AppManager.db.entity.FreezeType;
import io.github.muntashirakon.AppManager.db.entity.LogFilter;
import io.github.muntashirakon.AppManager.db.entity.OpHistory;
import io.github.muntashirakon.AppManager.history.ops.OpHistoryManager;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.utils.FreezeUtils;

/**
 * JSON section serializers and importers for portable snapshot sections
 * (op-history, log filters, FM favorites, freeze types, signer pins)
 * extracted from {@link SnapshotBundle}.
 */
final class SnapshotSectionCodecs {
    private static final String TAG = "SnapshotBundle";

    private SnapshotSectionCodecs() {
    }

    @NonNull
    static String serializeOpHistory(@NonNull List<OpHistory> rows) {
        try {
            JSONObject root = new JSONObject();
            root.put("schema_version", SnapshotBundle.SCHEMA_VERSION);
            root.put("generated_at", System.currentTimeMillis());
            JSONArray arr = new JSONArray();
            for (OpHistory row : rows) {
                if (row == null) continue;
                String data = normalizeSerializedData(row.serializedData);
                if (data == null) continue;
                String extra = normalizeSerializedExtra(row.serializedExtra);
                JSONObject obj = new JSONObject();
                obj.put("type", OpHistoryManager.normalizeHistoryType(row.type));
                obj.put("exec_time", row.execTime);
                obj.put("status", OpHistoryManager.normalizeStatus(row.status));
                obj.put("serialized_data", data);
                if (extra != null) {
                    obj.put("serialized_extra", extra);
                }
                arr.put(obj);
            }
            root.put("entries", arr);
            return root.toString(2);
        } catch (JSONException e) {
            return "{\"schema_version\":" + SnapshotBundle.SCHEMA_VERSION + ",\"entries\":[]}";
        }
    }

    @WorkerThread
    static int importOpHistory(@NonNull String json) {
        try {
            JSONObject root = new JSONObject(json);
            JSONArray entries = root.optJSONArray("entries");
            if (entries == null) return 0;
            int restored = 0;
            Set<String> seen = new HashSet<>();
            for (OpHistory existingRow : AppsDb.getInstance().opHistoryDao().getAll()) {
                seen.add(opHistoryKey(OpHistoryManager.normalizeHistoryType(existingRow.type),
                        OpHistoryManager.normalizeStatus(existingRow.status),
                        existingRow.execTime,
                        normalizeSerializedData(existingRow.serializedData),
                        normalizeSerializedExtra(existingRow.serializedExtra)));
            }
            for (int i = 0; i < entries.length(); ++i) {
                JSONObject obj = entries.optJSONObject(i);
                if (obj == null) continue;
                String type = OpHistoryManager.normalizeHistoryType(getNonBlankString(obj, "type"));
                String status = OpHistoryManager.normalizeStatus(getNonBlankString(obj, "status"));
                long execTime = obj.optLong("exec_time", 0);
                String data = normalizeSerializedData(getNonBlankString(obj, "serialized_data"));
                String extra = obj.has("serialized_extra")
                        && !obj.isNull("serialized_extra")
                        ? normalizeSerializedExtra(getNonBlankString(obj, "serialized_extra"))
                        : null;
                if (data == null) {
                    continue;
                }
                if (!seen.add(opHistoryKey(type, status, execTime, data, extra))) {
                    continue;
                }
                OpHistory row = new OpHistory();
                row.type = type;
                row.status = status;
                row.execTime = execTime;
                row.serializedData = data;
                row.serializedExtra = extra;
                try {
                    AppsDb.getInstance().opHistoryDao().insert(row);
                    ++restored;
                } catch (Exception t) {
                    Log.w(TAG, "Skipping un-insertable op-history row " + i, t);
                }
            }
            return restored;
        } catch (JSONException e) {
            Log.w(TAG, "Could not parse op-history JSON during snapshot import.", e);
            return 0;
        }
    }

    @NonNull
    static SnapshotBundle.SectionExport exportLogFilters() {
        JSONArray arr = new JSONArray();
        int count = 0;
        for (LogFilter row : AppsDb.getInstance().logFilterDao().getAll()) {
            if (row == null || row.name == null || row.name.trim().isEmpty()) continue;
            try {
                arr.put(new JSONObject().put("name", row.name));
                ++count;
            } catch (JSONException ignore) {
            }
        }
        return new SnapshotBundle.SectionExport(wrapSection(arr), count);
    }

    @NonNull
    static SnapshotBundle.SectionExport exportFmFavorites() {
        JSONArray arr = new JSONArray();
        int count = 0;
        for (FmFavorite row : AppsDb.getInstance().fmFavoriteDao().getAll()) {
            if (row == null || row.name == null || row.uri == null) continue;
            try {
                JSONObject o = new JSONObject();
                o.put("name", row.name);
                o.put("uri", row.uri);
                if (row.initUri != null) o.put("init_uri", row.initUri);
                o.put("options", row.options);
                o.put("order", row.order);
                o.put("type", row.type);
                arr.put(o);
                ++count;
            } catch (JSONException ignore) {
            }
        }
        return new SnapshotBundle.SectionExport(wrapSection(arr), count);
    }

    @NonNull
    static SnapshotBundle.SectionExport exportFreezeTypes() {
        JSONArray arr = new JSONArray();
        int count = 0;
        for (FreezeType row : AppsDb.getInstance().freezeTypeDao().getAll()) {
            if (row == null || row.packageName == null || row.packageName.trim().isEmpty()) continue;
            try {
                arr.put(new JSONObject().put("package_name", row.packageName).put("type", row.type));
                ++count;
            } catch (JSONException ignore) {
            }
        }
        return new SnapshotBundle.SectionExport(wrapSection(arr), count);
    }

    @NonNull
    static SnapshotBundle.SectionExport exportSignerPins(@NonNull Context appContext) {
        JSONArray arr = new JSONArray();
        Map<String, SignerPin> pins;
        try {
            pins = new SignerPinStore(appContext).readAll();
            for (Map.Entry<String, SignerPin> pin : pins.entrySet()) {
                arr.put(SignerPinStore.toJson(pin.getValue()).put("package_name", pin.getKey()));
            }
        } catch (IOException | JSONException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
        return new SnapshotBundle.SectionExport(wrapSection(arr), pins.size());
    }

    @WorkerThread
    static int importLogFilters(@NonNull String json) {
        JSONArray entries = parseEntries(json, "log filters");
        if (entries == null) return 0;
        LogFilterDao dao = AppsDb.getInstance().logFilterDao();
        Set<String> seen = new HashSet<>();
        for (LogFilter f : dao.getAll()) {
            if (f != null && f.name != null) seen.add(f.name);
        }
        int restored = 0;
        for (int i = 0; i < entries.length(); ++i) {
            JSONObject o = entries.optJSONObject(i);
            if (o == null) continue;
            String name = getNonBlankString(o, "name");
            if (name == null || !seen.add(name)) continue;
            try {
                dao.insert(name);
                ++restored;
            } catch (Exception e) {
                Log.w(TAG, "Skipping un-insertable log filter during snapshot import.", e);
            }
        }
        return restored;
    }

    @WorkerThread
    static int importFmFavorites(@NonNull String json) {
        JSONArray entries = parseEntries(json, "file-manager favorites");
        if (entries == null) return 0;
        FmFavoriteDao dao = AppsDb.getInstance().fmFavoriteDao();
        Set<String> seen = new HashSet<>();
        for (FmFavorite f : dao.getAll()) {
            if (f != null) seen.add(favoriteKey(f.name, f.uri));
        }
        int restored = 0;
        for (int i = 0; i < entries.length(); ++i) {
            JSONObject o = entries.optJSONObject(i);
            if (o == null) continue;
            String name = getNonBlankString(o, "name");
            String uri = getNonBlankString(o, "uri");
            if (name == null || uri == null || !isValidFavoriteUri(uri)) continue;
            if (!seen.add(favoriteKey(name, uri))) continue;
            FmFavorite favorite = new FmFavorite();
            favorite.name = name;
            favorite.uri = uri;
            String initUri = getNonBlankString(o, "init_uri");
            favorite.initUri = (initUri != null && isValidFavoriteUri(initUri)) ? initUri : null;
            favorite.options = o.optInt("options", 0);
            favorite.order = o.optLong("order", 0);
            favorite.type = o.optInt("type", 0);
            try {
                dao.insert(favorite);
                ++restored;
            } catch (Exception e) {
                Log.w(TAG, "Skipping un-insertable favorite during snapshot import.", e);
            }
        }
        return restored;
    }

    @WorkerThread
    static int importSignerPins(@NonNull Context appContext, @NonNull String json) {
        JSONArray entries = parseEntries(json, "signer pins");
        if (entries == null) return 0;
        Map<String, SignerPin> pins = new LinkedHashMap<>();
        for (int i = 0; i < entries.length(); ++i) {
            JSONObject o = entries.optJSONObject(i);
            String pkg = o != null ? getNonBlankString(o, "package_name") : null;
            SignerPin pin = pkg != null ? SignerPinStore.parsePin(o) : null;
            if (pin != null && !pins.containsKey(pkg)) {
                pins.put(pkg, pin);
            }
        }
        try {
            return SignerPinEditor.restore(appContext, new SignerPinStore(appContext), pins).size();
        } catch (IOException e) {
            Log.w(TAG, "Could not restore signer pins from the snapshot.", e);
            return 0;
        }
    }

    @WorkerThread
    static int importFreezeTypes(@NonNull String json) {
        JSONArray entries = parseEntries(json, "freeze methods");
        if (entries == null) return 0;
        FreezeTypeDao dao = AppsDb.getInstance().freezeTypeDao();
        Set<String> seen = new HashSet<>();
        for (FreezeType f : dao.getAll()) {
            if (f != null && f.packageName != null) seen.add(f.packageName);
        }
        int restored = 0;
        for (int i = 0; i < entries.length(); ++i) {
            JSONObject o = entries.optJSONObject(i);
            if (o == null) continue;
            String pkg = getNonBlankString(o, "package_name");
            if (pkg == null || !seen.add(pkg)) continue;
            int type = o.optInt("type", 0);
            if (!FreezeUtils.isValidFreezeMethod(type)) continue;
            try {
                dao.insert(new FreezeType(pkg, type));
                ++restored;
            } catch (Exception e) {
                Log.w(TAG, "Skipping un-insertable freeze method during snapshot import.", e);
            }
        }
        return restored;
    }

    @Nullable
    private static String normalizeSerializedData(@Nullable String data) {
        return isJsonObjectString(data) ? data : null;
    }

    @Nullable
    private static String normalizeSerializedExtra(@Nullable String extra) {
        return isJsonObjectString(extra) ? extra : null;
    }

    private static boolean isJsonObjectString(@Nullable String value) {
        if (value == null || value.trim().isEmpty()) {
            return false;
        }
        try {
            new JSONObject(value);
            return true;
        } catch (JSONException e) {
            return false;
        }
    }

    @Nullable
    private static String getNonBlankString(@NonNull JSONObject obj, @NonNull String key) {
        Object value = obj.opt(key);
        if (!(value instanceof String)) {
            return null;
        }
        String stringValue = (String) value;
        return stringValue.trim().isEmpty() ? null : stringValue;
    }

    @NonNull
    private static String opHistoryKey(@Nullable String type, @Nullable String status, long execTime,
                                       @Nullable String data, @Nullable String extra) {
        return type + '\u0000' + status + '\u0000' + execTime + '\u0000'
                + data + '\u0000' + (extra == null ? "" : extra);
    }

    @NonNull
    private static String wrapSection(@NonNull JSONArray entries) {
        try {
            return new JSONObject()
                    .put("schema_version", SnapshotBundle.SCHEMA_VERSION)
                    .put("generated_at", System.currentTimeMillis())
                    .put("entries", entries)
                    .toString(2);
        } catch (JSONException e) {
            return "{\"schema_version\":" + SnapshotBundle.SCHEMA_VERSION + ",\"entries\":[]}";
        }
    }

    @Nullable
    private static JSONArray parseEntries(@NonNull String json, @NonNull String label) {
        try {
            return new JSONObject(json).optJSONArray("entries");
        } catch (JSONException e) {
            Log.w(TAG, "Could not parse " + label + " JSON during snapshot import.", e);
            return null;
        }
    }

    @NonNull
    private static String favoriteKey(@Nullable String name, @Nullable String uri) {
        return name + ' ' + uri;
    }

    private static boolean isValidFavoriteUri(@NonNull String uri) {
        return Uri.parse(uri).getScheme() != null;
    }
}
