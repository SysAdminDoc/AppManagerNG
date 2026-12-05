// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import java.util.List;

import io.github.muntashirakon.AppManager.details.struct.AppDetailsItem;
import io.github.muntashirakon.util.AdapterUtils;

final class AppDetailsAdapterUtils {
    private static final int NO_POSITION = -1;

    private AppDetailsAdapterUtils() {
    }

    static boolean notifyItemChangedIfPresent(@NonNull androidx.recyclerview.widget.RecyclerView.Adapter<?> adapter,
                                              @NonNull List<AppDetailsItem<?>> adapterList,
                                              @NonNull AppDetailsItem<?> expectedItem) {
        int currentPosition;
        synchronized (adapterList) {
            currentPosition = findIdentityPosition(adapterList, expectedItem);
        }
        if (currentPosition == NO_POSITION) {
            return false;
        }
        adapter.notifyItemChanged(currentPosition, AdapterUtils.STUB);
        return true;
    }

    /**
     * Sends a long press on a row's selectable text to the row. Permission and app op rows let every line be
     * selected, so a long press there picked a word instead of opening the row's menu. A double tap still selects.
     *
     * @param rowHasAction Whether the row does anything on a long press. Without that, the text selects as usual.
     */
    static void passLongPressToRow(@NonNull ViewGroup row, boolean rowHasAction) {
        passLongPressToRow(row, row, rowHasAction);
    }

    /**
     * The text a row's Copy item puts on the clipboard: each line the row shows, top to bottom, one per line.
     * Hidden lines and the row's buttons are left out.
     */
    @NonNull
    static String rowText(@NonNull ViewGroup row) {
        StringBuilder text = new StringBuilder();
        appendRowText(row, text);
        return text.toString();
    }

    private static void appendRowText(@NonNull ViewGroup parent, @NonNull StringBuilder text) {
        for (int i = 0; i < parent.getChildCount(); ++i) {
            View child = parent.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) {
                continue;
            }
            if (child instanceof ViewGroup) {
                appendRowText((ViewGroup) child, text);
            } else if (child instanceof TextView && !(child instanceof Button)) {
                TextView line = (TextView) child;
                // The row's lines are selectable text; a label-only TextView (a chip, a badge) is not
                if (!line.isTextSelectable() || TextUtils.isEmpty(line.getText())) {
                    continue;
                }
                if (text.length() > 0) {
                    text.append('\n');
                }
                text.append(line.getText());
            }
        }
    }

    private static void passLongPressToRow(@NonNull View row, @NonNull ViewGroup parent, boolean rowHasAction) {
        for (int i = 0; i < parent.getChildCount(); ++i) {
            View child = parent.getChildAt(i);
            if (child instanceof ViewGroup) {
                passLongPressToRow(row, (ViewGroup) child, rowHasAction);
            } else if (child instanceof TextView && ((TextView) child).isTextSelectable()) {
                child.setOnLongClickListener(rowHasAction ? v -> row.performLongClick() : null);
            }
        }
    }

    @VisibleForTesting
    static int findIdentityPosition(@NonNull List<AppDetailsItem<?>> adapterList,
                                    @NonNull AppDetailsItem<?> expectedItem) {
        for (int i = 0; i < adapterList.size(); ++i) {
            if (adapterList.get(i) == expectedItem) {
                return i;
            }
        }
        return NO_POSITION;
    }
}
