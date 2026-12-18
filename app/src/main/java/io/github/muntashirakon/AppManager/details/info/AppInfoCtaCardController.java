// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import static io.github.muntashirakon.AppManager.utils.UIUtils.displayLongToast;
import static io.github.muntashirakon.AppManager.utils.UIUtils.displayShortToast;
import static io.github.muntashirakon.AppManager.utils.UIUtils.getColoredText;
import static io.github.muntashirakon.AppManager.utils.UIUtils.getSmallerText;

import android.content.Context;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.UiThread;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.details.AppDetailsViewModel;
import io.github.muntashirakon.AppManager.rules.compontents.ComponentUtils;
import io.github.muntashirakon.AppManager.rules.compontents.TrackerCategory;
import io.github.muntashirakon.AppManager.rules.struct.ComponentRule;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.settings.FeatureController;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.appearance.ColorCodes;
import io.github.muntashirakon.dialog.SearchableMultiChoiceDialogBuilder;

/**
 * Manages the Tracker and Dangerous Permissions summary CTA cards and tracker checklist flow
 * extracted from {@link AppInfoFragment}.
 */
final class AppInfoCtaCardController {
    interface Host {
        @NonNull
        Fragment getFragment();

        @Nullable
        AppDetailsViewModel getMainModel();

        @Nullable
        String getPackageName();

        int getUserId();

        boolean isExternalApk();

        void showProgressIndicator(boolean show);

        void refreshDetails();

        void openScanner();

        void openDangerousPermissions();
    }

    private AppInfoCtaCardController() {
    }

    static void bindRowClicks(@NonNull View row, @NonNull View button, @NonNull View.OnClickListener onRow,
                              @NonNull View.OnClickListener onButton) {
        button.setOnClickListener(onButton);
        row.setOnClickListener(onRow);
    }

    @MainThread
    static void setupTrackerCtaCard(@NonNull Host host,
                                    @Nullable View card,
                                    @NonNull TextView titleView,
                                    @NonNull TextView subtitleView,
                                    @NonNull MaterialButton actionButton,
                                    @NonNull AppInfoViewModel.TagCloud tagCloud) {
        if (card == null) return;
        AppDetailsViewModel mainModel = host.getMainModel();
        if (mainModel == null || tagCloud.trackerComponents == null || tagCloud.trackerComponents.isEmpty()
                || host.isExternalApk()
                || !SelfPermissions.canModifyAppComponentStates(host.getUserId(), host.getPackageName(),
                        mainModel.isTestOnlyApp())) {
            card.setVisibility(View.GONE);
            card.setOnClickListener(null);
            return;
        }
        Context context = host.getFragment().requireContext();
        card.setVisibility(View.VISIBLE);
        int count = tagCloud.trackerComponents.size();
        int trackerColor = ColorCodes.getTrackerRiskIndicatorColor(context, count);
        int blockedColor = ColorCodes.getComponentTrackerBlockedIndicatorColor(context);
        int active = TrackerChecklist.countActive(tagCloud.trackerComponents);
        boolean allBlocked = active == 0;
        if (allBlocked) {
            titleView.setText(context.getResources().getQuantityString(
                    R.plurals.tracker_cta_title_all_blocked, count, count));
            titleView.setTextColor(blockedColor);
            subtitleView.setText(R.string.tracker_cta_subtitle_all_blocked);
            actionButton.setText(R.string.unblock);
        } else {
            titleView.setText(active == count
                    ? context.getResources().getQuantityString(R.plurals.tracker_cta_title_unblocked, count, count)
                    : context.getResources().getQuantityString(R.plurals.tracker_cta_title_active, count, active, count));
            titleView.setTextColor(trackerColor);
            String breakdown = buildTrackerCategoryBreakdown(context, tagCloud);
            subtitleView.setText(breakdown != null
                    ? breakdown
                    : context.getString(R.string.tracker_cta_subtitle_unblocked));
            actionButton.setText(R.string.block);
        }
        List<ComponentRule> trackers = tagCloud.trackerComponents;
        View.OnClickListener quickAction = v -> applyTrackerRules(host,
                allBlocked ? Collections.emptyList() : trackers,
                allBlocked ? trackers : Collections.emptyList());
        bindRowClicks(card, actionButton, v -> showTrackerChecklist(host, trackers), quickAction);
    }

    @MainThread
    static void setupPermsCtaCard(@NonNull Host host,
                                  @Nullable View card,
                                  @NonNull TextView titleView,
                                  @NonNull TextView subtitleView,
                                  @NonNull MaterialButton actionButton,
                                  @NonNull AppInfoViewModel.TagCloud tagCloud) {
        if (card == null) return;
        if (host.isExternalApk()
                || tagCloud.dangerousPermissionGranted == 0
                || tagCloud.dangerousPermissionTotal == 0) {
            card.setVisibility(View.GONE);
            card.setOnClickListener(null);
            return;
        }
        Context context = host.getFragment().requireContext();
        card.setVisibility(View.VISIBLE);
        int permissionColor = ColorCodes.getPermissionRiskIndicatorColor(context,
                tagCloud.dangerousPermissionGranted, tagCloud.dangerousPermissionTotal);
        titleView.setText(context.getString(R.string.perms_cta_title,
                tagCloud.dangerousPermissionGranted, tagCloud.dangerousPermissionTotal));
        titleView.setTextColor(permissionColor);
        AppDetailsViewModel mainModel = host.getMainModel();
        boolean canRevoke = mainModel != null
                && SelfPermissions.canModifyAppComponentStates(host.getUserId(), host.getPackageName(),
                        mainModel.isTestOnlyApp());
        View.OnClickListener openList = v -> host.openDangerousPermissions();
        if (canRevoke) {
            subtitleView.setText(R.string.perms_cta_subtitle_can_revoke);
            actionButton.setText(R.string.revoke);
            actionButton.setEnabled(true);
            View.OnClickListener revoke = v -> {
                AppDetailsViewModel model = host.getMainModel();
                if (model == null || !host.getFragment().isAdded()) return;
                host.showProgressIndicator(true);
                actionButton.setEnabled(false);
                ThreadUtils.postOnBackgroundThread(() -> {
                    boolean ok = model.revokeDangerousPermissions();
                    ThreadUtils.postOnMainThread(() -> {
                        if (!host.getFragment().isAdded()) return;
                        host.showProgressIndicator(false);
                        displayShortToast(ok ? R.string.done : R.string.failed);
                        host.refreshDetails();
                    });
                });
            };
            bindRowClicks(card, actionButton, openList, revoke);
        } else {
            subtitleView.setText(R.string.perms_cta_subtitle_no_privilege);
            actionButton.setText(R.string.view);
            actionButton.setEnabled(true);
            bindRowClicks(card, actionButton, openList, openList);
        }
    }

    @MainThread
    private static void applyTrackerRules(@NonNull Host host,
                                          @NonNull List<ComponentRule> toBlock,
                                          @NonNull List<ComponentRule> toUnblock) {
        AppDetailsViewModel model = host.getMainModel();
        if (model == null || !host.getFragment().isAdded() || (toBlock.isEmpty() && toUnblock.isEmpty())) return;
        host.showProgressIndicator(true);
        ThreadUtils.postOnBackgroundThread(() -> {
            boolean success = true;
            if (!toBlock.isEmpty()) {
                success = model.addRules(toBlock, true);
            }
            if (!toUnblock.isEmpty()) {
                success &= model.removeRules(toUnblock, true);
            }
            boolean applied = success;
            ThreadUtils.postOnMainThread(() -> finishTrackerAction(host, applied));
        });
    }

    @UiThread
    private static void finishTrackerAction(@NonNull Host host, boolean success) {
        if (!host.getFragment().isAdded()) return;
        host.showProgressIndicator(false);
        if (success) {
            displayShortToast(R.string.done);
        } else {
            displayLongToast(R.string.rules_apply_failed);
        }
        host.refreshDetails();
    }

    @MainThread
    private static void showTrackerChecklist(@NonNull Host host, @NonNull List<ComponentRule> trackers) {
        if (!host.getFragment().isAdded()) return;
        Context context = host.getFragment().requireContext();
        SearchableMultiChoiceDialogBuilder<ComponentRule> builder = new SearchableMultiChoiceDialogBuilder<>(context,
                trackers, trackerChecklistNames(context, trackers))
                .setTitle(TrackerChecklist.title(context, trackers))
                .addSelections(TrackerChecklist.checkedAtStart(trackers))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.apply, (dialog, which, selectedItems) -> {
                    TrackerChecklist.Changes changes = TrackerChecklist.changes(trackers, selectedItems);
                    applyTrackerRules(host, changes.toBlock, changes.toUnblock);
                });
        if (FeatureController.isScannerEnabled()) {
            builder.setNeutralButton(R.string.scanner, (dialog, which, selectedItems) -> host.openScanner());
        }
        builder.show();
    }

    @NonNull
    static CharSequence[] trackerChecklistNames(@NonNull Context context,
                                                @NonNull List<ComponentRule> trackers) {
        int blockedColor = ColorCodes.getComponentTrackerBlockedIndicatorColor(context);
        CharSequence[] names = new CharSequence[trackers.size()];
        for (int i = 0; i < names.length; ++i) {
            ComponentRule rule = trackers.get(i);
            boolean blocked = rule.isBlocked();
            CharSequence state = getSmallerText(context.getString(blocked
                    ? R.string.perm_app_status_blocked
                    : R.string.perm_app_status_active));
            CharSequence name = blocked ? getColoredText(rule.name, blockedColor) : rule.name;
            names[i] = new SpannableStringBuilder(name).append('\n').append(state);
        }
        return names;
    }

    @MainThread
    @Nullable
    private static String buildTrackerCategoryBreakdown(@NonNull Context context,
                                                        @NonNull AppInfoViewModel.TagCloud tagCloud) {
        if (tagCloud.trackerComponents == null || tagCloud.trackerComponents.isEmpty()) {
            return null;
        }
        EnumMap<TrackerCategory, Integer> counts = new EnumMap<>(TrackerCategory.class);
        Set<String> uniqueVendors = new HashSet<>();
        for (ComponentRule rule : tagCloud.trackerComponents) {
            String vendor = ComponentUtils.getTrackerLabel(rule.name);
            if (vendor != null && !vendor.isEmpty()) {
                uniqueVendors.add(vendor);
            }
            TrackerCategory cat = TrackerCategory.categorize(vendor);
            counts.merge(cat, 1, Integer::sum);
        }
        boolean hasNonOther = false;
        for (TrackerCategory cat : counts.keySet()) {
            if (cat != TrackerCategory.OTHER) {
                hasNonOther = true;
                break;
            }
        }
        if (!hasNonOther) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<TrackerCategory, Integer> e : counts.entrySet()) {
            if (e.getKey() == TrackerCategory.OTHER) continue;
            if (sb.length() > 0) sb.append(" · ");
            sb.append(e.getValue()).append(' ')
                    .append(context.getString(e.getKey().getLabelRes()).toLowerCase(Locale.ROOT));
        }
        if (uniqueVendors.size() >= 2 && uniqueVendors.size() != tagCloud.trackerComponents.size()) {
            sb.append(" · ")
                    .append(context.getResources().getQuantityString(
                            R.plurals.tracker_breakdown_organizations,
                            uniqueVendors.size(),
                            uniqueVendors.size()));
        }
        return sb.toString();
    }
}
