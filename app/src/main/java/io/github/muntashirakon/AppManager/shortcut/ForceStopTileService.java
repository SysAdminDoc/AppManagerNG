// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.shortcut;

import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.compat.ManifestCompat;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.i18n.LanguagePackCompat;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.main.SplashTargetActivity;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.utils.PackageUtils;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;

@RequiresApi(Build.VERSION_CODES.N)
public class ForceStopTileService extends TileService implements TileActionHost {
    private static final String TAG = ForceStopTileService.class.getSimpleName();

    public static void requestTileStateUpdate(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        try {
            TileService.requestListeningState(context, getTileComponentName(context));
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not request force-stop tile state update.", e);
        }
    }

    public static void requestAddTile(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            requestTileStateUpdate(context);
            return;
        }
        try {
            StatusBarManager statusBarManager = context.getSystemService(StatusBarManager.class);
            if (statusBarManager == null) {
                requestTileStateUpdate(context);
                return;
            }
            statusBarManager.requestAddTileService(getTileComponentName(context),
                    context.getString(R.string.force_stop_tile_label),
                    Icon.createWithResource(context, R.drawable.ic_stop),
                    ContextCompat.getMainExecutor(context),
                    result -> requestTileStateUpdate(context));
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not request force-stop tile installation.", e);
            requestTileStateUpdate(context);
        }
    }

    @VisibleForTesting
    static boolean supportsRequestAddTile(int sdkInt) {
        return sdkInt >= Build.VERSION_CODES.TIRAMISU;
    }

    @NonNull
    @VisibleForTesting
    static ComponentName getTileComponentName(@NonNull Context context) {
        return new ComponentName(context, ForceStopTileService.class);
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile(Tile.STATE_INACTIVE);
    }

    @Override
    public void onClick() {
        super.onClick();
        TileActionActivity.run(this, TileActionActivity.Action.FORCE_STOP, () -> runSelectedTarget(this, this));
    }

    /** What a tap does, run by the tile or, after an unlock, by {@link TileActionActivity}. */
    static void runSelectedTarget(@NonNull Context context, @NonNull TileActionHost host) {
        ForceStopTileController.Target target = ForceStopTileController.getSelectedTarget();
        if (target == null) {
            host.showTileState(Tile.STATE_UNAVAILABLE);
            UIUtils.displayShortToast(R.string.force_stop_tile_no_app);
            host.openScreen(new Intent(context, SplashTargetActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
            return;
        }
        if (!SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.FORCE_STOP_PACKAGES)) {
            host.showTileState(Tile.STATE_UNAVAILABLE);
            UIUtils.displayShortToast(R.string.only_works_in_root_or_adb_mode);
            return;
        }
        host.showTileState(Tile.STATE_ACTIVE);
        PackageManager pm = context.getPackageManager();
        ThreadUtils.postOnBackgroundThread(() -> {
            try {
                PackageManagerCompat.forceStopPackage(target.packageName, target.userId);
                String label = PackageUtils.getPackageLabel(pm, target.packageName, target.userId).toString();
                ThreadUtils.postOnMainThread(() -> {
                    host.showTileState(Tile.STATE_INACTIVE);
                    UIUtils.displayShortToast(R.string.force_stop_tile_done, label);
                });
            } catch (Throwable th) {
                Log.e(TAG, th);
                ThreadUtils.postOnMainThread(() -> {
                    host.showTileState(Tile.STATE_INACTIVE);
                    UIUtils.displayShortToast(R.string.failed);
                });
            }
        });
    }

    @Override
    public void showTileState(int state) {
        updateTile(state);
    }

    @Override
    public void openScreen(@NonNull Intent intent) {
        launch(intent);
    }

    @VisibleForTesting
    void launch(@NonNull Intent intent) {
        QuickOpenTileService.startAndCollapse(this, intent);
    }

    private void updateTile(int configuredState) {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        tile.setLabel(getString(R.string.force_stop_tile_label));
        ForceStopTileController.Target target = ForceStopTileController.getSelectedTarget();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.setSubtitle(target != null ? target.packageName : null);
        }
        if (target == null || !SelfPermissions.checkSelfOrRemotePermission(ManifestCompat.permission.FORCE_STOP_PACKAGES)) {
            tile.setState(Tile.STATE_UNAVAILABLE);
        } else {
            tile.setState(configuredState);
        }
        tile.updateTile();
    }

    @Override
    protected void attachBaseContext(Context base) {
        // Notifications and tiles show a language file on Android 10 and older this way
        super.attachBaseContext(LanguagePackCompat.wrap(base));
    }
}
