// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.permissions;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.TooltipCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.databinding.ItemPermissionAppBinding;
import io.github.muntashirakon.util.AdapterUtils;

class PermissionAppsAdapter extends RecyclerView.Adapter<PermissionAppsAdapter.VH> {
    interface OnAppToggle {
        void onToggle(@NonNull PermissionAppsViewModel.AppRow row);
    }

    interface OnReferenceAction {
        void onReferenceAction(@NonNull PermissionAppsViewModel.AppRow row);
    }

    interface OnOpenSettings {
        void onOpenSettings(@NonNull PermissionAppsViewModel.AppRow row);
    }

    private final List<PermissionAppsViewModel.AppRow> mRows = new ArrayList<>();
    private final OnAppToggle mToggle;
    private final OnReferenceAction mReferenceAction;
    private final OnOpenSettings mOpenSettings;
    private boolean mInteractionsEnabled = true;
    private boolean mReferencesEnabled = true;
    @StringRes
    private int mGrantedLabel = R.string.perm_app_status_granted;
    @StringRes
    private int mDeniedLabel = R.string.perm_app_status_not_granted;

    PermissionAppsAdapter(OnAppToggle toggle, OnReferenceAction referenceAction, OnOpenSettings openSettings) {
        mToggle = toggle;
        mReferenceAction = referenceAction;
        mOpenSettings = openSettings;
    }

    void submit(List<PermissionAppsViewModel.AppRow> rows) {
        List<PermissionAppsViewModel.AppRow> newRows = rows != null ? rows : Collections.emptyList();
        AdapterUtils.notifyDataSetChanged(this, mRows, newRows,
                new DiffUtil.ItemCallback<PermissionAppsViewModel.AppRow>() {
                    @Override
                    public boolean areItemsTheSame(@NonNull PermissionAppsViewModel.AppRow oldItem,
                                                   @NonNull PermissionAppsViewModel.AppRow newItem) {
                        return Objects.equals(oldItem.packageName, newItem.packageName);
                    }

                    @Override
                    public boolean areContentsTheSame(@NonNull PermissionAppsViewModel.AppRow oldItem,
                                                      @NonNull PermissionAppsViewModel.AppRow newItem) {
                        return oldItem.anyGranted == newItem.anyGranted
                                && oldItem.anyModifiable == newItem.anyModifiable
                                && oldItem.stateKnown == newItem.stateKnown
                                && oldItem.hasReference == newItem.hasReference
                                && oldItem.referenceDrifted == newItem.referenceDrifted
                                && Objects.equals(oldItem.label, newItem.label)
                                && Objects.equals(oldItem.packageName, newItem.packageName);
                    }
                });
    }

    /** What the badge says for an app that has, or doesn't have, the access. */
    void setStatusLabels(@StringRes int granted, @StringRes int denied) {
        if (mGrantedLabel == granted && mDeniedLabel == denied) return;
        mGrantedLabel = granted;
        mDeniedLabel = denied;
        notifyItemRangeChanged(0, mRows.size());
    }

    /** Reference pins only exist for runtime permissions. */
    void setReferencesEnabled(boolean enabled) {
        if (mReferencesEnabled == enabled) return;
        mReferencesEnabled = enabled;
        notifyItemRangeChanged(0, mRows.size());
    }

    void setInteractionsEnabled(boolean enabled) {
        if (mInteractionsEnabled == enabled) return;
        mInteractionsEnabled = enabled;
        notifyItemRangeChanged(0, mRows.size());
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemPermissionAppBinding binding = ItemPermissionAppBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new VH(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        PermissionAppsViewModel.AppRow r = mRows.get(position);
        ItemPermissionAppBinding b = h.binding;
        if (r.icon != null) b.appIcon.setImageDrawable(r.icon);
        else b.appIcon.setImageResource(R.drawable.ic_package);
        b.appLabel.setText(r.label);
        b.appPackage.setText(r.packageName);
        b.permissionSwitch.setOnCheckedChangeListener(null);
        b.permissionSwitch.setChecked(r.anyGranted);
        // The badge always says what the app has. A pinned reference shows on the flag, and a
        // permission App Manager can't change (or can't read) gets a Settings button instead of
        // the switch.
        String status = h.itemView.getResources().getString(!r.stateKnown
                ? R.string.state_unknown
                : r.referenceDrifted
                        ? R.string.perm_app_status_reference_drift
                        : r.anyGranted ? mGrantedLabel : mDeniedLabel);
        b.permissionStatus.setText(status);
        h.itemView.setContentDescription(h.itemView.getResources().getString(
                R.string.perm_app_row_a11y, r.label, r.packageName, status));
        boolean modifiable = r.anyModifiable && r.stateKnown;
        h.itemView.setEnabled(mInteractionsEnabled);
        b.permissionSwitch.setVisibility(modifiable ? View.VISIBLE : View.GONE);
        b.permissionSwitch.setEnabled(mInteractionsEnabled && modifiable);
        b.permissionSettingsAction.setVisibility(modifiable ? View.GONE : View.VISIBLE);
        b.permissionSettingsAction.setEnabled(mInteractionsEnabled);
        TooltipCompat.setTooltipText(b.permissionSettingsAction, b.permissionSettingsAction.getContentDescription());
        b.permissionReferenceAction.setVisibility(mReferencesEnabled ? View.VISIBLE : View.GONE);
        ReferenceAction.bind(b.permissionReferenceAction,
                ReferenceAction.next(r.hasReference, r.referenceDrifted, r.anyModifiable), r.hasReference);
        b.permissionReferenceAction.setEnabled(mInteractionsEnabled);
        b.permissionReferenceAction.setOnClickListener(v -> {
            if (!mInteractionsEnabled || mReferenceAction == null) return;
            mReferenceAction.onReferenceAction(r);
        });
        View.OnClickListener click = v -> {
            if (!mInteractionsEnabled) return;
            if (modifiable) {
                if (mToggle != null) mToggle.onToggle(r);
            } else if (mOpenSettings != null) {
                mOpenSettings.onOpenSettings(r);
            }
        };
        h.itemView.setOnClickListener(click);
        b.permissionSwitch.setOnClickListener(modifiable ? click : null);
        b.permissionSettingsAction.setOnClickListener(click);
    }

    @Override
    public int getItemCount() {
        return mRows.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ItemPermissionAppBinding binding;

        VH(@NonNull ItemPermissionAppBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
