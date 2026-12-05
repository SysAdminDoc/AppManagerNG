// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.installer.sandbox;

import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.UiThread;

import java.util.List;

import io.github.muntashirakon.AppManager.BaseActivity;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;

/**
 * The sandboxes made by isolated installs (#124), each with "Promote to main" and "Purge".
 */
public class InstallSandboxesActivity extends BaseActivity {
    private TextView mMessage;
    private ViewGroup mList;

    @Override
    protected void onAuthenticated(@Nullable Bundle savedInstanceState) {
        setContentView(R.layout.activity_install_sandboxes);
        setSupportActionBar(findViewById(R.id.toolbar));
        setTitle(R.string.install_sandboxes);
        findViewById(R.id.progress_linear).setVisibility(View.GONE);
        mMessage = findViewById(R.id.message);
        mList = findViewById(R.id.sandbox_list);
        reload();
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void reload() {
        ThreadUtils.postOnBackgroundThread(() -> {
            String unavailable = InstallSandboxes.getUnavailableReason(this);
            List<InstallSandboxes.Sandbox> sandboxes = InstallSandboxes.list(this);
            ThreadUtils.postOnMainThread(() -> {
                if (!isFinishing()) show(sandboxes, unavailable);
            });
        });
    }

    @UiThread
    private void show(@NonNull List<InstallSandboxes.Sandbox> sandboxes, @Nullable String unavailable) {
        mList.removeAllViews();
        if (sandboxes.isEmpty()) {
            mMessage.setText(unavailable != null ? unavailable : getString(R.string.install_sandbox_empty));
        } else {
            mMessage.setText(unavailable != null ? unavailable : getString(R.string.install_sandbox_explanation));
        }
        for (InstallSandboxes.Sandbox sandbox : sandboxes) {
            View row = getLayoutInflater().inflate(R.layout.item_install_sandbox, mList, false);
            TextView title = row.findViewById(R.id.title);
            TextView subtitle = row.findViewById(R.id.subtitle);
            title.setText(sandbox.label != null ? sandbox.label : sandbox.packageName);
            subtitle.setText(getString(R.string.install_sandbox_row_summary, sandbox.userId, sandbox.packageName));
            View promote = row.findViewById(R.id.action_promote);
            View purge = row.findViewById(R.id.action_purge);
            promote.setEnabled(unavailable == null);
            purge.setEnabled(unavailable == null);
            promote.setOnClickListener(v -> act(sandbox, true));
            purge.setOnClickListener(v -> act(sandbox, false));
            mList.addView(row);
        }
    }

    private void act(@NonNull InstallSandboxes.Sandbox sandbox, boolean promote) {
        mList.setEnabled(false);
        ThreadUtils.postOnBackgroundThread(() -> {
            String message;
            try {
                if (promote) {
                    InstallSandboxes.promote(this, sandbox);
                    message = getString(R.string.install_sandbox_promoted,
                            sandbox.label != null ? sandbox.label : sandbox.packageName);
                } else {
                    InstallSandboxes.purge(this, sandbox);
                    message = getString(R.string.install_sandbox_purged);
                }
            } catch (InstallSandboxes.SandboxException e) {
                Log.w(InstallSandboxes.TAG, "Sandbox action failed", e);
                message = e.getMessage();
            }
            String finalMessage = message;
            ThreadUtils.postOnMainThread(() -> {
                UIUtils.displayLongToast(finalMessage);
                if (!isFinishing()) reload();
            });
        });
    }
}
