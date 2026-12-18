// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.fm.hex;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.textview.MaterialTextView;

import java.util.ArrayList;
import java.util.List;

public class HexLineAdapter extends RecyclerView.Adapter<HexLineAdapter.ViewHolder> {
    private static final int OFFSET_WIDTH_DP = 112;
    private static final int HEX_WIDTH_DP = 430;
    private static final int ASCII_WIDTH_DP = 160;
    private static final int CELL_MIN_HEIGHT_DP = 34;

    @NonNull
    private final List<HexViewerUtils.HexLine> mLines = new ArrayList<>();
    private long mHighlightOffset = HexViewerUtils.NO_HIGHLIGHT;

    public void submitLines(@NonNull List<HexViewerUtils.HexLine> lines, long highlightOffset) {
        int oldCount = getItemCount();
        mLines.clear();
        mLines.addAll(lines);
        mHighlightOffset = highlightOffset;
        int newCount = getItemCount();
        int common = Math.min(oldCount, newCount);
        if (common > 0) {
            notifyItemRangeChanged(0, common);
        }
        if (newCount > oldCount) {
            notifyItemRangeInserted(oldCount, newCount - oldCount);
        } else if (oldCount > newCount) {
            notifyItemRangeRemoved(newCount, oldCount - newCount);
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LinearLayoutCompat row = new LinearLayoutCompat(parent.getContext());
        row.setOrientation(LinearLayoutCompat.HORIZONTAL);
        row.setBaselineAligned(false);
        row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        row.setMinimumHeight(dp(parent.getContext(), CELL_MIN_HEIGHT_DP));
        return new ViewHolder(row);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        if (position == 0) {
            holder.bind("Offset", "Hex", "ASCII", true, false);
            return;
        }
        HexViewerUtils.HexLine line = mLines.get(position - 1);
        holder.bind(HexViewerUtils.formatOffset(line.offset), line.hex, line.ascii, false,
                line.contains(mHighlightOffset));
    }

    @Override
    public int getItemCount() {
        return mLines.size() + 1;
    }

    private static int dp(@NonNull Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        @NonNull
        private final MaterialTextView mOffsetView;
        @NonNull
        private final MaterialTextView mHexView;
        @NonNull
        private final MaterialTextView mAsciiView;

        ViewHolder(@NonNull LinearLayoutCompat itemView) {
            super(itemView);
            mOffsetView = createCell(itemView.getContext(), OFFSET_WIDTH_DP);
            mHexView = createCell(itemView.getContext(), HEX_WIDTH_DP);
            mAsciiView = createCell(itemView.getContext(), ASCII_WIDTH_DP);
            itemView.addView(mOffsetView);
            itemView.addView(mHexView);
            itemView.addView(mAsciiView);
        }

        void bind(@NonNull String offset, @NonNull String hex, @NonNull String ascii, boolean header,
                  boolean highlighted) {
            bindCell(mOffsetView, offset, header, highlighted);
            bindCell(mHexView, hex, header, highlighted);
            bindCell(mAsciiView, ascii, header, highlighted);
        }

        private static void bindCell(@NonNull MaterialTextView textView, @NonNull String value,
                                     boolean header, boolean highlighted) {
            textView.setText(value);
            if (header) {
                textView.setTypeface(Typeface.DEFAULT_BOLD);
            } else {
                textView.setTypeface(Typeface.MONOSPACE, highlighted ? Typeface.BOLD : Typeface.NORMAL);
            }
        }

        @NonNull
        private static MaterialTextView createCell(@NonNull Context context, int widthDp) {
            MaterialTextView textView = new MaterialTextView(context);
            textView.setLayoutParams(new LinearLayoutCompat.LayoutParams(dp(context, widthDp),
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            int paddingHorizontal = dp(context, 8);
            int paddingVertical = dp(context, 5);
            textView.setPadding(paddingHorizontal, paddingVertical, paddingHorizontal, paddingVertical);
            textView.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            textView.setTextIsSelectable(true);
            return textView;
        }
    }
}
