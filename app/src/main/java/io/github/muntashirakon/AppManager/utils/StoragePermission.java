// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.utils;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCaller;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.annotation.VisibleForTesting;

import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.self.SelfPermissions;

public class StoragePermission {
    private static final String TAG = StoragePermission.class.getSimpleName();

    @NonNull
    public static StoragePermission init(@NonNull ActivityResultCaller caller) {
        return new StoragePermission(caller);
    }

    public interface StoragePermissionCallback {
        void onResult(boolean granted);
    }

    private BetterActivityResult<String, Boolean> mStoragePerm;
    @RequiresApi(api = Build.VERSION_CODES.R)
    private BetterActivityResult<Intent, ActivityResult> mStoragePermApi30;
    /**
     * An answer that came back while nothing was waiting for it. After Android closes the app, the
     * screen it brings back gets the answer as it starts, which can be before the app is unlocked
     * and the screen gets to {@link #awaitResult}.
     */
    private boolean mUnclaimedAnswer;

    private StoragePermission(@NonNull ActivityResultCaller caller) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            mStoragePermApi30 = BetterActivityResult.registerForActivityResult(caller,
                    new ActivityResultContracts.StartActivityForResult(), result -> mUnclaimedAnswer = true);
        } else {
            mStoragePerm = BetterActivityResult.registerForActivityResult(caller,
                    new ActivityResultContracts.RequestPermission(), result -> mUnclaimedAnswer = true);
        }
    }

    @SuppressWarnings("InlinedApi")
    public void request(@Nullable StoragePermissionCallback callback) {
        if (SelfPermissions.checkSelfStoragePermission()) {
            if (callback != null) callback.onResult(true);
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent intent = allFilesAccessIntent(ContextUtils.getContext());
            try {
                mStoragePermApi30.launch(intent, result -> answer(callback));
            } catch (ActivityNotFoundException e) {
                Log.w(TAG, "All-files-access settings activity not found", e);
                if (callback != null) callback.onResult(false);
            }
        } else {
            mStoragePerm.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE, result -> answer(callback));
        }
    }

    /**
     * Returns the intent for the Android 11+ all-files-access screen: this app's own page when the
     * device has one, else the full list. Some devices (many TVs among them) have neither; launching
     * then throws {@link ActivityNotFoundException}, which {@link #request} turns into a refusal.
     * Form factor alone decides nothing, since plenty of TVs do ship the screen.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    @VisibleForTesting
    @NonNull
    static Intent allFilesAccessIntent(@NonNull Context context) {
        Intent appSpecific = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.fromParts("package", context.getPackageName(), null));
        if (appSpecific.resolveActivity(context.getPackageManager()) != null) {
            return appSpecific;
        }
        return new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
    }

    /**
     * Waits for the answer to a request made before the screen was made again (turned, or brought
     * back after Android closed the app while its storage screen was open). Android hands that
     * answer to the new screen, so this asks nothing. An answer that is already in, or access that
     * is already there, calls back at once.
     */
    public void awaitResult(@NonNull StoragePermissionCallback callback) {
        if (mUnclaimedAnswer || SelfPermissions.checkSelfStoragePermission()) {
            mUnclaimedAnswer = false;
            answer(callback);
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            mStoragePermApi30.setOnActivityResult(result -> answer(callback));
        } else {
            mStoragePerm.setOnActivityResult(result -> answer(callback));
        }
    }

    @SuppressWarnings("InlinedApi")
    private static void answer(@Nullable StoragePermissionCallback callback) {
        if (callback == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            callback.onResult(Environment.isExternalStorageManager());
        } else {
            callback.onResult(SelfPermissions.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE));
        }
    }

    public void request() {
        request(null);
    }

}
