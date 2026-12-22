// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.net.Uri;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import io.github.muntashirakon.compat.xml.BinaryXmlSerializer;
import io.github.muntashirakon.compat.xml.TypedXmlPullParser;
import io.github.muntashirakon.compat.xml.TypedXmlSerializer;
import io.github.muntashirakon.compat.xml.Xml;
import io.github.rosemoe.sora.text.Content;

@RunWith(RobolectricTestRunner.class)
public class CodeEditorAbxTokenTest {
    @Rule
    public TemporaryFolder mTemp = new TemporaryFolder();

    @Test
    public void everySupportedAbxTokenDecodesDisplaysAndRoundTripsWithoutLoss() throws Exception {
        byte[] abx = buildFullTokenAbx();

        String xmlText = CodeEditorViewModel.getXmlFromAbx(abx);

        assertTrue("DOCDECL missing: " + xmlText, xmlText.contains("<!DOCTYPE root>"));
        assertTrue("PI missing: " + xmlText, xmlText.contains("<?target arg=\"1\"?>"));
        assertTrue("COMMENT missing: " + xmlText, xmlText.contains("<!--header comment-->"));
        assertTrue("ATTR missing: " + xmlText, xmlText.contains("name=\"value\""));
        assertTrue("CDSECT missing: " + xmlText, xmlText.contains("<![CDATA[<raw & text>]]>"));
        assertTrue("ENTITY_REF missing: " + xmlText, xmlText.contains("&amp;"));
        assertTrue("TEXT missing: " + xmlText, xmlText.contains("plain text"));
        assertTrue("IGNORABLE_WHITESPACE missing: " + xmlText, xmlText.contains(">  plain text "));

        // Save-back path: XML text -> ABX binary -> read tokens back
        byte[] reencoded = CodeEditorViewModel.encode(xmlText, 2 /* XML_TYPE_ABX */);
        List<String> tokens = readAllTokens(reencoded);
        assertTrue("DOCDECL lost on save-back: " + tokens, tokens.stream().anyMatch(t -> t.startsWith("DOCDECL:")));
        assertTrue("PI lost on save-back: " + tokens, tokens.contains("PI:target arg=\"1\""));
        assertTrue("COMMENT lost on save-back: " + tokens, tokens.contains("COMMENT:header comment"));
        assertTrue("CDSECT lost on save-back: " + tokens, tokens.contains("CDSECT:<raw & text>"));
        assertTrue("ENTITY_REF lost on save-back: " + tokens, tokens.contains("ENTITY:amp"));
        assertTrue("TEXT lost on save-back: " + tokens, tokens.stream().anyMatch(t -> t.contains("plain text")));
        assertTrue("IGNORABLE_WHITESPACE lost on save-back: " + tokens,
                tokens.stream().anyMatch(t -> t.startsWith("WS:") || t.contains("  ")));
        assertTrue("ATTR lost on save-back: " + tokens, tokens.contains("ATTR:name=value"));
    }

    @Test
    public void isBinaryXmlReturnsFalseWithoutThrowingOnShortBuffers() {
        assertFalse(Xml.isBinaryXml(ByteBuffer.allocate(0)));
        assertFalse(Xml.isBinaryXml(ByteBuffer.wrap(new byte[]{0x41})));
        assertFalse(Xml.isBinaryXml(ByteBuffer.wrap(new byte[]{0x41, 0x42, 0x58})));
    }

    @Test(timeout = 15_000)
    public void loadingMalformedAxmlFileFailsWithStructuredErrorAndNeverPublishesBlankDocument() throws Exception {
        File malformedAxml = mTemp.newFile("malformed_axml.xml");
        try (FileOutputStream fos = new FileOutputStream(malformedAxml)) {
            // AXML magic header (type=0x0003, headerSize=0x0008) followed by bogus oversized chunk length
            fos.write(new byte[]{0x03, 0x00, 0x08, 0x00, (byte) 0xFF, (byte) 0xFF, 0x00, 0x00});
        }

        Application app = ApplicationProvider.getApplicationContext();
        CodeEditorViewModel vm = new CodeEditorViewModel(app);
        vm.setOptions(new CodeEditorFragment.Options.Builder()
                .setUri(Uri.fromFile(malformedAxml))
                .build());

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Content> observed = new AtomicReference<>(new Content("sentinel"));
        vm.getContentLiveData().observeForever(content -> {
            observed.set(content);
            latch.countDown();
        });
        vm.loadFileContentIfAvailable();
        awaitLatch(latch);

        assertNull("Malformed AXML must publish null content rather than raw binary or blank", observed.get());
        assertNotNull("Malformed AXML must record a structured load error", vm.getLastLoadError());
        assertTrue(!vm.getLastLoadError().isEmpty());
    }

    @Test(timeout = 15_000)
    public void loadingValidAbxFilePopulatesEditorContentWithNoError() throws Exception {
        File abxFile = mTemp.newFile("sample.xml");
        try (FileOutputStream fos = new FileOutputStream(abxFile)) {
            fos.write(buildFullTokenAbx());
        }

        Application app = ApplicationProvider.getApplicationContext();
        CodeEditorViewModel vm = new CodeEditorViewModel(app);
        vm.setOptions(new CodeEditorFragment.Options.Builder()
                .setUri(Uri.fromFile(abxFile))
                .build());

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Content> observed = new AtomicReference<>();
        vm.getContentLiveData().observeForever(content -> {
            observed.set(content);
            latch.countDown();
        });
        vm.loadFileContentIfAvailable();
        awaitLatch(latch);

        assertNotNull("Valid ABX file must publish non-null content", observed.get());
        String text = observed.get().toString();
        assertTrue(text.contains("<![CDATA[<raw & text>]]>"));
        assertTrue(text.contains("<!--header comment-->"));
        assertTrue(text.contains("<?target arg=\"1\"?>"));
        assertTrue(text.contains("<!DOCTYPE root>"));
        assertNull(vm.getLastLoadError());
    }

    @Test(timeout = 15_000)
    public void loadingMalformedAbxFileFailsWithStructuredErrorAndNeverPublishesBlankDocument() throws Exception {
        File malformed = mTemp.newFile("malformed.xml");
        try (FileOutputStream fos = new FileOutputStream(malformed)) {
            fos.write(BinaryXmlSerializer.PROTOCOL_MAGIC_VERSION_0);
            // Unknown token 0x0E (outside START_DOCUMENT..END_DOCUMENT and ATTRIBUTE)
            fos.write(0x0E);
        }

        Application app = ApplicationProvider.getApplicationContext();
        CodeEditorViewModel vm = new CodeEditorViewModel(app);
        vm.setOptions(new CodeEditorFragment.Options.Builder()
                .setUri(Uri.fromFile(malformed))
                .build());

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Content> observed = new AtomicReference<>(new Content("sentinel"));
        vm.getContentLiveData().observeForever(content -> {
            observed.set(content);
            latch.countDown();
        });
        vm.loadFileContentIfAvailable();
        awaitLatch(latch);

        assertNull("Malformed ABX must publish null content rather than blank or raw binary", observed.get());
        assertNotNull("Malformed ABX must record a structured load error", vm.getLastLoadError());
        assertTrue(!vm.getLastLoadError().isEmpty());
    }

    @Test
    public void copyXmlThrowsXmlPullParserExceptionOnUnknownToken() {
        TypedXmlPullParser fakeParser = (TypedXmlPullParser) Proxy.newProxyInstance(
                TypedXmlPullParser.class.getClassLoader(),
                new Class<?>[]{TypedXmlPullParser.class},
                (proxy, method, args) -> {
                    if ("nextToken".equals(method.getName())) {
                        return 99;
                    }
                    return null;
                });
        TypedXmlSerializer serializer = Xml.newFastSerializer();
        try {
            serializer.setOutput(new ByteArrayOutputStream(), StandardCharsets.UTF_8.name());
        } catch (IOException e) {
            throw new AssertionError(e);
        }

        XmlPullParserException ex = assertThrows(XmlPullParserException.class,
                () -> CodeEditorViewModel.copyXml(fakeParser, serializer));
        assertTrue(ex.getMessage().contains("99"));
    }

    private static byte[] buildFullTokenAbx() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        TypedXmlSerializer serializer = Xml.newBinarySerializer();
        serializer.setOutput(out, StandardCharsets.UTF_8.name());
        serializer.startDocument(StandardCharsets.UTF_8.name(), true);
        serializer.docdecl(" root");
        serializer.processingInstruction("target arg=\"1\"");
        serializer.comment("header comment");
        serializer.startTag(null, "root");
        serializer.attribute(null, "name", "value");
        serializer.ignorableWhitespace("  ");
        serializer.text("plain text ");
        serializer.cdsect("<raw & text>");
        serializer.entityRef("amp");
        serializer.endTag(null, "root");
        serializer.endDocument();
        return out.toByteArray();
    }

    private static List<String> readAllTokens(byte[] abx) throws Exception {
        List<String> out = new ArrayList<>();
        TypedXmlPullParser parser = Xml.newBinaryPullParser();
        parser.setInput(new ByteArrayInputStream(abx), StandardCharsets.UTF_8.name());
        int event;
        do {
            event = parser.nextToken();
            switch (event) {
                case XmlPullParser.DOCDECL:
                    out.add("DOCDECL:" + parser.getText());
                    break;
                case XmlPullParser.PROCESSING_INSTRUCTION:
                    out.add("PI:" + parser.getText());
                    break;
                case XmlPullParser.COMMENT:
                    out.add("COMMENT:" + parser.getText());
                    break;
                case XmlPullParser.START_TAG:
                    out.add("START:" + parser.getName());
                    for (int i = 0; i < parser.getAttributeCount(); ++i) {
                        out.add("ATTR:" + parser.getAttributeName(i) + "=" + parser.getAttributeValue(i));
                    }
                    break;
                case XmlPullParser.TEXT:
                    out.add("TEXT:" + parser.getText());
                    break;
                case XmlPullParser.CDSECT:
                    out.add("CDSECT:" + parser.getText());
                    break;
                case XmlPullParser.ENTITY_REF:
                    out.add("ENTITY:" + parser.getName());
                    break;
                case XmlPullParser.IGNORABLE_WHITESPACE:
                    out.add("WS:" + parser.getText());
                    break;
                case XmlPullParser.END_TAG:
                    out.add("END:" + parser.getName());
                    break;
                default:
                    break;
            }
        } while (event != XmlPullParser.END_DOCUMENT);
        return out;
    }

    private static void awaitLatch(CountDownLatch latch) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (latch.getCount() > 0 && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(10);
        }
        assertEquals("Timed out waiting for LiveData emission", 0, latch.getCount());
    }
}
