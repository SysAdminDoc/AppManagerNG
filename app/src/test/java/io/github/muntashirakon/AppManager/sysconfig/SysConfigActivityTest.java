// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.sysconfig;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.View;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowLooper;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.settings.Ops;

@RunWith(RobolectricTestRunner.class)
public class SysConfigActivityTest {
    @Test
    public void configurationPicker_exposesUnknownRuntimeFeatures() {
        String[] types = RuntimeEnvironment.getApplication().getResources()
                .getStringArray(R.array.sys_config_names);

        assertTrue(Arrays.asList(types).contains(SysConfigType.TYPE_UNKNOWN_FEATURE));
    }

    @Test
    public void formatPackageReference_includesResolvedLabel() {
        CharSequence reference = SysConfigActivity.SysConfigRecyclerAdapter.formatPackageReference(
                "com.example.carrier", "Carrier Services");

        assertEquals("Carrier Services (com.example.carrier)", reference.toString());
    }

    @Test
    public void formatPackageReference_fallsBackToPackageNameForMatchingLabel() {
        CharSequence reference = SysConfigActivity.SysConfigRecyclerAdapter.formatPackageReference(
                "com.example.carrier", "com.example.carrier");

        assertEquals("com.example.carrier", reference.toString());
    }

    @Test
    public void formatPackageReference_fallsBackToPackageNameForBlankLabel() {
        CharSequence reference = SysConfigActivity.SysConfigRecyclerAdapter.formatPackageReference(
                "com.example.carrier", "   ");

        assertEquals("com.example.carrier", reference.toString());
    }

    @Test
    public void formatPackageReference_fallsBackToPackageNameForMissingLabel() {
        CharSequence reference = SysConfigActivity.SysConfigRecyclerAdapter.formatPackageReference(
                "com.example.carrier", null);

        assertEquals("com.example.carrier", reference.toString());
    }

    @Test
    public void formatPermissionReference_includesResolvedLabel() {
        CharSequence reference = SysConfigActivity.SysConfigRecyclerAdapter.formatPermissionReference(
                "android.permission.CAMERA", "Camera");

        assertEquals("Camera (android.permission.CAMERA)", reference.toString());
    }

    @Test
    public void formatPermissionReference_fallsBackToPermissionNameForMatchingLabel() {
        CharSequence reference = SysConfigActivity.SysConfigRecyclerAdapter.formatPermissionReference(
                "android.permission.CAMERA", "android.permission.CAMERA");

        assertEquals("android.permission.CAMERA", reference.toString());
    }

    @Test
    public void formatPermissionReference_fallsBackToPermissionNameForBlankLabel() {
        CharSequence reference = SysConfigActivity.SysConfigRecyclerAdapter.formatPermissionReference(
                "android.permission.CAMERA", "  ");

        assertEquals("android.permission.CAMERA", reference.toString());
    }

    // Issue 70: every kind of entry in the picker says what it is and how much it grants.
    @Test
    public void everyConfigurationTypeHasADescriptionAndARiskLevel() {
        Application app = RuntimeEnvironment.getApplication();
        String[] types = app.getResources().getStringArray(R.array.sys_config_names);
        Set<Integer> descriptions = new HashSet<>();
        for (String type : types) {
            int description = SysConfigDescriptions.getDescription(type);
            assertNotEquals("No description for " + type, 0, description);
            assertFalse(app.getString(description).trim().isEmpty());
            assertTrue("Two kinds share a description: " + type, descriptions.add(description));
            assertNotNull("No risk level for " + type, SysConfigDescriptions.getRisk(type));
        }
        assertEquals(SysConfigDescriptions.Risk.HIGH,
                SysConfigDescriptions.getRisk(SysConfigType.TYPE_PRIVAPP_PERMISSIONS));
        assertEquals(SysConfigDescriptions.Risk.LOW, SysConfigDescriptions.getRisk(SysConfigType.TYPE_FEATURE));
        assertEquals(0, SysConfigDescriptions.getDescription("not-a-sysconfig-type"));
        assertNull(SysConfigDescriptions.getRisk("not-a-sysconfig-type"));
    }

    @Test
    public void thePickedTypeIsDescribedAboveTheList() {
        Application app = RuntimeEnvironment.getApplication();
        boolean authenticatedBefore = Ops.isAuthenticated();
        Ops.setAuthenticated(app, true);
        ActivityController<SysConfigActivity> controller = Robolectric.buildActivity(SysConfigActivity.class).setup();
        try {
            ShadowLooper.idleMainLooper();
            SysConfigActivity activity = controller.get();
            TextView description = activity.findViewById(R.id.type_description);
            TextView risk = activity.findViewById(R.id.type_risk);
            assertEquals(View.VISIBLE, description.getVisibility());
            assertEquals(app.getString(R.string.sys_config_desc_group), description.getText().toString());
            assertEquals(View.VISIBLE, risk.getVisibility());
            assertEquals(app.getString(R.string.sys_config_risk_low), risk.getText().toString());
        } finally {
            controller.pause().stop().destroy();
            Ops.setAuthenticated(app, authenticatedBefore);
        }
    }

    // Issue 31: the details under each entry use string resources, not English typed into the code.
    @Test
    public void entryDetailsUseTranslatableLabels() {
        Application app = RuntimeEnvironment.getApplication();
        SysConfigActivity.SysConfigRecyclerAdapter.ReferenceResolver plain = name -> name;
        SysConfigActivity.SysConfigRecyclerAdapter.ReferenceResolver labelled = name -> "Label of " + name;

        SysConfigInfo privapp = new SysConfigInfo(SysConfigType.TYPE_PRIVAPP_PERMISSIONS, "com.example", true);
        privapp.permissions = new String[]{"android.permission.A", "android.permission.B"};
        privapp.whitelist = new boolean[]{true, false};
        assertEquals("Permissions: \n- Label of android.permission.A = Granted\n- Label of android.permission.B = Revoked",
                SysConfigActivity.SysConfigRecyclerAdapter.buildSubtitle(app, privapp, plain, labelled).toString());

        SysConfigInfo permission = new SysConfigInfo(SysConfigType.TYPE_PERMISSION, "android.permission.NET", false);
        permission.gids = new int[]{3003};
        permission.perUser = true;
        assertEquals("GID: [3003]\nPer user: Yes",
                SysConfigActivity.SysConfigRecyclerAdapter.buildSubtitle(app, permission, plain, plain).toString());

        SysConfigInfo userTypes = new SysConfigInfo(SysConfigType.TYPE_INSTALL_IN_USER_TYPE, "com.example", true);
        userTypes.userTypes = new String[]{"FULL", "android.os.usertype.profile.MANAGED"};
        userTypes.whitelist = new boolean[]{true, false};
        assertEquals("User types: \n- FULL = Installed\n- android.os.usertype.profile.MANAGED = Not installed",
                SysConfigActivity.SysConfigRecyclerAdapter.buildSubtitle(app, userTypes, plain, plain).toString());

        SysConfigInfo carrier = new SysConfigInfo(
                SysConfigType.TYPE_DISABLED_UNTIL_USED_PREINSTALLED_CARRIER_ASSOCIATED_APP, "com.carrier", true);
        carrier.packages = new String[]{"com.carrier.helper"};
        carrier.targetSdks = new int[]{29};
        assertEquals("Associated packages: \n- Package name: Label of com.carrier.helper, Target SDK: 29",
                SysConfigActivity.SysConfigRecyclerAdapter.buildSubtitle(app, carrier, labelled, plain).toString());

        SysConfigInfo actors = new SysConfigInfo(SysConfigType.TYPE_NAMED_ACTOR, "android", false);
        actors.actors = new String[]{"overlay", "theme"};
        actors.packages = new String[]{"com.a", "com.b"};
        assertEquals("Actor: overlay, Package name: com.a\nActor: theme, Package name: com.b",
                SysConfigActivity.SysConfigRecyclerAdapter.buildSubtitle(app, actors, plain, plain).toString());

        SysConfigInfo emptyLibrary = new SysConfigInfo(SysConfigType.TYPE_LIBRARY, "org.example.lib", false);
        emptyLibrary.filename = "/system/framework/lib.jar";
        emptyLibrary.dependencies = new String[0];
        assertEquals("Filename: /system/framework/lib.jar\nDependencies: None",
                SysConfigActivity.SysConfigRecyclerAdapter.buildSubtitle(app, emptyLibrary, plain, plain).toString());

        SysConfigInfo powerSave = new SysConfigInfo(SysConfigType.TYPE_ALLOW_IN_POWER_SAVE, "com.example", true);
        assertEquals("", SysConfigActivity.SysConfigRecyclerAdapter.buildSubtitle(app, powerSave, plain, plain)
                .toString());
    }
}
