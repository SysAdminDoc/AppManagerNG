// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.misc;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.muntashirakon.AppManager.BuildConfig;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.compat.HiddenApiFallbacks;
import io.github.muntashirakon.AppManager.compat.PlatformSupport;
import io.github.muntashirakon.AppManager.compat.SubscriptionManagerCompat;
import io.github.muntashirakon.AppManager.fm.FmProvider;
import io.github.muntashirakon.AppManager.ipc.LocalServices;
import io.github.muntashirakon.AppManager.runner.RootManagerInfo;
import io.github.muntashirakon.AppManager.runner.Runner;
import io.github.muntashirakon.AppManager.self.SelfBatteryOptimization;
import io.github.muntashirakon.AppManager.self.filecache.FileCache;
import io.github.muntashirakon.AppManager.server.common.Constants;
import io.github.muntashirakon.AppManager.servermanager.AdbFailure;
import io.github.muntashirakon.AppManager.servermanager.LocalServer;
import io.github.muntashirakon.AppManager.settings.FeatureController;
import io.github.muntashirakon.AppManager.settings.Ops;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.shizuku.ShizukuBridge;
import io.github.muntashirakon.AppManager.utils.AppPref;
import io.github.muntashirakon.AppManager.utils.ExportTextUtils;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;

public final class SupportInfoBundle {
    private static final int LOGCAT_TAIL_LINES = 120;
    private static final int LOGCAT_FETCH_LINES = 2000;
    private static final String UNKNOWN = "unknown";
    private static final String REDACTED = "<redacted>";

    /** Matches a {@code logcat -v threadtime -v uid} line: date time uid pid tid level tag: msg. */
    private static final Pattern LOGCAT_THREADTIME_UID_LINE = Pattern.compile(
            "^\\d{2}-\\d{2}\\s+\\d{2}:\\d{2}:\\d{2}\\.\\d{3,6}\\s+(\\S+)\\s+(\\d+)\\s+\\d+\\s+[VDIWEFAS]\\s+([^:]*?):\\s?(.*)$");

    /** Symbolic Android app UID as printed by {@code logcat -v uid}, e.g. {@code u0_a248}. */
    private static final Pattern SYMBOLIC_APP_UID = Pattern.compile("^u(\\d+)_a(\\d+)$");
    private static final int PER_USER_RANGE = 100_000;
    private static final int FIRST_APPLICATION_UID = 10_000;

    private static final Set<String> OWN_SERVER_TAGS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            Constants.SERVER_NAME,
            "AMService",
            "RootServiceServer",
            "PermissionWatchRelay",
            "FileSystemManager"
    )));

    private static final Pattern DOTTED_IDENTIFIER = Pattern.compile(
            "\\b[a-zA-Z][a-zA-Z0-9_$]*(?:\\.[a-zA-Z_$][a-zA-Z0-9_$]*){1,}\\b");

    /**
     * A source file as a stack frame names it: {@code View.java}, {@code Hook.kt}. It is the name of
     * a class file, so it can't name an installed package even when the class beside it does.
     */
    private static final Pattern FRAME_SOURCE_FILE = Pattern.compile("[\\w$]+\\.(?:java|kt)");

    /**
     * A class renamed by R8. AGP 9 release builds move these into the unnamed package, so a frame
     * reads {@code x81.d(SourceFile:58)} or {@code sg$a.onLayoutChild(SourceFile:142)}: a one to
     * three character class, optional inner classes, and a method. It is kept only when a frame
     * location follows, so a short package name in a log line ({@code ru.ok}) is still masked.
     */
    private static final Pattern R8_FRAME_METHOD = Pattern.compile(
            "[a-z][a-z0-9]{0,2}(?:\\$[\\w$]+)*\\.[\\w$]+");

    /**
     * The location part of a stack frame as ART prints it for release and platform code.
     */
    private static final Pattern FRAME_LOCATION = Pattern.compile("\\((?:Native Method"
            + "|Unknown Source(?::\\d+)?"
            + "|SourceFile(?::\\d+)?"
            + "|[\\w$]+\\.(?:java|kt)(?::\\d+)?"
            + "|(?:dex|r8-map)-id-[0-9a-f]+(?::\\d+)?)\\)");

    /**
     * Namespaces that cannot name an app the user installed. This fork's source namespace
     * ({@code io.github.muntashirakon.}) and its install identity ({@code io.github.sysadmindoc.})
     * are different strings, and a debug build appends a suffix to the latter, so the vendor
     * prefixes are listed here rather than derived from the application id alone.
     */
    private static final String[] KEPT_IDENTIFIER_PREFIXES = {
            "android.",
            "androidx.",
            "com.android.",
            "com.google.android.material.",
            "dalvik.",
            "io.github.muntashirakon.",
            "io.github.sysadmindoc.",
            "j$.",
            "java.",
            "javax.",
            "jdk.",
            "kotlin.",
            "kotlinx.",
            "libcore.",
            // Platform APIs outside java and android: a manifest or JSON failure names these
            "org.apache.http.",
            "org.json.",
            "org.w3c.dom.",
            "org.xml.sax.",
            "org.xmlpull.v1.",
            "sun.",
    };

    public static final class SectionOptions {
        public boolean includeDevice = true;
        public boolean includePrivilegeState = true;
        public boolean includeFeatureFlags = true;
        public boolean includeCrashSink = true;
        public boolean includeLogcat = true;
    }

    private SupportInfoBundle() {
    }

    @WorkerThread
    @NonNull
    public static Path writeTextBundle(@NonNull Context context) throws IOException {
        return writeTextBundle(context, null, new SectionOptions());
    }

    @WorkerThread
    @NonNull
    public static Path writeTextBundle(@NonNull Context context, @Nullable CharSequence preamble) throws IOException {
        return writeTextBundle(context, preamble, new SectionOptions());
    }

    @WorkerThread
    @NonNull
    public static Path writeTextBundle(@NonNull Context context, @Nullable CharSequence preamble,
                                       @NonNull SectionOptions sections) throws IOException {
        Date now = new Date();
        String text = formatBundleTextForPublicIssue(
                buildText(context.getApplicationContext(), formatUtc(now),
                        sections.includeLogcat ? readScrubbedLogcatTail() : null, sections));
        File dir = FileCache.getGlobalFileCache().createCachedDir("support-info");
        File file = new File(dir, buildFileName(Build.DEVICE, now));
        try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
            writer.write(formatPreambleForPublicIssue(preamble));
            writer.write(text);
        }
        return Paths.get(file);
    }

    @NonNull
    public static Intent buildShareIntent(@NonNull Context context, @NonNull Path bundlePath) {
        Uri uri = FmProvider.getContentUri(bundlePath);
        return buildShareIntent(context.getString(R.string.support_info_bundle_subject), uri);
    }

    @VisibleForTesting
    @NonNull
    static Intent buildShareIntent(@NonNull CharSequence subject, @NonNull Uri uri) {
        Intent intent = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, subject)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri("", uri));
        return intent;
    }

    /**
     * The Android version this build was tested through, a line when the device runs a newer one, and the
     * hidden-API calls that fell back in this process.
     */
    @VisibleForTesting
    static void appendPlatformSupport(@NonNull StringBuilder sb, int sdkInt, @Nullable String codename,
                                      @NonNull List<String> fallbacks) {
        appendLine(sb, "Tested through", "API " + PlatformSupport.TESTED_SDK);
        String untested = PlatformSupport.describeUntested(sdkInt, codename);
        if (untested != null) {
            appendLine(sb, "Untested Android", untested);
        }
        appendLine(sb, "Hidden API fallbacks", fallbacks.isEmpty() ? "none" : TextUtils.join(", ", fallbacks));
    }

    @WorkerThread
    @NonNull
    @VisibleForTesting
    static String buildText(@NonNull Context context,
                            @NonNull String timestampUtc,
                            @Nullable String scrubbedLogcatTail,
                            @NonNull SectionOptions sections) {
        StringBuilder sb = new StringBuilder();
        sb.append("AppManagerNG support info").append('\n');
        sb.append("=========================").append('\n');
        appendLine(sb, "Generated UTC", timestampUtc);
        appendLine(sb, "App version", BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")");
        appendLine(sb, "Build flavor", emptyToUnknown(BuildConfig.FLAVOR));
        appendLine(sb, "Build type", BuildConfig.BUILD_TYPE);
        sb.append('\n');

        if (sections.includeDevice) {
            sb.append("Device").append('\n');
            sb.append("------").append('\n');
            appendLine(sb, "Manufacturer", Build.MANUFACTURER);
            appendLine(sb, "Brand", Build.BRAND);
            appendLine(sb, "Model", Build.MODEL);
            appendLine(sb, "Product/device", Build.PRODUCT + "/" + Build.DEVICE);
            appendLine(sb, "Android", Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
            appendPlatformSupport(sb, Build.VERSION.SDK_INT, Build.VERSION.CODENAME, HiddenApiFallbacks.getMembers());
            appendLine(sb, "Security patch", getSecurityPatch());
            appendLine(sb, "Build ID", Build.ID);
            appendLine(sb, "Incremental", Build.VERSION.INCREMENTAL);
            appendLine(sb, "ABIs", Arrays.toString(Build.SUPPORTED_ABIS));
            appendLine(sb, "LineageOS", SystemProperties.get("ro.lineage.version", UNKNOWN));
            appendLine(sb, "One UI", SystemProperties.get("ro.build.version.oneui", UNKNOWN));
            appendLine(sb, "MIUI/HyperOS", firstKnown(
                    SystemProperties.get("ro.mi.os.version.name", ""),
                    SystemProperties.get("ro.miui.ui.version.name", "")));
            appendLine(sb, "Telephony services", SubscriptionManagerCompat.describeServiceAvailability());
            sb.append('\n');
        }

        if (sections.includePrivilegeState) {
            sb.append("Privilege state").append('\n');
            sb.append("---------------").append('\n');
            appendLine(sb, "Configured mode", Ops.getMode());
            appendLine(sb, "Inferred mode", Ops.getInferredMode(ReportLocale.english(context)).toString());
            appendLine(sb, "Working UID", REDACTED);
            appendLine(sb, "App UID", REDACTED);
            appendLine(sb, "Remote server alive", String.valueOf(LocalServer.alive(context)));
            appendLine(sb, "Remote services alive", String.valueOf(LocalServices.alive()));
            AdbFailure adbFailure = AdbFailure.getLast();
            // A code, and a class name only when there is no code for it
            appendLine(sb, "Last ADB failure", adbFailure != null ? adbFailure.describe() : "none");
            appendRootManager(context, sb);
            appendLine(sb, "Shizuku manager", emptyToUnknown(ShizukuBridge.getInstalledVersionName(context)));
            appendLine(sb, "Shizuku binder alive", String.valueOf(ShizukuBridge.isBinderAlive()));
            appendLine(sb, "Shizuku API", String.valueOf(ShizukuBridge.getVersionOrZero()));
            appendLine(sb, "Shizuku permission", String.valueOf(ShizukuBridge.hasPermission()));
            appendLine(sb, "Shizuku service UID", REDACTED);
            appendLine(sb, "Battery optimization exempt",
                    SelfBatteryOptimization.isSupported() ? String.valueOf(SelfBatteryOptimization.isExempt(context)) : "unsupported");
            appendLine(sb, "Last LocalServer bootstrap signature",
                    scrubForPublicIssue(emptyToUnknown(LocalServer.getLastBootstrapSignature())));
            sb.append('\n');
        }

        if (sections.includeFeatureFlags) {
            sb.append("Feature flags").append('\n');
            sb.append("-------------").append('\n');
            appendLine(sb, "Raw flags", "0x" + Integer.toHexString(AppPref.getInt(AppPref.PrefKey.PREF_ENABLED_FEATURES_INT)));
            appendLine(sb, "Optional network features available",
                    String.valueOf(FeatureController.areOptionalNetworkFeaturesAvailable()));
            appendLine(sb, "Internet", enabled(FeatureController.isInternetEnabled()));
            appendLine(sb, "VirusTotal", enabled(FeatureController.isVirusTotalEnabled()));
            appendLine(sb, "Installer", enabled(FeatureController.isInstallerEnabled()));
            appendLine(sb, "Scanner", enabled(FeatureController.isScannerEnabled()));
            appendLine(sb, "Log viewer", enabled(FeatureController.isLogViewerEnabled()));
            appendLine(sb, "Usage access", enabled(FeatureController.isUsageAccessEnabled()));
            appendLine(sb, "Terminal", enabled(FeatureController.isTerminalEnabled()));
            sb.append('\n');
        }

        if (sections.includeCrashSink) {
            sb.append("Local crash sink").append('\n');
            sb.append("----------------").append('\n');
            appendLine(sb, "Enabled", String.valueOf(Prefs.Privacy.isLocalCrashSinkEnabled()));
            sb.append(LocalCrashSink.buildSupportSummary(context));
            sb.append('\n');
        }

        if (sections.includeLogcat && scrubbedLogcatTail != null) {
            sb.append("Scrubbed logcat tail").append('\n');
            sb.append("--------------------").append('\n');
            sb.append(scrubbedLogcatTail);
            if (!scrubbedLogcatTail.endsWith("\n")) {
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    private static void appendRootManager(@NonNull Context context, @NonNull StringBuilder sb) {
        RootManagerInfo rootManagerInfo = RootManagerInfo.detect(context);
        appendLine(sb, "Root manager", emptyToUnknown(rootManagerInfo.displayName()));
        appendLine(sb, "Root manager source", rootManagerInfo.source.name());
        appendLine(sb, "ZygiskNext marker", String.valueOf(rootManagerInfo.zygiskNextPresent));
        appendLine(sb, "Sui marker", String.valueOf(rootManagerInfo.suiPresent));
    }

    @WorkerThread
    @NonNull
    private static String readScrubbedLogcatTail() {
        try {
            Runner.Result result = Runner.runCommand(new String[]{
                    "logcat", "-d", "-t", String.valueOf(LOGCAT_FETCH_LINES),
                    "-v", "threadtime", "-v", "uid", "-b", "default"
            });
            if (result.isSuccessful()) {
                Set<Integer> serverPids = discoverOwnServerPids();
                String filtered = filterOwnAndServerLogLines(
                        result.getOutput(), Process.myUid(), serverPids, LOGCAT_TAIL_LINES);
                if (filtered.isEmpty()) {
                    return "(no AppManagerNG log entries)";
                }
                return scrubForPublicIssue(filtered);
            }
            String stderr = result.getStderr().isEmpty() ? "" : "\n" + TextUtils.join("\n", result.getStderr());
            return "logcat unavailable: exit " + result.getExitCode() + scrubForPublicIssue(stderr);
        } catch (Exception th) {
            return "logcat unavailable: " + th.getClass().getSimpleName();
        }
    }

    @WorkerThread
    @NonNull
    private static Set<Integer> discoverOwnServerPids() {
        if (!Ops.isPrivileged()) {
            return Collections.emptySet();
        }
        try {
            Runner.Result result = Runner.runCommand(new String[]{"pidof", Constants.SERVER_NAME});
            if (!result.isSuccessful()) {
                return Collections.emptySet();
            }
            String out = result.getOutput().trim();
            if (out.isEmpty()) {
                return Collections.emptySet();
            }
            Set<Integer> pids = new HashSet<>();
            for (String token : out.split("\\s+")) {
                try {
                    int pid = Integer.parseInt(token);
                    if (pid > 0) {
                        pids.add(pid);
                    }
                } catch (NumberFormatException ignore) {
                }
            }
            return pids;
        } catch (Exception ignore) {
            return Collections.emptySet();
        }
    }

    /**
     * Retains only {@code logcat -v threadtime -v uid} lines written by AppManagerNG's own UID or
     * AppManagerNG's own privileged server process/tags, dropping every other app's log lines and
     * any unrecognized lines (fail closed) and keeping at most the last {@code maxLines} matches.
     */
    @VisibleForTesting
    @NonNull
    static String filterOwnAndServerLogLines(@Nullable String rawLogcat,
                                             int ownUid,
                                             @Nullable Set<Integer> serverPids,
                                             int maxLines) {
        if (rawLogcat == null || rawLogcat.isEmpty() || maxLines <= 0) {
            return "";
        }
        ArrayDeque<String> kept = new ArrayDeque<>(Math.min(maxLines, 256));
        String[] lines = rawLogcat.split("\\r?\\n");
        for (String line : lines) {
            Matcher m = LOGCAT_THREADTIME_UID_LINE.matcher(line);
            if (!m.matches()) {
                continue;
            }
            String uidToken = m.group(1);
            String pidToken = m.group(2);
            String tag = m.group(3) != null ? m.group(3).trim() : "";
            String message = m.group(4) != null ? m.group(4) : "";
            if (uidToken == null || pidToken == null) {
                continue;
            }
            int pid;
            try {
                pid = Integer.parseInt(pidToken);
            } catch (NumberFormatException e) {
                continue;
            }
            if (!matchesOwnUid(uidToken, ownUid)
                    && !isOwnServerLine(uidToken, pid, tag, message, serverPids)) {
                continue;
            }
            if (kept.size() == maxLines) {
                kept.removeFirst();
            }
            kept.addLast(line);
        }
        if (kept.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String line : kept) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(line);
        }
        return sb.toString();
    }

    private static boolean matchesOwnUid(@NonNull String uidToken, int ownUid) {
        if (uidToken.equals(String.valueOf(ownUid))) {
            return true;
        }
        if (ownUid == 0 && "root".equals(uidToken)) {
            return true;
        }
        if (ownUid == 2000 && "shell".equals(uidToken)) {
            return true;
        }
        Matcher symbolic = SYMBOLIC_APP_UID.matcher(uidToken);
        if (symbolic.matches()) {
            try {
                int userId = Integer.parseInt(symbolic.group(1));
                int appId = Integer.parseInt(symbolic.group(2));
                return userId * PER_USER_RANGE + FIRST_APPLICATION_UID + appId == ownUid;
            } catch (NumberFormatException ignore) {
                return false;
            }
        }
        return false;
    }

    private static boolean isOwnServerLine(@NonNull String uidToken,
                                           int pid,
                                           @NonNull String tag,
                                           @NonNull String message,
                                           @Nullable Set<Integer> serverPids) {
        boolean isPrivilegedUid = "0".equals(uidToken) || "root".equals(uidToken)
                || "2000".equals(uidToken) || "shell".equals(uidToken);
        if (!isPrivilegedUid) {
            return false;
        }
        if (serverPids != null && serverPids.contains(pid)) {
            return true;
        }
        if (OWN_SERVER_TAGS.contains(tag)) {
            return true;
        }
        if ("am".equals(tag) && (message.startsWith("Flog --> ") || message.startsWith("FLog "))) {
            return true;
        }
        return "IPC".equals(tag)
                && (message.contains("IPCMain")
                || message.contains("RootService")
                || message.contains("Failed to create package context as user:"));
    }

    @NonNull
    public static String scrubForPublicIssue(@Nullable String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        String scrubbed = input;
        scrubbed = scrubbed.replaceAll("(?i)\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b", "<email>");
        scrubbed = scrubbed.replaceAll("(?i)\\b(content|file|https?)://\\S+", "$1://<redacted>");
        scrubbed = scrubbed.replaceAll("(?i)\\bpackage:[^\\s]+", "package:<redacted>");
        scrubbed = scrubbed.replaceAll("(?i)(?:/storage/emulated/\\d+|/sdcard|/data/user/\\d+|/data/data|/data/media/\\d+|/mnt/media_rw)/\\S+", "<path>");
        scrubbed = scrubbed.replaceAll("(?i)\\b(appUid|uid|userId|user)\\s*[:=]\\s*\\d+\\b", "$1=<redacted>");
        scrubbed = scrubbed.replaceAll("\\bu\\d+_a\\d+\\b", "u<redacted>");
        scrubbed = maskThirdPartyIdentifiers(scrubbed);
        // Digits after a colon are a line number in a stack frame, not an identifier.
        scrubbed = scrubbed.replaceAll("(?<!:)\\b\\d{5,7}\\b", "<id>");
        return scrubbed;
    }

    /**
     * Replace dotted identifiers that could name an installed third-party package, and leave the
     * ones that cannot.
     *
     * <p>A stack frame is made of platform, language, and application class names. None of those
     * is user data, and without them a crash report is unreadable: it degrades to a column of
     * placeholders that names neither the exception nor a single frame. That is what a report on
     * this fork's own tracker looked like, so the allowlist below is the difference between a
     * report that can be acted on and one that cannot.
     *
     * <p>The pattern accepts {@code $} so that desugared ({@code j$.time.*}) and nested
     * ({@code Outer$Inner}) names match as one token, instead of the leading segment being skipped
     * and the readable tail replaced on its own.
     */
    @NonNull
    private static String maskThirdPartyIdentifiers(@NonNull String input) {
        Matcher matcher = DOTTED_IDENTIFIER.matcher(input);
        StringBuffer out = new StringBuffer(input.length());
        while (matcher.find()) {
            String identifier = matcher.group();
            String replacement = isNonSensitiveIdentifier(identifier)
                    || isStackFrameToken(input, matcher.start(), matcher.end(), identifier)
                    ? identifier : "<package>";
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    /**
     * Whether a dotted token is part of a stack frame rather than a name the user might have
     * installed: the source file inside a frame's parentheses, or an R8-renamed class and method
     * directly followed by a frame location. Release traces are mostly made of these, and masking
     * them leaves nothing to read.
     */
    private static boolean isStackFrameToken(@NonNull String input, int start, int end,
                                             @NonNull String identifier) {
        if (start > 0 && input.charAt(start - 1) == '(' && end < input.length()
                && (input.charAt(end) == ':' || input.charAt(end) == ')')
                && FRAME_SOURCE_FILE.matcher(identifier).matches()) {
            return true;
        }
        if (!R8_FRAME_METHOD.matcher(identifier).matches()) {
            return false;
        }
        Matcher location = FRAME_LOCATION.matcher(input);
        location.region(end, input.length());
        return location.lookingAt();
    }

    private static boolean isNonSensitiveIdentifier(@NonNull String identifier) {
        for (String prefix : KEPT_IDENTIFIER_PREFIXES) {
            if (identifier.startsWith(prefix)) {
                return true;
            }
        }
        return identifier.startsWith(BuildConfig.APPLICATION_ID + ".")
                || identifier.equals(BuildConfig.APPLICATION_ID);
    }

    @VisibleForTesting
    @NonNull
    static String formatPreambleForPublicIssue(@Nullable CharSequence preamble) {
        if (preamble == null || preamble.length() == 0) {
            return "";
        }
        return formatBundleTextForPublicIssue(preamble.toString()) + "\n\n";
    }

    @VisibleForTesting
    @NonNull
    static String formatBundleTextForPublicIssue(@Nullable String text) {
        return ExportTextUtils.toPlainTextReport(scrubForPublicIssue(text));
    }

    @VisibleForTesting
    @NonNull
    static String buildFileName(@Nullable String device, @NonNull Date date) {
        String safeDevice = device == null ? "" : device.replaceAll("[^A-Za-z0-9._-]+", "_");
        if (safeDevice.isEmpty()) {
            safeDevice = "device";
        }
        SimpleDateFormat formatter = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US);
        formatter.setTimeZone(TimeZone.getTimeZone("UTC"));
        return "support-info-" + safeDevice + "-" + formatter.format(date) + ".txt";
    }

    @NonNull
    private static String formatUtc(@NonNull Date date) {
        SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT);
        formatter.setTimeZone(TimeZone.getTimeZone("UTC"));
        return formatter.format(date);
    }

    @NonNull
    private static String getSecurityPatch() {
        return emptyToUnknown(Build.VERSION.SECURITY_PATCH);
    }

    @NonNull
    private static String enabled(boolean enabled) {
        return enabled ? "enabled" : "disabled";
    }

    @NonNull
    private static String firstKnown(@Nullable String first, @Nullable String second) {
        if (first != null && !first.isEmpty()) {
            return first;
        }
        if (second != null && !second.isEmpty()) {
            return second;
        }
        return UNKNOWN;
    }

    @NonNull
    private static String emptyToUnknown(@Nullable String value) {
        return value == null || value.isEmpty() ? UNKNOWN : value;
    }

    private static void appendLine(@NonNull StringBuilder sb, @NonNull String key, @NonNull String value) {
        sb.append(key).append(": ").append(value).append('\n');
    }
}
