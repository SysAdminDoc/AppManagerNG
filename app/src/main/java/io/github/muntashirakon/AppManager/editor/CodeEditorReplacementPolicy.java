// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.editor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import io.github.rosemoe.sora.widget.EditorSearcher.SearchOptions;

/**
 * App-owned search and replacement policy for the Code Editor.
 *
 * <p>Provides deterministic semantics across API 23+ for empty replacements, numbered capture
 * groups, multiline {@code ^}/{@code $}, zero-width matches, escaped replacement literals, and
 * invalid regex or replacement syntax without mutating the document on error.</p>
 */
public final class CodeEditorReplacementPolicy {

    public static final class Result {
        public final boolean valid;
        @Nullable
        public final String errorMessage;
        @NonNull
        public final String text;
        public final int replacedCount;
        /** Start offset in the original text of a single replacement, or -1 if none / replace-all. */
        public final int matchStart;
        /** End offset in the original text of a single replacement, or -1 if none / replace-all. */
        public final int matchEnd;
        /** Expanded replacement text for a single replacement, or null for replace-all / error / no-match. */
        @Nullable
        public final String singleReplacement;
        /** End offset of the replacement in {@link #text} (for cursor positioning), or -1. */
        public final int newCursorOffset;

        private Result(boolean valid,
                       @Nullable String errorMessage,
                       @NonNull String text,
                       int replacedCount,
                       int matchStart,
                       int matchEnd,
                       @Nullable String singleReplacement,
                       int newCursorOffset) {
            this.valid = valid;
            this.errorMessage = errorMessage;
            this.text = text;
            this.replacedCount = replacedCount;
            this.matchStart = matchStart;
            this.matchEnd = matchEnd;
            this.singleReplacement = singleReplacement;
            this.newCursorOffset = newCursorOffset;
        }

        @NonNull
        static Result error(@NonNull String originalText, @NonNull String message) {
            return new Result(false, message, originalText, 0, -1, -1, null, -1);
        }

        @NonNull
        static Result noMatch(@NonNull String originalText) {
            return new Result(true, null, originalText, 0, -1, -1, null, -1);
        }

        @NonNull
        static Result single(@NonNull String updatedText, int matchStart, int matchEnd,
                             @NonNull String expandedReplacement, int newCursorOffset) {
            return new Result(true, null, updatedText, 1, matchStart, matchEnd,
                    expandedReplacement, newCursorOffset);
        }

        @NonNull
        static Result all(@NonNull String updatedText, int replacedCount) {
            return new Result(true, null, updatedText, replacedCount, -1, -1, null, -1);
        }
    }

    private CodeEditorReplacementPolicy() {
    }

    /**
     * Compiles {@code query} according to {@code options}. Regex mode always enables
     * {@link Pattern#MULTILINE} so {@code ^} and {@code $} match line boundaries.
     */
    @NonNull
    public static Pattern compilePattern(@NonNull String query, @NonNull SearchOptions options)
            throws PatternSyntaxException {
        if (query.isEmpty()) {
            throw new PatternSyntaxException("Empty search query", query, 0);
        }
        int flags = options.caseInsensitive ? (Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE) : 0;
        switch (options.type) {
            case SearchOptions.TYPE_REGULAR_EXPRESSION:
                return Pattern.compile(query, flags | Pattern.MULTILINE);
            case SearchOptions.TYPE_WHOLE_WORD: {
                String quoted = Pattern.quote(query);
                String prefix = isWordChar(query.charAt(0)) ? "\\b" : "";
                String suffix = isWordChar(query.charAt(query.length() - 1)) ? "\\b" : "";
                return Pattern.compile(prefix + quoted + suffix, flags);
            }
            case SearchOptions.TYPE_NORMAL:
            default:
                return Pattern.compile(Pattern.quote(query), flags);
        }
    }

    /**
     * Validates {@code query} and {@code replacement} for {@code options}, returning an error
     * message or {@code null} when valid.
     */
    @Nullable
    public static String validatePattern(@Nullable String query, @NonNull SearchOptions options) {
        if (query == null || query.isEmpty()) {
            return null;
        }
        try {
            compilePattern(query, options);
            return null;
        } catch (PatternSyntaxException e) {
            return e.getDescription() != null ? e.getDescription() : e.getMessage();
        }
    }

    /**
     * Replaces the match at {@code [selectionStart, selectionEnd]} if it matches {@code query},
     * or otherwise the next match at or after {@code selectionStart} (wrapping to the start of the
     * document if needed). Accepts empty {@code replacement} to delete the matched text.
     */
    @NonNull
    public static Result replaceCurrent(@NonNull String text,
                                        int selectionStart,
                                        int selectionEnd,
                                        @Nullable String query,
                                        @Nullable String replacement,
                                        @NonNull SearchOptions options) {
        if (query == null || query.isEmpty()) {
            return Result.noMatch(text);
        }
        String safeReplacement = replacement != null ? replacement : "";
        Pattern pattern;
        try {
            pattern = compilePattern(query, options);
        } catch (PatternSyntaxException e) {
            return Result.error(text, e.getDescription() != null ? e.getDescription() : String.valueOf(e.getMessage()));
        }
        int clampedStart = Math.max(0, Math.min(selectionStart, text.length()));
        int clampedEnd = Math.max(clampedStart, Math.min(selectionEnd, text.length()));
        boolean isRegex = options.type == SearchOptions.TYPE_REGULAR_EXPRESSION;
        if (isRegex) {
            try {
                validateRegexReplacementSyntax(safeReplacement, pattern.matcher("").groupCount());
            } catch (IllegalArgumentException e) {
                return Result.error(text, String.valueOf(e.getMessage()));
            }
        }

        Matcher matcher = pattern.matcher(text);
        int chosenStart = -1;
        int chosenEnd = -1;
        String chosenExpanded = null;

        int firstStart = -1;
        int firstEnd = -1;
        String firstExpanded = null;

        int nextStart = -1;
        int nextEnd = -1;
        String nextExpanded = null;

        int searchFrom = 0;
        while (searchFrom <= text.length() && matcher.find(searchFrom)) {
            int start = matcher.start();
            int end = matcher.end();
            String expanded;
            try {
                expanded = expandReplacement(matcher, safeReplacement, isRegex);
            } catch (IllegalArgumentException e) {
                return Result.error(text, String.valueOf(e.getMessage()));
            }

            if (firstStart < 0) {
                firstStart = start;
                firstEnd = end;
                firstExpanded = expanded;
            }
            if (start == clampedStart && end == clampedEnd) {
                chosenStart = start;
                chosenEnd = end;
                chosenExpanded = expanded;
                break;
            }
            if (nextStart < 0 && start >= clampedStart) {
                nextStart = start;
                nextEnd = end;
                nextExpanded = expanded;
            }
            if (start == end) {
                if (end >= text.length()) {
                    break;
                }
                searchFrom = end + 1;
            } else {
                searchFrom = end;
            }
        }

        if (chosenStart < 0) {
            if (nextStart >= 0) {
                chosenStart = nextStart;
                chosenEnd = nextEnd;
                chosenExpanded = nextExpanded;
            } else if (firstStart >= 0) {
                chosenStart = firstStart;
                chosenEnd = firstEnd;
                chosenExpanded = firstExpanded;
            } else {
                return Result.noMatch(text);
            }
        }

        String nonNullExpanded = Objects.requireNonNull(chosenExpanded);
        String updated = text.substring(0, chosenStart) + nonNullExpanded + text.substring(chosenEnd);
        int newCursorOffset = chosenStart + nonNullExpanded.length();
        if (chosenStart == chosenEnd) {
            // If the same zero-width pattern still matches right at the post-replacement cursor
            // (e.g., `$` with `;`, `(?=\d)` with `-`, `^` with `""`, `\b` with `|`), step past the
            // boundary so repeated Replace progresses instead of looping on the same position.
            Matcher postMatcher = pattern.matcher(updated);
            if (newCursorOffset <= updated.length()
                    && postMatcher.find(newCursorOffset)
                    && postMatcher.start() == newCursorOffset
                    && postMatcher.end() == newCursorOffset) {
                if (newCursorOffset < updated.length()) {
                    if (updated.charAt(newCursorOffset) == '\r'
                            && newCursorOffset + 1 < updated.length()
                            && updated.charAt(newCursorOffset + 1) == '\n') {
                        newCursorOffset += 2;
                    } else {
                        newCursorOffset += 1;
                    }
                } else {
                    newCursorOffset = 0;
                }
            }
        }
        return Result.single(updated, chosenStart, chosenEnd, nonNullExpanded, newCursorOffset);
    }

    /**
     * Replaces every non-overlapping match of {@code query} in {@code text}, including zero-width
     * matches (such as multiline {@code ^} or lookaheads) without looping. Accepts empty
     * {@code replacement} to delete all matched text.
     */
    @NonNull
    public static Result replaceAll(@NonNull String text,
                                    @Nullable String query,
                                    @Nullable String replacement,
                                    @NonNull SearchOptions options) {
        if (query == null || query.isEmpty()) {
            return Result.noMatch(text);
        }
        String safeReplacement = replacement != null ? replacement : "";
        Pattern pattern;
        try {
            pattern = compilePattern(query, options);
        } catch (PatternSyntaxException e) {
            return Result.error(text, e.getDescription() != null ? e.getDescription() : String.valueOf(e.getMessage()));
        }
        boolean isRegex = options.type == SearchOptions.TYPE_REGULAR_EXPRESSION;
        if (isRegex) {
            try {
                validateRegexReplacementSyntax(safeReplacement, pattern.matcher("").groupCount());
            } catch (IllegalArgumentException e) {
                return Result.error(text, String.valueOf(e.getMessage()));
            }
        }

        Matcher matcher = pattern.matcher(text);
        StringBuilder out = new StringBuilder(text.length());
        int lastAppendPos = 0;
        int searchFrom = 0;
        int count = 0;

        while (searchFrom <= text.length() && matcher.find(searchFrom)) {
            int start = matcher.start();
            int end = matcher.end();
            String expanded;
            try {
                expanded = expandReplacement(matcher, safeReplacement, isRegex);
            } catch (IllegalArgumentException e) {
                return Result.error(text, String.valueOf(e.getMessage()));
            }
            out.append(text, lastAppendPos, start);
            out.append(expanded);
            lastAppendPos = end;
            ++count;

            if (start == end) {
                if (end >= text.length()) {
                    break;
                }
                searchFrom = end + 1;
            } else {
                searchFrom = end;
            }
        }

        if (count == 0) {
            return Result.noMatch(text);
        }
        out.append(text, lastAppendPos, text.length());
        return Result.all(out.toString(), count);
    }

    /**
     * Expands {@code replacement} against the current match. In literal/whole-word mode the
     * replacement string is returned verbatim. In regex mode {@code $0}..{@code $N} substitute
     * capture groups (optional unmatched groups expand to {@code ""}) and {@code \$}, {@code \\},
     * {@code \n}, {@code \r}, {@code \t} expand deterministically.
     */
    @NonNull
    static String expandReplacement(@NonNull Matcher matcher,
                                    @NonNull String replacement,
                                    boolean isRegex) {
        if (!isRegex || replacement.isEmpty()) {
            return replacement;
        }
        int groupCount = matcher.groupCount();
        StringBuilder sb = new StringBuilder(replacement.length());
        int len = replacement.length();
        for (int i = 0; i < len; ++i) {
            char c = replacement.charAt(i);
            if (c == '\\') {
                if (i + 1 >= len) {
                    throw new IllegalArgumentException("Trailing backslash in replacement text.");
                }
                char next = replacement.charAt(++i);
                switch (next) {
                    case 'n':
                        sb.append('\n');
                        break;
                    case 'r':
                        sb.append('\r');
                        break;
                    case 't':
                        sb.append('\t');
                        break;
                    case '\\':
                    case '$':
                    default:
                        sb.append(next);
                        break;
                }
            } else if (c == '$') {
                if (i + 1 >= len) {
                    throw new IllegalArgumentException("Illegal trailing '$' in replacement text.");
                }
                char firstDigit = replacement.charAt(i + 1);
                if (firstDigit < '0' || firstDigit > '9') {
                    throw new IllegalArgumentException("Illegal group reference near '$" + firstDigit + "'.");
                }
                int refNum = firstDigit - '0';
                i += 1;
                // Greedy multi-digit group reference matching Java Matcher semantics: absorb
                // subsequent digits only while the resulting group index stays <= groupCount.
                while (i + 1 < len) {
                    char d = replacement.charAt(i + 1);
                    if (d < '0' || d > '9') {
                        break;
                    }
                    int candidate = refNum * 10 + (d - '0');
                    if (candidate > groupCount) {
                        break;
                    }
                    refNum = candidate;
                    ++i;
                }
                if (refNum > groupCount) {
                    throw new IllegalArgumentException("No capturing group " + refNum + " in pattern.");
                }
                String groupValue = matcher.group(refNum);
                if (groupValue != null) {
                    sb.append(groupValue);
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static void validateRegexReplacementSyntax(@NonNull String replacement, int groupCount) {
        int len = replacement.length();
        for (int i = 0; i < len; ++i) {
            char c = replacement.charAt(i);
            if (c == '\\') {
                if (i + 1 >= len) {
                    throw new IllegalArgumentException("Trailing backslash in replacement text.");
                }
                ++i;
            } else if (c == '$') {
                if (i + 1 >= len) {
                    throw new IllegalArgumentException("Illegal trailing '$' in replacement text.");
                }
                char firstDigit = replacement.charAt(i + 1);
                if (firstDigit < '0' || firstDigit > '9') {
                    throw new IllegalArgumentException("Illegal group reference near '$" + firstDigit + "'.");
                }
                int refNum = firstDigit - '0';
                i += 1;
                while (i + 1 < len) {
                    char d = replacement.charAt(i + 1);
                    if (d < '0' || d > '9') {
                        break;
                    }
                    int candidate = refNum * 10 + (d - '0');
                    if (candidate > groupCount) {
                        break;
                    }
                    refNum = candidate;
                    ++i;
                }
                if (refNum > groupCount) {
                    throw new IllegalArgumentException("No capturing group " + refNum + " in pattern.");
                }
            }
        }
    }

    private static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }
}
