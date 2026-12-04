// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.batchops.struct;

import android.os.Parcel;

import androidx.annotation.NonNull;

import org.json.JSONException;
import org.json.JSONObject;

import io.github.muntashirakon.AppManager.history.JsonDeserializer;

/**
 * How an uninstall runs: whether the app's data and signing signatures stay behind, as the "keep data" box in App
 * Info asks, and whether a package the critical-package guard knows may go.
 */
public class BatchUninstallOptions extends BatchSafetyOptions {
    public static final String TAG = BatchUninstallOptions.class.getSimpleName();

    private final boolean mKeepData;

    public BatchUninstallOptions(boolean keepData, boolean allowCriticalPackages) {
        super(allowCriticalPackages);
        mKeepData = keepData;
    }

    protected BatchUninstallOptions(@NonNull JSONObject jsonObject) throws JSONException {
        super(jsonObject.optBoolean("allow_critical_packages", false));
        mKeepData = jsonObject.optBoolean("keep_data", false);
    }

    protected BatchUninstallOptions(@NonNull Parcel in) {
        super(in);
        mKeepData = in.readByte() != 0;
    }

    public boolean isKeepData() {
        return mKeepData;
    }

    public static final JsonDeserializer.Creator<BatchUninstallOptions> DESERIALIZER = BatchUninstallOptions::new;

    public static final Creator<BatchUninstallOptions> CREATOR = new Creator<BatchUninstallOptions>() {
        @NonNull
        @Override
        public BatchUninstallOptions createFromParcel(@NonNull Parcel in) {
            return new BatchUninstallOptions(in);
        }

        @NonNull
        @Override
        public BatchUninstallOptions[] newArray(int size) {
            return new BatchUninstallOptions[size];
        }
    };

    @Override
    public void writeToParcel(@NonNull Parcel dest, int flags) {
        super.writeToParcel(dest, flags);
        dest.writeByte((byte) (mKeepData ? 1 : 0));
    }

    @NonNull
    @Override
    public JSONObject serializeToJson() throws JSONException {
        return new JSONObject()
                .put("tag", TAG)
                .put("allow_critical_packages", isAllowCriticalPackages())
                .put("keep_data", mKeepData);
    }
}
