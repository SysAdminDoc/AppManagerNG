// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.util;

import static org.junit.Assert.assertEquals;

import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import io.github.muntashirakon.util.AdapterUtils;

/**
 * DiffUtil asks the callback for change payloads while it dispatches, after the adapter's list has
 * been refilled. Reading the live list there threw "Index 88 out of bounds for length 1" when a
 * search narrowed the main list to one app whose row was kept but rebound.
 */
@RunWith(RobolectricTestRunner.class)
public class AdapterUtilsItemCallbackTest {
    /** Rows match by value, and every kept row counts as changed, as the main list's callback does. */
    private static final DiffUtil.ItemCallback<String> ALWAYS_REBIND = new DiffUtil.ItemCallback<String>() {
        @Override
        public boolean areItemsTheSame(@NonNull String oldItem, @NonNull String newItem) {
            return oldItem.equals(newItem);
        }

        @Override
        public boolean areContentsTheSame(@NonNull String oldItem, @NonNull String newItem) {
            return false;
        }
    };

    @Test
    public void narrowingALongListToOneKeptRowDispatches() {
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < 100; ++i) {
            rows.add("app" + i);
        }
        Adapter adapter = new Adapter(rows);

        AdapterUtils.notifyDataSetChanged(adapter, rows, Collections.singletonList("app88"), ALWAYS_REBIND);

        assertEquals(Collections.singletonList("app88"), rows);
        assertEquals(1, adapter.getItemCount());
        assertEquals(1, adapter.changed);
    }

    @Test
    public void handingInTheAdaptersOwnListKeepsItsRows() {
        List<String> rows = new ArrayList<>(List.of("a", "b", "c"));
        Adapter adapter = new Adapter(rows);

        AdapterUtils.notifyDataSetChanged(adapter, rows, rows, ALWAYS_REBIND);

        assertEquals(List.of("a", "b", "c"), rows);
        assertEquals(3, adapter.changed);
    }

    private static final class Adapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final List<String> mRows;
        int changed;

        Adapter(List<String> rows) {
            mRows = rows;
            registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
                @Override
                public void onItemRangeChanged(int positionStart, int itemCount, Object payload) {
                    changed += itemCount;
                }
            });
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new RecyclerView.ViewHolder(new View(parent.getContext())) {
            };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        }

        @Override
        public int getItemCount() {
            return mRows.size();
        }
    }
}
