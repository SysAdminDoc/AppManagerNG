// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.compat.android17;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import javax.xml.parsers.DocumentBuilderFactory;

public class Android17BehaviorContractTest {
    private static final String ANDROID_NS = "http://schemas.android.com/apk/res/android";

    @Test
    public void manifestDeclaresLocalNetworkPermissionBeforeTarget37() throws Exception {
        Document manifest = parse(findAppProjectDir().resolve("src/main/AndroidManifest.xml"));
        NodeList permissions = manifest.getElementsByTagName("uses-permission");
        boolean found = false;
        for (int i = 0; i < permissions.getLength(); i++) {
            Element permission = (Element) permissions.item(i);
            if ("android.permission.ACCESS_LOCAL_NETWORK".equals(
                    permission.getAttributeNS(ANDROID_NS, "name"))) {
                found = true;
                break;
            }
        }

        assertTrue("Android 17 targetSdk 37 requires ACCESS_LOCAL_NETWORK for wireless ADB discovery",
                found);
    }

    @Test
    public void manifestDeclaresLoopbackInterfacePermissionBeforeTarget37() throws Exception {
        Document manifest = parse(findAppProjectDir().resolve("src/main/AndroidManifest.xml"));
        NodeList permissions = manifest.getElementsByTagName("uses-permission");
        boolean found = false;
        for (int i = 0; i < permissions.getLength(); i++) {
            Element permission = (Element) permissions.item(i);
            if ("android.permission.USE_LOOPBACK_INTERFACE".equals(
                    permission.getAttributeNS(ANDROID_NS, "name"))) {
                found = true;
                break;
            }
        }

        assertTrue("Android 17 targetSdk 37 requires USE_LOOPBACK_INTERFACE for the local loopback server",
                found);
    }

    @Test
    public void localNetworkPermissionRecoveryRequestsRuntimePermissionDirectly() throws Exception {
        Path source = findProjectRoot().resolve(
                "app/src/main/java/io/github/muntashirakon/AppManager/settings/Ops.java");
        String contents = new String(Files.readAllBytes(source), StandardCharsets.UTF_8);

        assertTrue("Android 17 local-network recovery should open the runtime permission sheet",
                contents.contains("ActivityCompat.requestPermissions(activity")
                        && contents.contains("ManifestCompat.permission.ACCESS_LOCAL_NETWORK"));
        assertTrue("Keep app-settings fallback for ROMs that reject the permission request API",
                contents.contains("Settings.ACTION_APPLICATION_DETAILS_SETTINGS"));
    }

    @Test
    public void networkSecurityConfigScopesCleartextToLoopbackOnly() throws Exception {
        Document manifest = parse(findAppProjectDir().resolve("src/main/AndroidManifest.xml"));
        Element application = (Element) manifest.getElementsByTagName("application").item(0);
        assertFalse("Do not reintroduce manifest-wide cleartext; use network security config domains",
                "true".equals(application.getAttributeNS(ANDROID_NS, "usesCleartextTraffic")));

        Document config = parse(findAppProjectDir().resolve("src/main/res/xml/network_security_config.xml"));
        Element baseConfig = (Element) config.getElementsByTagName("base-config").item(0);
        assertEquals("false", baseConfig.getAttribute("cleartextTrafficPermitted"));

        NodeList domainConfigs = config.getElementsByTagName("domain-config");
        Set<String> cleartextDomains = new HashSet<>();
        for (int i = 0; i < domainConfigs.getLength(); i++) {
            Element domainConfig = (Element) domainConfigs.item(i);
            if (!"true".equals(domainConfig.getAttribute("cleartextTrafficPermitted"))) {
                continue;
            }
            NodeList domains = domainConfig.getElementsByTagName("domain");
            for (int j = 0; j < domains.getLength(); j++) {
                cleartextDomains.add(domains.item(j).getTextContent());
            }
        }

        assertEquals("Only same-profile loopback endpoints may retain cleartext", setOf("127.0.0.1", "localhost"),
                cleartextDomains);
    }

    @Test
    public void typefaceStaticFinalReflectionDoesNotWriteBackSystemFontMap() throws Exception {
        Path source = findProjectRoot().resolve(
                "app/src/main/java/io/github/muntashirakon/AppManager/utils/appearance/TypefaceUtil.java");
        String contents = new String(Files.readAllBytes(source), StandardCharsets.UTF_8);

        assertFalse("Android 17 targetSdk 37 rejects Field.set(null, ...) on Typeface.sSystemFontMap",
                contents.contains("field.set(null, allFontsForThisApp)"));
    }

    @Test
    public void rootServiceResourcesStaticFinalHackStaysBelowAndroid17() throws Exception {
        Path source = findProjectRoot().resolve(
                "server/src/main/java/io/github/muntashirakon/AppManager/server/RootServiceMain.java");
        List<String> lines = Files.readAllLines(source, StandardCharsets.UTF_8);

        int writeLine = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).contains("systemResField.set(null, wrapper)")) {
                writeLine = i;
                break;
            }
        }
        assertTrue("Expected the legacy Resources.mSystem write to remain visible to the Android 17 guard",
                writeLine >= 0);

        boolean guarded = false;
        int searchStart = Math.max(0, writeLine - 12);
        for (int i = searchStart; i < writeLine; i++) {
            if (lines.get(i).contains("Build.VERSION.SDK_INT < 37")) {
                guarded = true;
                break;
            }
        }
        assertTrue("Resources.mSystem static-final write must stay gated below Android 17", guarded);
    }

    @Test
    public void messageQueuePrivateImplementationIsNotReflected() throws Exception {
        Path root = findProjectRoot();
        List<String> offenders = new ArrayList<>();
        for (Path sourceRoot : sourceRoots(root)) {
            if (!Files.exists(sourceRoot)) {
                continue;
            }
            try (Stream<Path> stream = Files.walk(sourceRoot)) {
                stream.filter(path -> path.getFileName().toString().endsWith(".java"))
                        .forEach(path -> collectMessageQueueReflectionOffenders(root, path, offenders));
            }
        }
        Collections.sort(offenders);

        assertTrue("Android 17 lock-free MessageQueue can break private-field reflection:\n"
                + String.join("\n", offenders), offenders.isEmpty());
    }

    private static List<Path> sourceRoots(Path root) {
        List<Path> roots = new ArrayList<>();
        roots.add(root.resolve("app/src/main/java"));
        roots.add(root.resolve("libcore/compat/src/main/java"));
        roots.add(root.resolve("libcore/io/src/main/java"));
        roots.add(root.resolve("libcore/ui/src/main/java"));
        roots.add(root.resolve("libserver/src/main/java"));
        roots.add(root.resolve("server/src/main/java"));
        roots.add(root.resolve("hiddenapi/src/main/java"));
        return roots;
    }

    private static void collectMessageQueueReflectionOffenders(Path root,
                                                               Path path,
                                                               List<String> offenders) {
        try {
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (isMessageQueuePrivateImplementationReference(line)) {
                    offenders.add(root.relativize(path) + ":" + (i + 1) + ": " + line.trim());
                }
            }
        } catch (IOException e) {
            offenders.add(root.relativize(path) + ": " + e.getMessage());
        }
    }

    private static boolean isMessageQueuePrivateImplementationReference(String line) {
        return line.contains("MessageQueue.class.getDeclaredField")
                || line.contains("MessageQueue.class.getDeclaredMethod")
                || line.contains("\"mMessages\"")
                || line.contains("\"mIdleHandlers\"")
                || line.contains("\"mBlocked\"")
                || line.contains("\"mQuitting\"")
                || line.contains("\"postSyncBarrier\"")
                || line.contains("\"removeSyncBarrier\"");
    }

    @Test
    public void hiddenApiBypassCallSiteIsDocumented() throws IOException {
        Path source = findProjectRoot().resolve(
                "app/src/main/java/io/github/muntashirakon/AppManager/AppManager.java");
        String contents = new String(Files.readAllBytes(source), StandardCharsets.UTF_8);

        assertTrue("AppManager.attachBaseContext must call HiddenApiBypass for hidden API access",
                contents.contains("HiddenApiBypass.addHiddenApiExemptions"));

        assertTrue("The addHiddenApiExemptions call must have a @SuppressWarnings(\"deprecation\") "
                        + "annotation noting the HiddenApiBypass 6.2+ migration",
                contents.contains("@SuppressWarnings(\"deprecation\")"));
    }

    @Test
    public void noDeprecatedBackgroundActivityLaunchMode() throws IOException {
        Path root = findProjectRoot();
        List<String> offenders = new ArrayList<>();
        for (Path sourceRoot : sourceRoots(root)) {
            if (!Files.exists(sourceRoot)) continue;
            try (Stream<Path> stream = Files.walk(sourceRoot)) {
                stream.filter(path -> path.getFileName().toString().endsWith(".java"))
                        .forEach(path -> {
                            try {
                                List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
                                for (int i = 0; i < lines.size(); i++) {
                                    String line = lines.get(i);
                                    if (line.contains("MODE_BACKGROUND_ACTIVITY_START_ALLOWED")
                                            && !line.trim().startsWith("//")
                                            && !line.trim().startsWith("*")) {
                                        offenders.add(root.relativize(path) + ":" + (i + 1) + ": " + line.trim());
                                    }
                                }
                            } catch (IOException e) {
                                offenders.add(root.relativize(path) + ": " + e.getMessage());
                            }
                        });
            }
        }
        assertTrue("Android 17 deprecates MODE_BACKGROUND_ACTIVITY_START_ALLOWED; "
                        + "use MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE instead:\n"
                        + String.join("\n", offenders),
                offenders.isEmpty());
    }

    @Test
    public void actionSendWithStreamAlwaysGrantsUriPermission() throws IOException {
        Path root = findProjectRoot();
        List<String> offenders = new ArrayList<>();
        for (Path sourceRoot : sourceRoots(root)) {
            if (!Files.exists(sourceRoot)) continue;
            try (Stream<Path> stream = Files.walk(sourceRoot)) {
                stream.filter(path -> path.getFileName().toString().endsWith(".java"))
                        .forEach(path -> {
                            try {
                                List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
                                for (int i = 0; i < lines.size(); i++) {
                                    String line = lines.get(i);
                                    if ((line.contains("EXTRA_STREAM") || line.contains("ACTION_SEND"))
                                            && line.contains("new Intent")) {
                                        boolean hasGrantFlag = false;
                                        for (int j = i; j < Math.min(i + 15, lines.size()); j++) {
                                            if (lines.get(j).contains("FLAG_GRANT_READ_URI_PERMISSION")) {
                                                hasGrantFlag = true;
                                                break;
                                            }
                                        }
                                        if (!hasGrantFlag && !line.trim().startsWith("//") && !line.trim().startsWith("*")) {
                                            boolean hasStream = false;
                                            for (int j = i; j < Math.min(i + 15, lines.size()); j++) {
                                                if (lines.get(j).contains("EXTRA_STREAM") || lines.get(j).contains("ClipData")) {
                                                    hasStream = true;
                                                    break;
                                                }
                                            }
                                            if (hasStream) {
                                                offenders.add(root.relativize(path) + ":" + (i + 1) + ": " + line.trim());
                                            }
                                        }
                                    }
                                }
                            } catch (IOException e) {
                                offenders.add(root.relativize(path) + ": " + e.getMessage());
                            }
                        });
            }
        }
        assertTrue("Android 18 removes implicit URI grants on ACTION_SEND; "
                        + "add FLAG_GRANT_READ_URI_PERMISSION + ClipData:\n"
                        + String.join("\n", offenders),
                offenders.isEmpty());
    }

    @Test
    public void nativeLibrariesUseReadOnlyLoadLibrary() throws IOException {
        // Android 17 targetSdk 37 requires System.load() to reference a read-only file or it
        // throws UnsatisfiedLinkError. NG must load native code via System.loadLibrary(), which
        // resolves the packaged, read-only extracted lib dir — never System.load(<writable path>).
        Path root = findProjectRoot();
        List<String> offenders = new ArrayList<>();
        for (Path sourceRoot : sourceRoots(root)) {
            if (!Files.exists(sourceRoot)) continue;
            try (Stream<Path> stream = Files.walk(sourceRoot)) {
                stream.filter(path -> path.getFileName().toString().endsWith(".java"))
                        .forEach(path -> {
                            try {
                                List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
                                for (int i = 0; i < lines.size(); i++) {
                                    String line = lines.get(i);
                                    if (line.contains("System.load(")
                                            && !line.trim().startsWith("//")
                                            && !line.trim().startsWith("*")) {
                                        offenders.add(root.relativize(path) + ":" + (i + 1) + ": " + line.trim());
                                    }
                                }
                            } catch (IOException e) {
                                offenders.add(root.relativize(path) + ": " + e.getMessage());
                            }
                        });
            }
        }
        assertTrue("Android 17 rejects System.load() on writable .so files; use System.loadLibrary():\n"
                + String.join("\n", offenders), offenders.isEmpty());
    }

    @Test
    public void androidKeyStoreKeyGenerationUsesBoundedFixedAliases() throws IOException {
        // Android 17 targetSdk 37 caps a targeting app at 50,000 AndroidKeyStore keys before
        // ERROR_TOO_MANY_KEYS. NG stays far under it by generating at most one AES key and one
        // legacy RSA wrap key, each keyed to a compile-time-constant alias and guarded so it is
        // generated only once. Pin that shape so no per-item/looped alias generation creeps in.
        Path source = findProjectRoot().resolve(
                "app/src/main/java/io/github/muntashirakon/AppManager/crypto/ks/CompatUtil.java");
        String contents = new String(Files.readAllBytes(source), StandardCharsets.UTF_8);

        assertTrue("AES keystore alias must stay a compile-time constant",
                contents.contains("private static final String AES_LOCAL_PROTECTION_KEY_ALIAS ="));
        assertTrue("RSA wrap keystore alias must stay a compile-time constant",
                contents.contains("private static final String RSA_WRAP_LOCAL_PROTECTION_KEY_ALIAS ="));
        assertTrue("AES keystore generation must target the fixed alias",
                contents.contains("new KeyGenParameterSpec.Builder(AES_LOCAL_PROTECTION_KEY_ALIAS"));
        assertTrue("AES keystore key must be generated only when its fixed alias is absent",
                contents.contains("keyStore.containsAlias(AES_LOCAL_PROTECTION_KEY_ALIAS)"));
    }

    @Test
    public void installedPackageEnumerationHandlesApi37() throws IOException {
        // Android 17 (API 37 / Cinnamon Bun) getInstalledPackages(long,int) returns the paginated
        // PackageInfoList; PackageManagerCompat must route API 37+ through IPackageManagerV37 so the
        // main app list is not empty on Android 17.
        Path source = findProjectRoot().resolve(
                "app/src/main/java/io/github/muntashirakon/AppManager/compat/PackageManagerCompat.java");
        String contents = new String(Files.readAllBytes(source), StandardCharsets.UTF_8);

        assertTrue("Enumeration must gate the API 37 path on VersionCodes.CINNAMON_BUN",
                contents.contains("Build.VERSION.SDK_INT >= VersionCodes.CINNAMON_BUN"));
        assertTrue("API 37 enumeration must cast to IPackageManagerV37 and read the PackageInfoList",
                contents.contains("Refine.<IPackageManagerV37>unsafeCast(pm)")
                        && contents.contains(".getInstalledPackages(flags, userId)"));
    }

    @Test
    public void packageManagerCompatGuardsInstalledListReturnTypeChange() throws IOException {
        Path source = findProjectRoot().resolve(
                "app/src/main/java/io/github/muntashirakon/AppManager/compat/PackageManagerCompat.java");
        String contents = new String(Files.readAllBytes(source), StandardCharsets.UTF_8);

        assertTrue("getInstalled{Packages,Applications} must tolerate the Android 17 return-type"
                        + " change by catching the linkage error and retrying reflectively",
                contents.contains("catch (NoSuchMethodError | AbstractMethodError e)")
                        && contents.contains("invokeListMethodReflectively"));
        assertTrue("The installed list accessors must normalize their result through extractList()"
                        + " so a null/List/ParceledListSlice all populate the app list",
                contents.contains("extractList(result)"));
    }

    private static Set<String> setOf(String... values) {
        Set<String> set = new HashSet<>();
        for (String value : values) {
            set.add(value);
        }
        return set;
    }

    private static Document parse(Path path) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        return factory.newDocumentBuilder().parse(path.toFile());
    }

    private static Path findAppProjectDir() throws IOException {
        return findProjectRoot().resolve("app");
    }

    private static Path findProjectRoot() throws IOException {
        Path cursor = Paths.get("").toAbsolutePath();
        for (int i = 0; i < 8 && cursor != null; i++) {
            if (Files.exists(cursor.resolve("settings.gradle"))
                    && Files.exists(cursor.resolve("app/src/main/AndroidManifest.xml"))) {
                return cursor;
            }
            cursor = cursor.getParent();
        }
        throw new IOException("Could not locate AppManagerNG project root");
    }
}
