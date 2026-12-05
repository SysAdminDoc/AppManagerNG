// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.rules.compontents;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowLog;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;

import io.github.muntashirakon.AppManager.rules.RuleType;

@RunWith(RobolectricTestRunner.class)
public class ReadIFWRulesTest {
    private static HashMap<String, RuleType> parse(String xml) {
        return ComponentUtils.readIFWRules(
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), "com.example");
    }

    private static List<ShadowLog.LogItem> parseWarnings() {
        return ShadowLog.getLogsForTag(ComponentUtils.class.getSimpleName());
    }

    @Before
    public void clearLogs() {
        ShadowLog.clear();
    }

    @Test
    public void wellFormedFileLogsNoParseWarning() {
        // Reading past </rules> used to throw at END_DOCUMENT, so every valid file logged
        // "Failed to fully parse IFW rules" and a real truncation looked the same as a good file.
        HashMap<String, RuleType> rules = parse(
                "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n"
                        + "<rules>\n"
                        + "  <service block=\"true\" log=\"false\">\n"
                        + "    <component-filter name=\"com.example/.MyService\" />\n"
                        + "  </service>\n"
                        + "</rules>\n");
        assertEquals(RuleType.SERVICE, rules.get("com.example.MyService"));
        assertTrue("a valid IFW file must not log a parse warning: " + parseWarnings(),
                parseWarnings().isEmpty());
    }

    @Test
    public void truncatedFileStillLogsWarningAndKeepsParsedRules() {
        HashMap<String, RuleType> rules = parse(
                "<rules>"
                        + "<activity block=\"true\" log=\"false\">"
                        + "<component-filter name=\"com.example/.MainActivity\"/>"
                        + "</activity>"
                        + "<service block=\"true\" log=\"false\">");
        assertEquals(RuleType.ACTIVITY, rules.get("com.example.MainActivity"));
        assertEquals(1, parseWarnings().size());
    }

    @Test
    public void parsesWellFormedRules() {
        HashMap<String, RuleType> rules = parse(
                "<rules>"
                        + "<activity block=\"true\" log=\"false\">"
                        + "<component-filter name=\"com.example/.MainActivity\"/>"
                        + "</activity>"
                        + "<service block=\"true\" log=\"false\">"
                        + "<component-filter name=\"com.example/.MyService\"/>"
                        + "</service>"
                        + "</rules>");
        // ComponentName.unflattenFromString expands a leading-dot class against the package.
        assertEquals(RuleType.ACTIVITY, rules.get("com.example.MainActivity"));
        assertEquals(RuleType.SERVICE, rules.get("com.example.MyService"));
    }

    @Test
    public void orphanComponentFilterWithNoEnclosingTagIsSkippedNotNull() {
        // A <component-filter> with no recognized activity/broadcast/service parent leaves the
        // component type null. It must be skipped, not stored as a null RuleType (which would NPE
        // later in ComponentRule.flattenToString), and must not abort parsing of valid siblings.
        HashMap<String, RuleType> rules = parse(
                "<rules>"
                        + "<component-filter name=\"com.example/.OrphanActivity\"/>"
                        + "<activity block=\"true\" log=\"false\">"
                        + "<component-filter name=\"com.example/.RealActivity\"/>"
                        + "</activity>"
                        + "</rules>");
        assertFalse("orphan filter must not be stored", rules.containsKey("com.example.OrphanActivity"));
        assertNull(rules.get("com.example.OrphanActivity"));
        assertEquals("valid sibling must still parse", RuleType.ACTIVITY, rules.get("com.example.RealActivity"));
        for (RuleType type : rules.values()) {
            assertNotNull("no null RuleType may be stored", type);
        }
    }

    @Test
    public void componentsForOtherPackagesAreIgnored() {
        HashMap<String, RuleType> rules = parse(
                "<rules>"
                        + "<activity block=\"true\" log=\"false\">"
                        + "<component-filter name=\"com.other/.Foreign\"/>"
                        + "</activity>"
                        + "</rules>");
        assertTrue(rules.isEmpty());
    }
}
