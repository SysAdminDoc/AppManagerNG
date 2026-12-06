// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.utils;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

public final class ExportFilenameUtils {
    static final int MAX_FILENAME_BYTES = 240;

    private static final Pattern SAFE_EXTENSION = Pattern.compile("(?:\\.[A-Za-z0-9_-]+)+");
    private static final Pattern UNSAFE_CHARACTERS = Pattern.compile("[^A-Za-z0-9._-]+");
    private static final Pattern EDGE_SEPARATORS = Pattern.compile("^[._-]+|[._-]+$");
    private static final Pattern WINDOWS_RESERVED_NAME = Pattern.compile(
            "(?i)^(?:con|prn|aux|nul|com[1-9]|lpt[1-9])$");

    private ExportFilenameUtils() {
    }

    @NonNull
    public static String buildTimestampedFileName(@NonNull Context context, @NonNull String prefix,
                                                   @NonNull String extension, long timestamp) {
        return buildFileName(prefix + DateUtils.formatDateTime(context, timestamp), extension, prefix);
    }

    @NonNull
    public static String buildFileName(@Nullable String stem, @NonNull String extension,
                                       @NonNull String fallbackStem) {
        return sanitizeBaseName(stem, extension, fallbackStem) + extension;
    }

    @NonNull
    public static String sanitizeBaseName(@Nullable String stem, @NonNull String reservedExtension,
                                          @NonNull String fallbackStem) {
        requireSafeExtension(reservedExtension);
        int maxStemLength = MAX_FILENAME_BYTES - reservedExtension.length();
        if (maxStemLength < 1) {
            throw new IllegalArgumentException("Extension leaves no room for a filename");
        }

        String safeStem = sanitizeComponent(stem);
        if (safeStem.isEmpty()) {
            safeStem = sanitizeComponent(fallbackStem);
        }
        if (safeStem.isEmpty()) {
            safeStem = "export";
        }
        if (WINDOWS_RESERVED_NAME.matcher(safeStem).matches()) {
            safeStem += "_file";
        }
        if (safeStem.length() > maxStemLength) {
            safeStem = safeStem.substring(0, maxStemLength);
        }
        safeStem = EDGE_SEPARATORS.matcher(safeStem).replaceAll("");
        return safeStem.isEmpty() ? "export" : safeStem;
    }

    /**
     * Like {@link #sanitizeBaseName}, but every letter stays, Cyrillic, Chinese and the rest (#44). Only what a
     * file system refuses ({@code / \ : * ? " < > |}), control characters and the invisible direction marks that
     * can hide a file's real extension become "_". Spaces stay; dots, spaces, "_" and "-" are trimmed off the
     * ends, and the name is cut to fit {@link #MAX_FILENAME_BYTES} in UTF-8 between two characters.
     */
    @NonNull
    public static String sanitizeUnicodeBaseName(@Nullable String stem, @NonNull String reservedExtension,
                                                 @NonNull String fallbackStem) {
        requireSafeExtension(reservedExtension);
        int maxStemBytes = MAX_FILENAME_BYTES - reservedExtension.length();
        if (maxStemBytes < 1) {
            throw new IllegalArgumentException("Extension leaves no room for a filename");
        }
        String safeStem = cleanUnicode(stem);
        if (safeStem.isEmpty()) {
            safeStem = cleanUnicode(fallbackStem);
        }
        if (safeStem.isEmpty()) {
            safeStem = "export";
        }
        if (WINDOWS_RESERVED_NAME.matcher(safeStem).matches()) {
            safeStem += "_file";
        }
        safeStem = trimEdges(cutToUtf8Bytes(safeStem, maxStemBytes));
        return safeStem.isEmpty() ? "export" : safeStem;
    }

    @NonNull
    private static String cleanUnicode(@Nullable String component) {
        if (component == null) {
            return "";
        }
        String normalized = Normalizer.normalize(component, Normalizer.Form.NFC);
        StringBuilder sb = new StringBuilder(normalized.length());
        boolean lastReplaced = false;
        for (int i = 0; i < normalized.length(); ) {
            int cp = normalized.codePointAt(i);
            i += Character.charCount(cp);
            if (isRefusedInFileName(cp)) {
                if (!lastReplaced) {
                    sb.append('_');
                }
                lastReplaced = true;
            } else {
                sb.appendCodePoint(cp);
                lastReplaced = false;
            }
        }
        return trimEdges(sb.toString());
    }

    private static boolean isRefusedInFileName(int cp) {
        switch (cp) {
            case '/':
            case '\\':
            case ':':
            case '*':
            case '?':
            case '"':
            case '<':
            case '>':
            case '|':
                return true;
        }
        if (Character.getType(cp) == Character.CONTROL) {
            return true;
        }
        // Direction marks, embeddings, overrides and isolates: "gpj.exe" can show as "exe.jpg"
        return cp == 0x061C || cp == 0x200E || cp == 0x200F || (cp >= 0x202A && cp <= 0x202E)
                || (cp >= 0x2066 && cp <= 0x2069);
    }

    @NonNull
    private static String trimEdges(@NonNull String text) {
        int start = 0;
        int end = text.length();
        while (start < end && isEdgeTrimmed(text.charAt(start))) {
            ++start;
        }
        while (end > start && isEdgeTrimmed(text.charAt(end - 1))) {
            --end;
        }
        return text.substring(start, end);
    }

    private static boolean isEdgeTrimmed(char c) {
        return c == '.' || c == '_' || c == '-' || Character.isWhitespace(c) || Character.isSpaceChar(c);
    }

    @NonNull
    private static String cutToUtf8Bytes(@NonNull String text, int maxBytes) {
        int bytes = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            int size = cp < 0x80 ? 1 : cp < 0x800 ? 2 : cp < 0x10000 ? 3 : 4;
            if (bytes + size > maxBytes) {
                return text.substring(0, i);
            }
            bytes += size;
            i += Character.charCount(cp);
        }
        return text;
    }

    private static void requireSafeExtension(@NonNull String extension) {
        if (!SAFE_EXTENSION.matcher(extension).matches()) {
            throw new IllegalArgumentException(String.format(Locale.ROOT,
                    "Unsafe filename extension: %s", extension));
        }
    }

    @NonNull
    private static String sanitizeComponent(@Nullable String component) {
        if (component == null) {
            return "";
        }
        String normalized = Normalizer.normalize(component, Normalizer.Form.NFKD)
                .replaceAll("\\p{M}+", "");
        return EDGE_SEPARATORS.matcher(
                UNSAFE_CHARACTERS.matcher(normalized).replaceAll("-")).replaceAll("");
    }
}
