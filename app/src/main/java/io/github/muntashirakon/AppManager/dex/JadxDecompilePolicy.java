// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.dex;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.muntashirakon.AppManager.BuildConfig;
import jadx.api.JadxArgs;
import jadx.api.JadxDecompiler;
import jadx.api.JavaClass;
import jadx.api.impl.NoOpCodeCache;

/**
 * Enforces explicit input, output, class-count, time, memory, and cancellation ceilings around
 * embedded JADX class decompilation and pins the reachable JADX surface to single-class DEX
 * loading with resources and file/APK exports disabled.
 */
public final class JadxDecompilePolicy {
    public static final long DEFAULT_MAX_INPUT_BYTES = 4L * 1024L * 1024L;
    public static final int DEFAULT_MAX_CLASS_COUNT = 256;
    public static final int DEFAULT_MAX_OUTPUT_CHARS = 2 * 1024 * 1024;
    public static final long DEFAULT_TIMEOUT_MS = 15_000L;
    public static final long DEFAULT_MIN_AVAILABLE_MEMORY_BYTES = 32L * 1024L * 1024L;

    private static final long CANCEL_POLL_INTERVAL_MS = 50L;

    public enum ErrorKind {
        INPUT_TOO_LARGE,
        TOO_MANY_CLASSES,
        OUTPUT_TOO_LARGE,
        TIMED_OUT,
        LOW_MEMORY,
        CANCELLED,
        MALFORMED_INPUT,
        DECOMPILE_FAILED
    }

    public static final class JadxDecompileException extends IOException {
        @NonNull
        private final ErrorKind mKind;

        public JadxDecompileException(@NonNull ErrorKind kind, @NonNull String message) {
            super(message);
            mKind = kind;
        }

        public JadxDecompileException(@NonNull ErrorKind kind, @NonNull String message, @Nullable Throwable cause) {
            super(message, cause);
            mKind = kind;
        }

        @NonNull
        public ErrorKind getKind() {
            return mKind;
        }
    }

    public static final class Limits {
        public final long maxInputBytes;
        public final int maxClassCount;
        public final int maxOutputChars;
        public final long timeoutMs;
        public final long minAvailableMemoryBytes;

        public static final Limits DEFAULT = new Limits(
                DEFAULT_MAX_INPUT_BYTES,
                DEFAULT_MAX_CLASS_COUNT,
                DEFAULT_MAX_OUTPUT_CHARS,
                DEFAULT_TIMEOUT_MS,
                DEFAULT_MIN_AVAILABLE_MEMORY_BYTES
        );

        public Limits(long maxInputBytes,
                      int maxClassCount,
                      int maxOutputChars,
                      long timeoutMs,
                      long minAvailableMemoryBytes) {
            if (maxInputBytes <= 0 || maxClassCount <= 0 || maxOutputChars <= 0
                    || timeoutMs <= 0 || minAvailableMemoryBytes < 0) {
                throw new IllegalArgumentException("Invalid JADX decompile limits.");
            }
            this.maxInputBytes = maxInputBytes;
            this.maxClassCount = maxClassCount;
            this.maxOutputChars = maxOutputChars;
            this.timeoutMs = timeoutMs;
            this.minAvailableMemoryBytes = minAvailableMemoryBytes;
        }
    }

    interface BoundedDecompileTask {
        @NonNull
        String run() throws Exception;
    }

    @VisibleForTesting
    interface DecompileRunner {
        @NonNull
        String run(@NonNull File dexFile, @NonNull Limits limits) throws Exception;
    }

    @VisibleForTesting
    interface CancellationCheck {
        boolean isCancelled();
    }

    private static final DecompileRunner JADX_RUNNER = JadxDecompilePolicy::decompileWithJadx;

    private JadxDecompilePolicy() {
    }

    /**
     * Builds hardened {@link JadxArgs} for single-unit DEX decompilation.
     *
     * <p>Pinned invariants:
     * <ul>
     *     <li>{@code skipResources(true)} keeps XML/resource parser advisories (GHSA-hvp5-5x4f-33fq)
     *     unreachable on the 1.4.7 Android fork.</li>
     *     <li>{@code skipFilesSave(true)} and {@code exportAsGradleProject(false)} prevent any disk
     *     or APK export output.</li>
     *     <li>{@code threadsCount(1)} and {@link NoOpCodeCache} bound thread and heap usage.</li>
     * </ul>
     */
    @NonNull
    public static JadxArgs createSafeArgs(@NonNull File dexFile) {
        JadxArgs args = new JadxArgs();
        args.setInputFile(dexFile);
        args.setSkipResources(true);
        args.setSkipFilesSave(true);
        args.setExportAsGradleProject(false);
        args.setThreadsCount(1);
        args.setCodeCache(NoOpCodeCache.INSTANCE);
        args.setShowInconsistentCode(true);
        args.setDebugInfo(BuildConfig.DEBUG);
        return args;
    }

    public static void validateSmaliInputs(@NonNull List<String> smaliContents, @NonNull Limits limits)
            throws JadxDecompileException {
        if (smaliContents.isEmpty()) {
            throw new JadxDecompileException(ErrorKind.MALFORMED_INPUT, "No smali sources provided.");
        }
        if (smaliContents.size() > limits.maxClassCount) {
            throw new JadxDecompileException(ErrorKind.TOO_MANY_CLASSES,
                    "Smali source count " + smaliContents.size() + " exceeds limit " + limits.maxClassCount);
        }
        long totalBytes = 0;
        for (String content : smaliContents) {
            if (content == null || content.trim().isEmpty()) {
                throw new JadxDecompileException(ErrorKind.MALFORMED_INPUT, "Empty smali source.");
            }
            totalBytes += content.getBytes(StandardCharsets.UTF_8).length;
            if (totalBytes > limits.maxInputBytes) {
                throw new JadxDecompileException(ErrorKind.INPUT_TOO_LARGE,
                        "Smali input exceeds " + limits.maxInputBytes + " bytes.");
            }
        }
    }

    public static void validateClassCount(int classCount, @NonNull Limits limits) throws JadxDecompileException {
        if (classCount <= 0) {
            throw new JadxDecompileException(ErrorKind.MALFORMED_INPUT, "No classes to decompile.");
        }
        if (classCount > limits.maxClassCount) {
            throw new JadxDecompileException(ErrorKind.TOO_MANY_CLASSES,
                    "Class count " + classCount + " exceeds limit " + limits.maxClassCount);
        }
    }

    @NonNull
    public static String decompile(@NonNull File dexFile) throws JadxDecompileException {
        return decompile(dexFile, Limits.DEFAULT, () -> false, JADX_RUNNER);
    }

    @NonNull
    public static String decompile(@NonNull File dexFile, @NonNull Limits limits) throws JadxDecompileException {
        return decompile(dexFile, limits, () -> false, JADX_RUNNER);
    }

    @VisibleForTesting
    @NonNull
    static String decompile(@NonNull File dexFile,
                            @NonNull Limits limits,
                            @Nullable CancellationCheck cancellationCheck,
                            @NonNull DecompileRunner runner) throws JadxDecompileException {
        validateDexFile(dexFile, limits);
        return runBounded(limits, cancellationCheck, () -> runner.run(dexFile, limits));
    }

    @NonNull
    static String runBounded(@NonNull Limits limits,
                             @Nullable CancellationCheck cancellationCheck,
                             @NonNull BoundedDecompileTask task) throws JadxDecompileException {
        CancellationCheck check = cancellationCheck != null ? cancellationCheck : () -> false;
        checkCancelled(check);
        checkMemoryHeadroom(limits);

        AtomicBoolean workerCancelled = new AtomicBoolean(false);
        ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "jadx-decompile-worker");
            t.setDaemon(true);
            return t;
        });
        Future<String> future = executor.submit(() -> {
            if (workerCancelled.get() || Thread.currentThread().isInterrupted()) {
                throw new JadxDecompileException(ErrorKind.CANCELLED, "Decompilation cancelled.");
            }
            return task.run();
        });
        long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(limits.timeoutMs);
        try {
            while (true) {
                if (Thread.currentThread().isInterrupted() || check.isCancelled()) {
                    workerCancelled.set(true);
                    future.cancel(true);
                    throw new JadxDecompileException(ErrorKind.CANCELLED, "Decompilation cancelled.");
                }
                long remainingNanos = deadlineNanos - System.nanoTime();
                if (remainingNanos <= 0) {
                    workerCancelled.set(true);
                    future.cancel(true);
                    throw new JadxDecompileException(ErrorKind.TIMED_OUT,
                            "Decompilation exceeded " + limits.timeoutMs + " ms ceiling.");
                }
                long waitMs = Math.min(CANCEL_POLL_INTERVAL_MS,
                        Math.max(1L, TimeUnit.NANOSECONDS.toMillis(remainingNanos)));
                try {
                    String code = future.get(waitMs, TimeUnit.MILLISECONDS);
                    if (code == null) {
                        throw new JadxDecompileException(ErrorKind.DECOMPILE_FAILED,
                                "Decompiler returned empty output.");
                    }
                    if (code.length() > limits.maxOutputChars) {
                        throw new JadxDecompileException(ErrorKind.OUTPUT_TOO_LARGE,
                                "Decompiled output length " + code.length()
                                        + " exceeds limit " + limits.maxOutputChars + " chars.");
                    }
                    return code;
                } catch (TimeoutException ignore) {
                    // Continue polling for cancellation or overall deadline.
                } catch (InterruptedException e) {
                    workerCancelled.set(true);
                    future.cancel(true);
                    Thread.currentThread().interrupt();
                    throw new JadxDecompileException(ErrorKind.CANCELLED, "Decompilation interrupted.", e);
                } catch (ExecutionException e) {
                    throw classifyThrowable(e.getCause());
                }
            }
        } finally {
            workerCancelled.set(true);
            future.cancel(true);
            executor.shutdownNow();
        }
    }

    static void validateDexFile(@NonNull File dexFile, @NonNull Limits limits) throws JadxDecompileException {
        if (!dexFile.isFile() || !dexFile.canRead()) {
            throw new JadxDecompileException(ErrorKind.MALFORMED_INPUT, "DEX input file is unreadable.");
        }
        long length = dexFile.length();
        if (length <= 0) {
            throw new JadxDecompileException(ErrorKind.MALFORMED_INPUT, "DEX input file is empty.");
        }
        if (length > limits.maxInputBytes) {
            throw new JadxDecompileException(ErrorKind.INPUT_TOO_LARGE,
                    "DEX input size " + length + " exceeds limit " + limits.maxInputBytes + " bytes.");
        }
    }

    @NonNull
    static String decompileWithJadx(@NonNull File dexFile, @NonNull Limits limits)
            throws JadxDecompileException {
        JadxArgs args = createSafeArgs(dexFile);
        try (JadxDecompiler decompiler = new JadxDecompiler(args)) {
            if (Thread.currentThread().isInterrupted()) {
                throw new JadxDecompileException(ErrorKind.CANCELLED, "Decompilation cancelled.");
            }
            decompiler.load();
            List<JavaClass> classes = decompiler.getClasses();
            if (classes == null || classes.isEmpty()) {
                throw new JadxDecompileException(ErrorKind.MALFORMED_INPUT,
                        "No decompilable classes found in DEX input.");
            }
            if (classes.size() > limits.maxClassCount) {
                throw new JadxDecompileException(ErrorKind.TOO_MANY_CLASSES,
                        "DEX contains " + classes.size() + " classes, exceeding limit " + limits.maxClassCount);
            }
            if (Thread.currentThread().isInterrupted()) {
                throw new JadxDecompileException(ErrorKind.CANCELLED, "Decompilation cancelled.");
            }
            JavaClass javaClass = classes.get(0);
            javaClass.decompile();
            String code = javaClass.getCode();
            if (code == null) {
                throw new JadxDecompileException(ErrorKind.DECOMPILE_FAILED,
                        "Decompiler produced no Java output.");
            }
            if (code.length() > limits.maxOutputChars) {
                throw new JadxDecompileException(ErrorKind.OUTPUT_TOO_LARGE,
                        "Decompiled output length " + code.length()
                                + " exceeds limit " + limits.maxOutputChars + " chars.");
            }
            return code;
        } catch (JadxDecompileException e) {
            throw e;
        } catch (Throwable t) {
            throw classifyThrowable(t);
        }
    }

    @NonNull
    static JadxDecompileException classifyThrowable(@Nullable Throwable cause) {
        if (cause instanceof JadxDecompileException) {
            return (JadxDecompileException) cause;
        }
        if (cause instanceof OutOfMemoryError) {
            return new JadxDecompileException(ErrorKind.LOW_MEMORY,
                    "Decompilation ran out of memory.", cause);
        }
        if (cause instanceof StackOverflowError) {
            return new JadxDecompileException(ErrorKind.MALFORMED_INPUT,
                    "Decompilation aborted due to excessive recursion.", cause);
        }
        if (cause instanceof InterruptedException) {
            return new JadxDecompileException(ErrorKind.CANCELLED,
                    "Decompilation interrupted.", cause);
        }
        if (cause instanceof IllegalArgumentException
                || cause instanceof IndexOutOfBoundsException
                || cause instanceof NegativeArraySizeException) {
            return new JadxDecompileException(ErrorKind.MALFORMED_INPUT,
                    "Malformed DEX input: " + cause.getMessage(), cause);
        }
        String message = cause != null && cause.getMessage() != null
                ? cause.getMessage()
                : (cause != null ? cause.getClass().getSimpleName() : "Unknown decompilation failure");
        if (cause != null && cause.getClass().getName().contains("JadxRuntimeException")) {
            return new JadxDecompileException(ErrorKind.MALFORMED_INPUT,
                    "DEX could not be loaded: " + message, cause);
        }
        return new JadxDecompileException(ErrorKind.DECOMPILE_FAILED, message, cause);
    }

    private static void checkCancelled(@NonNull CancellationCheck check) throws JadxDecompileException {
        if (Thread.currentThread().isInterrupted() || check.isCancelled()) {
            throw new JadxDecompileException(ErrorKind.CANCELLED, "Decompilation cancelled.");
        }
    }

    private static void checkMemoryHeadroom(@NonNull Limits limits) throws JadxDecompileException {
        if (limits.minAvailableMemoryBytes <= 0) {
            return;
        }
        long available = availableHeapBytes();
        if (available < limits.minAvailableMemoryBytes) {
            throw new JadxDecompileException(ErrorKind.LOW_MEMORY,
                    "Available heap " + available + " bytes is below minimum "
                            + limits.minAvailableMemoryBytes + " bytes.");
        }
    }

    static long availableHeapBytes() {
        Runtime runtime = Runtime.getRuntime();
        long max = runtime.maxMemory();
        if (max == Long.MAX_VALUE) {
            return runtime.freeMemory();
        }
        long used = runtime.totalMemory() - runtime.freeMemory();
        return Math.max(0L, max - used);
    }
}
