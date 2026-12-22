// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.dex;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import androidx.annotation.NonNull;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import io.github.muntashirakon.AppManager.dex.JadxDecompilePolicy.ErrorKind;
import io.github.muntashirakon.AppManager.dex.JadxDecompilePolicy.JadxDecompileException;
import io.github.muntashirakon.AppManager.dex.JadxDecompilePolicy.Limits;
import jadx.api.JadxArgs;
import jadx.api.impl.NoOpCodeCache;

@RunWith(RobolectricTestRunner.class)
public class JadxDecompilePolicyTest {
    private static final String VALID_SMALI =
            ".class public Lcom/example/Hello;\n"
                    + ".super Ljava/lang/Object;\n"
                    + ".method public static greet()I\n"
                    + "    .registers 1\n"
                    + "    const/4 v0, 0x7\n"
                    + "    return v0\n"
                    + ".end method\n";

    @Rule
    public final TemporaryFolder mTempFolder = new TemporaryFolder();

    @Test
    public void safeArgsPinSkipResourcesAndNoFileExport() throws IOException {
        File dex = mTempFolder.newFile("sample.dex");
        JadxArgs args = JadxDecompilePolicy.createSafeArgs(dex);
        assertTrue("GHSA-hvp5-5x4f-33fq requires skipResources(true)", args.isSkipResources());
        assertTrue("Embedded decompilation must not save exported files to disk", args.isSkipFilesSave());
        assertFalse("Gradle project export must remain disabled", args.isExportAsGradleProject());
        assertEquals("JADX worker parallelism must stay bounded to 1 thread", 1, args.getThreadsCount());
        assertEquals(NoOpCodeCache.INSTANCE, args.getCodeCache());
    }

    @Test
    public void validSmaliDecompilesToJava() throws IOException {
        String java = DexUtils.toJavaCode(VALID_SMALI, 23);
        assertTrue("Expected class declaration in decompiled output: " + java, java.contains("class Hello"));
        assertTrue("Expected greet method in decompiled output: " + java, java.contains("greet()"));
    }

    @Test
    public void oversizedDexInputReturnsInputTooLarge() throws IOException {
        File oversized = mTempFolder.newFile("big.dex");
        try (FileOutputStream fos = new FileOutputStream(oversized)) {
            fos.write(new byte[2048]);
        }
        Limits tight = new Limits(1024, 16, 4096, 5_000L, 0L);
        try {
            JadxDecompilePolicy.decompile(oversized, tight);
            fail("Expected INPUT_TOO_LARGE");
        } catch (JadxDecompileException e) {
            assertEquals(ErrorKind.INPUT_TOO_LARGE, e.getKind());
        }
    }

    @Test
    public void oversizedSmaliListReturnsInputTooLarge() throws IOException {
        Limits tight = new Limits(64, 16, 4096, 5_000L, 0L);
        try {
            DexUtils.toJavaCode(Collections.singletonList(VALID_SMALI), 23, tight);
            fail("Expected INPUT_TOO_LARGE");
        } catch (JadxDecompileException e) {
            assertEquals(ErrorKind.INPUT_TOO_LARGE, e.getKind());
        }
    }

    @Test
    public void tooManySmaliClassesReturnsTooManyClasses() throws IOException {
        Limits tight = new Limits(1024 * 1024, 2, 4096, 5_000L, 0L);
        List<String> three = new ArrayList<>();
        three.add(VALID_SMALI);
        three.add(VALID_SMALI);
        three.add(VALID_SMALI);
        try {
            DexUtils.toJavaCode(three, 23, tight);
            fail("Expected TOO_MANY_CLASSES");
        } catch (JadxDecompileException e) {
            assertEquals(ErrorKind.TOO_MANY_CLASSES, e.getKind());
        }
    }

    @Test
    public void oversizedOutputReturnsOutputTooLarge() throws IOException {
        Limits tight = new Limits(1024 * 1024, 16, 10, 5_000L, 0L);
        try {
            DexUtils.toJavaCode(Collections.singletonList(VALID_SMALI), 23, tight);
            fail("Expected OUTPUT_TOO_LARGE");
        } catch (JadxDecompileException e) {
            assertEquals(ErrorKind.OUTPUT_TOO_LARGE, e.getKind());
        }
    }

    @Test
    public void insufficientMemoryHeadroomReturnsLowMemory() throws IOException {
        File dex = mTempFolder.newFile("small.dex");
        try (FileOutputStream fos = new FileOutputStream(dex)) {
            fos.write(new byte[]{0x64, 0x65, 0x78, 0x0A});
        }
        Limits impossibleHeap = new Limits(1024 * 1024, 16, 4096, 5_000L, Long.MAX_VALUE);
        try {
            JadxDecompilePolicy.decompile(dex, impossibleHeap);
            fail("Expected LOW_MEMORY");
        } catch (JadxDecompileException e) {
            assertEquals(ErrorKind.LOW_MEMORY, e.getKind());
        }
    }

    @Test
    public void hungDecompilationTimesOutAndInterruptsWorker() throws IOException, InterruptedException {
        File dex = mTempFolder.newFile("slow.dex");
        try (FileOutputStream fos = new FileOutputStream(dex)) {
            fos.write(new byte[]{0x64, 0x65, 0x78, 0x0A});
        }
        CountDownLatch interrupted = new CountDownLatch(1);
        Limits fastTimeout = new Limits(1024 * 1024, 16, 4096, 150L, 0L);
        try {
            JadxDecompilePolicy.decompile(dex, fastTimeout, () -> false, (file, limits) -> {
                try {
                    Thread.sleep(10_000L);
                } catch (InterruptedException e) {
                    interrupted.countDown();
                    throw e;
                }
                return "unreachable";
            });
            fail("Expected TIMED_OUT");
        } catch (JadxDecompileException e) {
            assertEquals(ErrorKind.TIMED_OUT, e.getKind());
        }
        assertTrue("Worker thread must be interrupted on timeout", interrupted.await(2, TimeUnit.SECONDS));
    }

    @Test
    public void hostCancellationStopsRunningDecompilation() throws IOException, InterruptedException {
        File dex = mTempFolder.newFile("cancel.dex");
        try (FileOutputStream fos = new FileOutputStream(dex)) {
            fos.write(new byte[]{0x64, 0x65, 0x78, 0x0A});
        }
        AtomicBoolean cancelled = new AtomicBoolean(false);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        Limits limits = new Limits(1024 * 1024, 16, 4096, 5_000L, 0L);
        Thread canceller = new Thread(() -> {
            try {
                if (started.await(2, TimeUnit.SECONDS)) {
                    cancelled.set(true);
                }
            } catch (InterruptedException ignore) {
            }
        });
        canceller.start();
        try {
            JadxDecompilePolicy.decompile(dex, limits, cancelled::get, (file, l) -> {
                started.countDown();
                try {
                    Thread.sleep(10_000L);
                } catch (InterruptedException e) {
                    interrupted.countDown();
                    throw e;
                }
                return "unreachable";
            });
            fail("Expected CANCELLED");
        } catch (JadxDecompileException e) {
            assertEquals(ErrorKind.CANCELLED, e.getKind());
        } finally {
            canceller.join(2_000L);
        }
        assertTrue("Worker thread must be interrupted on cancel", interrupted.await(2, TimeUnit.SECONDS));
    }

    @Test
    public void malformedDexAndSmaliAndRecursiveFailureReturnClassifiedErrorsWithoutProcessDeath()
            throws IOException {
        // 1. Corrupt DEX bytes
        File corruptDex = mTempFolder.newFile("corrupt.dex");
        try (FileOutputStream fos = new FileOutputStream(corruptDex)) {
            fos.write("dex\n035\0NOT_A_VALID_DEX_PAYLOAD".getBytes(StandardCharsets.UTF_8));
        }
        try {
            JadxDecompilePolicy.decompile(corruptDex);
            fail("Expected classified error for corrupt DEX");
        } catch (JadxDecompileException e) {
            assertTrue("Expected MALFORMED_INPUT or DECOMPILE_FAILED, got " + e.getKind(),
                    e.getKind() == ErrorKind.MALFORMED_INPUT || e.getKind() == ErrorKind.DECOMPILE_FAILED);
        }

        // 2. Syntax-broken smali
        try {
            DexUtils.toJavaCode(".class public Lbroken; .method ??? invalid", 23);
            fail("Expected MALFORMED_INPUT for broken smali");
        } catch (JadxDecompileException e) {
            assertEquals(ErrorKind.MALFORMED_INPUT, e.getKind());
        }

        // 3. Recursive StackOverflowError inside decompiler must not kill the process
        try {
            JadxDecompilePolicy.decompile(corruptDex, Limits.DEFAULT, () -> false, (file, l) -> {
                throw new StackOverflowError("synthetic deep recursion");
            });
            fail("Expected MALFORMED_INPUT on StackOverflowError");
        } catch (JadxDecompileException e) {
            assertEquals(ErrorKind.MALFORMED_INPUT, e.getKind());
        }

        // 4. Smali entry point must also enforce memory headroom before assembly
        Limits impossibleHeap = new Limits(1024 * 1024, 16, 4096, 5_000L, Long.MAX_VALUE);
        try {
            DexUtils.toJavaCode(Collections.singletonList(VALID_SMALI), 23, impossibleHeap);
            fail("Expected LOW_MEMORY on smali path");
        } catch (JadxDecompileException e) {
            assertEquals(ErrorKind.LOW_MEMORY, e.getKind());
        }

        // 5. Malformed ClassDef RuntimeException during DexPool interning is classified as MALFORMED_INPUT
        com.android.tools.smali.dexlib2.iface.ClassDef badClassDef =
                (com.android.tools.smali.dexlib2.iface.ClassDef)
                        java.lang.reflect.Proxy.newProxyInstance(
                                com.android.tools.smali.dexlib2.iface.ClassDef.class.getClassLoader(),
                                new Class<?>[]{com.android.tools.smali.dexlib2.iface.ClassDef.class},
                                (proxy, method, args) -> {
                                    throw new IllegalStateException("synthetic broken classDef");
                                });
        try {
            DexUtils.toJavaCode(badClassDef, com.android.tools.smali.dexlib2.Opcodes.getDefault());
            fail("Expected MALFORMED_INPUT on broken ClassDef");
        } catch (JadxDecompileException e) {
            assertEquals(ErrorKind.MALFORMED_INPUT, e.getKind());
        }
    }

    @Test
    public void jadxReachableSurfaceContractHoldsAcrossProductionSources() throws IOException {
        File appDir = resolveAppModuleDir();
        File mainJavaDir = new File(appDir, "src/main/java");
        assertTrue("Expected main java dir at " + mainJavaDir, mainJavaDir.isDirectory());

        List<String> violations = new ArrayList<>();
        boolean sawSkipResourcesTrue = false;
        try (Stream<Path> files = Files.walk(mainJavaDir.toPath())) {
            List<Path> javaFiles = new ArrayList<>();
            files.filter(p -> p.toString().endsWith(".java")).forEach(javaFiles::add);
            for (Path javaFile : javaFiles) {
                String content = new String(Files.readAllBytes(javaFile), StandardCharsets.UTF_8);
                String name = javaFile.getFileName().toString();
                if (content.contains("import jadx.")) {
                    if (!"JadxDecompilePolicy.java".equals(name)) {
                        violations.add("Unexpected JADX import outside JadxDecompilePolicy: " + javaFile);
                    } else if (content.contains("setSkipResources(true)")) {
                        sawSkipResourcesTrue = true;
                    }
                }
                if (content.contains("jadx.gui.")
                        || content.contains("setSkipResources(false)")
                        || content.contains("setExportAsGradleProject(true)")
                        || content.contains("decompiler.save(")
                        || content.contains("decompiler.saveSources(")
                        || content.contains("decompiler.saveResources(")) {
                    violations.add("Forbidden JADX export/GUI/resource call in " + javaFile);
                }
            }
        }
        assertTrue("JadxDecompilePolicy must explicitly set skipResources(true)", sawSkipResourcesTrue);

        File buildGradle = new File(appDir, "build.gradle");
        String gradleText = new String(Files.readAllBytes(buildGradle.toPath()), StandardCharsets.UTF_8);
        assertFalse("app/build.gradle must not depend on jadx-gui", gradleText.contains("jadx-gui"));
        assertFalse("app/build.gradle must not depend on jadx-cli", gradleText.contains("jadx-cli"));
        assertTrue("JADX surface contract violations: " + violations, violations.isEmpty());
    }

    @NonNull
    private static File resolveAppModuleDir() {
        File direct = new File("src/main/java");
        if (direct.isDirectory()) {
            return new File(".");
        }
        File nested = new File("app/src/main/java");
        if (nested.isDirectory()) {
            return new File("app");
        }
        throw new AssertionError("Could not locate app/src/main/java from " + new File(".").getAbsolutePath());
    }
}
