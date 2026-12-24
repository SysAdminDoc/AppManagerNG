// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.rules.compontents;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.rules.RuleType;
import io.github.muntashirakon.AppManager.rules.RulesStorageManager;
import io.github.muntashirakon.AppManager.rules.struct.ComponentRule;
import io.github.muntashirakon.AppManager.utils.ContextUtils;
import io.github.muntashirakon.io.Path;

@RunWith(RobolectricTestRunner.class)
public class ReceiverIfwRuleUpgradeTest {
    private static final String PKG = "com.example.ifwupgrade";

    @Before
    public void setUp() {
        deleteRulesFile();
    }

    @After
    public void tearDown() {
        deleteRulesFile();
    }

    private static void deleteRulesFile() {
        Path file = RulesStorageManager.getConfDir(ContextUtils.getContext()).findFileOrNull(PKG + ".tsv");
        if (file != null) {
            file.delete();
        }
    }

    @Test
    public void receiverIfwOnlyUpgradesToIfwAndDisableWhileActivityAndServiceKeepIfwOnly() {
        ComponentRule receiverNew = new ComponentRule(PKG, PKG + ".BootReceiver",
                RuleType.RECEIVER, ComponentRule.COMPONENT_TO_BE_BLOCKED_IFW);
        assertEquals(ComponentRule.COMPONENT_TO_BE_BLOCKED_IFW_DISABLE, receiverNew.getComponentStatus());
        assertTrue(receiverNew.isIfw());
        assertFalse(receiverNew.isApplied());

        ComponentRule receiverLegacyApplied = new ComponentRule(PKG, PKG + ".OldBootReceiver",
                RuleType.RECEIVER, ComponentRule.COMPONENT_BLOCKED_IFW);
        assertEquals("Legacy applied IFW-only receiver rule must become pending IFW+disable",
                ComponentRule.COMPONENT_TO_BE_BLOCKED_IFW_DISABLE, receiverLegacyApplied.getComponentStatus());
        assertFalse(receiverLegacyApplied.isApplied());

        ComponentRule activityNew = new ComponentRule(PKG, PKG + ".AdActivity",
                RuleType.ACTIVITY, ComponentRule.COMPONENT_TO_BE_BLOCKED_IFW);
        assertEquals(ComponentRule.COMPONENT_TO_BE_BLOCKED_IFW, activityNew.getComponentStatus());

        ComponentRule activityApplied = new ComponentRule(PKG, PKG + ".AdActivity2",
                RuleType.ACTIVITY, ComponentRule.COMPONENT_BLOCKED_IFW);
        assertEquals(ComponentRule.COMPONENT_BLOCKED_IFW, activityApplied.getComponentStatus());
        assertTrue(activityApplied.isApplied());

        ComponentRule serviceNew = new ComponentRule(PKG, PKG + ".SyncService",
                RuleType.SERVICE, ComponentRule.COMPONENT_TO_BE_BLOCKED_IFW);
        assertEquals(ComponentRule.COMPONENT_TO_BE_BLOCKED_IFW, serviceNew.getComponentStatus());

        ComponentRule serviceApplied = new ComponentRule(PKG, PKG + ".SyncService2",
                RuleType.SERVICE, ComponentRule.COMPONENT_BLOCKED_IFW);
        assertEquals(ComponentRule.COMPONENT_BLOCKED_IFW, serviceApplied.getComponentStatus());
        assertTrue(serviceApplied.isApplied());
    }

    @Test
    public void loadingLegacyTsvUpgradesReceiverIfwOnlyRuleForNextApply() throws Exception {
        Path confDir = RulesStorageManager.getConfDir(ContextUtils.getContext());
        Path file = confDir.createNewFile(PKG + ".tsv", null);
        String tsv = PKG + ".BootReceiver\tRECEIVER\tifw_true\n"
                + PKG + ".AdActivity\tACTIVITY\tifw_true\n"
                + PKG + ".SyncService\tSERVICE\tifw_true\n";
        try (OutputStream out = file.openOutputStream()) {
            out.write(tsv.getBytes(StandardCharsets.UTF_8));
        }

        try (ComponentsBlocker blocker = ComponentsBlocker.getInstance(PKG, 0, false)) {
            ComponentRule receiver = blocker.getComponent(PKG + ".BootReceiver");
            ComponentRule activity = blocker.getComponent(PKG + ".AdActivity");
            ComponentRule service = blocker.getComponent(PKG + ".SyncService");

            assertNotNull(receiver);
            assertNotNull(activity);
            assertNotNull(service);

            assertEquals(ComponentRule.COMPONENT_TO_BE_BLOCKED_IFW_DISABLE, receiver.getComponentStatus());
            assertFalse("Upgraded receiver rule must be pending so next apply disables it via PM",
                    blocker.isRulesApplied());
            assertEquals(ComponentRule.COMPONENT_BLOCKED_IFW, activity.getComponentStatus());
            assertEquals(ComponentRule.COMPONENT_BLOCKED_IFW, service.getComponentStatus());
        }
    }

    @Test
    public void intentFirewallPickerDescriptionExplainsReceiversAreAlsoDisabled() {
        Context context = ApplicationProvider.getApplicationContext();
        String description = context.getString(R.string.pref_intent_firewall_description);
        assertTrue("Picker description should mention receivers: " + description,
                description.toLowerCase(java.util.Locale.ROOT).contains("receiver"));
        assertTrue("Picker description should mention disabling via package manager: " + description,
                description.toLowerCase(java.util.Locale.ROOT).contains("disabled"));
    }
}
