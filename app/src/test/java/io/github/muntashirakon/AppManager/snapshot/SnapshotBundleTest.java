// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.snapshot;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import androidx.work.Configuration;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;
import androidx.work.impl.Processor;
import androidx.work.impl.Scheduler;
import androidx.work.impl.WorkDatabase;
import androidx.work.impl.WorkManagerImpl;
import androidx.work.impl.WorkManagerImplExtKt;
import androidx.work.impl.constraints.trackers.Trackers;
import androidx.work.impl.model.WorkSpec;
import androidx.work.impl.utils.SerialExecutorImpl;
import androidx.work.impl.utils.taskexecutor.SerialExecutor;
import androidx.work.impl.utils.taskexecutor.TaskExecutor;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import io.github.muntashirakon.AppManager.apk.signing.SignerPin;
import io.github.muntashirakon.AppManager.apk.signing.SignerPinStore;
import io.github.muntashirakon.AppManager.backup.schedule.AutoBackupScheduler;
import io.github.muntashirakon.AppManager.db.AppsDb;
import io.github.muntashirakon.AppManager.db.entity.FmFavorite;
import io.github.muntashirakon.AppManager.db.entity.FreezeType;
import io.github.muntashirakon.AppManager.db.entity.LogFilter;
import io.github.muntashirakon.AppManager.db.entity.OpHistory;
import io.github.muntashirakon.AppManager.history.ops.OpHistoryManager;
import io.github.muntashirakon.AppManager.profiles.trigger.ProfileTrigger;
import io.github.muntashirakon.AppManager.profiles.trigger.ProfileTriggerStore;
import io.github.muntashirakon.AppManager.profiles.trigger.RoutineScheduler;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.tags.AppNoteStore;
import io.github.muntashirakon.AppManager.utils.AppPref;
import io.github.muntashirakon.test.CachedAppContext;

@RunWith(RobolectricTestRunner.class)
public class SnapshotBundleTest {
    // -----------------------------------------------------------------------
    // ManifestSummary parsing
    // -----------------------------------------------------------------------

    @Test
    public void manifestParsesValidJson() throws Exception {
        String json = "{"
                + "\"schema_version\":1,"
                + "\"format\":\"appmanagerng-snapshot\","
                + "\"generated_at\":1700000000000,"
                + "\"source_package\":\"io.github.sysadmindoc.AppManagerNG\","
                + "\"source_version_name\":\"0.4.2\","
                + "\"source_version_code\":6,"
                + "\"contents\":[\"profiles\",\"op_history\"],"
                + "\"counts\":{\"prefs_files\":5,\"profiles\":3,\"rules\":2,\"op_history\":42}"
                + "}";
        SnapshotBundle.ManifestSummary m = SnapshotBundle.ManifestSummary.parse(json);
        assertEquals(1, m.schemaVersion);
        assertEquals("appmanagerng-snapshot", m.format);
        assertEquals(1700000000000L, m.generatedAt);
        assertEquals("io.github.sysadmindoc.AppManagerNG", m.sourcePackage);
        assertEquals("0.4.2", m.sourceVersionName);
        assertEquals(6, m.sourceVersionCode);
        assertEquals(Arrays.asList("profiles", "op_history"), m.contents);
        assertEquals(5, m.prefsCount);
        assertEquals(3, m.profilesCount);
        assertEquals(2, m.rulesCount);
        assertEquals(42, m.opHistoryCount);
        assertFalse("prefs not in contents → hasPrefs false", m.hasPrefs());
        assertTrue(m.hasProfiles());
        assertTrue(m.hasOpHistory());
    }

    @Test
    public void manifestPreviewReadFromBundle() throws Exception {
        String manifestJson = "{"
                + "\"schema_version\":2,"
                + "\"format\":\"appmanagerng-snapshot\","
                + "\"generated_at\":1700000000000,"
                + "\"source_version_name\":\"0.5.0\","
                + "\"source_version_code\":7,"
                + "\"contents\":[\"prefs\",\"profiles\",\"rules\",\"tags\",\"op_history\"],"
                + "\"counts\":{\"prefs_files\":1,\"profiles\":2,\"rules\":1,\"op_history\":1}"
                + "}";
        byte[] bundle = zipAllowingDuplicates(new String[][]{
                {"manifest.json", manifestJson},
                {"prefs/preferences.xml", "<map />"},
                {"profiles/a.am.json", "{}"},
                {"profiles/b.am.json", "{}"},
                {"rules/com.example.tsv", ""},
                {"op_history.json", "{\"entries\":[{\"type\":\"batch\"}]}"},
        });
        SnapshotBundle.ManifestSummary preview = SnapshotBundle.readManifestOnly(
                new ByteArrayInputStream(bundle));
        assertEquals(2, preview.schemaVersion);
        assertEquals("0.5.0", preview.sourceVersionName);
        assertEquals(1, preview.prefsCount);
        assertEquals(2, preview.profilesCount);
        assertEquals(1, preview.rulesCount);
        assertEquals(1, preview.opHistoryCount);
        assertTrue(preview.hasPrefs());
        assertTrue(preview.hasProfiles());
        assertTrue(preview.hasRules());
        assertTrue(preview.hasTags());
        assertTrue(preview.hasOpHistory());
    }

    @Test
    public void manifestParseRejectsMissingFields() {
        try {
            SnapshotBundle.ManifestSummary.parse("{}");
            fail("Expected SnapshotImportException for empty manifest");
        } catch (SnapshotImportException expected) {
            // ok
        }
    }

    @Test
    public void manifestParseRejectsMalformedJson() {
        try {
            SnapshotBundle.ManifestSummary.parse("not json {");
            fail("Expected SnapshotImportException for malformed JSON");
        } catch (SnapshotImportException expected) {
            assertTrue(expected.getMessage().startsWith("Manifest is not valid JSON"));
        }
    }

    @Test
    public void manifestParseAcceptsNullOptionalFields() throws Exception {
        String json = "{\"schema_version\":1,\"format\":\"appmanagerng-snapshot\"}";
        SnapshotBundle.ManifestSummary m = SnapshotBundle.ManifestSummary.parse(json);
        assertNull(m.sourcePackage);
        assertNull(m.sourceVersionName);
        assertEquals(0, m.sourceVersionCode);
        assertTrue(m.contents.isEmpty());
        assertEquals(0, m.prefsCount);
        assertEquals(0, m.profilesCount);
    }

    // -----------------------------------------------------------------------
    // Leaf-name sanitisation (path-traversal defence)
    // -----------------------------------------------------------------------

    @Test
    public void leafNameRejectsTraversalAndSeparators() {
        assertFalse(SnapshotBundle.isSafeLeaf(""));
        assertFalse(SnapshotBundle.isSafeLeaf("."));
        assertFalse(SnapshotBundle.isSafeLeaf(".."));
        assertFalse(SnapshotBundle.isSafeLeaf("a/b"));
        assertFalse(SnapshotBundle.isSafeLeaf("a\\b"));
        assertFalse(SnapshotBundle.isSafeLeaf("../escape.xml"));
        // ASCII NUL, controls, and DEL must all be rejected.
        assertFalse(SnapshotBundle.isSafeLeaf("name\u0000.xml"));
        assertFalse(SnapshotBundle.isSafeLeaf("name\u0001.xml"));
        assertFalse(SnapshotBundle.isSafeLeaf("name\u007f.xml"));
        // Newlines / tabs are control characters and must be rejected too.
        assertFalse(SnapshotBundle.isSafeLeaf("a\nb.xml"));
        assertFalse(SnapshotBundle.isSafeLeaf("a\tb.xml"));
    }

    @Test
    public void leafNameAcceptsNormalNames() {
        assertTrue(SnapshotBundle.isSafeLeaf("preferences.xml"));
        assertTrue(SnapshotBundle.isSafeLeaf("server_config.xml"));
        assertTrue(SnapshotBundle.isSafeLeaf("ee6da3a5-1d62-491a-9a9d-1ff97ce8fadc.am.json"));
        assertTrue(SnapshotBundle.isSafeLeaf("name with spaces.xml"));
    }

    // -----------------------------------------------------------------------
    // Op-history JSON round-trip
    // -----------------------------------------------------------------------

    @Test
    public void opHistorySerializerSchemaIsForwardCompatible() throws Exception {
        String json = SnapshotBundle.serializeOpHistory(Collections.emptyList());
        JSONObject root = new JSONObject(json);
        assertEquals(SnapshotBundle.SCHEMA_VERSION, root.getInt("schema_version"));
        assertNotNull(root.optJSONArray("entries"));
        assertEquals(0, root.getJSONArray("entries").length());
    }

    @Test
    public void opHistorySerializerNormalizesSnapshotRows() throws Exception {
        OpHistory futureStatus = opHistoryRow(1L, " future_type ", " future_status ",
                "{\"package_name\":\"com.example.app\"}", "not json");
        OpHistory blankData = opHistoryRow(2L, OpHistoryManager.HISTORY_TYPE_BATCH_OPS,
                OpHistoryManager.STATUS_SUCCESS, " ", null);

        String json = SnapshotBundle.serializeOpHistory(Arrays.asList(futureStatus, blankData));
        JSONArray entries = new JSONObject(json).getJSONArray("entries");

        assertEquals(1, entries.length());
        JSONObject entry = entries.getJSONObject(0);
        assertEquals(OpHistoryManager.HISTORY_TYPE_UNKNOWN, entry.getString("type"));
        assertEquals(OpHistoryManager.STATUS_FAILURE, entry.getString("status"));
        assertEquals("{\"package_name\":\"com.example.app\"}", entry.getString("serialized_data"));
        assertFalse(entry.has("serialized_extra"));
    }

    @Test
    public void opHistoryImportNormalizesScalarsAndPreservesIdempotency() throws Exception {
        JSONObject root = new JSONObject()
                .put("schema_version", SnapshotBundle.SCHEMA_VERSION)
                .put("entries", new JSONArray()
                        .put(new JSONObject()
                                .put("type", " future_type ")
                                .put("status", " future_status ")
                                .put("exec_time", 1_700_000_000_000L)
                                .put("serialized_data", "{\"package_name\":\"com.example.app\"}")
                                .put("serialized_extra", "not json"))
                        .put(new JSONObject()
                                .put("type", OpHistoryManager.HISTORY_TYPE_BATCH_OPS)
                                .put("status", OpHistoryManager.STATUS_SUCCESS)
                                .put("exec_time", 1_700_000_000_001L)
                                .put("serialized_data", " ")));

        runOnBackground(() -> {
            AppsDb db = AppsDb.getInstance();
            db.opHistoryDao().deleteAll();
            try {
                assertEquals(1, SnapshotBundle.importOpHistory(root.toString()));
                assertEquals(0, SnapshotBundle.importOpHistory(root.toString()));
                List<OpHistory> rows = db.opHistoryDao().getAll();
                assertEquals(1, rows.size());
                OpHistory row = rows.get(0);
                assertEquals(OpHistoryManager.HISTORY_TYPE_UNKNOWN, row.type);
                assertEquals(OpHistoryManager.STATUS_FAILURE, row.status);
                assertEquals("{\"package_name\":\"com.example.app\"}", row.serializedData);
                assertNull(row.serializedExtra);
            } finally {
                db.opHistoryDao().deleteAll();
            }
            return null;
        });
    }

    // -----------------------------------------------------------------------
    // Portable DB sections (schema 3): log filters, FM favorites, freeze methods
    // -----------------------------------------------------------------------

    @Test
    public void portableDbSectionsRoundTripThroughBundle() throws Exception {
        runOnBackground(() -> {
            AppsDb db = AppsDb.getInstance();
            clearPortableTables(db);

            db.logFilterDao().insert("errors-only");
            FmFavorite fav = new FmFavorite();
            fav.name = "Downloads";
            fav.uri = "content://com.example.docs/tree/Downloads";
            fav.options = 1;
            fav.order = 5;
            fav.type = 2;
            db.fmFavoriteDao().insert(fav);
            // FREEZE_SUSPEND (2): a defined freeze method. Import validation rejects out-of-range
            // values, so use a real one.
            db.freezeTypeDao().insert(new FreezeType("com.example.app", 2));

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            SnapshotBundle.ExportResult exported = SnapshotBundle.writeTo(
                    ApplicationProvider.getApplicationContext(), out);
            assertEquals(1, exported.logFiltersCount);
            assertEquals(1, exported.fmFavoritesCount);
            assertEquals(1, exported.freezeTypesCount);

            clearPortableTables(db);

            SnapshotBundle.ImportOptions opts = onlyPortableSections();
            SnapshotBundle.ImportResult imported = SnapshotBundle.readFrom(
                    ApplicationProvider.getApplicationContext(),
                    new ByteArrayInputStream(out.toByteArray()), opts);
            assertEquals(1, imported.logFiltersRestored);
            assertEquals(1, imported.fmFavoritesRestored);
            assertEquals(1, imported.freezeTypesRestored);

            assertEquals("errors-only", db.logFilterDao().getAll().get(0).name);
            FmFavorite restoredFav = db.fmFavoriteDao().getAll().get(0);
            assertEquals("content://com.example.docs/tree/Downloads", restoredFav.uri);
            assertEquals(2, restoredFav.type);
            assertEquals(5L, restoredFav.order);
            FreezeType restoredFreeze = db.freezeTypeDao().get("com.example.app");
            assertNotNull(restoredFreeze);
            assertEquals(2, restoredFreeze.type);

            clearPortableTables(db);
            return null;
        });
    }

    @Test
    public void importLogFiltersSkipsDuplicatesAndIsIdempotent() throws Exception {
        runOnBackground(() -> {
            AppsDb db = AppsDb.getInstance();
            clearPortableTables(db);
            db.logFilterDao().insert("existing");

            String json = new JSONObject()
                    .put("schema_version", SnapshotBundle.SCHEMA_VERSION)
                    .put("entries", new JSONArray()
                            .put(new JSONObject().put("name", "existing"))
                            .put(new JSONObject().put("name", "fresh-a"))
                            .put(new JSONObject().put("name", "fresh-b"))
                            .put(new JSONObject().put("name", "  ")))
                    .toString();

            assertEquals(2, SnapshotBundle.importLogFilters(json)); // existing + blank skipped
            assertEquals(0, SnapshotBundle.importLogFilters(json)); // idempotent
            assertEquals(3, db.logFilterDao().getAll().size());
            clearPortableTables(db);
            return null;
        });
    }

    @Test
    public void importFmFavoritesSkipsInvalidUrisAndDuplicates() throws Exception {
        runOnBackground(() -> {
            AppsDb db = AppsDb.getInstance();
            clearPortableTables(db);

            String json = new JSONObject()
                    .put("entries", new JSONArray()
                            .put(new JSONObject().put("name", "Docs").put("uri", "content://x/Docs"))
                            .put(new JSONObject().put("name", "Bad").put("uri", "not-a-uri-no-scheme"))
                            .put(new JSONObject().put("name", "Blank").put("uri", " "))
                            .put(new JSONObject().put("name", "Docs").put("uri", "content://x/Docs")))
                    .toString();

            assertEquals(1, SnapshotBundle.importFmFavorites(json)); // only the valid, non-dup one
            assertEquals(1, db.fmFavoriteDao().getAll().size());
            assertEquals("content://x/Docs", db.fmFavoriteDao().getAll().get(0).uri);
            clearPortableTables(db);
            return null;
        });
    }

    @Test
    public void importFreezeTypesDoesNotOverwriteExistingDeviceChoices() throws Exception {
        runOnBackground(() -> {
            AppsDb db = AppsDb.getInstance();
            clearPortableTables(db);
            db.freezeTypeDao().insert(new FreezeType("com.keep", 1));

            String json = new JSONObject()
                    .put("entries", new JSONArray()
                            .put(new JSONObject().put("package_name", "com.keep").put("type", 9))
                            .put(new JSONObject().put("package_name", "com.new").put("type", 2)))
                    .toString();

            assertEquals(1, SnapshotBundle.importFreezeTypes(json)); // com.keep preserved, com.new added
            assertEquals(1, db.freezeTypeDao().get("com.keep").type); // not overwritten with 9
            assertEquals(2, db.freezeTypeDao().get("com.new").type);
            clearPortableTables(db);
            return null;
        });
    }

    @Test
    public void signerPinsRoundTripAndTheImportKeepsAPinThisDeviceHas() throws Exception {
        runOnBackground(() -> {
            Context context = ApplicationProvider.getApplicationContext();
            SignerPinStore store = new SignerPinStore(context);
            store.clear();
            store.put("com.example.kept", new SignerPin(Collections.singletonList(hex('a')), 1));
            store.put("com.example.lost", new SignerPin(Collections.singletonList(hex('b')), 2));

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            SnapshotBundle.ExportResult exported = SnapshotBundle.writeTo(context, out);
            assertEquals(2, exported.signerPinsCount);
            SnapshotBundle.ManifestSummary manifest = SnapshotBundle.readManifestOnly(
                    new ByteArrayInputStream(out.toByteArray()));
            assertEquals(2, manifest.signerPinsCount);
            assertTrue(manifest.hasSignerPins());

            // This device has since pinned the kept app to another key, and lost the other pin.
            store.clear();
            store.put("com.example.kept", new SignerPin(Collections.singletonList(hex('c')), 3));

            SnapshotBundle.ImportOptions skip = onlyPortableSections();
            skip.restoreSignerPins = false;
            assertEquals(0, SnapshotBundle.readFrom(context,
                    new ByteArrayInputStream(out.toByteArray()), skip).signerPinsRestored);
            assertNull(store.get("com.example.lost"));

            SnapshotBundle.ImportResult imported = SnapshotBundle.readFrom(context,
                    new ByteArrayInputStream(out.toByteArray()), onlyPortableSections());
            assertEquals(1, imported.signerPinsRestored);
            assertTrue(store.get("com.example.kept").isSameSet(Collections.singletonList(hex('c'))));
            assertEquals(3, store.get("com.example.kept").pinnedAt);
            assertTrue(store.get("com.example.lost").isSameSet(Collections.singletonList(hex('b'))));
            assertEquals(2, store.get("com.example.lost").pinnedAt);

            store.clear();
            AppsDb.getInstance().opHistoryDao().deleteAll();
            return null;
        });
    }

    @Test
    public void importSignerPinsSkipsInvalidEntriesAndTakesTheFirstPerPackage() throws Exception {
        runOnBackground(() -> {
            Context context = ApplicationProvider.getApplicationContext();
            SignerPinStore store = new SignerPinStore(context);
            store.clear();
            String json = new JSONObject()
                    .put("entries", new JSONArray()
                            .put(SignerPinStore.toJson(new SignerPin(Collections.singletonList(hex('a')), 1))
                                    .put("package_name", "com.first"))
                            .put(SignerPinStore.toJson(new SignerPin(Collections.singletonList(hex('b')), 2))
                                    .put("package_name", "com.first"))
                            .put(new JSONObject().put("package_name", "com.bad")
                                    .put("cert_shas256", new JSONArray().put("not-a-digest")))
                            .put(SignerPinStore.toJson(new SignerPin(Collections.singletonList(hex('b')), 3)))
                            .put(SignerPinStore.toJson(new SignerPin(Collections.singletonList(hex('b')), 4))
                                    .put("package_name", "  ")))
                    .toString();

            assertEquals(1, SnapshotBundle.importSignerPins(context, json));
            Map<String, SignerPin> pins = store.readAll();
            assertEquals(Collections.singleton("com.first"), pins.keySet());
            assertTrue(pins.get("com.first").isSameSet(Collections.singletonList(hex('a'))));

            store.clear();
            AppsDb.getInstance().opHistoryDao().deleteAll();
            return null;
        });
    }

    @NonNull
    private static String hex(char c) {
        char[] chars = new char[64];
        Arrays.fill(chars, c);
        return new String(chars);
    }

    // -----------------------------------------------------------------------
    // Encrypted bundles (schema 3, authenticated envelope)
    // -----------------------------------------------------------------------

    @Test
    public void encryptedBundleRoundTripsWithPassphrase() throws Exception {
        runOnBackground(() -> {
            Context context = ApplicationProvider.getApplicationContext();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            SnapshotBundle.writeEncryptedTo(context, out, "correct passphrase".toCharArray());
            byte[] envelope = out.toByteArray();
            assertTrue(SnapshotCrypto.looksEncrypted(envelope));

            SnapshotBundle.ManifestSummary manifest = SnapshotBundle.readManifestOnly(
                    new ByteArrayInputStream(envelope), "correct passphrase".toCharArray());
            assertEquals(SnapshotBundle.FORMAT_ID, manifest.format);
            assertEquals(SnapshotBundle.SCHEMA_VERSION, manifest.schemaVersion);

            SnapshotBundle.ImportResult result = SnapshotBundle.readFrom(context,
                    new ByteArrayInputStream(envelope), onlyPortableSections(),
                    "correct passphrase".toCharArray());
            assertNotNull(result);
            return null;
        });
    }

    @Test
    public void encryptedBundleWithoutPassphraseReportsPassphraseRequired() throws Exception {
        runOnBackground(() -> {
            Context context = ApplicationProvider.getApplicationContext();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            SnapshotBundle.writeEncryptedTo(context, out, "pw".toCharArray());
            byte[] envelope = out.toByteArray();

            assertThrows(SnapshotBundle.PassphraseRequiredException.class,
                    () -> SnapshotBundle.readFrom(context, new ByteArrayInputStream(envelope),
                            new SnapshotBundle.ImportOptions(), null));
            assertThrows(SnapshotImportException.class,
                    () -> SnapshotBundle.readFrom(context, new ByteArrayInputStream(envelope),
                            new SnapshotBundle.ImportOptions(), "wrong".toCharArray()));
            return null;
        });
    }

    private static void clearPortableTables(AppsDb db) {
        for (LogFilter f : db.logFilterDao().getAll()) db.logFilterDao().delete(f);
        for (FmFavorite f : db.fmFavoriteDao().getAll()) db.fmFavoriteDao().delete(f.id);
        for (FreezeType f : db.freezeTypeDao().getAll()) db.freezeTypeDao().delete(f.packageName);
    }

    private static SnapshotBundle.ImportOptions onlyPortableSections() {
        SnapshotBundle.ImportOptions opts = new SnapshotBundle.ImportOptions();
        opts.restorePrefs = false;
        opts.restoreProfiles = false;
        opts.restoreRules = false;
        opts.restoreTags = false;
        opts.restoreOpHistory = false;
        return opts;
    }

    // -----------------------------------------------------------------------
    // Excluded-prefs invariant
    // -----------------------------------------------------------------------

    @Test
    public void keystorePrefIsNeverExported() {
        assertTrue(
                "keystore must remain on the excluded list - it ties to local Keystore-derived material",
                SnapshotBundle.EXCLUDED_PREF_NAMES.contains("keystore"));
    }

    @Test
    public void privilegedServerSecretIsNeverExportedOrImported() {
        assertTrue(
                "the local privileged-channel authenticator must stay device-local",
                SnapshotBundle.EXCLUDED_PREF_NAMES.contains("server_secrets"));
    }

    @Test
    public void deviceLocalSecretsAreNeverExportedOrImported() {
        assertTrue(SnapshotBundle.EXCLUDED_PREF_NAMES.contains(AppPref.DEVICE_LOCAL_PREF_NAME));
        assertFalse(SnapshotBundle.ALLOWED_PREF_NAMES.contains(AppPref.DEVICE_LOCAL_PREF_NAME));
    }

    @Test
    public void appNotesPrefsAreIncludedInSnapshots() {
        assertFalse(SnapshotBundle.EXCLUDED_PREF_NAMES.contains(AppNoteStore.PREFS_NAME));
        assertTrue(SnapshotBundle.ALLOWED_PREF_NAMES.contains(AppNoteStore.PREFS_NAME));
    }

    @Test
    public void backupTagPoliciesAreIncludedWithOnlySchemaAndPolicyPayload() {
        assertTrue(SnapshotBundle.ALLOWED_PREF_NAMES.contains("backup_tag_policies"));
        assertTrue(SnapshotBundle.isAllowedPrefEntry("backup_tag_policies", "_schema", 1));
        assertTrue(SnapshotBundle.isAllowedPrefEntry("backup_tag_policies", "policies", "[]"));
        assertTrue(SnapshotBundle.isAllowedPrefEntry("backup_tag_policies", "destinations", "[]"));
        assertFalse(SnapshotBundle.isAllowedPrefEntry("backup_tag_policies", "policies", 1));
        assertFalse(SnapshotBundle.isAllowedPrefEntry("backup_tag_policies", "unexpected", "value"));
    }

    // -----------------------------------------------------------------------
    // Sensitive-key boundary (P0): secrets must never be exported or imported
    // -----------------------------------------------------------------------

    @Test
    public void exportStripsSensitiveKeysButKeepsOrdinaryOnes() throws Exception {
        StringBuilder xml = new StringBuilder(
                "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n");
        for (String sensitive : AppPref.SENSITIVE_PREF_KEYS) {
            xml.append("<string name=\"").append(sensitive).append("\">SECRET-")
                    .append(sensitive).append("</string>\n");
        }
        xml.append("<int name=\"app_theme\" value=\"2\" />\n")
                .append("<boolean name=\"app_op_show_default\" value=\"true\" />\n")
                .append("</map>");

        byte[] filtered = SnapshotBundle.filterSensitivePrefXml(
                xml.toString().getBytes(StandardCharsets.UTF_8));
        String out = new String(filtered, StandardCharsets.UTF_8);

        for (String sensitive : AppPref.SENSITIVE_PREF_KEYS) {
            assertFalse("secret key name must be stripped: " + sensitive, out.contains(sensitive));
            assertFalse("secret value must be stripped", out.contains("SECRET-" + sensitive));
        }
        assertTrue("ordinary keys must survive", out.contains("app_theme"));
        assertTrue(out.contains("app_op_show_default"));
    }

    @Test
    public void exportLeavesPrefsWithoutSecretsByteIdentical() throws Exception {
        byte[] in = ("<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map>"
                + "<int name=\"app_theme\" value=\"2\" /></map>").getBytes(StandardCharsets.UTF_8);
        assertArrayEquals("prefs with no secret must pass through unchanged",
                in, SnapshotBundle.filterSensitivePrefXml(in));
    }

    @Test
    public void importNeitherOverwritesNorClearsSensitiveKeys() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String sensitive = AppPref.SENSITIVE_PREF_KEYS.iterator().next();
        SharedPreferences sp = context.getSharedPreferences(
                AppPref.getSharedPreferencesName(), Context.MODE_PRIVATE);
        sp.edit().clear()
                .putString(sensitive, "REAL-DEVICE-SECRET")
                .putInt("app_theme", 1)
                .commit();

        // Crafted bundle: poison the secret and change an ordinary key, in REPLACE mode.
        String prefsXml = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map>"
                + "<string name=\"" + sensitive + "\">POISON</string>"
                + "<int name=\"app_theme\" value=\"3\" /></map>";
        byte[] bundle = bundleWithPrefEntry("preferences.xml", prefsXml);

        SnapshotBundle.ImportOptions opts = new SnapshotBundle.ImportOptions();
        opts.restoreProfiles = false;
        opts.restoreRules = false;
        opts.restoreTags = false;
        opts.restoreOpHistory = false;
        opts.mergePrefs = false; // replace mode exercises editor.clear()
        SnapshotBundle.readFrom(context, new ByteArrayInputStream(bundle), opts);

        assertEquals("import must not overwrite a live secret",
                "REAL-DEVICE-SECRET", sp.getString(sensitive, null));
        assertEquals("ordinary key must still be restored under replace mode",
                3, sp.getInt("app_theme", -1));
    }

    @Test
    public void importRejectsUnknownPreferenceFilesWithoutCreatingThem() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        File prefsDir = new File(context.getFilesDir().getParentFile(), "shared_prefs");
        File unknownFile = new File(prefsDir, "crafted_snapshot_store.xml");
        assertFalse(unknownFile.exists());
        byte[] bundle = bundleWithPrefEntry("crafted_snapshot_store.xml",
                "<map><boolean name=\"enabled\" value=\"true\" /></map>");

        SnapshotBundle.ImportResult result = SnapshotBundle.readFrom(context,
                new ByteArrayInputStream(bundle), prefsOnlyOptions(true));

        assertEquals(0, result.prefsRestored);
        assertFalse(unknownFile.exists());
    }

    @Test
    public void importAppliesOnlyRegisteredPreferenceKeysWithDeclaredTypes() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        SharedPreferences sp = context.getSharedPreferences(
                AppPref.getSharedPreferencesName(), Context.MODE_PRIVATE);
        sp.edit().remove("crafted_unknown_key").putInt("app_theme", 1).commit();
        byte[] bundle = bundleWithPrefEntry("preferences.xml",
                "<map>"
                        + "<int name=\"app_theme\" value=\"3\" />"
                        + "<boolean name=\"crafted_unknown_key\" value=\"true\" />"
                        + "<string name=\"layout_orientation\">wrong-type</string>"
                        + "</map>");

        SnapshotBundle.ImportResult result = SnapshotBundle.readFrom(context,
                new ByteArrayInputStream(bundle), prefsOnlyOptions(true));

        assertEquals(1, result.prefsRestored);
        assertEquals(3, sp.getInt("app_theme", -1));
        assertFalse(sp.contains("crafted_unknown_key"));
        assertFalse("wrong-typed registered values must be dropped",
                "wrong-type".equals(sp.getAll().get("layout_orientation")));
    }

    @NonNull
    // -----------------------------------------------------------------------
    // One staged snapshot for both the preview and the import
    // -----------------------------------------------------------------------

    private static final String SHOW_DEFAULT_TRUE =
            "<map><boolean name=\"app_op_show_default\" value=\"true\" /></map>";
    private static final String SHOW_DEFAULT_FALSE =
            "<map><boolean name=\"app_op_show_default\" value=\"false\" /></map>";

    @Test
    public void theImportAppliesTheReviewedCopyAndNeverReadsTheSourceAgain() throws Exception {
        SharedPreferences sp = clearedPreferences();
        byte[] reviewed = bundleWithPrefEntry("preferences.xml", SHOW_DEFAULT_TRUE);
        byte[] swapped = bundleWithPrefEntry("preferences.xml", SHOW_DEFAULT_FALSE);
        // A provider that serves different bytes each time it is opened.
        int[] opens = {0};
        java.util.function.Supplier<InputStream> source = () ->
                new ByteArrayInputStream(opens[0]++ == 0 ? reviewed : swapped);

        try (SnapshotBundle.StagedSnapshot staged = SnapshotBundle.stageForImport(source.get(), null)) {
            SnapshotBundle.importStaged(ApplicationProvider.getApplicationContext(), staged, prefsOnlyOptions(false));
        }

        assertEquals(1, opens[0]);
        assertTrue(sp.getBoolean("app_op_show_default", false));
    }

    @Test
    public void aStagedCopyThatChangedAfterReviewIsNotImported() throws Exception {
        SharedPreferences sp = clearedPreferences();
        byte[] reviewed = bundleWithPrefEntry("preferences.xml", SHOW_DEFAULT_TRUE);

        try (SnapshotBundle.StagedSnapshot staged = SnapshotBundle.stageForImport(
                new ByteArrayInputStream(reviewed), null)) {
            java.nio.file.Files.write(staged.file.toPath(), bundleWithPrefEntry("preferences.xml", SHOW_DEFAULT_FALSE));
            SnapshotImportException refused = assertThrows(SnapshotImportException.class,
                    () -> SnapshotBundle.importStaged(ApplicationProvider.getApplicationContext(), staged,
                            prefsOnlyOptions(false)));
            assertTrue(refused.getMessage(), refused.getMessage().contains("changed after it was reviewed"));
        }

        assertFalse(sp.contains("app_op_show_default"));
    }

    @Test
    public void oneDigestIdentifiesTheReviewAndTheImport() throws Exception {
        clearedPreferences();
        byte[] bundle = bundleWithPrefEntry("preferences.xml", SHOW_DEFAULT_TRUE);

        try (SnapshotBundle.StagedSnapshot staged = SnapshotBundle.stageForImport(
                new ByteArrayInputStream(bundle), null)) {
            assertEquals(sha256Hex(bundle), staged.sha256);
            SnapshotBundle.ImportResult result = SnapshotBundle.importStaged(
                    ApplicationProvider.getApplicationContext(), staged, prefsOnlyOptions(false));
            assertEquals(staged.sha256, result.sha256);
        }
    }

    @Test
    public void closingAStagedSnapshotDeletesItsCopy() throws Exception {
        SnapshotBundle.StagedSnapshot staged = SnapshotBundle.stageForImport(
                new ByteArrayInputStream(bundleWithPrefEntry("preferences.xml", SHOW_DEFAULT_TRUE)), null);
        assertTrue(staged.file.isFile());

        staged.close();

        assertFalse(staged.file.exists());
    }

    @Test
    public void repeatedEntryNamesAreRefusedBeforeAnyPreferenceChanges() throws Exception {
        SharedPreferences sp = clearedPreferences();
        sp.edit().putBoolean("app_op_show_default", false).commit();
        String manifest = new JSONObject()
                .put("schema_version", SnapshotBundle.SCHEMA_VERSION)
                .put("format", SnapshotBundle.FORMAT_ID)
                .toString();
        // A first-wins reader and a last-wins reader would disagree about this preference.
        byte[] bundle = zipAllowingDuplicates(new String[][]{
                {"manifest.json", manifest},
                {"prefs/preferences.xml", SHOW_DEFAULT_TRUE},
                {"prefs/preferences.xml", SHOW_DEFAULT_FALSE},
        });

        SnapshotImportException preview = assertThrows(SnapshotImportException.class,
                () -> SnapshotBundle.readManifestOnly(new ByteArrayInputStream(bundle)));
        SnapshotImportException imported = assertThrows(SnapshotImportException.class,
                () -> SnapshotBundle.readFrom(ApplicationProvider.getApplicationContext(),
                        new ByteArrayInputStream(bundle), prefsOnlyOptions(false)));

        assertTrue(preview.getMessage(), preview.getMessage().contains("more than one entry named prefs/preferences.xml"));
        assertTrue(imported.getMessage(), imported.getMessage().contains("more than one entry named"));
        assertFalse(sp.getBoolean("app_op_show_default", true));
    }

    @Test
    public void aRepeatedManifestIsRefused() throws Exception {
        String first = new JSONObject().put("schema_version", 1).put("format", SnapshotBundle.FORMAT_ID).toString();
        String second = new JSONObject().put("schema_version", 1).put("format", "some-other-tool").toString();
        byte[] bundle = zipAllowingDuplicates(new String[][]{{"manifest.json", first}, {"manifest.json", second}});

        SnapshotImportException refused = assertThrows(SnapshotImportException.class,
                () -> SnapshotBundle.readManifestOnly(new ByteArrayInputStream(bundle)));

        assertTrue(refused.getMessage(), refused.getMessage().contains("more than one entry named manifest.json"));
    }

    @Test
    public void aCountTheManifestDeclaresMustMatchThePayloadBeforeAnyWrite() throws Exception {
        SharedPreferences sp = clearedPreferences();
        String manifest = new JSONObject()
                .put("schema_version", SnapshotBundle.SCHEMA_VERSION)
                .put("format", SnapshotBundle.FORMAT_ID)
                .put("contents", new JSONArray().put("prefs"))
                .put("counts", new JSONObject().put("prefs_files", 1))
                .toString();
        byte[] bundle = zipAllowingDuplicates(new String[][]{
                {"manifest.json", manifest},
                {"prefs/preferences.xml", SHOW_DEFAULT_TRUE},
                {"prefs/app_notes.xml", "<map />"},
        });

        SnapshotImportException refused = assertThrows(SnapshotImportException.class,
                () -> SnapshotBundle.readFrom(ApplicationProvider.getApplicationContext(),
                        new ByteArrayInputStream(bundle), prefsOnlyOptions(false)));

        assertTrue(refused.getMessage(), refused.getMessage().contains("lists 1 prefs_files but the snapshot holds 2"));
        assertFalse(sp.contains("app_op_show_default"));
    }

    @Test
    public void opHistoryMayHoldFewerEntriesThanDeclaredButNeverMore() throws Exception {
        String twoEntries = "{\"entries\":[{\"type\":\"batch\"},{\"type\":\"batch\"}]}";
        String oneEntry = "{\"entries\":[{\"type\":\"batch\"}]}";
        String declaresTwo = new JSONObject().put("schema_version", 2).put("format", SnapshotBundle.FORMAT_ID)
                .put("counts", new JSONObject().put("op_history", 2)).toString();
        String declaresOne = new JSONObject().put("schema_version", 2).put("format", SnapshotBundle.FORMAT_ID)
                .put("counts", new JSONObject().put("op_history", 1)).toString();

        // Older exports counted rows the serializer then skipped for having no data.
        assertEquals(2, SnapshotBundle.readManifestOnly(new ByteArrayInputStream(
                zipAllowingDuplicates(new String[][]{{"manifest.json", declaresTwo}, {"op_history.json", oneEntry}})))
                .opHistoryCount);
        SnapshotImportException refused = assertThrows(SnapshotImportException.class,
                () -> SnapshotBundle.readManifestOnly(new ByteArrayInputStream(zipAllowingDuplicates(
                        new String[][]{{"manifest.json", declaresOne}, {"op_history.json", twoEntries}}))));
        assertTrue(refused.getMessage(), refused.getMessage().contains("lists 1 op_history but the snapshot holds 2"));
    }

    @Test
    public void countEntriesReadsTheEntriesArray() {
        assertEquals(0, SnapshotBundle.countEntries(null));
        assertEquals(2, SnapshotBundle.countEntries("{\"entries\":[1,2]}".getBytes(StandardCharsets.UTF_8)));
        assertEquals(-1, SnapshotBundle.countEntries("{\"rows\":[]}".getBytes(StandardCharsets.UTF_8)));
        assertEquals(-1, SnapshotBundle.countEntries("not json".getBytes(StandardCharsets.UTF_8)));
    }

    private static SharedPreferences clearedPreferences() {
        Context context = ApplicationProvider.getApplicationContext();
        SharedPreferences sp = context.getSharedPreferences(AppPref.getSharedPreferencesName(), Context.MODE_PRIVATE);
        sp.edit().clear().commit();
        return sp;
    }

    private static String sha256Hex(byte[] bytes) throws Exception {
        StringBuilder hex = new StringBuilder();
        for (byte b : java.security.MessageDigest.getInstance("SHA-256").digest(bytes)) {
            hex.append(String.format("%02x", b));
        }
        return hex.toString();
    }

    /**
     * A ZIP whose entries may repeat a name. ZipOutputStream refuses to write one, so a repeat is
     * written under a same-length placeholder that is then patched back to the real name.
     */
    private static byte[] zipAllowingDuplicates(String[][] entries) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        List<String[]> renames = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            for (String[] entry : entries) {
                String name = entry[0];
                if (!seen.add(name)) {
                    String placeholder = name.substring(0, name.length() - 1) + (char) ('0' + renames.size());
                    renames.add(new String[]{placeholder, name});
                    name = placeholder;
                }
                zos.putNextEntry(new ZipEntry(name));
                zos.write(entry[1].getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        byte[] bytes = baos.toByteArray();
        for (String[] rename : renames) {
            byte[] from = rename[0].getBytes(StandardCharsets.UTF_8);
            byte[] to = rename[1].getBytes(StandardCharsets.UTF_8);
            for (int i = 0; i + from.length <= bytes.length; ++i) {
                if (Arrays.equals(Arrays.copyOfRange(bytes, i, i + from.length), from)) {
                    System.arraycopy(to, 0, bytes, i, to.length);
                }
            }
        }
        return bytes;
    }

    private static SnapshotBundle.ImportOptions prefsOnlyOptions(boolean merge) {
        SnapshotBundle.ImportOptions options = new SnapshotBundle.ImportOptions();
        options.restoreProfiles = false;
        options.restoreRules = false;
        options.restoreTags = false;
        options.restoreOpHistory = false;
        options.restoreLogFilters = false;
        options.restoreFmFavorites = false;
        options.restoreFreezeTypes = false;
        options.restoreSignerPins = false;
        options.mergePrefs = merge;
        return options;
    }

    private static byte[] bundleWithPrefEntry(String leaf, String xml) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            String manifest = new JSONObject()
                    .put("schema_version", SnapshotBundle.SCHEMA_VERSION)
                    .put("format", SnapshotBundle.FORMAT_ID)
                    .toString();
            zos.putNextEntry(new ZipEntry("manifest.json"));
            zos.write(manifest.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("prefs/" + leaf));
            zos.write(xml.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        return baos.toByteArray();
    }

    // -----------------------------------------------------------------------
    // Bundle structure (writeMinimalBundleForTest fixture only - does not touch the device)
    // -----------------------------------------------------------------------

    @Test
    public void minimalBundleContainsManifestAndOpHistoryEntries() throws Exception {
        String manifest = new JSONObject()
                .put("schema_version", SnapshotBundle.SCHEMA_VERSION)
                .put("format", SnapshotBundle.FORMAT_ID)
                .put("generated_at", 1700000000000L)
                .put("contents", new JSONArray().put("profiles").put("op_history"))
                .toString();
        String opHistory = "{\"schema_version\":1,\"entries\":[]}";
        Map<String, byte[]> profiles = new HashMap<>();
        profiles.put("a.am.json", "{}".getBytes(StandardCharsets.UTF_8));
        byte[] bundle = SnapshotBundle.writeMinimalBundleForTest(manifest, opHistory, profiles);

        boolean sawManifest = false;
        boolean sawOpHistory = false;
        boolean sawProfile = false;
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bundle))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if ("manifest.json".equals(entry.getName())) sawManifest = true;
                else if ("op_history.json".equals(entry.getName())) sawOpHistory = true;
                else if ("profiles/a.am.json".equals(entry.getName())) sawProfile = true;
            }
        }
        assertTrue(sawManifest);
        assertTrue(sawOpHistory);
        assertTrue(sawProfile);
    }

    // -----------------------------------------------------------------------
    // Reject "wrong format" bundles
    // -----------------------------------------------------------------------

    @Test
    public void readRejectsBundleWithWrongFormat() throws Exception {
        String manifest = new JSONObject()
                .put("schema_version", 1)
                .put("format", "some-other-tool")
                .toString();
        byte[] bundle = SnapshotBundle.writeMinimalBundleForTest(
                manifest,
                "{\"schema_version\":1,\"entries\":[]}",
                Collections.emptyMap());
        try (InputStream in = new ByteArrayInputStream(bundle)) {
            try {
                SnapshotBundle.readFrom(null, in, new SnapshotBundle.ImportOptions());
                fail("Expected SnapshotImportException for unknown format");
            } catch (SnapshotImportException expected) {
                assertTrue(expected.getMessage().contains("Unexpected bundle format"));
            } catch (NullPointerException npe) {
                // ImportOptions branches that touch Context (prefs / profiles restore) are
                // unreachable on the format-rejection path; if a refactor reaches Context
                // before the format check this assertion will catch the regression.
                fail("Format check must happen before any Context access: " + npe);
            } catch (IOException io) {
                fail("Unexpected IOException: " + io);
            }
        }
    }

    @Test
    public void readRejectsBundleWithFutureSchema() throws Exception {
        String manifest = new JSONObject()
                .put("schema_version", SnapshotBundle.SCHEMA_VERSION + 99)
                .put("format", SnapshotBundle.FORMAT_ID)
                .toString();
        byte[] bundle = SnapshotBundle.writeMinimalBundleForTest(
                manifest,
                "{\"schema_version\":1,\"entries\":[]}",
                Collections.emptyMap());
        try (InputStream in = new ByteArrayInputStream(bundle)) {
            SnapshotBundle.readFrom(null, in, new SnapshotBundle.ImportOptions());
            fail("Expected SnapshotImportException for future schema");
        } catch (SnapshotImportException expected) {
            assertTrue(expected.getMessage().contains("newer AppManagerNG"));
        }
    }

    private static OpHistory opHistoryRow(long id,
                                          String type,
                                          String status,
                                          String serializedData,
                                          String serializedExtra) {
        OpHistory row = new OpHistory();
        row.id = id;
        row.type = type;
        row.execTime = 1_700_000_000_000L + id;
        row.status = status;
        row.serializedData = serializedData;
        row.serializedExtra = serializedExtra;
        return row;
    }

    private static <T> T runOnBackground(Callable<T> callable) throws Exception {
        FutureTask<T> task = new FutureTask<>(callable);
        Thread thread = new Thread(task);
        thread.start();
        return task.get();
    }

    // -----------------------------------------------------------------------
    // Path-traversal rejection in ZIP entry name
    // -----------------------------------------------------------------------

    @Test
    public void readRejectsBundleWithTraversalEntry() throws Exception {
        // Build a bundle by hand whose entry name escapes the import target.
        java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(baos)) {
            String manifest = new JSONObject()
                    .put("schema_version", 1)
                    .put("format", SnapshotBundle.FORMAT_ID)
                    .toString();
            ZipEntry m = new ZipEntry("manifest.json");
            zos.putNextEntry(m);
            zos.write(manifest.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            ZipEntry bad = new ZipEntry("../escape.txt");
            zos.putNextEntry(bad);
            zos.write(new byte[]{1, 2, 3});
            zos.closeEntry();
        }
        try (InputStream in = new ByteArrayInputStream(baos.toByteArray())) {
            SnapshotBundle.readFrom(null, in, new SnapshotBundle.ImportOptions());
            fail("Expected SnapshotImportException for traversal entry");
        } catch (SnapshotImportException expected) {
            assertTrue(expected.getMessage().contains("suspicious"));
        }
    }

    @Test
    public void readRejectsActualBundleWithTooManyEntries() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            String manifest = new JSONObject()
                    .put("schema_version", 1)
                    .put("format", SnapshotBundle.FORMAT_ID)
                    .toString();
            zos.putNextEntry(new ZipEntry("manifest.json"));
            zos.write(manifest.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            for (int i = 1; i <= SnapshotBundle.MAX_BUNDLE_ENTRIES; ++i) {
                zos.putNextEntry(new ZipEntry("ignored/entry-" + i));
                zos.closeEntry();
            }
        }
        SnapshotImportException expected = assertThrows(SnapshotImportException.class,
                () -> SnapshotBundle.readFrom(null, new ByteArrayInputStream(baos.toByteArray()),
                        new SnapshotBundle.ImportOptions()));
        assertTrue(expected.getMessage().contains("too many entries"));
    }

    @Test
    public void mergePreferenceImportKeepsLocalKeysAndReplacesImportedKeys() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        SharedPreferences sp = context.getSharedPreferences(
                AppPref.getSharedPreferencesName(), Context.MODE_PRIVATE);
        sp.edit().clear()
                .putInt("app_theme", 1)
                .putBoolean("app_op_show_default", false)
                .commit();
        byte[] bundle = bundleWithPrefEntry("preferences.xml",
                "<map><boolean name=\"app_op_show_default\" value=\"true\" /></map>");

        SnapshotBundle.ImportResult result = SnapshotBundle.readFrom(context,
                new ByteArrayInputStream(bundle), prefsOnlyOptions(true));

        assertEquals(1, result.prefsRestored);
        assertEquals("merge must retain a local key absent from the snapshot",
                1, sp.getInt("app_theme", -1));
        assertTrue("merge must replace an imported key",
                sp.getBoolean("app_op_show_default", false));
    }

    @Test
    public void mergeRuleBytesPreservesOrderAndDedupesRows() {
        byte[] current = ("com.example\tACTIVITY\t.a\tblocked\n"
                + "com.example\tSERVICE\t.s\tblocked\n").getBytes(StandardCharsets.UTF_8);
        byte[] incoming = ("com.example\tSERVICE\t.s\tblocked\n"
                + "com.other\tRECEIVER\t.r\tblocked\n").getBytes(StandardCharsets.UTF_8);

        String merged = new String(SnapshotBundle.mergeRuleBytes(current, incoming), StandardCharsets.UTF_8);

        assertEquals("com.example\tACTIVITY\t.a\tblocked\n"
                + "com.example\tSERVICE\t.s\tblocked\n"
                + "com.other\tRECEIVER\t.r\tblocked\n", merged);
    }

    @Test
    public void snapshotImportWithScheduledBackupEnabledQueuesBackupJobImmediately() throws Exception {
        CachedAppContext.forgetWithPrefs();
        Context context = ApplicationProvider.getApplicationContext();
        WorkDatabase db = installTestWorkManager(context);
        try {
            Prefs.BackupRestore.setScheduledAutoBackupEnabled(false);
            byte[] bundle = bundleWithPrefEntry("preferences.xml",
                    "<map>"
                            + "<boolean name=\"backup_schedule_enabled\" value=\"true\" />"
                            + "<int name=\"backup_schedule_hour\" value=\"3\" />"
                            + "<int name=\"backup_schedule_minute\" value=\"15\" />"
                            + "</map>");

            SnapshotBundle.ImportResult result = SnapshotBundle.readFrom(context,
                    new ByteArrayInputStream(bundle), prefsOnlyOptions(true));

            assertEquals(1, result.prefsRestored);
            assertTrue(Prefs.BackupRestore.isScheduledAutoBackupEnabled());
            List<WorkInfo> infos = WorkManager.getInstance(context)
                    .getWorkInfosForUniqueWork(AutoBackupScheduler.UNIQUE_WORK_NAME)
                    .get(5, TimeUnit.SECONDS);
            long enqueuedCount = infos.stream().filter(w -> w.getState() == WorkInfo.State.ENQUEUED).count();
            assertEquals("Expected exactly one queued scheduled backup job after import", 1L, enqueuedCount);
            assertTrue("WorkManager next run time should be positive when scheduled",
                    AutoBackupScheduler.queryNextScheduledRunTimeMillis(context) > 0);
        } finally {
            Prefs.BackupRestore.setScheduledAutoBackupEnabled(false);
            WorkManagerImpl.setDelegate(null);
            db.close();
            CachedAppContext.forgetWithPrefs();
        }
    }

    @Test
    public void snapshotImportWithTimedRoutineSchedulesAndReplacesWithoutRestart() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        WorkDatabase db = installTestWorkManager(context);
        try {
            ProfileTrigger trigger = new ProfileTrigger.Builder("profile-1", ProfileTrigger.TYPE_TIME_OF_DAY)
                    .id("routine-nightly")
                    .timeOfDay(4, 30)
                    .enabled(true)
                    .createdAt(1_700_000_000_000L)
                    .build();
            String triggersJson = new JSONArray().put(trigger.toJson()).toString();
            String escapedJson = triggersJson.replace("&", "&amp;")
                    .replace("<", "&lt;")
                    .replace(">", "&gt;")
                    .replace("\"", "&quot;");
            byte[] bundle = bundleWithPrefEntry("profile_triggers.xml",
                    "<map><int name=\"_schema\" value=\"1\" />"
                            + "<string name=\"triggers\">" + escapedJson + "</string></map>");

            SnapshotBundle.readFrom(context, new ByteArrayInputStream(bundle), prefsOnlyOptions(false));

            List<WorkInfo> infos = WorkManager.getInstance(context)
                    .getWorkInfosByTag(RoutineScheduler.WORK_TAG)
                    .get(5, TimeUnit.SECONDS);
            long enqueuedCount = infos.stream().filter(w -> w.getState() == WorkInfo.State.ENQUEUED).count();
            assertEquals("Expected imported timed routine to be enqueued immediately", 1L, enqueuedCount);

            // Replace import with empty triggers cancels the previously scheduled routine.
            byte[] emptyBundle = bundleWithPrefEntry("profile_triggers.xml",
                    "<map><int name=\"_schema\" value=\"1\" /><string name=\"triggers\">[]</string></map>");
            SnapshotBundle.readFrom(context, new ByteArrayInputStream(emptyBundle), prefsOnlyOptions(false));

            List<WorkInfo> afterReplace = WorkManager.getInstance(context)
                    .getWorkInfosByTag(RoutineScheduler.WORK_TAG)
                    .get(5, TimeUnit.SECONDS);
            assertTrue("Replace import removing a routine must cancel its stale job",
                    afterReplace.stream().allMatch(w -> w.getState().isFinished()));
        } finally {
            new ProfileTriggerStore(context).remove("routine-nightly");
            WorkManagerImpl.setDelegate(null);
            db.close();
        }
    }

    @Test
    public void ensureScheduledIfEnabledQueuesMissingJobAtStartup() throws Exception {
        CachedAppContext.forgetWithPrefs();
        Context context = ApplicationProvider.getApplicationContext();
        WorkDatabase db = installTestWorkManager(context);
        try {
            Prefs.BackupRestore.setScheduledAutoBackupEnabled(true);
            assertEquals(AutoBackupScheduler.NEXT_RUN_NOT_SCHEDULED,
                    AutoBackupScheduler.queryNextScheduledRunTimeMillis(context));

            AutoBackupScheduler.ensureScheduledIfEnabled(context);

            List<WorkInfo> infos = WorkManager.getInstance(context)
                    .getWorkInfosForUniqueWork(AutoBackupScheduler.UNIQUE_WORK_NAME)
                    .get(5, TimeUnit.SECONDS);
            long enqueuedCount = infos.stream().filter(w -> w.getState() == WorkInfo.State.ENQUEUED).count();
            assertEquals("Startup check must queue missing scheduled backup job", 1L, enqueuedCount);
            assertTrue(AutoBackupScheduler.queryNextScheduledRunTimeMillis(context) > 0);
        } finally {
            Prefs.BackupRestore.setScheduledAutoBackupEnabled(false);
            WorkManagerImpl.setDelegate(null);
            db.close();
            CachedAppContext.forgetWithPrefs();
        }
    }

    @NonNull
    private static WorkDatabase installTestWorkManager(@NonNull Context context) {
        Executor direct = Runnable::run;
        SerialExecutorImpl serial = new SerialExecutorImpl(direct);
        TaskExecutor taskExecutor = new TaskExecutor() {
            @NonNull
            @Override
            public Executor getMainThreadExecutor() {
                return direct;
            }

            @NonNull
            @Override
            public SerialExecutor getSerialTaskExecutor() {
                return serial;
            }
        };
        Configuration configuration = new Configuration.Builder()
                .setExecutor(direct)
                .setTaskExecutor(direct)
                .build();
        WorkDatabase db = Room.inMemoryDatabaseBuilder(context, WorkDatabase.class)
                .allowMainThreadQueries()
                .build();
        Scheduler noopScheduler = new Scheduler() {
            @Override
            public void schedule(@NonNull WorkSpec... workSpecs) {
            }

            @Override
            public void cancel(@NonNull String workSpecId) {
            }

            @Override
            public boolean hasLimitedSchedulingSlots() {
                return false;
            }
        };
        Trackers trackers = new Trackers(context, taskExecutor);
        Processor processor = new Processor(context, configuration, taskExecutor, db);
        WorkManagerImpl wm = WorkManagerImplExtKt.createWorkManager(context, configuration,
                taskExecutor, db, trackers, processor, WorkManagerImplExtKt.schedulers(noopScheduler));
        WorkManagerImpl.setDelegate(wm);
        return db;
    }
}
