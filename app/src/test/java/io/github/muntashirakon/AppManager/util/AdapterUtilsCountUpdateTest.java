// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.util;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.github.muntashirakon.util.AdapterUtils;

/**
 * The count-only update says "the first N rows changed, the tail went away", whatever really moved.
 * With stable ids RecyclerView matches rows by id during its pre-layout, takes the views of the rows
 * after the removed one, and then finds no view for the last old position: "Inconsistency detected.
 * Invalid item position 4(offset:-1).state:5", which deleting a profile hit (#96).
 */
@RunWith(RobolectricTestRunner.class)
public class AdapterUtilsCountUpdateTest {
    @Test
    public void removingAMiddleRowFromAStableIdGridLaysOut() {
        assertRowsAfterUpdate(true, Arrays.asList("A", "B", "C", "D", "E"), Arrays.asList("A", "B", "D", "E"));
    }

    @Test
    public void removingTheFirstRowFromAStableIdGridLaysOut() {
        assertRowsAfterUpdate(true, Arrays.asList("A", "B", "C", "D", "E"), Arrays.asList("B", "C", "D", "E"));
    }

    @Test
    public void filteringAStableIdGridDownAndBackLaysOut() {
        assertRowsAfterUpdate(true, Arrays.asList("A", "B", "C", "D", "E"), Arrays.asList("C", "E"));
        assertRowsAfterUpdate(true, Arrays.asList("C", "E"), Arrays.asList("A", "B", "C", "D", "E"));
    }

    @Test
    public void removingAMiddleRowFromAPlainListLaysOut() {
        assertRowsAfterUpdate(false, Arrays.asList("A", "B", "C", "D", "E"), Arrays.asList("A", "B", "D", "E"));
    }

    private static void assertRowsAfterUpdate(boolean stableIds, List<String> before, List<String> after) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        RecyclerView recyclerView = new RecyclerView(activity);
        // Two columns like the profiles grid on a wide screen, and room for every row
        recyclerView.setLayoutManager(new GridLayoutManager(activity, 2));
        root.addView(recyclerView, new FrameLayout.LayoutParams(400, 1000));
        activity.setContentView(root);
        RowAdapter adapter = new RowAdapter(before);
        adapter.setHasStableIds(stableIds);
        recyclerView.setAdapter(adapter);
        layout(recyclerView);
        assertEquals(before, shownRows(recyclerView));

        int previousCount = adapter.getItemCount();
        adapter.rows.clear();
        adapter.rows.addAll(after);
        AdapterUtils.notifyDataSetChanged(adapter, previousCount, adapter.getItemCount());
        layout(recyclerView);
        // Let the remove animations end so only the shown rows are left
        recyclerView.getItemAnimator().endAnimations();
        layout(recyclerView);

        assertEquals(after, shownRows(recyclerView));
    }

    private static void layout(@NonNull RecyclerView recyclerView) {
        recyclerView.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY));
        recyclerView.layout(0, 0, 400, 1000);
    }

    @NonNull
    private static List<String> shownRows(@NonNull RecyclerView recyclerView) {
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < recyclerView.getChildCount(); ++i) {
            View child = recyclerView.getChildAt(i);
            RecyclerView.ViewHolder holder = recyclerView.getChildViewHolder(child);
            if (holder.isRecyclable() && holder.getBindingAdapterPosition() != RecyclerView.NO_POSITION) {
                rows.add(((TextView) child).getText().toString());
            }
        }
        return rows;
    }

    private static final class RowAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        final List<String> rows;

        RowAdapter(@NonNull List<String> rows) {
            this.rows = new ArrayList<>(rows);
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            TextView view = new TextView(parent.getContext());
            view.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 100));
            return new RecyclerView.ViewHolder(view) {
            };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            ((TextView) holder.itemView).setText(rows.get(position));
        }

        @Override
        public long getItemId(int position) {
            return rows.get(position).hashCode();
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }
    }
}
