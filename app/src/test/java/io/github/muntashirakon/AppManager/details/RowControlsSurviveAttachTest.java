// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.List;

import io.github.muntashirakon.AppManager.R;

/**
 * A row's buttons and switches keep the state they were bound with once the list attaches the row. The list's
 * text-selection workaround used to turn every TextView in the row off and on again, and buttons and switches are
 * TextViews (#92, #61).
 */
@RunWith(RobolectricTestRunner.class)
public class RowControlsSurviveAttachTest {
    private static final class Holder extends RecyclerView.ViewHolder {
        Holder(@NonNull View itemView) {
            super(itemView);
        }
    }

    /**
     * The list adapter the App Details tabs extend; attaching a row runs its workaround.
     */
    private static final class Adapter extends io.github.muntashirakon.widget.RecyclerView.Adapter<Holder> {
        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
        }

        @Override
        public int getItemCount() {
            return 0;
        }
    }

    @NonNull
    private static ViewGroup row(@LayoutRes int layout) {
        Activity activity = Robolectric.buildActivity(Activity.class).create().get();
        activity.setTheme(R.style.AppTheme_V2);
        FrameLayout parent = new FrameLayout(activity);
        activity.setContentView(parent);
        ViewGroup row = (ViewGroup) activity.getLayoutInflater().inflate(layout, parent, false);
        parent.addView(row);
        return row;
    }

    private static void attach(@NonNull ViewGroup row) {
        new Adapter().onViewAttachedToWindow(new Holder(row));
    }

    @Test
    public void internetSwitchStaysOffWhenTheModeCantChangeIt() {
        ViewGroup row = row(R.layout.item_app_details_perm);
        MaterialSwitch toggle = row.findViewById(R.id.perm_toggle_btn);
        AppDetailsPermissionsFragment.bindInternetSwitch(row, toggle, false, false, v -> {
        });

        attach(row);

        assertFalse(toggle.isEnabled());
        assertTrue(toggle.isChecked());
    }

    @Test
    public void startButtonStaysOffForAServiceThatNeedsRoot() {
        ViewGroup row = row(R.layout.item_app_details_primary);
        MaterialButton launch = row.findViewById(R.id.launch);
        launch.setEnabled(false);

        attach(row);

        assertFalse(launch.isEnabled());
    }

    @Test
    public void enabledButtonAndSelectableTextStayOn() {
        ViewGroup row = row(R.layout.item_app_details_primary);
        MaterialButton launch = row.findViewById(R.id.launch);
        launch.setEnabled(true);
        List<TextView> texts = selectableTexts(row, new ArrayList<>());
        assertFalse(texts.isEmpty());

        attach(row);

        assertTrue(launch.isEnabled());
        for (TextView text : texts) {
            assertTrue(text.isEnabled());
        }
    }

    @NonNull
    private static List<TextView> selectableTexts(@NonNull ViewGroup group, @NonNull List<TextView> found) {
        for (int i = 0; i < group.getChildCount(); ++i) {
            View child = group.getChildAt(i);
            if (child instanceof ViewGroup) {
                selectableTexts((ViewGroup) child, found);
            } else if (child instanceof TextView && ((TextView) child).isTextSelectable()) {
                found.add((TextView) child);
            }
        }
        return found;
    }
}
