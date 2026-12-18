// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.util;

import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.IntRange;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.collection.SimpleArrayMap;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class AdapterUtils {
    public static final Object STUB = new Object();

    private static class SimpleListDiffCallback<T> extends DiffUtil.Callback {
        private final List<T> mOldList;
        private final List<T> mNewList;
        private final int mStartPosition;

        private SimpleListDiffCallback(@NonNull List<T> oldList, @Nullable List<T> newList) {
            mOldList = oldList;
            mNewList = newList;
            mStartPosition = 0;
        }


        private SimpleListDiffCallback(@NonNull List<T> oldList, @Nullable List<T> newList, int startPosition) {
            mOldList = oldList;
            mNewList = newList;
            mStartPosition = startPosition;
        }

        @Override
        public int getOldListSize() {
            return mOldList.size();
        }

        @Override
        public int getNewListSize() {
            return (mNewList != null ? mNewList.size() : 0) + mStartPosition;
        }

        @Override
        public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
            if (newItemPosition < mStartPosition) {
                // A placeholder slot in the new list only matches an old placeholder
                // (both null). Matching an old data row here would emit a bogus move.
                return oldItemPosition < mStartPosition;
            }
            if (mNewList == null) {
                return false;
            }
            return Objects.equals(mOldList.get(oldItemPosition), mNewList.get(newItemPosition - mStartPosition));
        }

        @Override
        public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
            if (newItemPosition < mStartPosition) {
                // Only equal when both sides are placeholders.
                return oldItemPosition < mStartPosition;
            }
            return false;
        }

        @Nullable
        @Override
        public Object getChangePayload(int oldItemPosition, int newItemPosition) {
            return AdapterUtils.STUB;
        }
    }

    private static class SimpleArrayMapDiffCallback<K, V> extends DiffUtil.Callback {
        private final SimpleArrayMap<K, V> mOldList;
        private final SimpleArrayMap<K, V> mNewList;

        private SimpleArrayMapDiffCallback(@NonNull SimpleArrayMap<K, V> oldList, @Nullable SimpleArrayMap<K, V> newList) {
            mOldList = oldList;
            mNewList = newList;
        }

        @Override
        public int getOldListSize() {
            return mOldList.size();
        }

        @Override
        public int getNewListSize() {
            return mNewList != null ? mNewList.size() : 0;
        }

        @Override
        public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
            if (mNewList == null) {
                return false;
            }
            return Objects.equals(mOldList.keyAt(oldItemPosition), mNewList.keyAt(newItemPosition));
        }

        @Override
        public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
            return mNewList != null
                    && Objects.equals(mOldList.valueAt(oldItemPosition), mNewList.valueAt(newItemPosition));
        }

        @Nullable
        @Override
        public Object getChangePayload(int oldItemPosition, int newItemPosition) {
            return AdapterUtils.STUB;
        }
    }

    public static <T, V> void notifyDataSetChanged(@NonNull RecyclerView.Adapter<?> adapter,
                                                   @NonNull SimpleArrayMap<T, V> baseList,
                                                   @Nullable SimpleArrayMap<T, V> newList) {
        DiffUtil.DiffResult result = DiffUtil.calculateDiff(new SimpleArrayMapDiffCallback<>(baseList, newList));
        baseList.clear();
        if (newList != null) {
            baseList.putAll(newList);
        }
        result.dispatchUpdatesTo(adapter);
    }

    public static <T> void notifyDataSetChanged(@NonNull RecyclerView.Adapter<?> adapter,
                                                @NonNull List<T> baseList,
                                                @Nullable List<T> newList) {
        notifyDataSetChanged(adapter, 0, baseList, newList);
    }

    /**
     * Diffs {@code baseList} against {@code newList} using an explicit {@link DiffUtil.ItemCallback}
     * so unchanged rows are not needlessly rebound when models use identity-only {@code equals()}.
     */
    public static <T> void notifyDataSetChanged(@NonNull RecyclerView.Adapter<?> adapter,
                                                @NonNull List<T> baseList,
                                                @Nullable List<T> newList,
                                                @NonNull DiffUtil.ItemCallback<T> itemCallback) {
        // The callback is read again while the result is dispatched (getChangePayload), after
        // baseList has been refilled below, so it works on copies of both lists. A caller may
        // also hand in baseList itself as newList.
        final List<T> oldItems = new ArrayList<>(baseList);
        final List<T> newItems = newList != null ? new ArrayList<>(newList) : null;
        DiffUtil.DiffResult result = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return oldItems.size();
            }

            @Override
            public int getNewListSize() {
                return newItems != null ? newItems.size() : 0;
            }

            @Override
            public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
                if (newItems == null) {
                    return false;
                }
                T oldItem = oldItems.get(oldItemPosition);
                T newItem = newItems.get(newItemPosition);
                if (oldItem == newItem) {
                    return true;
                }
                if (oldItem == null || newItem == null) {
                    return false;
                }
                return itemCallback.areItemsTheSame(oldItem, newItem);
            }

            @Override
            public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
                if (newItems == null) {
                    return false;
                }
                T oldItem = oldItems.get(oldItemPosition);
                T newItem = newItems.get(newItemPosition);
                if (oldItem == null || newItem == null) {
                    return oldItem == newItem;
                }
                return itemCallback.areContentsTheSame(oldItem, newItem);
            }

            @Nullable
            @Override
            public Object getChangePayload(int oldItemPosition, int newItemPosition) {
                if (newItems == null) {
                    return STUB;
                }
                T oldItem = oldItems.get(oldItemPosition);
                T newItem = newItems.get(newItemPosition);
                if (oldItem == null || newItem == null) {
                    return STUB;
                }
                Object payload = itemCallback.getChangePayload(oldItem, newItem);
                return payload != null ? payload : STUB;
            }
        });
        baseList.clear();
        if (newItems != null) {
            baseList.addAll(newItems);
        }
        result.dispatchUpdatesTo(adapter);
    }

    public static <T> void notifyDataSetChanged(@NonNull RecyclerView.Adapter<?> adapter,
                                                @IntRange(from = 0) int startIndex,
                                                @NonNull List<T> baseList,
                                                @Nullable List<T> newList) {
        // base list always has placeholders < startIndex, newList do not. So, it is necessary to
        // offset the placeholders during comparison.
        DiffUtil.DiffResult result = DiffUtil.calculateDiff(new SimpleListDiffCallback<>(baseList, newList, startIndex));
        baseList.clear();
        // Add |startIndex| no. of null as placeholders
        for (int i = 0; i < startIndex; ++i) {
            baseList.add(null);
        }
        if (newList != null) {
            baseList.addAll(newList);
        }
        // When dispatching updates, null items are never updated in partial update.
        result.dispatchUpdatesTo(adapter);
    }

    public static void notifyDataSetChanged(@NonNull RecyclerView.Adapter<?> adapter, int previousCount,
                                            int currentCount) {
        if (Thread.currentThread() != Looper.getMainLooper().getThread()) {
            // Main thread is required
            throw new RuntimeException("Must be called on the UI thread");
        }
        if (adapter.hasStableIds() && previousCount != currentCount) {
            // Counts alone can't say which rows went or came, so the changes below describe the wrong rows. With
            // stable ids RecyclerView then matches rows by id in its pre-layout, takes the views of the rows after a
            // removed one, and finds no view for the last old position ("Inconsistency detected. Invalid item
            // position"). A full change lets it match every row by id instead, and it still animates.
            adapter.notifyDataSetChanged();
            return;
        }
        if (previousCount > currentCount) {
            // Some values are removed
            if (currentCount > 0) {
                adapter.notifyItemRangeChanged(0, currentCount, STUB);
            }
            adapter.notifyItemRangeRemoved(currentCount + 0, previousCount - currentCount);
        } else if (previousCount < currentCount) {
            // Some values are added
            if (previousCount > 0) {
                adapter.notifyItemRangeChanged(0, previousCount, STUB);
            }
            adapter.notifyItemRangeInserted(previousCount + 0, currentCount - previousCount);
        } else if (previousCount > 0) {
            // No values are added or removed
            adapter.notifyItemRangeChanged(0, previousCount, STUB);
        }
    }

    public static boolean isStartingSearch(@Nullable String oldSearchQuery, @Nullable String newSearchQuery) {
        return isEmpty(oldSearchQuery) && !isEmpty(newSearchQuery);
    }

    public static boolean isClearingSearch(@Nullable String oldSearchQuery, @Nullable String newSearchQuery) {
        return !isEmpty(oldSearchQuery) && isEmpty(newSearchQuery);
    }

    private static boolean isEmpty(@Nullable String value) {
        return value == null || value.isEmpty();
    }

    public static void setVisible(@NonNull View v, boolean visible) {
        if (visible && v.getVisibility() != View.VISIBLE) {
            v.setVisibility(View.VISIBLE);
        } else if (!visible && v.getVisibility() != View.GONE) {
            v.setVisibility(View.GONE);
        }
    }

    public static <VH extends RecyclerView.ViewHolder> void fixTextSelectionInView(@NonNull VH holder) {
        fixTextSelectionInView(holder.itemView);
    }

    private static void fixTextSelectionInView(@Nullable View view) {
        if (view instanceof TextView) {
            TextView tv = (TextView) view;
            // Only selectable text needs the enabled toggle. Buttons and switches are TextViews too, and the toggle
            // turned one its row had turned off back on (#92, #61), so anything else keeps the state it was bound with.
            if (tv.isTextSelectable() && tv.isEnabled()) {
                tv.setEnabled(false);
                tv.setEnabled(true);
            }
        } else if (view instanceof ViewGroup) {
            // If it's a ViewGroup, recurse into children
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                fixTextSelectionInView(vg.getChildAt(i));
            }
        }
    }
}
