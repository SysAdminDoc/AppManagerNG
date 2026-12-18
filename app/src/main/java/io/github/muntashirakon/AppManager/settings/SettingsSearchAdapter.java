// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.settings;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import io.github.muntashirakon.AppManager.databinding.ItemSettingsSearchBinding;
import io.github.muntashirakon.util.AdapterUtils;

/** Compact RecyclerView adapter for the Settings search overlay. */
public final class SettingsSearchAdapter extends RecyclerView.Adapter<SettingsSearchAdapter.Holder> {

    public interface OnResultClickListener {
        void onResultClicked(@NonNull SettingsSearchIndex.Entry entry);
    }

    @NonNull
    private final List<SettingsSearchIndex.Entry> mEntries = new ArrayList<>();
    @Nullable
    private OnResultClickListener mListener;

    public void setListener(@Nullable OnResultClickListener listener) {
        mListener = listener;
    }

    public void submit(@NonNull List<SettingsSearchIndex.Entry> entries) {
        AdapterUtils.notifyDataSetChanged(this, mEntries, entries,
                new DiffUtil.ItemCallback<SettingsSearchIndex.Entry>() {
                    @Override
                    public boolean areItemsTheSame(@NonNull SettingsSearchIndex.Entry oldItem,
                                                   @NonNull SettingsSearchIndex.Entry newItem) {
                        return Objects.equals(oldItem.parentKey, newItem.parentKey)
                                && Objects.equals(oldItem.targetKey, newItem.targetKey)
                                && Objects.equals(oldItem.title.toString(), newItem.title.toString());
                    }

                    @Override
                    public boolean areContentsTheSame(@NonNull SettingsSearchIndex.Entry oldItem,
                                                      @NonNull SettingsSearchIndex.Entry newItem) {
                        return Objects.equals(oldItem.title.toString(), newItem.title.toString())
                                && Objects.equals(
                                        oldItem.summary != null ? oldItem.summary.toString() : null,
                                        newItem.summary != null ? newItem.summary.toString() : null)
                                && Objects.equals(oldItem.parentLabel.toString(), newItem.parentLabel.toString());
                    }
                });
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemSettingsSearchBinding binding = ItemSettingsSearchBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new Holder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        SettingsSearchIndex.Entry entry = mEntries.get(position);
        holder.binding.settingsSearchTitle.setText(entry.title);
        if (entry.summary != null && entry.summary.length() > 0) {
            holder.binding.settingsSearchSummary.setText(entry.summary);
            holder.binding.settingsSearchSummary.setVisibility(View.VISIBLE);
        } else {
            holder.binding.settingsSearchSummary.setVisibility(View.GONE);
        }
        holder.binding.settingsSearchBreadcrumb.setText(entry.parentLabel);
        holder.itemView.setOnClickListener(v -> {
            if (mListener != null) {
                mListener.onResultClicked(entry);
            }
        });
    }

    @Override
    public int getItemCount() {
        return mEntries.size();
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final ItemSettingsSearchBinding binding;

        Holder(@NonNull ItemSettingsSearchBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
