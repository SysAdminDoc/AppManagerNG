// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.LooperMode;
import org.robolectric.util.ReflectionHelpers;

import java.util.List;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class AppInfoFragmentListRefreshTest {
    private AppInfoFragment mFragment;
    private AppInfoRecyclerAdapter mAdapter;
    private List<ListItem> mListItems;

    @Before
    public void setUp() {
        mFragment = new AppInfoFragment();
        mAdapter = new AppInfoRecyclerAdapter(ApplicationProvider.getApplicationContext());
        ReflectionHelpers.setField(mFragment, "mAdapter", mAdapter);
        mListItems = ReflectionHelpers.getField(mFragment, "mListItems");
    }

    @Test
    public void queuedUpdateUsesSnapshotAfterWorkerClearsList() {
        queueUpdate(0, ListItem.newGroupStart("Storage"));
        synchronized (mListItems) {
            mListItems.clear();
            mListItems.add(ListItem.newInlineItem("Disk", "42 MB"));
        }

        shadowOf(Looper.getMainLooper()).idle();

        assertEquals(1, mAdapter.getItemCount());
        assertEquals(ListItem.LIST_ITEM_GROUP_BEGIN, mAdapter.getItemViewType(0));
    }

    @Test
    public void olderRefreshCannotOverwriteTheLatestRows() {
        ReflectionHelpers.setField(mFragment, "mListGeneration", 1);
        queueUpdate(1, ListItem.newInlineItem("Disk", "42 MB"));
        queueUpdate(0, ListItem.newGroupStart("Stale"));

        shadowOf(Looper.getMainLooper()).idle();

        assertEquals(1, mAdapter.getItemCount());
        assertEquals(ListItem.LIST_ITEM_INLINE, mAdapter.getItemViewType(0));
    }

    @Test
    public void updateFromDestroyedViewDoesNotReachReplacementAdapter() {
        queueUpdate(0, ListItem.newGroupStart("Previous view"));
        mFragment.onDestroyView();
        AppInfoRecyclerAdapter replacement = new AppInfoRecyclerAdapter(ApplicationProvider.getApplicationContext());
        ReflectionHelpers.setField(mFragment, "mAdapter", replacement);

        shadowOf(Looper.getMainLooper()).idle();

        assertEquals(0, mAdapter.getItemCount());
        assertEquals(0, replacement.getItemCount());
    }

    private void queueUpdate(int generation, ListItem item) {
        synchronized (mListItems) {
            mListItems.clear();
            mListItems.add(item);
            ReflectionHelpers.callInstanceMethod(mFragment, "postVerticalListUpdate",
                    ReflectionHelpers.ClassParameter.from(int.class, generation));
        }
    }
}
