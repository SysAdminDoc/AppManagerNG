// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import io.github.muntashirakon.AppManager.R;

/**
 * Issue 43: a dangerous permission only differed by a border the row style draws zero wide, so it looked like any
 * other row. It then read bold on the theme's error container, an opaque peach that washed the text out. The row is
 * now a faint red, a plain red at 10 to 15% over the page, with readable text in the light, dark and pure black
 * themes.
 */
@RunWith(RobolectricTestRunner.class)
public class PermissionRowStyleTest {
    /** The app's theme by day and at night, and pure black, which is only used at night. */
    private static final String[] MODES = {"day", "night", "pure black"};
    private static final int RED = 0xFFD32F2F;
    /** 10% and 15% of 255 */
    private static final int LOWEST_ALPHA = 0x1A;
    private static final int HIGHEST_ALPHA = 0x26;

    @Test
    public void aDangerousRowIsBoldOnAFaintRedTint() {
        for (String mode : MODES) {
            MaterialCardView card = row(mode);
            TextView title = card.findViewById(R.id.perm_name);
            TextView protection = card.findViewById(R.id.perm_protection_level);

            PermissionRowStyle.apply(card, title, protection, true);

            int background = card.getCardBackgroundColor().getDefaultColor();
            int surface = MaterialColors.getColor(card, com.google.android.material.R.attr.colorSurface);
            assertTrue(isBold(title));
            assertTrue(isBold(protection));
            assertNotEquals("the tint has to show against the page", surface, background);
            assertTrue("not a faint red over the page: " + Integer.toHexString(background),
                    isFaintRedOver(background, surface));
            assertTrue("title contrast by " + mode,
                    ColorUtils.calculateContrast(title.getCurrentTextColor(), background) >= 4.5);
            assertTrue("protection line contrast by " + mode,
                    ColorUtils.calculateContrast(spanColor(protection), background) >= 4.5);
        }
    }

    private static boolean isFaintRedOver(int background, int surface) {
        for (int alpha = LOWEST_ALPHA; alpha <= HIGHEST_ALPHA; ++alpha) {
            if (ColorUtils.compositeColors(ColorUtils.setAlphaComponent(RED, alpha), surface) == background) {
                return true;
            }
        }
        return false;
    }

    private static int spanColor(@NonNull TextView view) {
        CharSequence text = view.getText();
        if (text instanceof Spanned) {
            ForegroundColorSpan[] spans = ((Spanned) text).getSpans(0, text.length(), ForegroundColorSpan.class);
            if (spans.length > 0) {
                return spans[spans.length - 1].getForegroundColor();
            }
        }
        return view.getCurrentTextColor();
    }

    @Test
    public void aNormalRowKeepsThePlainLook() {
        for (String mode : MODES) {
            MaterialCardView card = row(mode);
            TextView title = card.findViewById(R.id.perm_name);
            TextView protection = card.findViewById(R.id.perm_protection_level);

            PermissionRowStyle.apply(card, title, protection, false);

            assertFalse(isBold(title));
            assertFalse(isBold(protection));
            assertEquals(MaterialColors.getColor(card, com.google.android.material.R.attr.colorSurface),
                    card.getCardBackgroundColor().getDefaultColor());
        }
    }

    @Test
    public void aRecycledRowLosesTheDangerLook() {
        MaterialCardView card = row("day");
        TextView title = card.findViewById(R.id.perm_name);
        TextView protection = card.findViewById(R.id.perm_protection_level);
        PermissionRowStyle.apply(card, title, protection, true);

        // The adapter binds the next permission's text, then styles it
        title.setText("android.permission.INTERNET");
        protection.setText("normal|granted");
        PermissionRowStyle.apply(card, title, protection, false);

        assertFalse(isBold(title));
        assertFalse(isBold(protection));
        assertEquals(MaterialColors.getColor(card, com.google.android.material.R.attr.colorSurface),
                card.getCardBackgroundColor().getDefaultColor());
    }

    private static boolean isBold(@NonNull TextView view) {
        CharSequence text = view.getText();
        if (!(text instanceof Spanned)) return false;
        for (StyleSpan span : ((Spanned) text).getSpans(0, text.length(), StyleSpan.class)) {
            if (span.getStyle() == Typeface.BOLD && ((Spanned) text).getSpanStart(span) == 0
                    && ((Spanned) text).getSpanEnd(span) == text.length()) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    private static MaterialCardView row(@NonNull String mode) {
        // The app's theme takes its night colors from values-night, as Prefs.Appearance.getAppTheme() picks it
        RuntimeEnvironment.setQualifiers(mode.equals("day") ? "+notnight" : "+night");
        Activity activity = Robolectric.buildActivity(Activity.class).create().get();
        activity.setTheme(mode.equals("pure black") ? R.style.AppTheme_V2_Amoled : R.style.AppTheme_V2);
        FrameLayout parent = new FrameLayout(activity);
        activity.setContentView(parent);
        MaterialCardView card = (MaterialCardView) activity.getLayoutInflater()
                .inflate(R.layout.item_app_details_perm, parent, false);
        parent.addView(card);
        ((TextView) card.findViewById(R.id.perm_name)).setText("android.permission.CAMERA");
        ((TextView) card.findViewById(R.id.perm_protection_level)).setText("dangerous|granted");
        return card;
    }
}
