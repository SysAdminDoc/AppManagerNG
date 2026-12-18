// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.profiles;

import android.os.Build;
import static io.github.muntashirakon.AppManager.profiles.ProfileApplierActivity.ST_ADVANCED;
import static io.github.muntashirakon.AppManager.profiles.ProfileApplierActivity.ST_SIMPLE;

import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Filter;
import android.widget.Filterable;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import org.json.JSONException;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import io.github.muntashirakon.AppManager.BaseActivity;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.databinding.ItemProfileBinding;
import io.github.muntashirakon.AppManager.history.ops.DestructiveActionConfirmation;
import io.github.muntashirakon.AppManager.i18n.LanguagePackCompat;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.profiles.importers.ExternalProfileImporter;
import io.github.muntashirakon.AppManager.profiles.importers.UpstreamCompatProfileExporter;
import io.github.muntashirakon.AppManager.profiles.struct.BaseProfile;
import io.github.muntashirakon.AppManager.shortcut.CreateShortcutDialogFragment;
import io.github.muntashirakon.AppManager.utils.ExportTextUtils;
import io.github.muntashirakon.AppManager.utils.ExportFilenameUtils;
import io.github.muntashirakon.AppManager.utils.JSONUtils;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.AppManager.utils.Utils;
import io.github.muntashirakon.AppManager.utils.appearance.ColorCodes;
import io.github.muntashirakon.dialog.SearchableSingleChoiceDialogBuilder;
import io.github.muntashirakon.dialog.TextInputDialogBuilder;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;
import io.github.muntashirakon.util.AdapterUtils;
import io.github.muntashirakon.util.UiUtils;
import io.github.muntashirakon.widget.RecyclerView;

public class ProfilesActivity extends BaseActivity implements NewProfileDialogFragment.OnCreateNewProfileInterface {
    private static final String TAG = "ProfilesActivity";

    private ProfilesAdapter mAdapter;
    private ProfilesViewModel mModel;
    private LinearProgressIndicator mProgressIndicator;
    private TextView mProfilesSummaryView;
    private FloatingActionButton mCreateFab;
    @Nullable
    private String mProfileId;

    private final ActivityResultLauncher<String> mExportProfile = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/json"),
            uri -> {
                if (uri == null) {
                    // Back button pressed.
                    return;
                }
                String profileId = mProfileId;
                if (profileId != null) exportProfileAsync(uri, profileId, false);
            });
    /**
     * Compat-export of a profile in the upstream-AppManager JSON shape. NG-only
     * fields are dropped via {@link UpstreamCompatProfileExporter#UPSTREAM_KNOWN_KEYS}
     * so the resulting file imports cleanly into upstream App Manager.
     * Filter-based profiles are refused with an explanation rather than written
     * as a half-broken file.
     */
    private final ActivityResultLauncher<String> mExportUpstreamCompat = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/json"),
            uri -> {
                String profileId = mProfileId;
                if (uri != null && profileId != null) exportProfileAsync(uri, profileId, true);
            });
    private final ActivityResultLauncher<String> mImportProfile = registerForActivityResult(
            new ActivityResultContracts.GetContent(),
            uri -> {
                if (uri == null) {
                    // Back button pressed.
                    return;
                }
                importProfileAsync(uri);
            });

    /**
     * Import an external power-user-tool preset (Canta JSON / UAD-NG settings /
     * Hail tag list) by reading its bytes, auto-detecting the format, harvesting
     * package names, and constructing a fresh AppsProfile through the existing
     * BaseProfile.newProfile factory so it lands in the same on-disk shape as a
     * native NG profile.
     */
    private final ActivityResultLauncher<String[]> mImportExternalProfile = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri == null) return;
                String lastSegment = uri.getLastPathSegment();
                String displayName = lastSegment != null ? lastSegment : "";
                ThreadUtils.postOnBackgroundThread(() -> {
                    String error = null;
                    ExternalProfileImporter.Preview preview = null;
                    try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                        if (in == null) {
                            error = "Cannot open " + uri;
                        } else {
                            preview = ExternalProfileImporter.importStream(in, displayName);
                        }
                    } catch (Exception t) {
                        error = t.getClass().getSimpleName()
                                + (t.getMessage() != null ? ": " + t.getMessage() : "");
                    }
                    final ExternalProfileImporter.Preview finalPreview = preview;
                    final String finalError = error;
                    ThreadUtils.postOnMainThread(() -> {
                        if (finalPreview == null || finalPreview.packages.length == 0) {
                            UIUtils.displayLongToast(getString(R.string.profiles_external_import_failed,
                                    finalError != null ? finalError : ""));
                            return;
                        }
                        finishExternalImport(finalPreview);
                    });
                });
            });

    @Override
    protected void onAuthenticated(@Nullable Bundle savedInstanceState) {
        setContentView(R.layout.activity_profiles);
        setSupportActionBar(findViewById(R.id.toolbar));
        mModel = new ViewModelProvider(this).get(ProfilesViewModel.class);
        mProgressIndicator = findViewById(R.id.progress_linear);
        mProgressIndicator.setVisibilityAfterHide(View.GONE);
        mProfilesSummaryView = findViewById(R.id.profiles_summary);
        showProfilesLoadingState();
        RecyclerView listView = findViewById(android.R.id.list);
        listView.setLayoutManager(UIUtils.getGridLayoutAt450Dp(this));
        View emptyView = findViewById(android.R.id.empty);
        setupEmptyState(emptyView);
        listView.setEmptyView(emptyView);
        UiUtils.applyWindowInsetsAsPaddingNoTop(listView);
        mAdapter = new ProfilesAdapter(this);
        mAdapter.setHasStableIds(true);
        listView.setAdapter(mAdapter);
        mCreateFab = findViewById(R.id.floatingActionButton);
        mCreateFab.hide();
        UiUtils.applyWindowInsetsAsMargin(mCreateFab);
        mCreateFab.setOnClickListener(v -> showNewProfileDialog());
        mModel.getProfilesLiveData().observe(this, profiles -> {
            mProgressIndicator.hide();
            mAdapter.setDefaultList(profiles);
        });
        mProgressIndicator.show();
        mModel.loadProfiles();
    }

    private void showProfilesLoadingState() {
        mProfilesSummaryView.setText(R.string.profiles_status_loading);
        mProfilesSummaryView.setVisibility(View.VISIBLE);
    }

    private void updateProfilesSummary(int shownCount, int totalCount) {
        if (totalCount == 0) {
            mProfilesSummaryView.setVisibility(View.GONE);
            mCreateFab.hide();
            return;
        }
        mCreateFab.show();
        mProfilesSummaryView.setVisibility(View.VISIBLE);
        if (shownCount == totalCount) {
            mProfilesSummaryView.setText(getResources().getQuantityString(
                    R.plurals.profiles_status_all, totalCount, totalCount));
        } else {
            mProfilesSummaryView.setText(getResources().getQuantityString(
                    R.plurals.profiles_status_filtered, totalCount, shownCount, totalCount));
        }
    }

    private void setupEmptyState(@NonNull View emptyView) {
        ((ImageView) emptyView.findViewById(R.id.empty_state_icon)).setImageResource(R.drawable.ic_view_agenda);
        ((TextView) emptyView.findViewById(R.id.empty_state_title)).setText(R.string.profiles_empty_title);
        ((TextView) emptyView.findViewById(R.id.empty_state_summary)).setText(R.string.profiles_empty_message);
        MaterialButton action = emptyView.findViewById(R.id.empty_state_action);
        action.setText(R.string.new_profile);
        action.setIconResource(R.drawable.ic_add);
        action.setVisibility(View.VISIBLE);
        action.setOnClickListener(v -> showNewProfileDialog());
    }

    private void showNewProfileDialog() {
        NewProfileDialogFragment dialog = NewProfileDialogFragment.getInstance(this);
        dialog.show(getSupportFragmentManager(), NewProfileDialogFragment.TAG);
    }

    /**
     * Share a profile's JSON definition via {@link Intent#ACTION_SEND}. Mirrors
     * the existing Export-to-file action but skips the SAF round-trip when the
     * user just wants to ping the profile to another device, a chat, or email
     * for cross-device sync. The receiving NG instance can re-import via the
     * Import action; share targets that need a file should use Export instead.
     */
    private void shareProfileAsJson(@NonNull BaseProfile profile) {
        String profileId = profile.profileId;
        String profileName = profile.name;
        ThreadUtils.postOnBackgroundThread(() -> {
            String json;
            try {
                Path profilePath = ProfileManager.findProfilePathById(profileId);
                BaseProfile loaded = BaseProfile.fromPath(profilePath);
                json = loaded.serializeToJson().toString(2);
            } catch (IOException | JSONException | RuntimeException e) {
                Log.e(TAG, "Share failed: ", e);
                ThreadUtils.postOnMainThread(() -> UIUtils.displayShortToast(R.string.share_failed));
                return;
            }
            ThreadUtils.postOnMainThread(() -> {
                String profileLabel = formatProfileMetadataLabel(profileName);
                String subject = getString(R.string.share_profile_subject, profileLabel);
                Intent send = new Intent(Intent.ACTION_SEND)
                        .setType("application/json")
                        .putExtra(Intent.EXTRA_SUBJECT, subject)
                        .putExtra(Intent.EXTRA_TITLE, buildProfileShareFilename(profileName,
                                ProfileManager.PROFILE_EXT))
                        .putExtra(Intent.EXTRA_TEXT, json);
                startActivity(Intent.createChooser(send, getString(R.string.share_profile_chooser_title)));
            });
        });
    }

    private void exportProfileAsync(@NonNull Uri uri, @NonNull String profileId, boolean upstreamCompatible) {
        ThreadUtils.postOnBackgroundThread(() -> {
            Exception failure = null;
            String userFailure = null;
            try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                if (os == null) {
                    throw new IOException("No output stream for " + uri);
                }
                Path profilePath = ProfileManager.findProfilePathById(profileId);
                BaseProfile profile = BaseProfile.fromPath(profilePath);
                writeProfileExport(os, profile, upstreamCompatible);
            } catch (UpstreamCompatProfileExporter.UpstreamCompatExportException e) {
                userFailure = e.getMessage();
            } catch (IOException | JSONException | RuntimeException e) {
                failure = e;
            }
            Exception finalFailure = failure;
            String finalUserFailure = userFailure;
            ThreadUtils.postOnMainThread(() -> {
                if (finalUserFailure != null) {
                    UIUtils.displayLongToast(finalUserFailure);
                } else if (finalFailure != null) {
                    Log.e(TAG, upstreamCompatible ? "Upstream-compat export failed" : "Export failed",
                            finalFailure);
                    UIUtils.displayShortToast(R.string.export_failed);
                } else {
                    UIUtils.displayShortToast(upstreamCompatible
                            ? R.string.profile_export_upstream_compat_done
                            : R.string.the_export_was_successful);
                }
            });
        });
    }

    private void importProfileAsync(@NonNull Uri uri) {
        ThreadUtils.postOnBackgroundThread(() -> {
            ImportedProfileResult importedProfile = null;
            Exception failure = null;
            try {
                importedProfile = importProfileFromPath(Paths.get(uri));
            } catch (IOException | JSONException | RuntimeException e) {
                failure = e;
            }
            ImportedProfileResult finalImportedProfile = importedProfile;
            Exception finalFailure = failure;
            ThreadUtils.postOnMainThread(() -> {
                if (finalFailure != null || finalImportedProfile == null) {
                    Log.e(TAG, "Profile import failed", finalFailure);
                    UIUtils.displayShortToast(R.string.import_failed);
                    return;
                }
                UIUtils.displayShortToast(R.string.the_import_was_successful);
                if (!isFinishing() && !isDestroyed()) {
                    startActivity(ProfileManager.getProfileIntent(this,
                            finalImportedProfile.type, finalImportedProfile.profileId));
                }
            });
        });
    }

    @VisibleForTesting
    @NonNull
    static ImportedProfileResult importProfileFromPath(@NonNull Path profilePath) throws IOException, JSONException {
        BaseProfile profile = BaseProfile.fromPath(profilePath);
        BaseProfile newProfile = BaseProfile.newProfile(profile.name, profile.type, profile);
        Path innerProfilePath = ProfileManager.requireProfilePathById(newProfile.profileId);
        try (OutputStream os = innerProfilePath.openOutputStream()) {
            newProfile.write(os);
        }
        return new ImportedProfileResult(newProfile.profileId, newProfile.type);
    }

    @VisibleForTesting
    static void writeProfileExport(@NonNull OutputStream os, @NonNull BaseProfile profile,
                                   boolean upstreamCompatible)
            throws IOException, JSONException, UpstreamCompatProfileExporter.UpstreamCompatExportException {
        if (upstreamCompatible) {
            String compatJson = UpstreamCompatProfileExporter.toJsonString(profile);
            os.write(compatJson.getBytes(StandardCharsets.UTF_8));
        } else {
            profile.write(os);
        }
    }

    @NonNull
    static String formatProfileMetadataLabel(@Nullable String profileName) {
        String label = ExportTextUtils.escapeTsvField(profileName).trim();
        return label.isEmpty() ? "profile" : label;
    }

    @VisibleForTesting
    @NonNull
    static String buildProfileShareFilename(@Nullable String profileName, @NonNull String suffix) {
        return ExportFilenameUtils.buildFileName(formatProfileMetadataLabel(profileName), suffix, "profile");
    }

    @VisibleForTesting
    static final class ImportedProfileResult {
        @NonNull
        final String profileId;
        final int type;

        ImportedProfileResult(@NonNull String profileId, int type) {
            this.profileId = profileId;
            this.type = type;
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.activity_profiles_actions, menu);
        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == android.R.id.home) {
            finish();
        } else if (id == R.id.action_import) {
            mImportProfile.launch("application/json");
        } else if (id == R.id.action_import_external) {
            mImportExternalProfile.launch(new String[]{"application/json", "text/plain", "*/*"});
        } else if (id == R.id.action_refresh) {
            mProgressIndicator.show();
            showProfilesLoadingState();
            mModel.loadProfiles();
        } else return super.onOptionsItemSelected(item);
        return true;
    }

    @Override
    public void onCreateNewProfile(@NonNull String newProfileName, int type) {
        Intent intent = ProfileManager.getNewProfileIntent(this, type, newProfileName);
        startActivity(intent);
    }

    /**
     * Build an AppsProfile JSON from the importer's harvested package list, hand
     * it to {@link BaseProfile#newProfile} so it gets a fresh-ID copy, then
     * persist via {@link ProfileManager#requireProfilePathById} and open the
     * usual profile editor so the user can review / save / apply.
     */
    private void finishExternalImport(@NonNull ExternalProfileImporter.Preview preview) {
        ThreadUtils.postOnBackgroundThread(() -> {
            try {
                org.json.JSONObject obj = new org.json.JSONObject();
                obj.put("name", preview.suggestedName);
                obj.put("type", BaseProfile.PROFILE_TYPE_APPS);
                obj.put("state", BaseProfile.STATE_ON);
                obj.put("packages", JSONUtils.getJSONArray(preview.packages));
                BaseProfile parsed = BaseProfile.DESERIALIZER.deserialize(obj);
                BaseProfile newProfile = BaseProfile.newProfile(parsed.name, parsed.type, parsed);
                Path innerProfilePath = ProfileManager.requireProfilePathById(newProfile.profileId);
                try (OutputStream os = innerProfilePath.openOutputStream()) {
                    newProfile.write(os);
                }
                int packageCount = preview.packages.length;
                ThreadUtils.postOnMainThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    UIUtils.displayShortToast(getResources().getQuantityString(
                            R.plurals.profiles_external_import_done,
                            packageCount,
                            preview.format.name(),
                            packageCount));
                    startActivity(ProfileManager.getProfileIntent(this, newProfile.type, newProfile.profileId));
                });
            } catch (IOException | JSONException e) {
                Log.e(TAG, "External profile import failed", e);
                ThreadUtils.postOnMainThread(() -> UIUtils.displayShortToast(R.string.import_failed));
            }
        });
    }

    static class ProfilesAdapter extends RecyclerView.Adapter<ProfilesAdapter.ViewHolder> implements Filterable {
        private Filter mFilter;
        private String mConstraint;
        private BaseProfile[] mDefaultList;
        private BaseProfile[] mAdapterList;
        private HashMap<BaseProfile, CharSequence> mAdapterMap;
        private final ProfilesActivity mActivity;
        private final int mQueryStringHighlightColor;

        static class ViewHolder extends RecyclerView.ViewHolder {
            final ItemProfileBinding binding;

            public ViewHolder(@NonNull ItemProfileBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }

        ProfilesAdapter(@NonNull ProfilesActivity activity) {
            mActivity = activity;
            mQueryStringHighlightColor = ColorCodes.getQueryStringHighlightColor(activity);
        }

        void setDefaultList(@NonNull HashMap<BaseProfile, CharSequence> list) {
            mDefaultList = list.keySet().toArray(new BaseProfile[0]);
            Arrays.sort(mDefaultList, (first, second) -> {
                int result = first.name.compareToIgnoreCase(second.name);
                if (result != 0) {
                    return result;
                }
                return first.profileId.compareTo(second.profileId);
            });
            int previousCount = getItemCount();
            mAdapterList = mDefaultList;
            mAdapterMap = list;
            AdapterUtils.notifyDataSetChanged(this, previousCount, mAdapterList.length);
            mActivity.updateProfilesSummary(mAdapterList.length, mDefaultList.length);
        }

        @Override
        public int getItemCount() {
            return mAdapterList == null ? 0 : mAdapterList.length;
        }

        @Override
        public long getItemId(int position) {
            return mAdapterList[position].profileId.hashCode();
        }

        @Nullable
        private BaseProfile getProfileAt(int position) {
            if (mAdapterList == null || position < 0 || position >= mAdapterList.length) {
                return null;
            }
            return mAdapterList[position];
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            ItemProfileBinding binding = ItemProfileBinding.inflate(
                    LayoutInflater.from(parent.getContext()), parent, false);
            ViewHolder holder = new ViewHolder(binding);
            holder.itemView.setOnClickListener(v -> {
                BaseProfile profile = getProfileAt(holder.getBindingAdapterPosition());
                if (profile != null) {
                    openProfile(profile);
                }
            });
            binding.profileApply.setOnClickListener(v -> {
                BaseProfile profile = getProfileAt(holder.getBindingAdapterPosition());
                if (profile != null) {
                    applyProfile(profile);
                }
            });
            binding.profileMore.setOnClickListener(v -> {
                BaseProfile profile = getProfileAt(holder.getBindingAdapterPosition());
                if (profile != null) {
                    showProfileActions(v, profile);
                }
            });
            holder.itemView.setOnLongClickListener(v -> {
                BaseProfile profile = getProfileAt(holder.getBindingAdapterPosition());
                if (profile != null) {
                    showProfileActions(v, profile);
                    return true;
                }
                return false;
            });
            return holder;
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            BaseProfile profile = mAdapterList[position];
            ItemProfileBinding binding = holder.binding;
            if (!TextUtils.isEmpty(mConstraint) && profile.name.toLowerCase(Locale.ROOT).contains(mConstraint)) {
                // Highlight searched query
                binding.title.setText(UIUtils.getHighlightedText(profile.name, mConstraint, mQueryStringHighlightColor));
            } else {
                binding.title.setText(profile.name);
            }
            CharSequence value = mAdapterMap.get(profile);
            CharSequence summary = value != null ? value : "";
            binding.summary.setText(summary);
            binding.summary.setVisibility(TextUtils.isEmpty(summary) ? View.GONE : View.VISIBLE);
            CharSequence profileType = getProfileTypeLabel(profile.type);
            CharSequence profileState = getProfileStateLabel(profile.state);
            binding.profileType.setText(profileType);
            binding.profileState.setText(mActivity.getString(R.string.profile_state_badge, profileState));
            holder.itemView.setContentDescription(mActivity.getString(
                    R.string.profile_item_content_description, profile.name, profileType, profileState, summary));
            binding.profileApply.setContentDescription(mActivity.getString(
                    R.string.profile_apply_content_description, profile.name));
            binding.profileMore.setContentDescription(mActivity.getString(
                    R.string.profile_more_actions_content_description, profile.name));
        }

        private void openProfile(@NonNull BaseProfile profile) {
            Intent intent = ProfileManager.getProfileIntent(mActivity, profile.type, profile.profileId);
            mActivity.startActivity(intent);
        }

        private void applyProfile(@NonNull BaseProfile profile) {
            Intent intent = ProfileApplierActivity.getApplierIntent(mActivity, profile.profileId);
            mActivity.startActivity(intent);
        }

        private void showProfileActions(@NonNull View anchor, @NonNull BaseProfile profile) {
            PopupMenu popupMenu = new PopupMenu(mActivity, anchor);
            popupMenu.setForceShowIcon(true);
            popupMenu.inflate(R.menu.activity_profiles_popup_actions);
            LanguagePackCompat.translateMenu(mActivity, R.menu.activity_profiles_popup_actions, popupMenu.getMenu());
            boolean quickFreezeSelected = QuickFreezeTileController.isSelectedProfile(profile.profileId);
            MenuItem quickFreezeItem = popupMenu.getMenu().findItem(R.id.action_quick_freeze_tile);
            quickFreezeItem.setVisible(quickFreezeSelected || QuickFreezeTileController.isProfileEligible(profile));
            quickFreezeItem.setTitle(quickFreezeSelected
                    ? R.string.quick_freeze_tile_clear_profile
                    : R.string.quick_freeze_tile_set_profile);
            popupMenu.setOnMenuItemClickListener(item -> {
                int id = item.getItemId();
                if (id == R.id.action_apply) {
                    applyProfile(profile);
                } else if (id == R.id.action_delete) {
                    DestructiveActionConfirmation.forProfileDelete(mActivity, profile.name, (dialog, which) ->
                            ThreadUtils.postOnBackgroundThread(() -> {
                                boolean deleted = ProfileManager.deleteProfile(profile.profileId);
                                ThreadUtils.postOnMainThread(() -> {
                                    if (deleted) {
                                        UIUtils.displayShortToast(R.string.deleted_successfully);
                                        if (!mActivity.isFinishing() && !mActivity.isDestroyed()) {
                                            mActivity.mProgressIndicator.show();
                                            mActivity.showProfilesLoadingState();
                                            mActivity.mModel.loadProfiles();
                                        }
                                    } else {
                                        UIUtils.displayShortToast(R.string.deletion_failed);
                                    }
                                });
                            }))
                            .show();
                } else if (id == R.id.action_duplicate) {
                    new TextInputDialogBuilder(mActivity, R.string.input_profile_name)
                            .setTitle(R.string.new_profile)
                            .setNegativeButton(R.string.cancel, null)
                            .setPositiveButton(R.string.go, (dialog, which, newProfName, isChecked) -> {
                                if (!TextUtils.isEmpty(newProfName)) {
                                    Intent intent = ProfileManager.getCloneProfileIntent(
                                            mActivity, profile.type, profile.profileId,
                                            newProfName.toString());
                                    mActivity.startActivity(intent);
                                }
                            })
                            .show();
                } else if (id == R.id.action_export) {
                    mActivity.mProfileId = profile.profileId;
                    mActivity.mExportProfile.launch(buildProfileShareFilename(profile.name,
                            ProfileManager.PROFILE_EXT));
                } else if (id == R.id.action_export_upstream_compat) {
                    mActivity.mProfileId = profile.profileId;
                    mActivity.mExportUpstreamCompat.launch(buildProfileShareFilename(profile.name,
                            ".upstream-am.json"));
                } else if (id == R.id.action_share) {
                    mActivity.shareProfileAsJson(profile);
                } else if (id == R.id.action_copy) {
                    Utils.copyToClipboard(mActivity, formatProfileMetadataLabel(profile.name), profile.profileId);
                } else if (id == R.id.action_quick_freeze_tile) {
                    if (QuickFreezeTileController.isSelectedProfile(profile.profileId)) {
                        QuickFreezeTileController.clearSelectedProfile();
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            QuickFreezeTileService.requestTileStateUpdate(mActivity);
                        }
                        UIUtils.displayShortToast(R.string.quick_freeze_tile_profile_cleared);
                    } else if (!QuickFreezeTileController.isProfileEligible(profile)) {
                        UIUtils.displayShortToast(R.string.quick_freeze_tile_requires_freeze);
                    } else {
                        QuickFreezeTileController.setSelectedProfile(profile.profileId);
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            QuickFreezeTileService.requestAddTile(mActivity);
                        }
                        UIUtils.displayShortToast(R.string.quick_freeze_tile_profile_set, profile.name);
                    }
                } else if (id == R.id.action_shortcut) {
                    final String[] shortcutTypesL = new String[]{
                            mActivity.getString(R.string.simple),
                            mActivity.getString(R.string.advanced)
                    };
                    final String[] shortcutTypes = new String[]{ST_SIMPLE, ST_ADVANCED};
                    new SearchableSingleChoiceDialogBuilder<>(mActivity, shortcutTypes, shortcutTypesL)
                            .setTitle(R.string.create_shortcut)
                            .setOnSingleChoiceClickListener((dialog, which, item1, isChecked) -> {
                                if (!isChecked) {
                                    return;
                                }
                                Drawable icon = Objects.requireNonNull(ContextCompat.getDrawable(mActivity, R.mipmap.ic_launcher_monochrome));
                                ProfileShortcutInfo shortcutInfo = new ProfileShortcutInfo(profile.profileId,
                                        profile.name, shortcutTypes[which], shortcutTypesL[which]);
                                shortcutInfo.setIcon(UIUtils.getBitmapFromDrawable(icon));
                                CreateShortcutDialogFragment dialog1 = CreateShortcutDialogFragment.getInstance(shortcutInfo);
                                dialog1.show(mActivity.getSupportFragmentManager(), CreateShortcutDialogFragment.TAG);
                                dialog.dismiss();
                            })
                            .show();
                } else return false;
                return true;
            });
            popupMenu.show();
        }

        @NonNull
        private CharSequence getProfileTypeLabel(int profileType) {
            if (profileType == BaseProfile.PROFILE_TYPE_APPS_FILTER) {
                return mActivity.getString(R.string.filters);
            }
            return mActivity.getString(R.string.apps);
        }

        @NonNull
        private CharSequence getProfileStateLabel(@Nullable String profileState) {
            if (BaseProfile.STATE_OFF.equals(profileState)) {
                return mActivity.getString(R.string.off);
            }
            return mActivity.getString(R.string.on);
        }

        @Override
        public Filter getFilter() {
            if (mFilter == null)
                mFilter = new Filter() {
                    @Override
                    protected FilterResults performFiltering(CharSequence charSequence) {
                        String constraint = charSequence.toString().toLowerCase(Locale.ROOT);
                        mConstraint = constraint.isEmpty() ? null : constraint;
                        FilterResults filterResults = new FilterResults();
                        if (constraint.isEmpty()) {
                            filterResults.count = 0;
                            filterResults.values = null;
                            return filterResults;
                        }

                        List<BaseProfile> list = new ArrayList<>(mDefaultList.length);
                        for (BaseProfile item : mDefaultList) {
                            if (item.name.toLowerCase(Locale.ROOT).contains(constraint))
                                list.add(item);
                        }

                        filterResults.count = list.size();
                        filterResults.values = list.toArray(new BaseProfile[0]);
                        return filterResults;
                    }

                    @Override
                    protected void publishResults(CharSequence charSequence, FilterResults filterResults) {
                        int previousCount = mAdapterList != null ? mAdapterList.length : 0;
                        if (filterResults.values == null) {
                            mAdapterList = mDefaultList;
                        } else {
                            mAdapterList = (BaseProfile[]) filterResults.values;
                        }
                        AdapterUtils.notifyDataSetChanged(ProfilesAdapter.this, previousCount, mAdapterList.length);
                        mActivity.updateProfilesSummary(mAdapterList.length, mDefaultList.length);
                    }
                };
            return mFilter;
        }
    }
}
