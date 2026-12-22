// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import io.github.rosemoe.sora.widget.EditorSearcher.SearchOptions;

public class CodeEditorReplacementPolicyTest {

    private static final SearchOptions NORMAL = new SearchOptions(SearchOptions.TYPE_NORMAL, false);
    private static final SearchOptions NORMAL_CI = new SearchOptions(SearchOptions.TYPE_NORMAL, true);
    private static final SearchOptions WHOLE_WORD = new SearchOptions(SearchOptions.TYPE_WHOLE_WORD, false);
    private static final SearchOptions REGEX = new SearchOptions(SearchOptions.TYPE_REGULAR_EXPRESSION, false);
    private static final SearchOptions REGEX_CI = new SearchOptions(SearchOptions.TYPE_REGULAR_EXPRESSION, true);

    @Test
    public void replaceCurrentAndReplaceAllAcceptEmptyReplacement() {
        CodeEditorReplacementPolicy.Result current = CodeEditorReplacementPolicy.replaceCurrent(
                "alpha beta alpha", 0, 5, "alpha", "", NORMAL);
        assertTrue(current.valid);
        assertEquals(1, current.replacedCount);
        assertEquals(" beta alpha", current.text);
        assertEquals(0, current.newCursorOffset);

        CodeEditorReplacementPolicy.Result all = CodeEditorReplacementPolicy.replaceAll(
                "alpha beta alpha", "alpha", "", NORMAL);
        assertTrue(all.valid);
        assertEquals(2, all.replacedCount);
        assertEquals(" beta ", all.text);

        CodeEditorReplacementPolicy.Result regexAll = CodeEditorReplacementPolicy.replaceAll(
                "a1 b22 c333", "\\d+", "", REGEX);
        assertTrue(regexAll.valid);
        assertEquals(3, regexAll.replacedCount);
        assertEquals("a b c", regexAll.text);
    }

    @Test
    public void numberedCaptureGroupsAndOptionalGroupsExpandDeterministically() {
        CodeEditorReplacementPolicy.Result all = CodeEditorReplacementPolicy.replaceAll(
                "key=val\nfoo=bar", "(\\w+)=(\\w+)", "$2:$1 ($0)", REGEX);
        assertTrue(all.valid);
        assertEquals(2, all.replacedCount);
        assertEquals("val:key (key=val)\nbar:foo (foo=bar)", all.text);

        // Optional unmatched group expands to empty string rather than "null"
        CodeEditorReplacementPolicy.Result optional = CodeEditorReplacementPolicy.replaceAll(
                "item1 item", "item(\\d)?", "[$1]", REGEX);
        assertTrue(optional.valid);
        assertEquals(2, optional.replacedCount);
        assertEquals("[1] []", optional.text);
    }

    @Test
    public void multilineCaretAndDollarMatchEveryLineIncludingEmptyLines() {
        CodeEditorReplacementPolicy.Result prefix = CodeEditorReplacementPolicy.replaceAll(
                "first\n\nthird", "^", "> ", REGEX);
        assertTrue(prefix.valid);
        assertEquals(3, prefix.replacedCount);
        assertEquals("> first\n> \n> third", prefix.text);

        CodeEditorReplacementPolicy.Result suffix = CodeEditorReplacementPolicy.replaceAll(
                "one\ntwo", "$", ";", REGEX);
        assertTrue(suffix.valid);
        assertEquals(2, suffix.replacedCount);
        assertEquals("one;\ntwo;", suffix.text);
    }

    @Test
    public void zeroWidthMatchesAdvanceWithoutLooping() {
        CodeEditorReplacementPolicy.Result lookahead = CodeEditorReplacementPolicy.replaceAll(
                "a1b2", "(?=\\d)", "-", REGEX);
        assertTrue(lookahead.valid);
        assertEquals(2, lookahead.replacedCount);
        assertEquals("a-1b-2", lookahead.text);

        // Zero-width match via replaceCurrent at cursor 0
        CodeEditorReplacementPolicy.Result currentCaret = CodeEditorReplacementPolicy.replaceCurrent(
                "line1\nline2", 0, 0, "^", "# ", REGEX);
        assertTrue(currentCaret.valid);
        assertEquals(1, currentCaret.replacedCount);
        assertEquals("# line1\nline2", currentCaret.text);
        assertEquals(2, currentCaret.newCursorOffset);

        // Next zero-width match starting on line 2
        CodeEditorReplacementPolicy.Result secondCaret = CodeEditorReplacementPolicy.replaceCurrent(
                "# line1\nline2", 2, 2, "^", "# ", REGEX);
        assertTrue(secondCaret.valid);
        assertEquals(1, secondCaret.replacedCount);
        assertEquals("# line1\n# line2", secondCaret.text);

        // Repeated replaceCurrent on `$` advances across lines instead of looping on line 1
        CodeEditorReplacementPolicy.Result dollar1 = CodeEditorReplacementPolicy.replaceCurrent(
                "one\ntwo", 0, 0, "$", ";", REGEX);
        assertTrue(dollar1.valid);
        assertEquals("one;\ntwo", dollar1.text);
        CodeEditorReplacementPolicy.Result dollar2 = CodeEditorReplacementPolicy.replaceCurrent(
                dollar1.text, dollar1.newCursorOffset, dollar1.newCursorOffset, "$", ";", REGEX);
        assertTrue(dollar2.valid);
        assertEquals("one;\ntwo;", dollar2.text);

        // Repeated replaceCurrent on lookahead `(?=\d)` advances past the matched digit
        CodeEditorReplacementPolicy.Result look1 = CodeEditorReplacementPolicy.replaceCurrent(
                "a1b2", 0, 0, "(?=\\d)", "-", REGEX);
        assertTrue(look1.valid);
        assertEquals("a-1b2", look1.text);
        CodeEditorReplacementPolicy.Result look2 = CodeEditorReplacementPolicy.replaceCurrent(
                look1.text, look1.newCursorOffset, look1.newCursorOffset, "(?=\\d)", "-", REGEX);
        assertTrue(look2.valid);
        assertEquals("a-1b-2", look2.text);

        // Repeated replaceCurrent on `^` with empty replacement advances to the next line
        CodeEditorReplacementPolicy.Result empty1 = CodeEditorReplacementPolicy.replaceCurrent(
                "one\ntwo", 0, 0, "^", "", REGEX);
        assertTrue(empty1.valid);
        assertEquals(0, empty1.matchStart);
        assertEquals(1, empty1.newCursorOffset);
        CodeEditorReplacementPolicy.Result empty2 = CodeEditorReplacementPolicy.replaceCurrent(
                empty1.text, empty1.newCursorOffset, empty1.newCursorOffset, "^", "", REGEX);
        assertTrue(empty2.valid);
        assertEquals(4, empty2.matchStart);
    }

    @Test
    public void escapedReplacementTextWorksInRegexAndLiteralModes() {
        CodeEditorReplacementPolicy.Result regexEscaped = CodeEditorReplacementPolicy.replaceAll(
                "price=50", "price=(\\d+)", "\\$$1\\t\\\\ok\\n", REGEX);
        assertTrue(regexEscaped.valid);
        assertEquals(1, regexEscaped.replacedCount);
        assertEquals("$50\t\\ok\n", regexEscaped.text);

        // In normal (non-regex) mode, $1 and backslashes are treated literally
        CodeEditorReplacementPolicy.Result literal = CodeEditorReplacementPolicy.replaceAll(
                "COST", "cost", "$1\\n", NORMAL_CI);
        assertTrue(literal.valid);
        assertEquals(1, literal.replacedCount);
        assertEquals("$1\\n", literal.text);
    }

    @Test
    public void invalidRegexAndInvalidReplacementDoNotModifyDocument() {
        String original = "keep this untouched";

        CodeEditorReplacementPolicy.Result badPatternCurrent = CodeEditorReplacementPolicy.replaceCurrent(
                original, 0, 4, "[unclosed", "x", REGEX);
        assertFalse(badPatternCurrent.valid);
        assertNotNull(badPatternCurrent.errorMessage);
        assertEquals(original, badPatternCurrent.text);
        assertEquals(0, badPatternCurrent.replacedCount);

        CodeEditorReplacementPolicy.Result badPatternAll = CodeEditorReplacementPolicy.replaceAll(
                original, "(unterminated", "", REGEX);
        assertFalse(badPatternAll.valid);
        assertNotNull(badPatternAll.errorMessage);
        assertEquals(original, badPatternAll.text);

        CodeEditorReplacementPolicy.Result badGroup = CodeEditorReplacementPolicy.replaceAll(
                original, "(keep)", "$2", REGEX);
        assertFalse(badGroup.valid);
        assertNotNull(badGroup.errorMessage);
        assertEquals(original, badGroup.text);

        CodeEditorReplacementPolicy.Result trailingSlash = CodeEditorReplacementPolicy.replaceAll(
                original, "keep", "bad\\", REGEX);
        assertFalse(trailingSlash.valid);
        assertNotNull(trailingSlash.errorMessage);
        assertEquals(original, trailingSlash.text);

        CodeEditorReplacementPolicy.Result bareDollar = CodeEditorReplacementPolicy.replaceAll(
                original, "keep", "$x", REGEX);
        assertFalse(bareDollar.valid);
        assertNotNull(bareDollar.errorMessage);
        assertEquals(original, bareDollar.text);

        assertNotNull(CodeEditorReplacementPolicy.validatePattern("[unclosed", REGEX));
        assertNull(CodeEditorReplacementPolicy.validatePattern("[unclosed", NORMAL));
    }

    @Test
    public void wholeWordAndCaseInsensitiveRegexWorkDeterministically() {
        CodeEditorReplacementPolicy.Result ww = CodeEditorReplacementPolicy.replaceAll(
                "cat scatter cat", "cat", "dog", WHOLE_WORD);
        assertTrue(ww.valid);
        assertEquals(2, ww.replacedCount);
        assertEquals("dog scatter dog", ww.text);

        CodeEditorReplacementPolicy.Result ci = CodeEditorReplacementPolicy.replaceAll(
                "Hello HELLO", "hello", "hi", REGEX_CI);
        assertTrue(ci.valid);
        assertEquals(2, ci.replacedCount);
        assertEquals("hi hi", ci.text);
    }
}
