// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.fm;

import android.content.Intent;
import android.os.UserHandleHidden;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.widget.AppCompatTextView;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.imageview.ShapeableImageView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.apk.PackageContainers;
import io.github.muntashirakon.AppManager.apk.installer.PackageInstallerActivity;
import io.github.muntashirakon.AppManager.compat.ActivityManagerCompat;
import io.github.muntashirakon.AppManager.databinding.ItemFmBinding;
import io.github.muntashirakon.AppManager.databinding.ItemRightStandaloneActionBinding;
import io.github.muntashirakon.AppManager.details.AppDetailsActivity;
import io.github.muntashirakon.AppManager.fm.dialogs.OpenWithDialogFragment;
import io.github.muntashirakon.AppManager.fm.dialogs.RenameDialogFragment;
import io.github.muntashirakon.AppManager.fm.hex.HexViewerActivity;
import io.github.muntashirakon.AppManager.fm.icons.FmIconFetcher;
import io.github.muntashirakon.AppManager.i18n.LanguagePackCompat;
import io.github.muntashirakon.AppManager.self.imagecache.ImageLoader;
import io.github.muntashirakon.AppManager.utils.DateUtils;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.AppManager.utils.Utils;
import io.github.muntashirakon.AppManager.viewer.ExplorerActivity;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.fs.ArchiveFormat;
import io.github.muntashirakon.util.AccessibilityUtils;
import io.github.muntashirakon.util.AdapterUtils;
import io.github.muntashirakon.widget.MultiSelectionView;

class FmAdapter extends MultiSelectionView.Adapter<FmAdapter.ViewHolder> {
    private static final List<String> DEX_EXTENSIONS = Arrays.asList("dex", "jar");

    private final List<FmItem> mAdapterList = Collections.synchronizedList(new ArrayList<>());
    private final FmViewModel mViewModel;
    private final FmActivity mFmActivity;
    private volatile int mAttributeLoadGeneration;

    public FmAdapter(FmViewModel viewModel, FmActivity activity) {
        mViewModel = viewModel;
        mFmActivity = activity;
    }

    public void setFmList(List<FmItem> list) {
        ++mAttributeLoadGeneration;
        AdapterUtils.notifyDataSetChanged(this, mAdapterList, list);
        notifySelectionChange();
    }

    @Nullable
    private FmItem getItemAt(int position) {
        synchronized (mAdapterList) {
            if (position < 0 || position >= mAdapterList.size()) {
                return null;
            }
            return mAdapterList.get(position);
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        ItemFmBinding binding = ItemFmBinding.inflate(inflater, parent, false);
        ItemRightStandaloneActionBinding actionBinding = ItemRightStandaloneActionBinding.inflate(
                inflater, binding.widgetFrame, true);
        ViewHolder holder = new ViewHolder(binding, actionBinding);
        holder.itemView.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            FmItem item = getItemAt(pos);
            if (item == null) {
                return;
            }
            if (isInSelectionMode()) {
                toggleSelection(pos);
                AccessibilityUtils.requestAccessibilityFocus(holder.itemView);
                return;
            }
            if (item.isDirectory) {
                mViewModel.loadFiles(item.path.getUri());
            } else {
                openFile(item.path);
            }
        });
        holder.icon.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos >= 0 && pos < getItemCount()) {
                toggleSelection(pos);
                AccessibilityUtils.requestAccessibilityFocus(holder.itemView);
            }
        });
        holder.action.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            FmItem item = getItemAt(pos);
            if (item != null) {
                getPopupMenu(holder.action, item, pos).show();
            }
        });
        holder.itemView.setOnLongClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos < 0 || pos >= getItemCount()) {
                return false;
            }
            // Long click listener: Select/deselect an item.
            // 1) Turn selection mode on if this is the first item in the selection list
            // 2) Select between last selection position and this position (inclusive) if selection mode is on
            Path lastSelectedItem = mViewModel.getLastSelectedItem();
            int lastSelectedItemPosition = -1;
            if (lastSelectedItem != null) {
                synchronized (mAdapterList) {
                    int i = 0;
                    for (FmItem fmItem : mAdapterList) {
                        if (fmItem.path.equals(lastSelectedItem)) {
                            lastSelectedItemPosition = i;
                            break;
                        }
                        ++i;
                    }
                }
            }
            if (lastSelectedItemPosition >= 0) {
                selectRange(lastSelectedItemPosition, pos);
            } else {
                toggleSelection(pos);
                AccessibilityUtils.requestAccessibilityFocus(holder.itemView);
            }
            return true;
        });
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        FmItem item = mAdapterList.get(position);
        holder.itemView.setTag(item.path);
        holder.title.setText(FmUtils.getRowTitle(holder.title.getContext(), item.path));
        // Load attributes
        cacheAndLoadAttributes(holder, item, mAttributeLoadGeneration);
        // Symbolic link
        holder.symbolicLinkIcon.setVisibility(item.path.isSymbolicLink() ? View.VISIBLE : View.GONE);
        // Set background colors
        holder.itemView.setCardBackgroundColor(ContextCompat.getColor(holder.itemView.getContext(), android.R.color.transparent));
        super.onBindViewHolder(holder, position);
    }

    @Override
    public void onViewRecycled(@NonNull ViewHolder holder) {
        holder.itemView.setTag(null);
        holder.icon.setTag(null);
        holder.icon.setImageDrawable(null);
        holder.subtitle.setText("");
        super.onViewRecycled(holder);
    }

    private void openFile(@NonNull Path path) {
        Intent defaultIntent = FmOpenWithDefaults.getDefaultIntent(mFmActivity, path);
        if (defaultIntent != null) {
            try {
                ActivityManagerCompat.startActivity(defaultIntent, UserHandleHidden.myUserId());
                return;
            } catch (SecurityException e) {
                UIUtils.displayLongToast(FmUtils.getFailureToastMessage(e));
            }
        }
        OpenWithDialogFragment fragment = OpenWithDialogFragment.getInstance(path);
        fragment.show(mFmActivity.getSupportFragmentManager(), OpenWithDialogFragment.TAG);
    }

    private void cacheAndLoadAttributes(@NonNull ViewHolder holder, @NonNull FmItem item, int loadGeneration) {
        if (item.isCached()) {
            loadAttributes(holder, item);
        } else {
            loadPendingAttributes(holder, item);
            ThreadUtils.postOnBackgroundThread(() -> {
                if (loadGeneration != mAttributeLoadGeneration) {
                    return;
                }
                WeakReference<ViewHolder> holderRef = new WeakReference<>(holder);
                WeakReference<FmItem> itemRef = new WeakReference<>(item);
                item.cache();
                ThreadUtils.postOnMainThread(() -> {
                    ViewHolder h = holderRef.get();
                    FmItem i = itemRef.get();
                    if (h != null && i != null
                            && shouldApplyCachedAttributes(mAttributeLoadGeneration, loadGeneration,
                            h.itemView.getTag(), i)) {
                        loadAttributes(h, i);
                    }
                });
            });
        }
    }

    @MainThread
    private void loadPendingAttributes(@NonNull ViewHolder holder, @NonNull FmItem item) {
        bindIcon(holder, item);
        holder.subtitle.setText("");
    }

    @MainThread
    private void loadAttributes(@NonNull ViewHolder holder, @NonNull FmItem item) {
        // Set icon
        bindIcon(holder, item);
        // Set sub-icon
        // TODO: 24/5/23 Set sub-icon if needed
        // Attrs
        String modificationDate = DateUtils.formatDateTime(mFmActivity, item.getLastModified());
        String location = item.getSearchLocation();
        String prefix = TextUtils.isEmpty(location) ? "" : location + " • ";
        if (item.isDirectory) {
            holder.subtitle.setText(String.format(Locale.getDefault(), "%s%d • %s", prefix, item.getChildCount(),
                    modificationDate));
        } else {
            holder.subtitle.setText(String.format(Locale.getDefault(), "%s%s • %s", prefix,
                    Formatter.formatShortFileSize(mFmActivity, item.getSize()), modificationDate));
        }
    }

    @MainThread
    private void bindIcon(@NonNull ViewHolder holder, @NonNull FmItem item) {
        String tag = item.getTag();
        if (!Objects.equals(holder.icon.getTag(), tag)) {
            holder.icon.setImageDrawable(null);
        }
        holder.icon.setTag(tag);
        ImageLoader.getInstance().displayImage(tag, holder.icon, new FmIconFetcher(item));
    }

    @VisibleForTesting
    int getAttributeLoadGeneration() {
        return mAttributeLoadGeneration;
    }

    @VisibleForTesting
    static boolean shouldApplyCachedAttributes(int currentGeneration, int loadGeneration, @Nullable Object holderTag,
                                               @NonNull FmItem item) {
        return currentGeneration == loadGeneration && Objects.equals(holderTag, item.path);
    }

    @Override
    public long getItemId(int position) {
        return mAdapterList.get(position).hashCode();
    }

    @Override
    public int getItemCount() {
        return mAdapterList.size();
    }

    @Override
    protected boolean select(int position) {
        mViewModel.setSelectedItem(mAdapterList.get(position).path, true);
        return true;
    }

    @Override
    protected boolean deselect(int position) {
        mViewModel.setSelectedItem(mAdapterList.get(position).path, false);
        return true;
    }

    @Override
    protected boolean isSelected(int position) {
        return mViewModel.isSelected(mAdapterList.get(position).path);
    }

    @Override
    protected void cancelSelection() {
        super.cancelSelection();
        mViewModel.clearSelections();
    }

    @Override
    protected int getSelectedItemCount() {
        return mViewModel.getSelectedItemCount();
    }

    @Override
    protected int getTotalItemCount() {
        return mAdapterList.size();
    }

    private PopupMenu getPopupMenu(@NonNull View anchor, @NonNull FmItem item, int position) {
        PopupMenu popupMenu = new PopupMenu(anchor.getContext(), anchor);
        popupMenu.setForceShowIcon(true);
        popupMenu.inflate(R.menu.fragment_fm_item_actions);
        Menu menu = popupMenu.getMenu();
        LanguagePackCompat.translateMenu(anchor.getContext(), R.menu.fragment_fm_item_actions, menu);
        MenuItem openWithAction = menu.findItem(R.id.action_open_with);
        MenuItem openAsHexAction = menu.findItem(R.id.action_open_as_hex);
        MenuItem extractArchiveAction = menu.findItem(R.id.action_extract_archive);
        MenuItem exploreArchiveAction = menu.findItem(R.id.action_explore_archive);
        MenuItem installPackageAction = menu.findItem(R.id.action_install_package);
        MenuItem packageInfoAction = menu.findItem(R.id.action_package_info);
        MenuItem cutAction = menu.findItem(R.id.action_cut);
        MenuItem copyAction = menu.findItem(R.id.action_copy);
        MenuItem renameAction = menu.findItem(R.id.action_rename);
        MenuItem deleteAction = menu.findItem(R.id.action_delete);
        MenuItem shareAction = menu.findItem(R.id.action_share);
        MenuItem selectAction = menu.findItem(R.id.action_select);
        // Disable actions based on criteria
        boolean canRead = item.path.canRead();
        boolean canWrite = item.path.canWrite();
        ArchiveFormat archiveFormat = canRead && !item.isDirectory ? ArchiveFormat.detect(item.path) : null;
        boolean isSupportedArchive = archiveFormat != null && archiveFormat.canExtract();
        boolean canBrowseArchive = archiveFormat != null && archiveFormat.canBrowse();
        // Packages are ZIPs; the installer checks what's inside and says so when there's no app (#121)
        boolean mayHoldPackage = archiveFormat == ArchiveFormat.ZIP && PackageContainers.mayHoldPackage(item.path.getName());
        openWithAction.setEnabled(canRead);
        openWithAction.setTitle(FmOpenWithDefaults.hasDefault(mFmActivity, item.path)
                ? R.string.file_change_open_with : R.string.file_open_with);
        openAsHexAction.setEnabled(canRead && !item.isDirectory);
        openAsHexAction.setVisible(!item.isDirectory);
        extractArchiveAction.setEnabled(isSupportedArchive);
        extractArchiveAction.setVisible(isSupportedArchive);
        exploreArchiveAction.setVisible(canBrowseArchive);
        installPackageAction.setVisible(mayHoldPackage);
        packageInfoAction.setVisible(mayHoldPackage);
        cutAction.setEnabled(canRead && canWrite);
        copyAction.setEnabled(canRead);
        renameAction.setEnabled(canRead && canWrite);
        deleteAction.setEnabled(canRead && canWrite);
        shareAction.setEnabled(canRead);
        // Set actions
        openWithAction.setOnMenuItemClickListener(menuItem -> {
            OpenWithDialogFragment fragment = OpenWithDialogFragment.getInstance(item.path);
            fragment.show(mFmActivity.getSupportFragmentManager(), OpenWithDialogFragment.TAG);
            return true;
        });
        openAsHexAction.setOnMenuItemClickListener(menuItem -> {
            mFmActivity.startActivity(HexViewerActivity.getIntent(mFmActivity, item.path.getUri(), item.path.getName(),
                    FmUtils.getDisplayablePath(item.path)));
            return true;
        });
        extractArchiveAction.setOnMenuItemClickListener(menuItem -> {
            mViewModel.requestArchiveExtract(item.path);
            return true;
        });
        exploreArchiveAction.setOnMenuItemClickListener(menuItem -> {
            // Opens the archive as a read-only folder; nothing is extracted
            mFmActivity.startActivity(new Intent(mFmActivity, ExplorerActivity.class).setData(item.path.getUri()));
            return true;
        });
        installPackageAction.setOnMenuItemClickListener(menuItem -> {
            mFmActivity.startActivity(PackageInstallerActivity.getLaunchableInstance(mFmActivity, item.path.getUri()));
            return true;
        });
        packageInfoAction.setOnMenuItemClickListener(menuItem -> {
            mFmActivity.startActivity(AppDetailsActivity.getIntent(mFmActivity, item.path, false));
            return true;
        });
        cutAction.setOnMenuItemClickListener(menuItem -> {
            FmTasks.FmTask fmTask = new FmTasks.FmTask(FmTasks.FmTask.TYPE_CUT, Collections.singletonList(item.path));
            FmTasks.getInstance().enqueue(fmTask);
            UIUtils.displayShortToast(R.string.copied_to_clipboard);
            return false;
        });
        copyAction.setOnMenuItemClickListener(menuItem -> {
            FmTasks.FmTask fmTask = new FmTasks.FmTask(FmTasks.FmTask.TYPE_COPY, Collections.singletonList(item.path));
            FmTasks.getInstance().enqueue(fmTask);
            UIUtils.displayShortToast(R.string.copied_to_clipboard);
            return false;
        });
        renameAction.setOnMenuItemClickListener(menuItem -> {
            RenameDialogFragment dialog = RenameDialogFragment.getInstance(item.path.getName(), (prefix, extension) -> {
                String displayName;
                if (!TextUtils.isEmpty(extension)) {
                    displayName = prefix + "." + extension;
                } else {
                    displayName = prefix;
                }
                if (item.path.renameTo(displayName)) {
                    UIUtils.displayShortToast(R.string.renamed_successfully);
                    mViewModel.reload();
                } else {
                    UIUtils.displayShortToast(R.string.failed);
                }
            });
            dialog.show(mFmActivity.getSupportFragmentManager(), RenameDialogFragment.TAG);
            return false;
        });
        deleteAction.setOnMenuItemClickListener(menuItem -> {
            new MaterialAlertDialogBuilder(mFmActivity)
                    .setTitle(mFmActivity.getString(R.string.delete_filename, FmUtils.getPathDisplayName(item.path)))
                    .setMessage(R.string.are_you_sure)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.confirm_file_deletion, (dialog, which) -> {
                        if (item.path.delete()) {
                            UIUtils.displayShortToast(R.string.deleted_successfully);
                            mViewModel.reload();
                        } else {
                            UIUtils.displayShortToast(R.string.failed);
                        }
                    })
                    .show();
            return true;
        });
        shareAction.setOnMenuItemClickListener(menuItem -> {
            mViewModel.shareFiles(Collections.singletonList(item.path));
            return true;
        });
        selectAction.setOnMenuItemClickListener(menuItem -> {
            select(position);
            notifySelectionChange();
            notifyItemChanged(position, AdapterUtils.STUB);
            return true;
        });
        boolean isVfs = mViewModel.getOptions().isVfs();
        menu.findItem(R.id.action_shortcut)
                // TODO: 31/5/23 Enable creating shortcuts for VFS
                .setEnabled(!isVfs)
                .setVisible(!isVfs)
                .setOnMenuItemClickListener(menuItem -> {
                    mViewModel.createShortcut(item);
                    return true;
                });
        MenuItem favItem = menu.findItem(R.id.action_add_to_favorites);
        favItem.setOnMenuItemClickListener(menuItem -> {
            mViewModel.addToFavorite(item.path, mViewModel.getOptions());
            return true;
        });
        favItem.setEnabled(item.isDirectory);
        favItem.setVisible(item.isDirectory);
        menu.findItem(R.id.action_copy_path).setOnMenuItemClickListener(menuItem -> {
            String path = FmUtils.getClipboardPath(item.path);
            Utils.copyToClipboard(mFmActivity, "Path", path);
            return true;
        });
        menu.findItem(R.id.action_properties).setOnMenuItemClickListener(menuItem -> {
            mViewModel.getDisplayPropertiesLiveData().setValue(item.path.getUri());
            return true;
        });
        return popupMenu;
    }

    protected static class ViewHolder extends MultiSelectionView.ViewHolder {
        final MaterialCardView itemView;
        final ShapeableImageView icon;
        final ShapeableImageView symbolicLinkIcon;
        final MaterialButton action;
        final AppCompatTextView title;
        final AppCompatTextView subtitle;

        public ViewHolder(@NonNull ItemFmBinding binding, @NonNull ItemRightStandaloneActionBinding actionBinding) {
            super(binding.getRoot());
            this.itemView = binding.getRoot();
            icon = binding.icon;
            symbolicLinkIcon = binding.symbolicLinkIcon;
            action = actionBinding.button1;
            action.setContentDescription(itemView.getContext().getString(androidx.appcompat.R.string.abc_action_menu_overflow_description));
            title = binding.title;
            subtitle = binding.summary;
            action.setIconResource(io.github.muntashirakon.ui.R.drawable.ic_more_vert);
            actionBinding.divider.setVisibility(View.GONE);
        }
    }
}
