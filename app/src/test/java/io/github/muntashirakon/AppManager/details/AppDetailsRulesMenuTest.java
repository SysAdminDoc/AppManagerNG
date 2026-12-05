// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.concurrent.atomic.AtomicInteger;

import io.github.muntashirakon.AppManager.R;

/**
 * Issue 106: the components menu decided between applying and removing the saved rules by reading the rules again
 * when tapped, so "Apply saved rules" could turn every rule off. It now does what its title says, and the apply item
 * has a check icon instead of the block icon. Issue 101: the "Rules not applied" banner gets an Apply link that runs
 * the same action.
 */
@RunWith(RobolectricTestRunner.class)
public class AppDetailsRulesMenuTest {
    @Test
    public void applySavedRulesAppliesThemEvenWhenTheyNowReadAsApplied() {
        assertTrue(AppDetailsViewModel.shouldApplyRules(AppDetailsViewModel.RULE_NOT_APPLIED, true));
        assertTrue(AppDetailsViewModel.shouldApplyRules(AppDetailsViewModel.RULE_NOT_APPLIED, false));
    }

    @Test
    public void turnOffSavedRulesNeverAppliesThem() {
        assertFalse(AppDetailsViewModel.shouldApplyRules(AppDetailsViewModel.RULE_APPLIED, false));
        assertFalse(AppDetailsViewModel.shouldApplyRules(AppDetailsViewModel.RULE_APPLIED, true));
    }

    @Test
    public void theApplyItemHasACheckIcon() {
        assertEquals(R.drawable.ic_check_circle,
                AppDetailsComponentsFragment.blockMenuIcon(AppDetailsViewModel.RULE_NOT_APPLIED));
        assertEquals(R.drawable.ic_undo,
                AppDetailsComponentsFragment.blockMenuIcon(AppDetailsViewModel.RULE_APPLIED));
    }

    @Test
    public void theBannersApplyLinkRunsTheApplyAction() {
        Context context = RuntimeEnvironment.getApplication();
        AtomicInteger applied = new AtomicInteger();

        CharSequence text = AppDetailsComponentsFragment.buildRulesNotAppliedText(context, applied::incrementAndGet);

        assertTrue(text instanceof Spanned);
        Spanned spanned = (Spanned) text;
        ClickableSpan[] links = spanned.getSpans(0, spanned.length(), ClickableSpan.class);
        assertEquals(1, links.length);
        String linkText = spanned.subSequence(spanned.getSpanStart(links[0]), spanned.getSpanEnd(links[0])).toString();
        assertEquals(context.getString(R.string.apply), linkText);
        assertTrue(text.toString().startsWith(context.getString(R.string.rules_not_applied)));

        links[0].onClick(new TextView(context));

        assertEquals(1, applied.get());
    }
}
