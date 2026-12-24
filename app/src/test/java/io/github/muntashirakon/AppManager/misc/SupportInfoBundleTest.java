// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.misc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.net.Uri;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;

import io.github.muntashirakon.AppManager.compat.PlatformSupport;
import io.github.muntashirakon.AppManager.compat.SubscriptionManagerCompat;
import io.github.muntashirakon.AppManager.servermanager.AdbFailure;

@RunWith(RobolectricTestRunner.class)
public class SupportInfoBundleTest {
    @Test
    public void buildShareIntentPinsTextStreamGrantAndSubject() {
        Uri uri = Uri.parse("content://io.github.sysadmindoc.AppManagerNG.filecache/support-info/report.txt");

        Intent intent = SupportInfoBundle.buildShareIntent("Support info", uri);

        assertEquals(Intent.ACTION_SEND, intent.getAction());
        assertEquals("text/plain", intent.getType());
        assertEquals("Support info", intent.getStringExtra(Intent.EXTRA_SUBJECT));
        assertEquals(uri, intent.getParcelableExtra(Intent.EXTRA_STREAM));
        assertTrue((intent.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
        assertNotNull(intent.getClipData());
        assertEquals(uri, intent.getClipData().getItemAt(0).getUri());
    }

    @Test
    public void scrubForPublicIssue_masksPackagePathUriEmailAndUidData() {
        String scrubbed = SupportInfoBundle.scrubForPublicIssue(
                "uid=10345 appUid=2000 userId=10 u0_a123 com.example.secret/.Main "
                        + "content://com.android.providers.downloads.documents/document/123 "
                        + "file:///sdcard/Download/private.apk /storage/emulated/0/DCIM/private.jpg "
                        + "person@example.com 123456");

        assertTrue(scrubbed.contains("uid=<redacted>"));
        assertTrue(scrubbed.contains("appUid=<redacted>"));
        assertTrue(scrubbed.contains("userId=<redacted>"));
        assertTrue(scrubbed.contains("u<redacted>"));
        assertTrue(scrubbed.contains("<package>"));
        assertTrue(scrubbed.contains("<email>"));
        assertTrue(scrubbed.contains("<id>"));
        assertFalse(scrubbed.contains("10345"));
        assertFalse(scrubbed.contains("com.example.secret"));
        assertFalse(scrubbed.contains("private.apk"));
        assertFalse(scrubbed.contains("private.jpg"));
        assertFalse(scrubbed.contains("person@example.com"));
    }

    /**
     * Fork issue #12 arrived with every frame reduced to a placeholder, so the report named
     * neither the exception nor a single line of code. This is the raw form the device produced
     * before the scrubber ran: a real inflation failure inside the code editor.
     */
    @Test
    public void scrubForPublicIssue_keepsStackFrameClassNames() {
        String rawTrace = "android.view.InflateException: Binary XML file line #51 in "
                + "io.github.sysadmindoc.AppManagerNG:layout/fragment_code_editor: "
                + "Error inflating class io.github.muntashirakon.AppManager.editor.CodeEditorWidget\n"
                + " Caused by: java.lang.NullPointerException: Attempt to invoke virtual method "
                + "'j$.time.ZoneId java.util.TimeZone.toZoneId()' on a null object reference\n"
                + "   at j$.time.ZoneId.systemDefault(ZoneId.java:12345)\n"
                + "   at io.github.rosemoe.sora.widget.CodeEditor.<init>(CodeEditor.java:51)\n"
                + "   at io.github.muntashirakon.AppManager.editor.CodeEditorWidget.<init>(CodeEditorWidget.java:29)\n"
                + "   at android.view.LayoutInflater.createView(LayoutInflater.java:858)\n"
                + "   at androidx.appcompat.app.AppCompatViewInflater.createView(AppCompatViewInflater.java:193)\n"
                + "   at com.google.android.material.internal.ViewUtils.doOnApplyWindowInsets(ViewUtils.java:107)\n"
                + "   at dalvik.system.VMStack.getThreadStackTrace(Native Method)\n"
                + "   at com.acme.injector.Hook.before(Hook.java:7)\n"
                + " reporter@example.com";

        String scrubbed = SupportInfoBundle.scrubForPublicIssue(rawTrace);

        // The exception and every frame that belongs to the platform, the language runtime, or
        // this application must survive, or the report cannot be acted on.
        assertTrue(scrubbed.contains("android.view.InflateException"));
        assertTrue(scrubbed.contains("java.lang.NullPointerException"));
        assertTrue(scrubbed.contains("j$.time.ZoneId"));
        assertTrue(scrubbed.contains("java.util.TimeZone"));
        assertTrue(scrubbed.contains("android.view.LayoutInflater"));
        assertTrue(scrubbed.contains("androidx.appcompat.app.AppCompatViewInflater"));
        assertTrue(scrubbed.contains("com.google.android.material.internal.ViewUtils"));
        assertTrue(scrubbed.contains("dalvik.system.VMStack"));
        assertTrue(scrubbed.contains("io.github.muntashirakon.AppManager.editor.CodeEditorWidget"));
        assertTrue(scrubbed.contains("io.github.sysadmindoc.AppManagerNG:layout/fragment_code_editor"));
        // A line number is not an identifier, and neither is the source file beside it.
        assertTrue(scrubbed.contains("(ZoneId.java:12345)"));

        // Everything that could name something the user installed is still masked.
        assertFalse(scrubbed.contains("com.acme.injector"));
        assertFalse(scrubbed.contains("io.github.rosemoe"));
        assertFalse(scrubbed.contains("reporter@example.com"));
        assertTrue(scrubbed.contains("<package>"));
        assertTrue(scrubbed.contains("<email>"));
    }

    /**
     * Release builds (R8 in AGP 9.3.3) move renamed classes, androidx ones included, into the
     * unnamed package, so most frames read {@code vd.<init>(SourceFile:653)}, and platform frames end
     * in {@code (Handler.java:958)}. Both used to come out as {@code <package>}, which left the
     * traces posted in #60, #96, #98, #100 and #122 unreadable. These fixtures are those traces as
     * the device printed them: the frames the threads kept are copied as posted, and each masked
     * one is filled in with a class name from the 0.9.0 mapping and the line number the thread
     * kept. Nothing in them can name an installed app, so they must come back unchanged.
     */
    @Test
    public void scrubForPublicIssue_leavesReleaseTracesFromTheTrackerUnchanged() {
        // #122: the one frame that survived the old scrubber was vd.<init>, because "<init>" isn't
        // an identifier the pattern matches
        assertUnchanged("java.nio.charset.CoderMalfunctionError: java.lang.IllegalArgumentException: "
                + "newPosition > limit: (22 > 12)\n"
                + "    at java.nio.charset.CharsetDecoder.decode(CharsetDecoder.java:624)\n"
                + "    at java.nio.charset.CharsetDecoder.decode(CharsetDecoder.java:850)\n"
                + "    at je4.a(SourceFile:45)\n"
                + "    at pe4.b(SourceFile:70)\n"
                + "    at r10.e(SourceFile:110)\n"
                + "    at sb.n(SourceFile:19)\n"
                + "    at vd.<init>(SourceFile:653)\n"
                + "    at nl5.run(SourceFile:55)\n"
                + "    at java.util.concurrent.ThreadPoolExecutor.runWorker(ThreadPoolExecutor.java:1156)\n"
                + "    at java.util.concurrent.ThreadPoolExecutor$Worker.run(ThreadPoolExecutor.java:651)\n"
                + "    at java.lang.Thread.run(Thread.java:1126)\n"
                + "Caused by: java.lang.IllegalArgumentException: newPosition > limit: (22 > 12)\n"
                + "   at java.nio.Buffer.createPositionException(Buffer.java:353)\n"
                + "   at java.nio.ByteBuffer.position(ByteBuffer.java:1651)\n"
                + "   at com.android.icu.charset.CharsetDecoderICU.setPosition(CharsetDecoderICU.java:214)\n"
                + "   at com.android.icu.charset.CharsetDecoderICU.decodeLoop(CharsetDecoderICU.java:161)\n");
        // #96: ART prints a dex-id location for a method R8 encoded by instruction offset
        assertUnchanged("java.lang.IndexOutOfBoundsException: Inconsistency detected. Invalid item "
                + "position 4(offset:-1).state:5 io.github.muntashirakon.widget.RecyclerView{286f98c "
                + "VFED..... .F....ID 0,0-1080,2087 #102000a android:id/list aid=1073741831}, "
                + "adapter:d54@b876f63, layout:io.github.muntashirakon.view.AutoFitGridLayoutManager@14ec6c3, "
                + "context:io.github.muntashirakon.AppManager.profiles.ProfilesActivity@a35a21e\n"
                + "    at ra4.l(dex-id-aa2ea44111c6fdc33f41146120314b0c9a9629cf:1089)\n"
                + "    at dx2.b(dex-id-aa2ea44111c6fdc33f41146120314b0c9a9629cf:6)\n"
                + "    at i72.a(SourceFile:58)\n"
                + "    at androidx.recyclerview.widget.GridLayoutManager.Y0(SourceFile:99)\n"
                + "    at io.github.muntashirakon.view.AutoFitGridLayoutManager.d0(SourceFile:52)\n"
                + "    at android.view.View.layout(View.java:24581)\n"
                + "    at android.widget.FrameLayout.layoutChildren(FrameLayout.java:332)\n"
                + "    at ga4.onLayoutChild(SourceFile:142)\n"
                + "    at androidx.coordinatorlayout.widget.CoordinatorLayout.onLayout(SourceFile:41)\n");
        // #98: jdk.internal frames come first in every ArrayList bounds failure
        assertUnchanged("java.lang.IndexOutOfBoundsException: Index 32 out of bounds for length 0\n"
                + "    at jdk.internal.util.Preconditions.outOfBounds(Preconditions.java:100)\n"
                + "    at jdk.internal.util.Preconditions.outOfBoundsCheckIndex(Preconditions.java:106)\n"
                + "    at jdk.internal.util.Preconditions.checkIndex(Preconditions.java:302)\n"
                + "    at java.util.Objects.checkIndex(Objects.java:371)\n"
                + "    at java.util.ArrayList.get(ArrayList.java:435)\n"
                + "    at zk.L(SourceFile:22)\n"
                + "    at zk.c0(SourceFile:399)\n"
                + "    at android.os.Handler.handleCallback(Handler.java:958)\n"
                + "    at java.lang.reflect.Method.invoke(Native Method)\n"
                + "    at com.android.internal.os.RuntimeInit$MethodAndArgsCaller.run(RuntimeInit.java:573)\n"
                + "    at com.android.internal.os.ZygoteInit.main(ZygoteInit.java:1058)\n");
        // #60 and #100 posted the same trace
        assertUnchanged("java.lang.IllegalStateException: FragmentManager is already executing transactions\n"
                + "    at d02.B(SourceFile:1)\n"
                + "    at d02.D(SourceFile:81)\n"
                + "    at androidx.activity.a.c(SourceFile:42)\n"
                + "    at androidx.fragment.app.a.f(SourceFile:257)\n"
                + "    at ow.k(SourceFile:1010)\n"
                + "    at wz1.run(Unknown Source:4)\n"
                + "    at android.os.Looper.loopOnce(Looper.java:205)\n"
                + "    at android.app.ActivityThread.main(ActivityThread.java:8228)\n");
        // LocalCrashSink scrubs each StackTraceElement on its own, without the "at "
        assertUnchanged("vd.<init>(SourceFile:653)");
        assertUnchanged("d02.B(SourceFile:1)");
        assertUnchanged("android.os.Handler.handleCallback(Handler.java:958)");
    }

    @Test
    public void scrubForPublicIssue_keepsPlatformClassesOutsideJavaAndAndroid() {
        assertUnchanged("org.xmlpull.v1.XmlPullParserException: Unexpected token (position:TEXT @1:2)\n"
                + "    at org.json.JSONObject.getString(JSONObject.java:668)\n"
                + "    at org.xml.sax.helpers.DefaultHandler.fatalError(DefaultHandler.java:410)\n"
                + "    at sun.nio.cs.StreamDecoder.read(StreamDecoder.java:270)\n");
    }

    @Test
    public void scrubForPublicIssue_stillMasksOtherAppsBesideReleaseFrames() {
        String raw = "    at d02.B(SourceFile:1)\n"
                + "    at com.acme.injector.Hook.before(Hook.java:7)\n"
                + "    at com.acme.injector.a.b(SourceFile:3)\n"
                + "11-25 08:55:22.123  1000  1234  1250 I ActivityManager: Start proc 4321:"
                + "com.example.secretbank/u0a245 for service {com.example.secretbank/.SyncService}\n"
                + "11-25 08:55:22.150  1000  1234  1250 W PackageManager: ru.ok removed, ru.ok(x) kept\n";

        String scrubbed = SupportInfoBundle.scrubForPublicIssue(raw);

        assertTrue(scrubbed, scrubbed.contains("at d02.B(SourceFile:1)"));
        // A third-party class keeps its file name, which can't name an app, but not its package
        assertTrue(scrubbed, scrubbed.contains("at <package>(Hook.java:7)"));
        assertTrue(scrubbed, scrubbed.contains("at <package>(SourceFile:3)"));
        assertFalse(scrubbed, scrubbed.contains("com.acme"));
        assertFalse(scrubbed, scrubbed.contains("com.example.secretbank"));
        // A two-part package name is as short as an R8 frame; without a frame location after it,
        // it stays masked
        assertFalse(scrubbed, scrubbed.contains("ru.ok"));
    }

    @Test
    public void crashShareText_keepsReleaseFrames() {
        String report = "java.lang.IllegalStateException: FragmentManager is already executing transactions\n"
                + "    at d02.B(SourceFile:1)\n"
                + "    at android.os.Handler.handleCallback(Handler.java:958)\n"
                + "\nDevice Info:\nApp version: 0.9.0\n";

        String shared = AMExceptionHandler.formatCrashReportForShare(report);

        assertTrue(shared, shared.contains("at d02.B(SourceFile:1)"));
        assertTrue(shared, shared.contains("at android.os.Handler.handleCallback(Handler.java:958)"));
    }

    private static void assertUnchanged(String trace) {
        assertEquals(trace, SupportInfoBundle.scrubForPublicIssue(trace));
    }

    @Test
    public void buildFileName_sanitizesDeviceNameAndUsesUtcTimestamp() {
        String fileName = SupportInfoBundle.buildFileName("Pixel 9/Pro", new Date(0));

        assertEquals("support-info-Pixel_9_Pro-19700101-000000.txt", fileName);
    }

    @Test
    public void formatPreambleForPublicIssueScrubsCallerReport() {
        String preamble = SupportInfoBundle.formatPreambleForPublicIssue(
                "Mode Doctor probe\ncom.example.secret /sdcard/private uid=10345 person@example.com");

        assertTrue(preamble.startsWith("Mode Doctor probe\n"));
        assertTrue(preamble.endsWith("\n\n"));
        assertTrue(preamble.contains("<package>"));
        assertTrue(preamble.contains("<path>"));
        assertTrue(preamble.contains("<email>"));
        assertTrue(preamble.contains("uid=<redacted>"));
        assertFalse(preamble.contains("com.example.secret"));
        assertFalse(preamble.contains("/sdcard/private"));
        assertFalse(preamble.contains("person@example.com"));
        assertFalse(preamble.contains("uid=10345"));
    }

    @Test
    public void formatBundleTextForPublicIssueSanitizesStandaloneLines() {
        assertEquals("'=cmd payload\nplain line",
                SupportInfoBundle.formatBundleTextForPublicIssue("=cmd\tpayload\nplain\rline"));
    }

    @Test
    public void excludedSectionsAreAbsentFromOutput() {
        android.content.Context ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        SupportInfoBundle.SectionOptions options = new SupportInfoBundle.SectionOptions();
        options.includeDevice = false;
        options.includePrivilegeState = false;
        options.includeFeatureFlags = true;
        options.includeCrashSink = false;
        options.includeLogcat = false;

        String text = SupportInfoBundle.buildText(ctx, "2026-06-19T00:00:00Z", null, options);

        assertTrue("Header must always appear", text.contains("AppManagerNG support info"));
        assertFalse("Device section must be excluded", text.contains("Device\n------"));
        assertFalse("Privilege section must be excluded", text.contains("Privilege state"));
        assertTrue("Feature flags section must be included", text.contains("Feature flags"));
        assertFalse("Crash sink section must be excluded", text.contains("Local crash sink"));
        assertFalse("Logcat section must be excluded", text.contains("Scrubbed logcat tail"));
    }

    @Test
    public void allSectionsEnabledIncludesEverything() {
        android.content.Context ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        SupportInfoBundle.SectionOptions options = new SupportInfoBundle.SectionOptions();

        String text = SupportInfoBundle.buildText(ctx, "2026-06-19T00:00:00Z", "test logcat line", options);

        assertTrue(text.contains("Device\n------"));
        assertTrue(text.contains("Privilege state"));
        assertTrue(text.contains("Feature flags"));
        assertTrue(text.contains("Local crash sink"));
        assertTrue(text.contains("Scrubbed logcat tail"));
        assertTrue(text.contains("test logcat line"));
    }

    @Test
    public void privilegeStateNamesTheLastAdbFailureAndNothingAboutTheNetwork() {
        android.content.Context ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        SupportInfoBundle.SectionOptions options = new SupportInfoBundle.SectionOptions();
        options.includeLogcat = false;
        assertTrue(SupportInfoBundle.buildText(ctx, "2026-09-30T00:00:00Z", null, options)
                .contains("Last ADB failure: none\n"));

        AdbFailure.record(AdbFailure.classify(new java.io.IOException("adb 192.168.1.20:37123",
                new java.io.EOFException("192.168.1.20")), false));
        try {
            String text = SupportInfoBundle.buildText(ctx, "2026-09-30T00:00:00Z", null, options);
            assertTrue(text, text.contains("Last ADB failure: UNKNOWN (java.io.EOFException)\n"));
            assertFalse(text.contains("192.168.1.20"));
            assertFalse(text.contains("37123"));
        } finally {
            AdbFailure.clear();
        }
    }

    @Test
    public void deviceSectionClassifiesAMissingSubscriptionService() {
        android.content.Context ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        // Robolectric registers no isub binder, the shape reported in fork issue #18.
        assertNull(SubscriptionManagerCompat.getActiveSubscriptionInfoList());

        String text = SupportInfoBundle.formatBundleTextForPublicIssue(SupportInfoBundle.buildText(
                ctx, "2026-09-26T00:00:00Z", null, new SupportInfoBundle.SectionOptions()));

        assertTrue(text, text.contains("Telephony services: isub unavailable: service not registered"));
    }

    @Test
    public void aTestedVersionGetsNoUntestedLine() {
        StringBuilder sb = new StringBuilder();

        SupportInfoBundle.appendPlatformSupport(sb, PlatformSupport.TESTED_SDK, "REL", Collections.emptyList());

        assertEquals("Tested through: API " + PlatformSupport.TESTED_SDK + "\n"
                + "Hidden API fallbacks: none\n", sb.toString());
    }

    @Test
    public void aNewerVersionAndItsFallbacksAreNamed() {
        StringBuilder sb = new StringBuilder();
        int newer = PlatformSupport.TESTED_SDK + 1;

        SupportInfoBundle.appendPlatformSupport(sb, newer, "REL", Arrays.asList(
                "PackageManagerCompat#getInstalledPackages", "PermissionCompat#getPermissionFlags"));

        String text = SupportInfoBundle.formatBundleTextForPublicIssue(sb.toString());
        assertTrue(text, text.contains("Untested Android: this build was tested through API "
                + PlatformSupport.TESTED_SDK + " and the device runs API " + newer + "\n"));
        assertTrue(text, text.contains("Hidden API fallbacks: PackageManagerCompat#getInstalledPackages, "
                + "PermissionCompat#getPermissionFlags\n"));
    }

    @Test
    public void theDeviceSectionCarriesTheTestedVersion() {
        android.content.Context ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext();

        String text = SupportInfoBundle.formatBundleTextForPublicIssue(SupportInfoBundle.buildText(
                ctx, "2026-11-15T00:00:00Z", null, new SupportInfoBundle.SectionOptions()));

        assertTrue(text, text.contains("Tested through: API " + PlatformSupport.TESTED_SDK + "\n"));
        assertFalse(text, text.contains("Untested Android"));
    }

    @Test
    public void filterOwnAndServerLogLines_dropsOtherAppsAndKeepsOwnUidAndServerLines() {
        int ownUid = 10248; // u0_a248
        String raw = "--------- beginning of main\n"
                + "12-23 21:15:42.100 10248  4321  4350 I AppManager: Own numeric UID log\n"
                + "12-23 21:15:42.101 u0_a248  4321  4350 D BackupOp: Own symbolic UID log\n"
                + "12-23 21:15:42.102 10299  6001  6002 I ContactsApp: Calling Alice Smith on HomeWifi5G\n"
                + "12-23 21:15:42.103 u0_a299  6010  6011 I SearchBox: User searched private medical query\n"
                + "12-23 21:15:42.104 u0_a299  6010  6011 E am      : Flog --> spoofed from another app\n"
                + "12-23 21:15:42.105  1000  1100  1101 I WifiService: Connected to SecretCorpSSID\n"
                + "12-23 21:15:42.106  root  5100  5101 E am      : Flog --> Server started\n"
                + "12-23 21:15:42.107  2000  5200  5201 D CustomTag: Active server PID log\n"
                + "12-23 21:15:42.108  2000  9999  9999 I OtherShellTool: Unrelated shell command output\n"
                + "12-23 21:15:42.109 shell  5100  5101 W IPC     : Error in IPCMain\n"
                + "unparsed stray line with Alice Smith\n";

        String filtered = SupportInfoBundle.filterOwnAndServerLogLines(
                raw, ownUid, Collections.singleton(5200), 120);

        assertTrue(filtered, filtered.contains("Own numeric UID log"));
        assertTrue(filtered, filtered.contains("Own symbolic UID log"));
        assertTrue(filtered, filtered.contains("Flog --> Server started"));
        assertTrue(filtered, filtered.contains("Active server PID log"));
        assertTrue(filtered, filtered.contains("Error in IPCMain"));

        assertFalse("Must drop other app numeric UID", filtered.contains("Alice Smith"));
        assertFalse("Must drop other app Wi-Fi SSID", filtered.contains("HomeWifi5G"));
        assertFalse("Must drop other app symbolic UID", filtered.contains("private medical query"));
        assertFalse("Must reject spoofed server tag from another app UID", filtered.contains("spoofed from another app"));
        assertFalse("Must drop system UID lines", filtered.contains("SecretCorpSSID"));
        assertFalse("Must drop unrelated shell PID/tag lines", filtered.contains("Unrelated shell command output"));
        assertFalse("Must drop unparsed lines", filtered.contains("unparsed stray line"));
    }

    @Test
    public void filterOwnAndServerLogLines_respectsMaxLinesWindowAndWorkProfileUid() {
        int workProfileUid = 10 * 100_000 + 10_000 + 42; // u10_a42
        String raw = "12-23 21:15:42.001 u10_a42 100 101 I NG: line 1\n"
                + "12-23 21:15:42.002 u0_a42  100 101 I OtherUser: wrong user same appId\n"
                + "12-23 21:15:42.003 u10_a42 100 101 I NG: line 2\n"
                + "12-23 21:15:42.004 u10_a42 100 101 I NG: line 3\n";

        String filtered = SupportInfoBundle.filterOwnAndServerLogLines(
                raw, workProfileUid, Collections.emptySet(), 2);

        assertFalse(filtered.contains("wrong user same appId"));
        assertFalse(filtered.contains("line 1"));
        assertTrue(filtered.contains("line 2"));
        assertTrue(filtered.contains("line 3"));
    }
}
