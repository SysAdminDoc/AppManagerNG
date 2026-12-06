// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.widget;

import android.content.Context;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.textview.MaterialTextView;

/**
 * A one-line label for a place with a fixed size, such as a button bar or a row lined up with
 * checkboxes. Text that doesn't fit, often a longer translation, scrolls sideways instead of being
 * cut with "...". Text that fits stays still.
 */
public class MarqueeTextView extends MaterialTextView {
    public MarqueeTextView(@NonNull Context context) {
        super(context);
        init();
    }

    public MarqueeTextView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public MarqueeTextView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setSingleLine(true);
        setEllipsize(TextUtils.TruncateAt.MARQUEE);
        setMarqueeRepeatLimit(-1);
        setHorizontalFadingEdgeEnabled(true);
        super.setSelected(true);
    }

    /**
     * A marquee runs only while its view is selected, so it stays selected even when a parent
     * selects or unselects its children (a menu item does that when it's checked).
     */
    @Override
    public void setSelected(boolean selected) {
        super.setSelected(true);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(@NonNull AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        // Selected only so it scrolls, so screen readers aren't told it's selected
        info.setSelected(false);
    }
}
