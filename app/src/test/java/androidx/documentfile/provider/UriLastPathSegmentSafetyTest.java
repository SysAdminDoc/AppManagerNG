// SPDX-License-Identifier: GPL-3.0-or-later

package androidx.documentfile.provider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import io.github.muntashirakon.AppManager.editor.CodeEditorActivity;
import io.github.muntashirakon.AppManager.scanner.ScannerViewModel;
import io.github.muntashirakon.AppManager.settings.Ops;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class UriLastPathSegmentSafetyTest {
    @Test
    public void resolveAltNameForSafHandlesNullAndPathlessUri() {
        Context context = ApplicationProvider.getApplicationContext();
        DocumentFile pathless = DocumentFile.fromSingleUri(context, Uri.parse("content://example.provider"));
        assertNotNull(pathless);
        assertEquals("", DocumentFileUtils.resolveAltNameForSaf(pathless));

        SingleDocumentFile nullUriFile = new SingleDocumentFile(null, context, null);
        assertEquals("", DocumentFileUtils.resolveAltNameForSaf(nullUriFile));
    }

    @Test
    public void codeEditorActivityHandlesPathlessUriWithoutNpe() {
        Context context = ApplicationProvider.getApplicationContext();
        Ops.setAuthenticated(context, true);
        Intent intent = new Intent(context, CodeEditorActivity.class)
                .setData(Uri.parse("content://example.provider"));
        try (ActivityController<CodeEditorActivity> controller =
                     Robolectric.buildActivity(CodeEditorActivity.class, intent)) {
            CodeEditorActivity activity = controller.setup().get();
            assertNotNull(activity);
        }
    }

    @Test
    public void scannerViewModelDefaultReportNameHandlesNullUri() {
        ScannerViewModel vm = new ScannerViewModel(ApplicationProvider.getApplicationContext());
        String name = vm.getDefaultReportFileName();
        assertNotNull(name);
        assertTrue(name.contains("apk"));
    }
}
