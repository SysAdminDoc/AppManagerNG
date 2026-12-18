// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.debloat;

import static io.github.muntashirakon.AppManager.utils.UIUtils.getColoredText;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.widget.AppCompatImageView;
import androidx.fragment.app.FragmentActivity;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.textview.MaterialTextView;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.databinding.ItemDebloaterBinding;
import io.github.muntashirakon.AppManager.utils.appearance.ColorCodes;
import io.github.muntashirakon.util.AccessibilityUtils;
import io.github.muntashirakon.util.AdapterUtils;
import io.github.muntashirakon.widget.MultiSelectionView;

public class DebloaterRecyclerViewAdapter extends MultiSelectionView.Adapter<DebloaterRecyclerViewAdapter.ViewHolder> {
    private final List<DebloatObject> mAdapterList = new ArrayList<>();

    private final FragmentActivity mActivity;
    @ColorInt
    private final int mRemovalSafeColor;
    @ColorInt
    private final int mRemovalReplaceColor;
    @ColorInt
    private final int mRemovalUnsafeColor;
    @ColorInt
    private final int mRemovalCautionColor;
    @ColorInt
    private final int mColorSurface;
    private final Object mLock = new Object();
    @NonNull
    private final DebloaterViewModel mViewModel;
    @NonNull
    private final Drawable mDefaultIcon;

    public DebloaterRecyclerViewAdapter(DebloaterActivity activity) {
        mActivity = activity;
        mRemovalSafeColor = ColorCodes.getRemovalSafeIndicatorColor(activity);
        mRemovalReplaceColor = ColorCodes.getRemovalReplaceIndicatorColor(activity);
        mRemovalCautionColor = ColorCodes.getRemovalCautionIndicatorColor(activity);
        mRemovalUnsafeColor = ColorCodes.getRemovalUnsafeIndicatorColor(activity);
        mColorSurface = MaterialColors.getColor(activity, com.google.android.material.R.attr.colorSurface,
                DebloaterRecyclerViewAdapter.class.getCanonicalName());
        mViewModel = activity.viewModel;
        mDefaultIcon = activity.getPackageManager().getDefaultActivityIcon();
    }

    public void setAdapterList(List<DebloatObject> adapterList) {
        synchronized (mLock) {
            AdapterUtils.notifyDataSetChanged(this, mAdapterList, adapterList);
        }
    }

    public void notifyPackagesChanged(@NonNull Collection<String> packageNames) {
        if (packageNames.isEmpty()) {
            return;
        }
        synchronized (mLock) {
            for (int i = 0; i < mAdapterList.size(); ++i) {
                if (packageNames.contains(mAdapterList.get(i).packageName)) {
                    notifyItemChanged(i);
                }
            }
        }
    }

    @Nullable
    private DebloatObject getItemAt(int position) {
        synchronized (mLock) {
            if (position < 0 || position >= mAdapterList.size()) {
                return null;
            }
            return mAdapterList.get(position);
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemDebloaterBinding binding = ItemDebloaterBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        ViewHolder holder = new ViewHolder(binding);
        holder.itemView.setOnLongClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos >= 0 && pos < getItemCount()) {
                toggleSelection(pos);
                AccessibilityUtils.requestAccessibilityFocus(holder.itemView);
                return true;
            }
            return false;
        });
        holder.iconView.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos >= 0 && pos < getItemCount()) {
                toggleSelection(pos);
                AccessibilityUtils.requestAccessibilityFocus(holder.itemView);
            }
        });
        holder.itemView.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            DebloatObject debloatObject = getItemAt(pos);
            if (debloatObject == null) {
                return;
            }
            if (isInSelectionMode()) {
                toggleSelection(pos);
                AccessibilityUtils.requestAccessibilityFocus(holder.itemView);
            } else {
                BloatwareDetailsDialog dialog = BloatwareDetailsDialog.getInstance(debloatObject.packageName);
                dialog.show(mActivity.getSupportFragmentManager(), BloatwareDetailsDialog.TAG);
            }
        });
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        DebloatObject debloatObject;
        synchronized (mLock) {
            debloatObject = mAdapterList.get(position);
        }
        Context context = holder.itemView.getContext();
        Drawable icon = debloatObject.getIcon() != null ? debloatObject.getIcon() : mDefaultIcon;
        String warning = debloatObject.getWarning();
        SpannableStringBuilder sb = new SpannableStringBuilder();
        int removalColor;
        @StringRes
        int removalRes;
        switch (debloatObject.getRemoval()) {
            case DebloatObject.REMOVAL_SAFE:
                removalColor = mRemovalSafeColor;
                removalRes = R.string.debloat_removal_safe_short_description;
                break;
            default:
            case DebloatObject.REMOVAL_CAUTION:
                removalColor = mRemovalCautionColor;
                removalRes = R.string.debloat_removal_caution_short_description;
                break;
            case DebloatObject.REMOVAL_REPLACE:
                removalColor = mRemovalReplaceColor;
                removalRes = R.string.debloat_removal_replace_short_description;
                break;
            case DebloatObject.REMOVAL_UNSAFE:
                removalColor = mRemovalUnsafeColor;
                removalRes = R.string.debloat_removal_unsafe;
                break;
        }
        sb.append(getColoredText(context.getString(removalRes), removalColor));
        if (!TextUtils.isEmpty(warning)) {
            sb.append(" - ").append(warning);
        }
        int dependencies = debloatObject.getDependencies().length;
        int requiredBy = debloatObject.getRequiredBy().length;
        if (debloatObject.isUpdatedSystemApp()) {
            sb.append(" - ").append(context.getString(R.string.debloat_card_factory_reset_update));
        }
        if (OemBloatRiskTable.getUninstallFallback(debloatObject.packageName) != null) {
            sb.append(" - ").append(context.getString(R.string.debloat_card_oem_disable_fallback));
        }
        if (requiredBy > 0) {
            sb.append(" - ").append(context.getResources().getQuantityString(
                    R.plurals.debloat_card_required_by, requiredBy, requiredBy));
        }
        if (dependencies > 0) {
            sb.append(" - ").append(context.getResources().getQuantityString(
                    R.plurals.debloat_card_dependencies, dependencies, dependencies));
        }
        CharSequence label = debloatObject.getLabelOrPackageName();
        String typeLabel = debloatObject.type.toUpperCase(Locale.ROOT);
        holder.iconView.setImageDrawable(icon);
        holder.listTypeView.setText(typeLabel);
        holder.packageNameView.setText(debloatObject.packageName);
        holder.descriptionView.setText(sb);
        holder.itemView.setStrokeColor(removalColor);
        holder.labelView.setText(label);
        String state = showState(holder.stateView, debloatObject);
        String description = context.getString(R.string.debloater_item_content_description,
                label, debloatObject.packageName, context.getString(removalRes), typeLabel);
        holder.itemView.setContentDescription(state == null ? description : description + ", " + state);
        super.onBindViewHolder(holder, position);
    }

    /**
     * Shows "Frozen" on the row of an installed app that's frozen (disabled, hidden or suspended) for any user, as the
     * main list does, so the state can be seen without opening each app (#95).
     *
     * @return The state the badge names, or {@code null} when it's hidden
     */
    @VisibleForTesting
    @Nullable
    static String showState(@NonNull TextView stateView, @NonNull DebloatObject debloatObject) {
        if (!debloatObject.isInstalled() || !debloatObject.isFrozen()) {
            stateView.setVisibility(View.GONE);
            return null;
        }
        String state = stateView.getContext().getString(R.string.frozen);
        stateView.setText(state);
        stateView.setVisibility(View.VISIBLE);
        return state;
    }

    @Override
    public long getItemId(int position) {
        synchronized (mLock) {
            return mAdapterList.get(position).getId();
        }
    }

    @Override
    public int getItemCount() {
        synchronized (mLock) {
            return mAdapterList.size();
        }
    }

    @Override
    protected boolean select(int position) {
        synchronized (mLock) {
            mViewModel.select(mAdapterList.get(position));
            return true;
        }
    }

    @Override
    protected boolean deselect(int position) {
        synchronized (mLock) {
            mViewModel.deselect(mAdapterList.get(position));
            return true;
        }
    }

    @Override
    protected void cancelSelection() {
        super.cancelSelection();
        mViewModel.deselectAll();
    }

    @Override
    protected boolean isSelected(int position) {
        synchronized (mLock) {
            return mViewModel.isSelected(mAdapterList.get(position));
        }
    }

    @Override
    protected int getSelectedItemCount() {
        return mViewModel.getSelectedItemCount();
    }

    @Override
    protected int getTotalItemCount() {
        return mViewModel.getTotalItemCount();
    }

    public static class ViewHolder extends MultiSelectionView.ViewHolder {
        public final MaterialCardView itemView;
        public final AppCompatImageView iconView;
        public final MaterialTextView listTypeView;
        public final MaterialTextView labelView;
        public final MaterialTextView packageNameView;
        public final MaterialTextView descriptionView;
        public final MaterialTextView stateView;

        public ViewHolder(@NonNull View itemView) {
            this(ItemDebloaterBinding.bind(itemView));
        }

        public ViewHolder(@NonNull ItemDebloaterBinding binding) {
            super(binding.getRoot());
            this.itemView = binding.getRoot();
            iconView = binding.icon;
            listTypeView = binding.listType;
            stateView = binding.stateBadge;
            labelView = binding.label;
            packageNameView = binding.packageName;
            descriptionView = binding.apkDescription;
        }
    }
}
