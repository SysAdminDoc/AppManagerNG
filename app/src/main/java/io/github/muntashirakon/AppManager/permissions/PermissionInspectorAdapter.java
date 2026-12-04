// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.permissions;

import android.content.res.Resources;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.textview.MaterialTextView;

import java.util.ArrayList;
import java.util.List;

import io.github.muntashirakon.AppManager.R;

class PermissionInspectorAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    interface OnRowClick {
        void onClick(@NonNull PermissionInspectorViewModel.Row row);
    }

    private static final int TYPE_SECTION = 0;
    private static final int TYPE_ROW = 1;

    /** Rows, with an Integer section title before each run of rows from the same section. */
    private final List<Object> mItems = new ArrayList<>();
    private final OnRowClick mClick;

    PermissionInspectorAdapter(OnRowClick click) {
        mClick = click;
    }

    void submit(List<PermissionInspectorViewModel.Row> rows) {
        List<Object> items = new ArrayList<>();
        if (rows != null) {
            int section = 0;
            for (PermissionInspectorViewModel.Row row : rows) {
                if (row.sectionRes != section) {
                    section = row.sectionRes;
                    items.add(section);
                }
                items.add(row);
            }
        }
        // The screen reloads its counts each time it comes back. Rows that stay are updated where they are, so the
        // list keeps its place (#62).
        List<Object> old = new ArrayList<>(mItems);
        DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return old.size();
            }

            @Override
            public int getNewListSize() {
                return items.size();
            }

            @Override
            public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
                return key(old.get(oldItemPosition)).equals(key(items.get(newItemPosition)));
            }

            @Override
            public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
                Object before = old.get(oldItemPosition);
                Object after = items.get(newItemPosition);
                if (before instanceof Integer || after instanceof Integer) {
                    return before.equals(after);
                }
                PermissionInspectorViewModel.Row a = (PermissionInspectorViewModel.Row) before;
                PermissionInspectorViewModel.Row b = (PermissionInspectorViewModel.Row) after;
                return a.requestedCount == b.requestedCount && a.grantedCount == b.grantedCount
                        && a.stateKnown == b.stateKnown;
            }
        });
        mItems.clear();
        mItems.addAll(items);
        diff.dispatchUpdatesTo(this);
    }

    @NonNull
    private static Object key(@NonNull Object item) {
        if (item instanceof Integer) {
            return item;
        }
        PermissionInspectorViewModel.Row row = (PermissionInspectorViewModel.Row) item;
        if (row.group != null) {
            return "group:" + row.group.id;
        }
        return "special:" + (row.special != null ? row.special.id : row.labelRes);
    }

    @Override
    public int getItemViewType(int position) {
        return mItems.get(position) instanceof Integer ? TYPE_SECTION : TYPE_ROW;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_SECTION) {
            return new SectionVH(inflater.inflate(R.layout.item_permission_section, parent, false));
        }
        return new VH(inflater.inflate(R.layout.item_permission_group, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Object item = mItems.get(position);
        if (holder instanceof SectionVH) {
            ((SectionVH) holder).title.setText((Integer) item);
            return;
        }
        VH h = (VH) holder;
        PermissionInspectorViewModel.Row r = (PermissionInspectorViewModel.Row) item;
        Resources res = h.itemView.getResources();
        String label = res.getString(r.labelRes);
        String groupSummary = res.getString(r.summaryRes);
        String countSummary;
        if (r.stateKnown) {
            countSummary = res.getString(R.string.perm_inspector_count_fmt, r.grantedCount, r.requestedCount);
            h.count.setText(res.getString(R.string.perm_inspector_count_short_fmt, r.grantedCount,
                    r.requestedCount));
        } else {
            countSummary = res.getQuantityString(R.plurals.perm_inspector_count_unknown, r.requestedCount,
                    r.requestedCount);
            h.count.setText(res.getString(R.string.perm_inspector_count_unknown_short_fmt, r.requestedCount));
        }
        h.icon.setImageResource(r.iconRes);
        h.label.setText(label);
        h.summary.setText(groupSummary);
        h.itemView.setContentDescription(res.getString(R.string.perm_inspector_group_a11y, label, countSummary,
                groupSummary));
        h.itemView.setOnClickListener(v -> {
            if (mClick != null) mClick.onClick(r);
        });
    }

    @Override
    public int getItemCount() {
        return mItems.size();
    }

    static class SectionVH extends RecyclerView.ViewHolder {
        final MaterialTextView title;

        SectionVH(@NonNull View v) {
            super(v);
            title = (MaterialTextView) v;
        }
    }

    static class VH extends RecyclerView.ViewHolder {
        final ImageView icon;
        final MaterialTextView label;
        final MaterialTextView summary;
        final MaterialTextView count;

        VH(@NonNull View v) {
            super(v);
            icon = v.findViewById(R.id.icon);
            label = v.findViewById(R.id.label);
            summary = v.findViewById(R.id.summary);
            count = v.findViewById(R.id.granted_count);
        }
    }
}
