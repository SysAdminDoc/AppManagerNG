// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.dex;

import androidx.annotation.AnyThread;
import androidx.annotation.NonNull;

import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedOdexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.MultiDexContainer;
import com.android.tools.smali.dexlib2.writer.builder.DexBuilder;
import com.android.tools.smali.dexlib2.writer.io.DexDataStore;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import com.android.tools.smali.smali.smaliFlexLexer;
import com.android.tools.smali.smali.smaliParser;
import com.android.tools.smali.smali.smaliTreeWalker;

import org.antlr.runtime.CommonTokenStream;
import org.antlr.runtime.RecognitionException;
import org.antlr.runtime.tree.CommonTree;
import org.antlr.runtime.tree.CommonTreeNodeStream;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import io.github.muntashirakon.io.IoUtils;
import io.github.muntashirakon.io.Path;

public final class DexUtils {
    @NonNull
    public static String getClassNameWithoutInnerClasses(@NonNull String className) {
        int idxOfDollar = findFirstInnerClassIndex(className);
        return idxOfDollar >= 0 ? className.substring(0, idxOfDollar) : className;
    }

    public static int findFirstInnerClassIndex(@NonNull String className) {
        // Find first $ but without matching any .
        // This is better than String#indexOf(char) because it stops searching as soon as it finds a .
        int validDollarIndex = -1;
        for (int i = className.length() - 1; i >= 0; --i) {
            int ch = className.charAt(i);
            if (ch == '.') {
                // Found a ., no need to look any further
                return validDollarIndex;
            }
            if (ch == '$') {
                // Found a valid index
                validDollarIndex = i;
                // But there can be many, so look again
            }
        }
        return validDollarIndex;
    }

    @AnyThread
    public static boolean isDex(@NonNull Path path) throws IOException {
        byte[] headerBytes = new byte[4];
        try (InputStream is = path.openInputStream()) {
            // InputStream.read(byte[]) may return a short read on SAF/remote streams; loop until the
            // full magic is read (or EOF) so a genuine dex is not misidentified from trailing zeros.
            int total = 0;
            int read;
            while (total < headerBytes.length
                    && (read = is.read(headerBytes, total, headerBytes.length - total)) != -1) {
                total += read;
            }
            if (total < headerBytes.length) {
                return false;
            }
        }
        // dex magic: 64 65 78 0A ("dex\n")
        return headerBytes[0] == (byte) 0x64 && headerBytes[1] == (byte) 0x65
                && headerBytes[2] == (byte) 0x78 && headerBytes[3] == (byte) 0x0A;
    }

    public static MultiDexContainer<? extends DexBackedDexFile> loadApk(File apkFile, int apiLevel) throws IOException {
        return DexFileFactory.loadDexContainer(apkFile, apiLevel < 0 ? Opcodes.getDefault() : Opcodes.forApi(apiLevel));
    }

    public static void storeDex(@NonNull List<ClassDef> classDefList, @NonNull DexDataStore dataStore, int apiLevel)
            throws IOException {
        Opcodes opcodes = apiLevel < 0 ? Opcodes.getDefault() : Opcodes.forApi(apiLevel);
        DexPool dexPool = new DexPool(opcodes);
        for (ClassDef classDef : classDefList) {
            dexPool.internClass(classDef);
        }
        dexPool.writeTo(dataStore);
    }

    @NonNull
    public static ClassDef toClassDef(@NonNull File smaliFile, int apiLevel) throws IOException, RecognitionException {
        try (InputStreamReader sr = new InputStreamReader(new FileInputStream(smaliFile), StandardCharsets.UTF_8)) {
            return toClassDef(sr, apiLevel);
        }
    }

    @NonNull
    public static ClassDef toClassDef(@NonNull String smaliContents, int apiLevel)
            throws IOException, RecognitionException {
        try (StringReader sr = new StringReader(smaliContents)) {
            return toClassDef(sr, apiLevel);
        }
    }

    @NonNull
    public static ClassDef toClassDef(@NonNull Reader smaliReader, int apiLevel)
            throws IOException, RecognitionException {
        Opcodes opcodes = apiLevel < 0 ? Opcodes.getDefault() : Opcodes.forApi(apiLevel);
        smaliFlexLexer lexer = new smaliFlexLexer(smaliReader, opcodes.api);
        CommonTokenStream tokens = new CommonTokenStream(lexer);
        smaliParser parser = new smaliParser(tokens);
        parser.setVerboseErrors(false);
        parser.setAllowOdex(false);
        parser.setApiLevel(opcodes.api);
        smaliParser.smali_file_return result = parser.smali_file();
        if (parser.getNumberOfSyntaxErrors() > 0 || lexer.getNumberOfSyntaxErrors() > 0) {
            throw new IOException((parser.getNumberOfSyntaxErrors() + lexer.getNumberOfSyntaxErrors())
                    + " syntax errors during parsing and/or lexing.");
        }

        CommonTree t = result.getTree();
        CommonTreeNodeStream treeStream = new CommonTreeNodeStream(t);
        treeStream.setTokenStream(tokens);

        DexBuilder dexBuilder = new DexBuilder(opcodes);
        smaliTreeWalker dexGen = new smaliTreeWalker(treeStream);
        dexGen.setApiLevel(opcodes.api);
        dexGen.setVerboseErrors(false);
        dexGen.setDexBuilder(dexBuilder);
        ClassDef classDef = dexGen.smali_file();

        if (dexGen.getNumberOfSyntaxErrors() > 0) {
            throw new IOException(dexGen.getNumberOfSyntaxErrors() + " syntax errors during dex creation");
        }

        if (classDef == null) {
            throw new IOException("Could not generate class from smali.");
        }
        return classDef;
    }

    @NonNull
    public static String toJavaCode(@NonNull List<ClassDef> classDefs, @NonNull Opcodes opcodes) throws IOException {
        JadxDecompilePolicy.Limits limits = JadxDecompilePolicy.Limits.DEFAULT;
        JadxDecompilePolicy.validateClassCount(classDefs.size(), limits);
        return JadxDecompilePolicy.runBounded(limits, null, () -> {
            File tmp = File.createTempFile("amng_jadx_", ".dex");
            try {
                DexPool pool = new DexPool(opcodes);
                for (ClassDef classDef : classDefs) {
                    if (Thread.currentThread().isInterrupted()) {
                        throw new JadxDecompilePolicy.JadxDecompileException(
                                JadxDecompilePolicy.ErrorKind.CANCELLED, "Decompilation cancelled.");
                    }
                    pool.internClass(classDef);
                }
                pool.writeTo(new FileDataStore(tmp));
                JadxDecompilePolicy.validateDexFile(tmp, limits);
                return JadxDecompilePolicy.decompileWithJadx(tmp, limits);
            } catch (JadxDecompilePolicy.JadxDecompileException e) {
                throw e;
            } catch (RuntimeException e) {
                throw new JadxDecompilePolicy.JadxDecompileException(
                        JadxDecompilePolicy.ErrorKind.MALFORMED_INPUT,
                        "Malformed class definition: " + e.getMessage(), e);
            } finally {
                tmp.delete();
            }
        });
    }

    @NonNull
    public static String toJavaCode(@NonNull ClassDef classDef, @NonNull Opcodes opcodes) throws IOException {
        return toJavaCode(java.util.Collections.singletonList(classDef), opcodes);
    }

    @NonNull
    public static String toJavaCode(@NonNull List<String> smaliContents, int api) throws IOException {
        return toJavaCode(smaliContents, api, JadxDecompilePolicy.Limits.DEFAULT);
    }

    @NonNull
    public static String toJavaCode(@NonNull List<String> smaliContents, int api,
                                    @NonNull JadxDecompilePolicy.Limits limits) throws IOException {
        JadxDecompilePolicy.validateSmaliInputs(smaliContents, limits);
        Opcodes opcodes = api < 0 ? Opcodes.getDefault() : Opcodes.forApi(api);
        return JadxDecompilePolicy.runBounded(limits, null, () -> {
            File tmp = null;
            try {
                List<ClassDef> classDefs = new ArrayList<>(smaliContents.size());
                for (String smaliContent : smaliContents) {
                    if (Thread.currentThread().isInterrupted()) {
                        throw new JadxDecompilePolicy.JadxDecompileException(
                                JadxDecompilePolicy.ErrorKind.CANCELLED, "Decompilation cancelled.");
                    }
                    classDefs.add(toClassDef(smaliContent, api));
                }
                tmp = File.createTempFile("amng_jadx_", ".dex");
                DexPool pool = new DexPool(opcodes);
                for (ClassDef classDef : classDefs) {
                    if (Thread.currentThread().isInterrupted()) {
                        throw new JadxDecompilePolicy.JadxDecompileException(
                                JadxDecompilePolicy.ErrorKind.CANCELLED, "Decompilation cancelled.");
                    }
                    pool.internClass(classDef);
                }
                pool.writeTo(new FileDataStore(tmp));
                JadxDecompilePolicy.validateDexFile(tmp, limits);
                return JadxDecompilePolicy.decompileWithJadx(tmp, limits);
            } catch (JadxDecompilePolicy.JadxDecompileException e) {
                throw e;
            } catch (RecognitionException | RuntimeException e) {
                throw new JadxDecompilePolicy.JadxDecompileException(
                        JadxDecompilePolicy.ErrorKind.MALFORMED_INPUT,
                        "Malformed smali input: " + e.getMessage(), e);
            } catch (IOException e) {
                throw new JadxDecompilePolicy.JadxDecompileException(
                        JadxDecompilePolicy.ErrorKind.MALFORMED_INPUT,
                        "Invalid smali input: " + e.getMessage(), e);
            } finally {
                if (tmp != null) {
                    tmp.delete();
                }
            }
        });
    }

    @NonNull
    public static String toJavaCode(@NonNull String smaliContent, int api) throws IOException {
        return toJavaCode(java.util.Collections.singletonList(smaliContent), api);
    }

    @NonNull
    public static String toJavaCode(@NonNull File dexFile) throws IOException {
        return JadxDecompilePolicy.decompile(dexFile);
    }

    @NonNull
    public static DexBackedDexFile loadDexContainer(@NonNull InputStream inputStream, int api) throws IOException {
        Opcodes opcodes = api < 0 ? Opcodes.getDefault() : Opcodes.forApi(api);
        // Both smali parsers consume the stream while sniffing the header, so the odex fallback would
        // otherwise read from EOF and always fail even for a valid .odex. Buffer the bytes once and
        // hand each parser a fresh mark-supporting stream from offset 0.
        byte[] bytes = IoUtils.readFully(inputStream, -1, true);
        try {
            return DexBackedDexFile.fromInputStream(opcodes, new ByteArrayInputStream(bytes));
        } catch (DexBackedDexFile.NotADexFile ex) {
            // just eat it
        }
        try {
            return DexBackedOdexFile.fromInputStream(opcodes, new ByteArrayInputStream(bytes));
        } catch (DexBackedOdexFile.NotAnOdexFile ex) {
            // just eat it
        }
        throw new DexFileFactory.UnsupportedFileTypeException("InputStream is not a dex, odex file.");
    }
}
