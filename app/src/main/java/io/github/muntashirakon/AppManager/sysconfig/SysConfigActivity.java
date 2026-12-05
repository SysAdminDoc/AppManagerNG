// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.sysconfig;

import static io.github.muntashirakon.AppManager.utils.UIUtils.getStyledKeyValue;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import io.github.muntashirakon.AppManager.BaseActivity;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.details.AppDetailsActivity;
import io.github.muntashirakon.AppManager.self.imagecache.ImageLoader;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.util.AdapterUtils;
import io.github.muntashirakon.AppManager.utils.LangUtils;
import io.github.muntashirakon.AppManager.utils.appearance.ColorCodes;
import io.github.muntashirakon.adapters.SelectedArrayAdapter;
import io.github.muntashirakon.util.UiUtils;
import io.github.muntashirakon.widget.MaterialSpinner;
import io.github.muntashirakon.widget.RecyclerView;

public class SysConfigActivity extends BaseActivity {
    private SysConfigRecyclerAdapter mAdapter;
    private LinearProgressIndicator mProgressIndicator;
    @NonNull
    @SysConfigType
    private String mType = SysConfigType.TYPE_GROUP;
    private SysConfigViewModel mViewModel;
    private TextView mTypeRisk;
    private TextView mTypeDescription;

    @Override
    protected void onAuthenticated(@Nullable Bundle savedInstanceState) {
        setContentView(R.layout.activity_sys_config);
        setSupportActionBar(findViewById(R.id.toolbar));
        mViewModel = new ViewModelProvider(this).get(SysConfigViewModel.class);
        MaterialSpinner spinner = findViewById(R.id.spinner);
        UiUtils.applyWindowInsetsAsMargin(spinner, false, false);
        // Make spinner the first item to focus on
        spinner.requestFocus();
        RecyclerView recyclerView = findViewById(R.id.recycler_view);
        View emptyView = findViewById(android.R.id.empty);
        setupEmptyState(emptyView);
        recyclerView.setEmptyView(emptyView);
        mProgressIndicator = findViewById(R.id.progress_linear);
        mProgressIndicator.setVisibilityAfterHide(View.GONE);

        String[] sysConfigTypes = getResources().getStringArray(R.array.sys_config_names);
        ArrayAdapter<String> intervalSpinnerAdapter = new SelectedArrayAdapter<>(this,
                io.github.muntashirakon.ui.R.layout.auto_complete_dropdown_item_small, android.R.id.text1, sysConfigTypes);
        spinner.setAdapter(intervalSpinnerAdapter);
        spinner.setSelection(0);
        mTypeRisk = findViewById(R.id.type_risk);
        mTypeDescription = findViewById(R.id.type_description);
        showTypeInfo();
        spinner.setOnItemClickListener((parent, view, position, id) -> {
            mProgressIndicator.show();
            mType = sysConfigTypes[position];
            showTypeInfo();
            mViewModel.loadSysConfigInfo(mType);
        });

        mAdapter = new SysConfigRecyclerAdapter(this);
        recyclerView.setLayoutManager(UIUtils.getGridLayoutAt450Dp(this));
        recyclerView.setAdapter(mAdapter);
        // Observe data
        mViewModel.getSysConfigInfoListLiveData().observe(this, sysConfigInfoList -> {
            Optional.ofNullable(getSupportActionBar())
                    .ifPresent(actionBar -> actionBar.setSubtitle(mType));
            mAdapter.setList(sysConfigInfoList);
            mProgressIndicator.hide();
        });

        mViewModel.loadSysConfigInfo(mType);
    }

    /** Says what the chosen kind of entry is and how much it grants, above its list. */
    private void showTypeInfo() {
        @StringRes int description = SysConfigDescriptions.getDescription(mType);
        if (description != 0) {
            mTypeDescription.setText(description);
            mTypeDescription.setVisibility(View.VISIBLE);
        } else {
            mTypeDescription.setVisibility(View.GONE);
        }
        SysConfigDescriptions.Risk risk = SysConfigDescriptions.getRisk(mType);
        if (risk != null) {
            mTypeRisk.setText(risk.label);
            mTypeRisk.setTextColor(MaterialColors.getColor(mTypeRisk, risk == SysConfigDescriptions.Risk.HIGH
                    ? androidx.appcompat.R.attr.colorError
                    : com.google.android.material.R.attr.colorOnSurfaceVariant));
            mTypeRisk.setVisibility(View.VISIBLE);
        } else {
            mTypeRisk.setVisibility(View.GONE);
        }
    }

    private void setupEmptyState(@NonNull View emptyView) {
        ((ImageView) emptyView.findViewById(R.id.empty_state_icon)).setImageResource(R.drawable.ic_settings);
        ((TextView) emptyView.findViewById(R.id.empty_state_title)).setText(R.string.sys_config_empty_title);
        ((TextView) emptyView.findViewById(R.id.empty_state_summary)).setText(R.string.sys_config_empty_message);
        MaterialButton action = emptyView.findViewById(R.id.empty_state_action);
        action.setVisibility(View.GONE);
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    public static class SysConfigRecyclerAdapter extends RecyclerView.Adapter<SysConfigRecyclerAdapter.ViewHolder> {
        private final List<SysConfigInfo> mList = new ArrayList<>();
        private final SysConfigActivity mActivity;
        private final PackageManager mPm;
        private final int mCardColor0;
        private final int mCardColor1;

        SysConfigRecyclerAdapter(SysConfigActivity activity) {
            mActivity = activity;
            mPm = activity.getPackageManager();
            mCardColor0 = ColorCodes.getListItemColor0(activity);
            mCardColor1 = ColorCodes.getListItemColor1(activity);
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_sys_config, parent, false);
            return new ViewHolder(view);
        }

        void setList(List<SysConfigInfo> list) {
            AdapterUtils.notifyDataSetChanged(this, mList, list);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            holder.icon.setImageDrawable(null);

            holder.itemView.setCardBackgroundColor(position % 2 == 0 ? mCardColor1 : mCardColor0);

            SysConfigInfo info = mList.get(position);
            if (info.isPackage) {
                holder.icon.setVisibility(View.VISIBLE);
                try {
                    ApplicationInfo applicationInfo = mPm.getApplicationInfo(info.name, 0);
                    holder.title.setText(applicationInfo.loadLabel(mPm));
                    holder.packageName.setVisibility(View.VISIBLE);
                    holder.packageName.setText(info.name);
                    // Load icon
                    holder.icon.setTag(applicationInfo.packageName);
                    ImageLoader.getInstance().displayImage(applicationInfo.packageName, applicationInfo, holder.icon);
                } catch (PackageManager.NameNotFoundException e) {
                    holder.title.setText(info.name);
                    holder.packageName.setVisibility(View.GONE);
                    holder.icon.setTag(info.name);
                    ImageLoader.getInstance().displayImage(info.name, null, holder.icon);
                }
                holder.icon.setOnClickListener(v -> {
                    Intent appDetailsIntent = AppDetailsActivity.getIntent(mActivity, info.name, 0);
                    mActivity.startActivity(appDetailsIntent);
                });
            } else {
                holder.icon.setVisibility(View.GONE);
                holder.title.setText(isPermissionTitleType(info.type) ? getPermissionReference(info.name) : info.name);
                holder.packageName.setVisibility(View.GONE);
            }
            setSubtitle(holder, info);
        }

        @Override
        public int getItemCount() {
            return mList.size();
        }

        private void setSubtitle(@NonNull ViewHolder holder, @NonNull SysConfigInfo info) {
            CharSequence subtitle = buildSubtitle(holder.itemView.getContext(), info, this::getPackageReference,
                    this::getPermissionReference);
            if (subtitle.length() > 0) {
                holder.subtitle.setVisibility(View.VISIBLE);
                holder.subtitle.setText(subtitle);
            } else holder.subtitle.setVisibility(View.GONE);
        }

        /** Turns a package or permission name into the text shown for it. */
        @VisibleForTesting
        interface ReferenceResolver {
            @NonNull
            CharSequence resolve(@NonNull String name);
        }

        /**
         * The details under an entry's title. Every label comes from string resources, so the list follows the
         * app language (#31).
         */
        @VisibleForTesting
        @NonNull
        static CharSequence buildSubtitle(@NonNull Context context, @NonNull SysConfigInfo info,
                                          @NonNull ReferenceResolver packageReference,
                                          @NonNull ReferenceResolver permissionReference) {
            SpannableStringBuilder sb = new SpannableStringBuilder();
            String separator = LangUtils.getSeparatorString();
            switch (info.type) {
                case SysConfigType.TYPE_PERMISSION:
                    sb.append(getStyledKeyValue(context, R.string.sys_config_gid, Arrays.toString(info.gids)))
                            .append("\n")
                            .append(getStyledKeyValue(context, R.string.sys_config_per_user,
                                    context.getText(info.perUser ? R.string.yes : R.string.no)));
                    break;
                case SysConfigType.TYPE_ASSIGN_PERMISSION:
                    appendHeading(context, sb, R.string.declared_permission, info.permissions.length);
                    for (String permissionName : info.permissions) {
                        appendItem(sb, permissionReference.resolve(permissionName));
                    }
                    break;
                case SysConfigType.TYPE_SPLIT_PERMISSION:
                    sb.append(getStyledKeyValue(context, R.string.sort_by_target_sdk, String.valueOf(info.targetSdk)))
                            .append("\n");
                    appendHeading(context, sb, R.string.declared_permission, info.permissions.length);
                    for (String permissionName : info.permissions) {
                        appendItem(sb, permissionReference.resolve(permissionName));
                    }
                    break;
                case SysConfigType.TYPE_LIBRARY:
                    sb.append(getStyledKeyValue(context, R.string.filename, info.filename)).append("\n");
                    appendHeading(context, sb, R.string.sys_config_dependencies, info.dependencies.length);
                    for (String dependencyName : info.dependencies) {
                        appendItem(sb, dependencyName);
                    }
                    break;
                case SysConfigType.TYPE_FEATURE:
                    if (info.version > 0) {
                        sb.append(getStyledKeyValue(context, R.string.version, String.valueOf(info.version)));
                    }
                    break;
                case SysConfigType.TYPE_DEFAULT_ENABLED_VR_APP:
                    appendHeading(context, sb, R.string.components, info.classNames.length);
                    for (String className : info.classNames) {
                        appendItem(sb, className);
                    }
                    break;
                case SysConfigType.TYPE_COMPONENT_OVERRIDE:
                    appendHeading(context, sb, R.string.components, info.classNames.length);
                    for (int i = 0; i < info.classNames.length; ++i) {
                        appendItem(sb, new SpannableStringBuilder(info.classNames[i]).append(" = ")
                                .append(context.getText(info.whitelist[i] ? R.string.enabled : R.string.disabled_app)));
                    }
                    break;
                case SysConfigType.TYPE_BACKUP_TRANSPORT_WHITELISTED_SERVICE:
                    appendHeading(context, sb, R.string.service, info.classNames.length);
                    for (String className : info.classNames) {
                        appendItem(sb, className);
                    }
                    break;
                case SysConfigType.TYPE_DISABLED_UNTIL_USED_PREINSTALLED_CARRIER_ASSOCIATED_APP:
                    appendHeading(context, sb, R.string.sys_config_associated_packages, info.packages.length);
                    for (int i = 0; i < info.packages.length; ++i) {
                        appendItem(sb, new SpannableStringBuilder(context.getText(R.string.package_name))
                                .append(separator)
                                .append(packageReference.resolve(info.packages[i]))
                                .append(", ")
                                .append(context.getText(R.string.sort_by_target_sdk))
                                .append(separator)
                                .append(String.valueOf(info.targetSdks[i])));
                    }
                    break;
                case SysConfigType.TYPE_PRIVAPP_PERMISSIONS:
                case SysConfigType.TYPE_OEM_PERMISSIONS:
                    appendHeading(context, sb, R.string.declared_permission, info.permissions.length);
                    for (int i = 0; i < info.permissions.length; ++i) {
                        appendItem(sb, new SpannableStringBuilder(permissionReference.resolve(info.permissions[i]))
                                .append(" = ")
                                .append(context.getText(info.whitelist[i] ? R.string.perm_filter_granted
                                        : R.string.sys_config_revoked)));
                    }
                    break;
                case SysConfigType.TYPE_ALLOW_ASSOCIATION:
                    appendHeading(context, sb, R.string.sys_config_associated_packages, info.packages.length);
                    for (String packageName : info.packages) {
                        appendItem(sb, packageReference.resolve(packageName));
                    }
                    break;
                case SysConfigType.TYPE_INSTALL_IN_USER_TYPE:
                    // install-in is "installed for this kind of user", do-not-install-in is "not installed".
                    appendHeading(context, sb, R.string.sys_config_user_types, info.userTypes.length);
                    for (int i = 0; i < info.userTypes.length; ++i) {
                        appendItem(sb, new SpannableStringBuilder(info.userTypes[i]).append(" = ")
                                .append(context.getText(info.whitelist[i] ? R.string.main_list_installed_state
                                        : R.string.main_list_uninstalled_state)));
                    }
                    break;
                case SysConfigType.TYPE_NAMED_ACTOR:
                    for (int i = 0; i < info.actors.length; ++i) {
                        if (i > 0) {
                            sb.append("\n");
                        }
                        sb.append(context.getText(R.string.sys_config_actor))
                                .append(separator)
                                .append(info.actors[i])
                                .append(", ")
                                .append(context.getText(R.string.package_name))
                                .append(separator)
                                .append(info.packages[i]);
                    }
                    break;
                default:
                    // The remaining kinds are plain lists of package names; the title says it all.
                    break;
            }
            return sb;
        }

        private static void appendHeading(@NonNull Context context, @NonNull SpannableStringBuilder sb,
                                          @StringRes int label, int count) {
            sb.append(getStyledKeyValue(context, label, count == 0 ? context.getText(R.string.none) : ""));
        }

        private static void appendItem(@NonNull SpannableStringBuilder sb, @NonNull CharSequence item) {
            sb.append("\n- ").append(item);
        }

        @NonNull
        private CharSequence getPackageReference(@NonNull String packageName) {
            try {
                ApplicationInfo applicationInfo = mPm.getApplicationInfo(packageName, 0);
                return formatPackageReference(packageName, applicationInfo.loadLabel(mPm));
            } catch (PackageManager.NameNotFoundException e) {
                return packageName;
            }
        }

        @NonNull
        private CharSequence getPermissionReference(@NonNull String permissionName) {
            try {
                PermissionInfo permissionInfo = mPm.getPermissionInfo(permissionName, 0);
                return formatPermissionReference(permissionName, permissionInfo.loadLabel(mPm));
            } catch (PackageManager.NameNotFoundException e) {
                return permissionName;
            }
        }

        @VisibleForTesting
        @NonNull
        static CharSequence formatPackageReference(@NonNull String packageName, @Nullable CharSequence packageLabel) {
            return formatNamedReference(packageName, packageLabel);
        }

        @VisibleForTesting
        @NonNull
        static CharSequence formatPermissionReference(@NonNull String permissionName, @Nullable CharSequence permissionLabel) {
            return formatNamedReference(permissionName, permissionLabel);
        }

        private static boolean isPermissionTitleType(@NonNull @SysConfigType String type) {
            return SysConfigType.TYPE_PERMISSION.equals(type) || SysConfigType.TYPE_SPLIT_PERMISSION.equals(type);
        }

        @NonNull
        private static CharSequence formatNamedReference(@NonNull String name, @Nullable CharSequence label) {
            if (label == null) {
                return name;
            }
            String labelString = label.toString().trim();
            if (labelString.isEmpty() || labelString.equals(name)) {
                return name;
            }
            return labelString + " (" + name + ")";
        }

        public static class ViewHolder extends RecyclerView.ViewHolder {
            public MaterialCardView itemView;
            public TextView title;
            public TextView packageName;
            public TextView subtitle;
            public ImageView icon;

            public ViewHolder(@NonNull View itemView) {
                super(itemView);
                this.itemView = (MaterialCardView) itemView;
                title = itemView.findViewById(android.R.id.title);
                packageName = itemView.findViewById(R.id.package_name);
                subtitle = itemView.findViewById(android.R.id.summary);
                icon = itemView.findViewById(android.R.id.icon);
            }
        }
    }
}
