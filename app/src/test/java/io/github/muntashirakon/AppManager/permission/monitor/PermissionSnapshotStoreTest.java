// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.permission.monitor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

public class PermissionSnapshotStoreTest {

    @Test
    public void emptyJsonReturnsEmptyMap() {
        Map<String, PermissionSnapshot> out = PermissionSnapshotStore.parse("");
        assertTrue(out.isEmpty());
    }

    @Test
    public void malformedJsonReturnsEmptyMap() {
        Map<String, PermissionSnapshot> out = PermissionSnapshotStore.parse("not json {");
        assertTrue(out.isEmpty());
    }

    @Test
    public void unknownTopLevelShapeReturnsEmptyMap() {
        Map<String, PermissionSnapshot> out = PermissionSnapshotStore.parse(
                "{\"unrelated\":123}");
        assertTrue(out.isEmpty());
    }

    @Test
    public void roundTripPreservesSnapshots() {
        Map<String, PermissionSnapshot> in = new HashMap<>();
        in.put("com.foo.bar", new PermissionSnapshot(42, new HashSet<>(Arrays.asList(
                "android.permission.CAMERA", "android.permission.RECORD_AUDIO"))));
        in.put("com.qux.zoo", new PermissionSnapshot(7, new HashSet<>(Arrays.asList(
                "android.permission.LOCATION"))));
        String json = PermissionSnapshotStore.serialize(in);
        Map<String, PermissionSnapshot> out = PermissionSnapshotStore.parse(json);
        assertEquals(2, out.size());
        PermissionSnapshot foo = out.get("com.foo.bar");
        assertNotNull(foo);
        assertEquals(42, foo.versionCode);
        assertEquals(2, foo.dangerousPermissions.size());
        assertTrue(foo.dangerousPermissions.contains("android.permission.CAMERA"));
        assertTrue(foo.dangerousPermissions.contains("android.permission.RECORD_AUDIO"));
        PermissionSnapshot qux = out.get("com.qux.zoo");
        assertNotNull(qux);
        assertEquals(7, qux.versionCode);
        assertEquals(1, qux.dangerousPermissions.size());
    }

    @Test
    public void roundTripDropsNullPermissionEntries() {
        // Hand-crafted JSON with a null perm in the array — serializer would
        // never write one, but the parser tolerates pathological input.
        String json = "{\"schema_version\":2,\"snapshots\":{"
                + "\"com.foo\":{\"version_code\":1,"
                + "\"dangerous_perms\":[null,\"\",\"android.permission.CAMERA\"]}}}";
        Map<String, PermissionSnapshot> out = PermissionSnapshotStore.parse(json);
        PermissionSnapshot foo = out.get("com.foo");
        assertNotNull(foo);
        assertEquals(1, foo.dangerousPermissions.size());
    }

    @Test
    public void missingVersionCodeFallsBackToNegativeOne() {
        // A snapshot file written by an older schema variant might omit
        // version_code. The parser must still surface the row so the diff
        // works on the next update.
        String json = "{\"schema_version\":2,\"snapshots\":{"
                + "\"com.foo\":{\"dangerous_perms\":[\"android.permission.CAMERA\"]}}}";
        Map<String, PermissionSnapshot> out = PermissionSnapshotStore.parse(json);
        PermissionSnapshot foo = out.get("com.foo");
        assertNotNull(foo);
        assertEquals(-1, foo.versionCode);
        assertTrue(foo.dangerousPermissions.contains("android.permission.CAMERA"));
    }

    @Test
    public void emptySnapshotsMapSerializesCleanly() {
        String json = PermissionSnapshotStore.serialize(new HashMap<>());
        Map<String, PermissionSnapshot> roundTrip = PermissionSnapshotStore.parse(json);
        assertTrue(roundTrip.isEmpty());
    }

    @Test
    public void unknownPackageReturnsNull() {
        Map<String, PermissionSnapshot> out = PermissionSnapshotStore.parse(
                "{\"schema_version\":1,\"snapshots\":{}}");
        assertNull(out.get("com.absent"));
    }

    @Test
    public void legacySchema2SnapshotWithoutGrantedFieldStillLoadsAndRoundTripsGrantedField() {
        // Legacy snapshot saved before granted_dangerous_perms was added
        String legacyJson = "{\"schema_version\":2,\"snapshots\":{"
                + "\"com.legacy\":{\"version_code\":5,"
                + "\"dangerous_perms\":[\"android.permission.ACCESS_COARSE_LOCATION\"],"
                + "\"requested_perms\":[\"android.permission.ACCESS_COARSE_LOCATION\"]}}}";
        Map<String, PermissionSnapshot> legacy = PermissionSnapshotStore.parse(legacyJson);
        PermissionSnapshot before = legacy.get("com.legacy");
        assertNotNull(before);
        assertEquals(5, before.versionCode);
        assertTrue(before.dangerousPermissions.contains("android.permission.ACCESS_COARSE_LOCATION"));
        assertTrue(before.grantedDangerousPermissions.isEmpty());

        // New snapshot carrying granted_dangerous_perms round-trips cleanly
        Map<String, PermissionSnapshot> updated = new HashMap<>();
        updated.put("com.legacy", new PermissionSnapshot(6,
                new HashSet<>(Arrays.asList("android.permission.ACCESS_COARSE_LOCATION",
                        "android.permission.ACCESS_FINE_LOCATION")),
                new HashSet<>(Arrays.asList("android.permission.ACCESS_COARSE_LOCATION",
                        "android.permission.ACCESS_FINE_LOCATION")),
                Collections.emptyMap(),
                new HashSet<>(Collections.singletonList("android.permission.ACCESS_FINE_LOCATION"))));
        Map<String, PermissionSnapshot> roundTrip = PermissionSnapshotStore.parse(
                PermissionSnapshotStore.serialize(updated));
        PermissionSnapshot after = roundTrip.get("com.legacy");
        assertNotNull(after);
        assertEquals(Collections.singleton("android.permission.ACCESS_FINE_LOCATION"),
                after.grantedDangerousPermissions);
    }
}
