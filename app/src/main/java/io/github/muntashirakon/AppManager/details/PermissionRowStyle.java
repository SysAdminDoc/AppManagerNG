// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;

/**
 * How a permission or app op row tells a dangerous permission apart: a bold title and protection line on a faint
 * red tint, with the protection line in the theme's error color.
 * <p>
 * The tint is a plain red at about 14% over the page's surface rather than the theme's error container, which is an
 * opaque pastel peach in Material themes and washed the text out, worst in the dark theme and for color blind users
 * (#43). The text keeps the page's own colors, so it reads in the light, dark and pure black themes.
 * <p>
 * The emphasis is spans on the text the adapter just set, so a recycled row loses it with its next text. Only the
 * card's background needs putting back, which a normal row does.
 */
public final class PermissionRowStyle {
    /** #D32F2F at 0x24 alpha, laid over the surface so the card stays opaque. */
    @ColorInt
    static final int DANGER_TINT = 0x24D32F2F;

    private PermissionRowStyle() {
    }

    public static void apply(@NonNull MaterialCardView card, @NonNull TextView title, @NonNull TextView protection,
                             boolean dangerous) {
        int surface = MaterialColors.getColor(card, com.google.android.material.R.attr.colorSurface);
        if (!dangerous) {
            card.setCardBackgroundColor(surface);
            return;
        }
        card.setCardBackgroundColor(ColorUtils.compositeColors(DANGER_TINT, surface));
        title.setText(bold(title.getText(), null));
        protection.setText(bold(protection.getText(), MaterialColors.getColor(protection,
                androidx.appcompat.R.attr.colorError)));
    }

    @NonNull
    private static CharSequence bold(@NonNull CharSequence text, @Nullable Integer color) {
        if (TextUtils.isEmpty(text)) {
            return text;
        }
        SpannableStringBuilder sb = new SpannableStringBuilder(text);
        sb.setSpan(new StyleSpan(Typeface.BOLD), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (color != null) {
            sb.setSpan(new ForegroundColorSpan(color), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return sb;
    }
}
