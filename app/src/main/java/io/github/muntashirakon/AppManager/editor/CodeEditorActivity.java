// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.editor;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.ActionBar;

import com.google.android.material.progressindicator.LinearProgressIndicator;

import io.github.muntashirakon.AppManager.BaseActivity;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.intercept.IntentCompat;
import io.github.muntashirakon.AppManager.utils.ExportTextUtils;
import io.github.muntashirakon.io.Paths;

public class CodeEditorActivity extends BaseActivity {
    public static final String ALIAS_EDITOR = "io.github.muntashirakon.AppManager.editor.EditorActivity";

    private static final String EXTRA_READ_ONLY = "read_only";

    public static Intent getIntent(@NonNull Context context, @NonNull Uri uri, @Nullable String title, @Nullable String subtitle, boolean readOnly) {
        return new Intent(context, CodeEditorActivity.class)
                .setData(uri)
                .putExtra(EXTRA_READ_ONLY, readOnly)
                .putExtra(Intent.EXTRA_TITLE, title)
                .putExtra(Intent.EXTRA_SUBJECT, subtitle);
    }

    public static Intent getIntent(@NonNull Context context, @NonNull Uri uri, @Nullable String title, @Nullable String subtitle) {
        return new Intent(context, CodeEditorActivity.class)
                .setData(uri)
                .putExtra(Intent.EXTRA_TITLE, title)
                .putExtra(Intent.EXTRA_SUBJECT, subtitle);
    }

    @Override
    protected void onAuthenticated(@Nullable Bundle savedInstanceState) {
        setContentView(R.layout.activity_code_editor);
        setSupportActionBar(findViewById(R.id.toolbar));
        LinearProgressIndicator progressIndicator = findViewById(R.id.progress_linear);
        progressIndicator.setVisibilityAfterHide(View.GONE);
        String title = formatExternalMetadataText(getIntent().getStringExtra(Intent.EXTRA_TITLE),
                getString(R.string.title_code_editor));
        String subtitle = getIntent().getStringExtra(Intent.EXTRA_SUBJECT);
        Uri fileUri = IntentCompat.getDataUri(getIntent());
        boolean readOnly = getIntent().getBooleanExtra(EXTRA_READ_ONLY, false);
        if (subtitle == null) {
            String lastSegment = fileUri != null ? fileUri.getLastPathSegment() : null;
            if (lastSegment != null) {
                subtitle = Paths.trimPathExtension(lastSegment);
            } else {
                subtitle = "Untitled.txt";
            }
        }
        subtitle = formatExternalMetadataText(subtitle, "Untitled.txt");
        if (fileUri == null) {
            progressIndicator.hide();
        }
        // A recreated activity (rotation, theme change) already has its editor back, along with the
        // view model that holds the edits not saved yet. A new fragment would read the file again.
        if (getSupportFragmentManager().findFragmentById(R.id.container) == null) {
            CodeEditorFragment.Options options = new CodeEditorFragment.Options.Builder()
                    .setUri(fileUri)
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setEnableSharing(false)
                    .setJavaSmaliToggle(false)
                    .setReadOnly(readOnly)
                    .build();
            CodeEditorFragment fragment = new CodeEditorFragment();
            Bundle args = new Bundle();
            args.putParcelable(CodeEditorFragment.ARG_OPTIONS, options);
            fragment.setArguments(args);
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.container, fragment)
                    .commit();
        }
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setTitle(title);
            actionBar.setSubtitle(subtitle);
        }
    }

    @VisibleForTesting
    @NonNull
    static String formatExternalMetadataText(@Nullable String value, @NonNull String fallback) {
        String formatted = ExportTextUtils.escapeTsvField(value).trim();
        return formatted.isEmpty() ? fallback : formatted;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            getOnBackPressedDispatcher().onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
