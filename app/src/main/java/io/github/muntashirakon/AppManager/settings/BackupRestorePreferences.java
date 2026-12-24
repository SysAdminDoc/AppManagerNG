// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.settings;

import static io.github.muntashirakon.AppManager.utils.UIUtils.getSecondaryText;
import static io.github.muntashirakon.AppManager.utils.UIUtils.getSmallerText;

import android.os.Build;
import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.UiThread;
import androidx.appcompat.app.AlertDialog;
import androidx.collection.ArrayMap;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.text.DateFormat;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.utils.KeyStoreUtils;
import io.github.muntashirakon.AppManager.utils.MotionUtils;
import io.github.muntashirakon.AppManager.backup.BackupDestinationGrants;
import io.github.muntashirakon.AppManager.backup.BackupFlags;
import io.github.muntashirakon.AppManager.backup.BackupPathExclusionPatterns;
import io.github.muntashirakon.AppManager.backup.BackupUtils;
import io.github.muntashirakon.AppManager.backup.CryptoUtils;
import io.github.muntashirakon.AppManager.backup.convert.ImportType;
import io.github.muntashirakon.AppManager.backup.schedule.AutoBackupScheduler;
import io.github.muntashirakon.AppManager.backup.schedule.AutoBackupWorker;
import io.github.muntashirakon.AppManager.batchops.BatchOpsManager;
import io.github.muntashirakon.AppManager.batchops.BatchOpsService;
import io.github.muntashirakon.AppManager.batchops.BatchQueueItem;
import io.github.muntashirakon.AppManager.batchops.struct.BatchBackupImportOptions;
import io.github.muntashirakon.AppManager.crypto.RSACrypto;
import io.github.muntashirakon.AppManager.self.SelfBatteryOptimization;
import io.github.muntashirakon.AppManager.settings.crypto.AESCryptoSelectionDialogFragment;
import io.github.muntashirakon.AppManager.settings.crypto.ECCCryptoSelectionDialogFragment;
import io.github.muntashirakon.AppManager.settings.crypto.OpenPgpKeySelectionDialogFragment;
import io.github.muntashirakon.AppManager.settings.crypto.RSACryptoSelectionDialogFragment;
import io.github.muntashirakon.AppManager.shortcut.AutoBackupShortcutActivity;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.dialog.DialogTitleBuilder;
import io.github.muntashirakon.dialog.SearchableItemsDialogBuilder;
import io.github.muntashirakon.dialog.SearchableMultiChoiceDialogBuilder;
import io.github.muntashirakon.dialog.SearchableSingleChoiceDialogBuilder;
import io.github.muntashirakon.dialog.ScrollableDialogBuilder;
import io.github.muntashirakon.dialog.TextInputDialogBuilder;
import io.github.muntashirakon.io.Paths;

public class BackupRestorePreferences extends PreferenceFragment {
    private static final String[] ENCRYPTION = new String[]{
            CryptoUtils.MODE_NO_ENCRYPTION,
            CryptoUtils.MODE_OPEN_PGP,
            CryptoUtils.MODE_AES,
            CryptoUtils.MODE_RSA,
            CryptoUtils.MODE_ECC
    };
    @StringRes
    private static final Integer[] ENCRYPTION_NAMES = new Integer[]{
            R.string.none,
            R.string.open_pgp_provider,
            R.string.aes,
            R.string.rsa,
            R.string.ecc,
    };

    private SettingsActivity mActivity;
    private String mCurrentCompressionMethod;
    private Uri mBackupVolume;
    @ImportType
    private int mImportType;
    private boolean mDeleteBackupsAfterImport;
    private MainPreferencesViewModel mModel;
    private long mScheduledNextRunMillis = AutoBackupScheduler.NEXT_RUN_UNKNOWN;

    private final ActivityResultLauncher<Intent> mSafSelectBackupVolume = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                try {
                    if (result.getResultCode() != Activity.RESULT_OK) return;
                    Intent data = result.getData();
                    if (data == null) return;
                    Uri treeUri = data.getData();
                    if (treeUri == null) return;
                    int takeFlags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    // Let go once it isn't the backup folder and holds no backups, so added folders don't pile up
                    BackupDestinationGrants.acquire(requireContext(), treeUri, takeFlags,
                            BackupDestinationGrants.PURPOSE_DESTINATION);
                } catch (SecurityException e) {
                    UIUtils.displayLongToast(R.string.backup_folder_access_failed);
                } finally {
                    // Display backup volumes again
                    mModel.loadStorageVolumes();
                }
            });
    private final ActivityResultLauncher<Intent> mSafSelectNetworkBackupDestination = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() != Activity.RESULT_OK) return;
                Intent data = result.getData();
                if (data == null) return;
                Uri treeUri = data.getData();
                if (treeUri == null) return;
                int takeFlags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                try {
                    if ((takeFlags & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == 0) {
                        throw new SecurityException("Selected backup destination is not writable.");
                    }
                    Context appContext = requireContext().getApplicationContext();
                    // The new folder's access is taken and checked before it replaces the old one
                    Uri previous = BackupDestinationGrants.selectDestination(appContext, treeUri, takeFlags);
                    mBackupVolume = Prefs.Storage.getVolumePath();
                    if (!previous.equals(mBackupVolume)) {
                        ThreadUtils.postOnBackgroundThread(() ->
                                BackupDestinationGrants.releaseIfUnused(appContext, previous));
                    }
                    mModel.reloadApps();
                    mModel.loadStorageVolumes();
                    UIUtils.displayShortToast(R.string.backup_network_destination_selected);
                } catch (IllegalArgumentException | SecurityException e) {
                    UIUtils.displayLongToast(R.string.backup_network_destination_failed);
                }
            });
    private final ActivityResultLauncher<Intent> mSafSelectImportDirectory = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() != Activity.RESULT_OK) return;
                Intent data = result.getData();
                if (data == null) return;
                Uri treeUri = data.getData();
                if (treeUri == null) return;
                int takeFlags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                try {
                    // Let go once the import ends, unless the folder is also a backup folder
                    BackupDestinationGrants.acquire(requireContext(), treeUri, takeFlags,
                            BackupDestinationGrants.PURPOSE_IMPORT);
                } catch (SecurityException e) {
                    UIUtils.displayLongToast(R.string.backup_folder_access_failed);
                    return;
                }
                startImportOperation(mImportType, treeUri, mDeleteBackupsAfterImport);
            });

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        // The store comes first: "Pause apps during backup" has no code of its own and reads its
        // saved state only while the XML is inflated
        getPreferenceManager().setPreferenceDataStore(new SettingsDataStore());
        setPreferencesFromResource(R.xml.preferences_backup_restore, rootKey);
        mModel = new ViewModelProvider(requireActivity()).get(MainPreferencesViewModel.class);
        mActivity = (SettingsActivity) requireActivity();
        // Backup compression method
        mCurrentCompressionMethod = Prefs.BackupRestore.getCompressionMethod();
        Preference compressionMethod = Objects.requireNonNull(findPreference("backup_compression_method"));
        compressionMethod.setSummary(BackupUtils.getReadableTarType(mCurrentCompressionMethod));
        compressionMethod.setOnPreferenceClickListener(preference -> {
            new SearchableSingleChoiceDialogBuilder<>(mActivity, BackupUtils.TAR_TYPES, BackupUtils.TAR_TYPES_READABLE)
                    .setTitle(R.string.pref_compression_method)
                    .setSelection(mCurrentCompressionMethod)
                    .setPositiveButton(R.string.save, (dialog, which, selectedTarType) -> {
                        if (selectedTarType != null) {
                            mCurrentCompressionMethod = selectedTarType;
                            Prefs.BackupRestore.setCompressionMethod(mCurrentCompressionMethod);
                            compressionMethod.setSummary(BackupUtils.getReadableTarType(mCurrentCompressionMethod));
                        }
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return true;
        });
        // Backup flags
        BackupFlags flags = BackupFlags.fromPref();
        ((Preference) Objects.requireNonNull(findPreference("backup_flags"))).setOnPreferenceClickListener(preference -> {
            List<Integer> supportedBackupFlags = BackupFlags.getSupportedBackupFlagsAsArray();
            new SearchableMultiChoiceDialogBuilder<>(requireActivity(), supportedBackupFlags, BackupFlags.getFormattedFlagNames(requireContext(), supportedBackupFlags))
                    .setTitle(R.string.backup_options)
                    .addSelections(flags.flagsToCheckedIndexes(supportedBackupFlags))
                    .hideSearchBar(true)
                    .showSelectAll(false)
                    .setPositiveButton(R.string.save, (dialog, which, selectedItems) -> {
                        int flagsInt = 0;
                        for (int flag : selectedItems) {
                            flagsInt |= flag;
                        }
                        flags.setFlags(flagsInt);
                        Prefs.BackupRestore.setBackupFlags(flags.getFlags());
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return true;
        });
        Preference backupExclusions = requirePreference("backup_exclusion_patterns");
        updateBackupExclusionSummary(backupExclusions);
        backupExclusions.setOnPreferenceClickListener(preference -> {
            new TextInputDialogBuilder(requireContext(), R.string.pref_backup_exclusion_patterns)
                    .setTitle(R.string.pref_backup_exclusion_patterns)
                    .setInputText(TextUtils.join("\n", Prefs.BackupRestore.getBackupExclusionPatterns()))
                    .setInputTypeface(Typeface.MONOSPACE)
                    .setInputInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
                    .setHelperText(R.string.pref_backup_exclusion_patterns_helper)
                    .setPositiveButton(R.string.save, (dialog, which, inputText, isChecked) -> {
                        Prefs.BackupRestore.setBackupExclusionPatterns(
                                BackupPathExclusionPatterns.parse(inputText));
                        updateBackupExclusionSummary(backupExclusions);
                    })
                    .setNeutralButton(R.string.clear, (dialog, which, inputText, isChecked) -> {
                        Prefs.BackupRestore.setBackupExclusionPatterns(null);
                        updateBackupExclusionSummary(backupExclusions);
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return true;
        });
        // Keystore toggle
        SwitchPreferenceCompat backupKeyStore = Objects.requireNonNull(findPreference("backup_android_keystore"));
        backupKeyStore.setChecked(Prefs.BackupRestore.backupAppsWithKeyStore());
        if (!KeyStoreUtils.isKeyStoreBackupSupported()) {
            // The switch still governs whether apps holding KeyStore entries may be backed up at
            // all, so it stays usable — but on these releases the entries themselves are never in
            // the archive, and the summary has to say so where the expectation is formed.
            backupKeyStore.setSummary(getString(R.string.pref_backup_android_keystore_msg)
                    + "\n\n"
                    + getString(R.string.backup_keystore_unsupported_warning, Build.VERSION.RELEASE));
        }
        // Encryption
        ((Preference) Objects.requireNonNull(findPreference("encryption"))).setOnPreferenceClickListener(preference -> {
            CharSequence[] encryptionNamesText = new CharSequence[ENCRYPTION_NAMES.length];
            for (int i = 0; i < ENCRYPTION_NAMES.length; ++i) {
                encryptionNamesText[i] = getString(ENCRYPTION_NAMES[i]);
            }
            new SearchableSingleChoiceDialogBuilder<>(mActivity, ENCRYPTION, encryptionNamesText)
                    .setTitle(R.string.encryption)
                    .setSelection(Prefs.Encryption.getEncryptionMode())
                    .setOnSingleChoiceClickListener((dialog, which, encryptionMode, isChecked) -> {
                        if (!isChecked) return;
                        switch (encryptionMode) {
                            case CryptoUtils.MODE_NO_ENCRYPTION:
                                Prefs.Encryption.setEncryptionMode(encryptionMode);
                                break;
                            case CryptoUtils.MODE_AES: {
                                DialogFragment fragment = new AESCryptoSelectionDialogFragment();
                                fragment.show(getParentFragmentManager(), AESCryptoSelectionDialogFragment.TAG);
                                break;
                            }
                            case CryptoUtils.MODE_RSA: {
                                RSACryptoSelectionDialogFragment fragment = RSACryptoSelectionDialogFragment.getInstance(RSACrypto.RSA_KEY_ALIAS);
                                fragment.setOnKeyPairUpdatedListener((keyPair, certificateBytes) -> {
                                    if (keyPair != null) {
                                        Prefs.Encryption.setEncryptionMode(CryptoUtils.MODE_RSA);
                                    }
                                });
                                fragment.show(getParentFragmentManager(), RSACryptoSelectionDialogFragment.TAG);
                                break;
                            }
                            case CryptoUtils.MODE_ECC: {
                                ECCCryptoSelectionDialogFragment fragment = new ECCCryptoSelectionDialogFragment();
                                fragment.setOnKeyPairUpdatedListener((keyPair, certificateBytes) -> {
                                    if (keyPair != null) {
                                        Prefs.Encryption.setEncryptionMode(CryptoUtils.MODE_ECC);
                                    }
                                });
                                fragment.show(getParentFragmentManager(), RSACryptoSelectionDialogFragment.TAG);
                                break;
                            }
                            case CryptoUtils.MODE_OPEN_PGP: {
                                Prefs.Encryption.setEncryptionMode(encryptionMode);
                                DialogFragment fragment = new OpenPgpKeySelectionDialogFragment();
                                fragment.show(getParentFragmentManager(), OpenPgpKeySelectionDialogFragment.TAG);
                            }
                        }
                    })
                    .setPositiveButton(R.string.ok, null)
                    .show();
            return true;
        });
        // Backup volume
        mBackupVolume = Prefs.Storage.getVolumePath();
        ((Preference) Objects.requireNonNull(findPreference("backup_volume")))
                .setOnPreferenceClickListener(preference -> {
                    mModel.loadStorageVolumes();
                    return true;
                });
        ((Preference) Objects.requireNonNull(findPreference("backup_network_destination")))
                .setOnPreferenceClickListener(preference -> {
                    new MaterialAlertDialogBuilder(mActivity)
                            .setTitle(R.string.pref_backup_network_destination)
                            .setMessage(R.string.pref_backup_network_destination_msg)
                            .setPositiveButton(R.string.go, (dialog, which) ->
                                    mSafSelectNetworkBackupDestination.launch(getSafIntent("AppManager")))
                            .setNegativeButton(R.string.cancel, null)
                            .show();
                    return true;
                });
        // Import backups
        ((Preference) Objects.requireNonNull(findPreference("import_backups")))
                .setOnPreferenceClickListener(preference -> {
                    new SearchableItemsDialogBuilder<>(mActivity, R.array.import_backup_options)
                            .setTitle(new DialogTitleBuilder(mActivity)
                                    .setTitle(R.string.pref_import_backups)
                                    .setSubtitle(R.string.pref_import_backups_hint)
                                    .build())
                            .setOnItemClickListener((dialog, which, item) -> {
                                mImportType = which;
                                String path;
                                switch (mImportType) {
                                    case ImportType.OAndBackup:
                                        path = "oandbackups";
                                        break;
                                    case ImportType.TitaniumBackup:
                                        path = "TitaniumBackup";
                                        break;
                                    case ImportType.SwiftBackup:
                                        path = "SwiftBackup";
                                        break;
                                    default:
                                        path = "";
                                }
                                new MaterialAlertDialogBuilder(mActivity)
                                        .setTitle(R.string.pref_import_backups)
                                        .setMessage(R.string.import_backups_warning_delete_backups_after_import)
                                        .setPositiveButton(R.string.import_backups_keep_source, (dialog1, which1) -> {
                                            mDeleteBackupsAfterImport = false;
                                            mSafSelectImportDirectory.launch(getSafIntent(path));
                                        })
                                        .setNegativeButton(R.string.import_backups_delete_after_import, (dialog1, which1) -> {
                                            mDeleteBackupsAfterImport = true;
                                            mSafSelectImportDirectory.launch(getSafIntent(path));
                                        })
                                        .setNeutralButton(R.string.cancel, null)
                                        .show();
                            })
                            .setNegativeButton(R.string.close, null)
                            .show();
                    return true;
                });
        bindScheduledBackupPreferences();
        // Backup retention policy: per-app count cap + age cap + manual prune-now.
        Preference retentionCount = requirePreference("backup_retention_max_count");
        Preference retentionAge = requirePreference("backup_retention_max_age");
        Preference retentionPruneNow = requirePreference("backup_retention_prune_now");
        updateRetentionSummaries(retentionCount, retentionAge);
        retentionCount.setOnPreferenceClickListener(preference -> {
            int[] values = {0, 1, 3, 5, 10, 20};
            CharSequence[] labels = {
                    getString(R.string.backup_retention_unlimited),
                    getString(R.string.backup_retention_count_n, 1),
                    getString(R.string.backup_retention_count_n, 3),
                    getString(R.string.backup_retention_count_n, 5),
                    getString(R.string.backup_retention_count_n, 10),
                    getString(R.string.backup_retention_count_n, 20),
            };
            int current = io.github.muntashirakon.AppManager.settings.Prefs.BackupRestore.getMaxBackupsPerApp();
            int checked = indexOf(values, current);
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.pref_backup_retention_max_count)
                    .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                        io.github.muntashirakon.AppManager.settings.Prefs.BackupRestore
                                .setMaxBackupsPerApp(values[which]);
                        updateRetentionSummaries(retentionCount, retentionAge);
                        dialog.dismiss();
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return true;
        });
        retentionAge.setOnPreferenceClickListener(preference -> {
            int[] values = {0, 7, 30, 90, 180, 365};
            CharSequence[] labels = {
                    getString(R.string.backup_retention_unlimited),
                    getString(R.string.backup_retention_age_n, 7),
                    getString(R.string.backup_retention_age_n, 30),
                    getString(R.string.backup_retention_age_n, 90),
                    getString(R.string.backup_retention_age_n, 180),
                    getString(R.string.backup_retention_age_n, 365),
            };
            int current = io.github.muntashirakon.AppManager.settings.Prefs.BackupRestore.getMaxBackupAgeDays();
            int checked = indexOf(values, current);
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.pref_backup_retention_max_age)
                    .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                        io.github.muntashirakon.AppManager.settings.Prefs.BackupRestore
                                .setMaxBackupAgeDays(values[which]);
                        updateRetentionSummaries(retentionCount, retentionAge);
                        dialog.dismiss();
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return true;
        });
        retentionPruneNow.setOnPreferenceClickListener(preference -> {
            int maxCount = io.github.muntashirakon.AppManager.settings.Prefs.BackupRestore.getMaxBackupsPerApp();
            int maxAge = io.github.muntashirakon.AppManager.settings.Prefs.BackupRestore.getMaxBackupAgeDays();
            if (maxCount <= 0 && maxAge <= 0) {
                io.github.muntashirakon.AppManager.utils.UIUtils.displayShortToast(
                        R.string.backup_retention_prune_disabled);
                return true;
            }
            io.github.muntashirakon.AppManager.utils.ThreadUtils.postOnBackgroundThread(() -> {
                io.github.muntashirakon.AppManager.backup.BackupRetentionPolicy.PrunePlan plan =
                        io.github.muntashirakon.AppManager.backup.BackupRetentionPolicy.planPrune(maxCount, maxAge);
                io.github.muntashirakon.AppManager.utils.ThreadUtils.postOnMainThread(() -> {
                    if (!isAdded()) {
                        return;
                    }
                    if (plan == null) {
                        io.github.muntashirakon.AppManager.utils.UIUtils.displayLongToast(
                                R.string.backup_retention_scan_failed);
                        return;
                    }
                    if (plan.isEmpty()) {
                        io.github.muntashirakon.AppManager.utils.UIUtils.displayLongToast(
                                R.string.backup_retention_nothing_to_delete);
                        return;
                    }
                    new MaterialAlertDialogBuilder(requireContext())
                            .setTitle(R.string.pref_backup_retention_prune_now)
                            .setMessage(io.github.muntashirakon.AppManager.backup.BackupRetentionPolicy
                                    .formatPrunePlanMessage(requireContext(), plan))
                            .setPositiveButton(R.string.delete, (d, w) ->
                                    io.github.muntashirakon.AppManager.crypto.auth.ActionAuthGate.authenticate(
                                            requireActivity(), R.string.authenticate_to_delete_backups, () ->
                                                    io.github.muntashirakon.AppManager.utils.ThreadUtils.postOnBackgroundThread(() -> {
                                                        io.github.muntashirakon.AppManager.backup.BackupRetentionPolicy.PruneResult result =
                                                                io.github.muntashirakon.AppManager.backup.BackupRetentionPolicy
                                                                        .executePrunePlan(plan);
                                                        io.github.muntashirakon.AppManager.utils.ThreadUtils.postOnMainThread(() -> {
                                                            if (!isAdded()) {
                                                                return;
                                                            }
                                                            io.github.muntashirakon.AppManager.utils.UIUtils.displayLongToast(
                                                                    io.github.muntashirakon.AppManager.backup.BackupRetentionPolicy
                                                                            .formatPruneResultMessage(requireContext(), result));
                                                        });
                                                    })))
                            .setNegativeButton(R.string.cancel, null)
                            .show();
                });
            });
            return true;
        });
    }

    private void bindScheduledBackupPreferences() {
        SwitchPreferenceCompat scheduleEnabled = requirePreference("backup_schedule_enabled");
        Preference scheduleTime = requirePreference("backup_schedule_time");
        SwitchPreferenceCompat scheduleRequireCharging = requirePreference("backup_schedule_require_charging");
        Preference scheduleNetwork = requirePreference("backup_schedule_network");
        Preference scheduleMinimumAge = requirePreference("backup_schedule_minimum_age");
        Preference scheduleRunNow = requirePreference("backup_schedule_run_now");
        Preference scheduleShortcut = requirePreference("backup_schedule_shortcut");
        Preference scheduleStatus = requirePreference("backup_schedule_status");
        scheduleStatus.setOnPreferenceClickListener(p -> {
            showScheduledBackupDiagnosticsDialog();
            return true;
        });
        updateScheduledBackupSummaries(scheduleTime, scheduleNetwork, scheduleMinimumAge, scheduleStatus);
        refreshScheduledBackupDiagnostics();
        scheduleEnabled.setChecked(Prefs.BackupRestore.isScheduledAutoBackupEnabled());
        scheduleRequireCharging.setChecked(Prefs.BackupRestore.isScheduledBackupChargingRequired());
        scheduleEnabled.setOnPreferenceChangeListener((preference, newValue) -> {
            boolean enabled = (Boolean) newValue;
            Prefs.BackupRestore.setScheduledAutoBackupEnabled(enabled);
            AutoBackupScheduler.scheduleOrCancel(requireContext());
            mScheduledNextRunMillis = AutoBackupScheduler.NEXT_RUN_UNKNOWN;
            updateScheduledBackupSummaries(scheduleTime, scheduleNetwork, scheduleMinimumAge, scheduleStatus);
            refreshScheduledBackupDiagnostics();
            if (enabled) {
                ensureScheduledBackupBatteryExemption();
            }
            return true;
        });
        scheduleTime.setOnPreferenceClickListener(preference -> {
            int hour = Prefs.BackupRestore.getScheduledBackupHour();
            int minute = Prefs.BackupRestore.getScheduledBackupMinute();
            new TimePickerDialog(requireContext(), (view, selectedHour, selectedMinute) -> {
                Prefs.BackupRestore.setScheduledBackupHour(selectedHour);
                Prefs.BackupRestore.setScheduledBackupMinute(selectedMinute);
                AutoBackupScheduler.scheduleOrCancel(requireContext());
                mScheduledNextRunMillis = AutoBackupScheduler.NEXT_RUN_UNKNOWN;
                updateScheduledBackupSummaries(scheduleTime, scheduleNetwork, scheduleMinimumAge, scheduleStatus);
                refreshScheduledBackupDiagnostics();
            }, hour, minute, android.text.format.DateFormat.is24HourFormat(requireContext())).show();
            return true;
        });
        scheduleRequireCharging.setOnPreferenceChangeListener((preference, newValue) -> {
            Prefs.BackupRestore.setScheduledBackupChargingRequired((Boolean) newValue);
            AutoBackupScheduler.scheduleOrCancel(requireContext());
            mScheduledNextRunMillis = AutoBackupScheduler.NEXT_RUN_UNKNOWN;
            updateScheduledBackupSummaries(scheduleTime, scheduleNetwork, scheduleMinimumAge, scheduleStatus);
            refreshScheduledBackupDiagnostics();
            return true;
        });
        scheduleNetwork.setOnPreferenceClickListener(preference -> {
            int[] values = {
                    AutoBackupScheduler.NETWORK_NOT_REQUIRED,
                    AutoBackupScheduler.NETWORK_CONNECTED,
                    AutoBackupScheduler.NETWORK_UNMETERED,
            };
            CharSequence[] labels = getScheduledBackupNetworkLabels();
            int current = Prefs.BackupRestore.getScheduledBackupNetworkType();
            int checked = indexOf(values, current);
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.pref_backup_schedule_network)
                    .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                        Prefs.BackupRestore.setScheduledBackupNetworkType(values[which]);
                        AutoBackupScheduler.scheduleOrCancel(requireContext());
                        mScheduledNextRunMillis = AutoBackupScheduler.NEXT_RUN_UNKNOWN;
                        updateScheduledBackupSummaries(scheduleTime, scheduleNetwork, scheduleMinimumAge, scheduleStatus);
                        refreshScheduledBackupDiagnostics();
                        dialog.dismiss();
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return true;
        });
        scheduleMinimumAge.setOnPreferenceClickListener(preference -> {
            int[] values = {0, 1, 3, 7, 14, 30};
            CharSequence[] labels = getScheduledBackupMinimumAgeLabels();
            int current = Prefs.BackupRestore.getScheduledBackupMinimumAgeDays();
            int checked = indexOf(values, current);
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.pref_backup_schedule_minimum_age)
                    .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                        Prefs.BackupRestore.setScheduledBackupMinimumAgeDays(values[which]);
                        updateScheduledBackupSummaries(scheduleTime, scheduleNetwork, scheduleMinimumAge,
                                scheduleStatus);
                        dialog.dismiss();
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return true;
        });
        scheduleRunNow.setOnPreferenceClickListener(preference -> {
            AutoBackupScheduler.enqueueManualRun(requireContext(), AutoBackupWorker.ORIGIN_SETTINGS);
            io.github.muntashirakon.AppManager.utils.UIUtils.displayShortToast(
                    R.string.pref_backup_schedule_run_now_queued);
            updateScheduledBackupSummaries(scheduleTime, scheduleNetwork, scheduleMinimumAge, scheduleStatus);
            refreshScheduledBackupDiagnostics();
            return true;
        });
        scheduleShortcut.setOnPreferenceClickListener(preference -> {
            if (AutoBackupShortcutActivity.requestPinShortcut(requireContext())) {
                UIUtils.displayShortToast(R.string.pref_backup_schedule_shortcut_requested);
            } else {
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.error_creating_shortcut)
                        .setMessage(R.string.error_verbose_pin_shortcut)
                        .setPositiveButton(R.string.ok, null)
                        .show();
            }
            return true;
        });
    }

    private void ensureScheduledBackupBatteryExemption() {
        Context context = getContext();
        if (context == null || !SelfBatteryOptimization.isSupported()
                || SelfBatteryOptimization.isExempt(context)) {
            return;
        }
        if (SelfBatteryOptimization.canAutoFix()) {
            Context appContext = context.getApplicationContext();
            ThreadUtils.postOnBackgroundThread(() -> {
                @SelfBatteryOptimization.AutoFixResult int result = SelfBatteryOptimization.autoFixIfPossible(appContext);
                ThreadUtils.postOnMainThread(() -> {
                    Context currentContext = getContext();
                    if (currentContext == null || !isAdded()) return;
                    if (result == SelfBatteryOptimization.RESULT_FIXED
                            || result == SelfBatteryOptimization.RESULT_ALREADY_EXEMPT) {
                        UIUtils.displayShortToast(R.string.pref_backup_schedule_battery_auto_fixed);
                        refreshScheduledBackupSummaries();
                    } else {
                        showScheduledBackupBatteryOptimizationPrompt(currentContext);
                    }
                });
            });
            return;
        }
        showScheduledBackupBatteryOptimizationPrompt(context);
    }

    private void refreshScheduledBackupSummaries() {
        Preference scheduleTime = findPreference("backup_schedule_time");
        Preference scheduleNetwork = findPreference("backup_schedule_network");
        Preference scheduleMinimumAge = findPreference("backup_schedule_minimum_age");
        Preference scheduleStatus = findPreference("backup_schedule_status");
        if (scheduleTime != null && scheduleNetwork != null && scheduleMinimumAge != null && scheduleStatus != null) {
            updateScheduledBackupSummaries(scheduleTime, scheduleNetwork, scheduleMinimumAge, scheduleStatus);
        }
    }

    private void showScheduledBackupBatteryOptimizationPrompt(@NonNull Context context) {
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.pref_backup_schedule_battery_optimization_title)
                .setMessage(R.string.pref_backup_schedule_battery_optimization_msg)
                .setPositiveButton(R.string.pref_backup_schedule_battery_optimization_open,
                        (dialog, which) -> launchScheduledBackupBatteryOptimizationSystemFlow(context))
                .setNegativeButton(R.string.not_now, null)
                .show();
    }

    private void launchScheduledBackupBatteryOptimizationSystemFlow(@NonNull Context context) {
        Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
        intent.setData(Uri.parse("package:" + context.getPackageName()));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            UIUtils.displayLongToast(getString(R.string.pref_battery_optimization_unsupported));
        }
    }

    private void updateScheduledBackupSummaries(@NonNull Preference scheduleTime,
                                                @NonNull Preference scheduleNetwork,
                                                @NonNull Preference scheduleMinimumAge,
                                                @NonNull Preference scheduleStatus) {
        String time = AutoBackupScheduler.formatScheduleTime(requireContext());
        String network = getScheduledBackupNetworkLabel(Prefs.BackupRestore.getScheduledBackupNetworkType());
        String minimumAge = getScheduledBackupMinimumAgeLabel(Prefs.BackupRestore.getScheduledBackupMinimumAgeDays());
        String charging = getString(Prefs.BackupRestore.isScheduledBackupChargingRequired()
                ? R.string.pref_backup_schedule_charging_required
                : R.string.pref_backup_schedule_charging_not_required);
        String battery = getScheduledBackupBatteryOptimizationLabel();
        String nextRun = getScheduledBackupNextRunSummary();
        scheduleTime.setSummary(time);
        scheduleNetwork.setSummary(network);
        scheduleMinimumAge.setSummary(minimumAge);
        long lastRun = Prefs.BackupRestore.getScheduledBackupLastRun();
        String lastResult = Prefs.BackupRestore.getScheduledBackupLastResult();
        String lastRunSummary;
        if (lastRun <= 0) {
            lastRunSummary = getString(R.string.pref_backup_schedule_never_run);
        } else {
            lastRunSummary = getString(R.string.pref_backup_schedule_last_run,
                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                            .format(new java.util.Date(lastRun)),
                    lastResult.isEmpty() ? getString(R.string.state_unknown) : lastResult);
            String originLine = getScheduledBackupOriginLine();
            if (originLine != null) {
                lastRunSummary += "\n" + originLine;
            }
        }
        scheduleStatus.setSummary(getString(R.string.pref_backup_schedule_status_msg,
                getString(Prefs.BackupRestore.isScheduledAutoBackupEnabled()
                        ? R.string.pref_backup_schedule_state_enabled
                        : R.string.pref_backup_schedule_state_disabled),
                time, charging, network, minimumAge, battery, nextRun,
                getScheduledBackupDiagnosticsSummary(), lastRunSummary));
    }

    @Nullable
    private String getScheduledBackupOriginLine() {
        int label = AutoBackupScheduler.getOriginLabel(Prefs.BackupRestore.getScheduledBackupLastOrigin());
        return label != 0 ? getString(R.string.pref_backup_schedule_last_origin, getString(label)) : null;
    }

    @NonNull
    private String getScheduledBackupNextRunSummary() {
        if (!Prefs.BackupRestore.isScheduledAutoBackupEnabled()) {
            return getString(R.string.pref_backup_schedule_next_run_disabled);
        }
        if (mScheduledNextRunMillis == AutoBackupScheduler.NEXT_RUN_NOT_SCHEDULED) {
            return getString(R.string.auto_backup_diagnostics_no_work);
        }
        long nextRunMillis = mScheduledNextRunMillis > 0
                ? mScheduledNextRunMillis
                : AutoBackupScheduler.computeNextRunTimeMillis(
                        Prefs.BackupRestore.getScheduledBackupHour(),
                        Prefs.BackupRestore.getScheduledBackupMinute(),
                        System.currentTimeMillis());
        return getString(R.string.pref_backup_schedule_next_run,
                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                        .format(new java.util.Date(nextRunMillis)));
    }

    @NonNull
    private CharSequence[] getScheduledBackupNetworkLabels() {
        return new CharSequence[]{
                getString(R.string.pref_backup_schedule_network_not_required),
                getString(R.string.pref_backup_schedule_network_connected),
                getString(R.string.pref_backup_schedule_network_unmetered),
        };
    }

    @NonNull
    private String getScheduledBackupNetworkLabel(int networkType) {
        switch (networkType) {
            case AutoBackupScheduler.NETWORK_CONNECTED:
                return getString(R.string.pref_backup_schedule_network_connected);
            case AutoBackupScheduler.NETWORK_UNMETERED:
                return getString(R.string.pref_backup_schedule_network_unmetered);
            case AutoBackupScheduler.NETWORK_NOT_REQUIRED:
            default:
                return getString(R.string.pref_backup_schedule_network_not_required);
        }
    }

    @NonNull
    private CharSequence[] getScheduledBackupMinimumAgeLabels() {
        return new CharSequence[]{
                getString(R.string.pref_backup_schedule_minimum_age_always),
                getResources().getQuantityString(R.plurals.pref_backup_schedule_minimum_age_days, 1, 1),
                getResources().getQuantityString(R.plurals.pref_backup_schedule_minimum_age_days, 3, 3),
                getResources().getQuantityString(R.plurals.pref_backup_schedule_minimum_age_days, 7, 7),
                getResources().getQuantityString(R.plurals.pref_backup_schedule_minimum_age_days, 14, 14),
                getResources().getQuantityString(R.plurals.pref_backup_schedule_minimum_age_days, 30, 30),
        };
    }

    @NonNull
    private String getScheduledBackupMinimumAgeLabel(int days) {
        int sanitizedDays = AutoBackupScheduler.sanitizeMinimumAgeDays(days);
        return sanitizedDays <= 0
                ? getString(R.string.pref_backup_schedule_minimum_age_always)
                : getResources().getQuantityString(R.plurals.pref_backup_schedule_minimum_age_days,
                        sanitizedDays, sanitizedDays);
    }

    @NonNull
    private String getScheduledBackupBatteryOptimizationLabel() {
        Context context = getContext();
        if (context == null || !SelfBatteryOptimization.isSupported()) {
            return getString(R.string.pref_backup_schedule_battery_unsupported);
        }
        return getString(SelfBatteryOptimization.isExempt(context)
                ? R.string.pref_backup_schedule_battery_exempt
                : R.string.pref_backup_schedule_battery_optimized);
    }

    @NonNull
    private String getScheduledBackupDiagnosticsSummary() {
        String diagnostics = Prefs.BackupRestore.getScheduledBackupLastDiagnostics();
        return diagnostics.isEmpty() ? getString(R.string.auto_backup_diagnostics_unknown) : diagnostics;
    }

    private void refreshScheduledBackupDiagnostics() {
        Context context = getContext();
        if (context == null) {
            return;
        }
        Context appContext = context.getApplicationContext();
        ThreadUtils.postOnBackgroundThread(() -> {
            AutoBackupScheduler.refreshDiagnostics(appContext);
            long nextRunMillis = AutoBackupScheduler.queryNextScheduledRunTimeMillis(appContext);
            ThreadUtils.postOnMainThread(() -> {
                mScheduledNextRunMillis = nextRunMillis;
                if (isAdded()) {
                    refreshScheduledBackupSummaries();
                }
            });
        });
    }

    private static int indexOf(int[] values, int target) {
        for (int i = 0; i < values.length; ++i) {
            if (values[i] == target) return i;
        }
        return -1;
    }

    private void updateRetentionSummaries(@NonNull Preference countPref, @NonNull Preference agePref) {
        int maxCount = io.github.muntashirakon.AppManager.settings.Prefs.BackupRestore.getMaxBackupsPerApp();
        int maxAge = io.github.muntashirakon.AppManager.settings.Prefs.BackupRestore.getMaxBackupAgeDays();
        countPref.setSummary(maxCount <= 0
                ? getString(R.string.backup_retention_unlimited)
                : getString(R.string.backup_retention_count_n, maxCount));
        agePref.setSummary(maxAge <= 0
                ? getString(R.string.backup_retention_unlimited)
                : getString(R.string.backup_retention_age_n, maxAge));
    }

    private void updateBackupExclusionSummary(@NonNull Preference preference) {
        int customCount = BackupPathExclusionPatterns.getCustomGlobCount(
                Prefs.BackupRestore.getBackupExclusionPatterns());
        preference.setSummary(customCount == 0
                ? getString(R.string.pref_backup_exclusion_patterns_default_summary)
                : getResources().getQuantityString(R.plurals.pref_backup_exclusion_patterns_summary,
                        customCount, customCount));
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        MotionUtils.applySharedAxisZTransition(this);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mModel.getStorageVolumesLiveData().observe(getViewLifecycleOwner(), this::displayVolumeSelectionDialog);
    }

    @Override
    public int getTitle() {
        return R.string.backup_restore;
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshScheduledBackupSummaries();
        refreshScheduledBackupDiagnostics();
    }

    @UiThread
    private void startImportOperation(@ImportType int backupType, Uri uri, boolean removeImported) {
        // Start batch ops service
        BatchOpsManager.Result input = new BatchOpsManager.Result(Collections.emptyList());
        BatchBackupImportOptions options = new BatchBackupImportOptions(backupType, uri, removeImported);
        BatchQueueItem item = BatchQueueItem.getBatchOpQueue(BatchOpsManager.OP_IMPORT_BACKUPS,
                input.getFailedPackages(), input.getAssociatedUsers(), options);
        Intent intent = BatchOpsService.getServiceIntent(mActivity, item);
        BatchOpsService.start(mActivity, intent);
    }

    private void displayVolumeSelectionDialog(@NonNull ArrayMap<String, Uri> storageLocations) {
        // TODO: 13/8/22 Move to a separate BottomSheet dialog fragment
        AtomicReference<AlertDialog> alertDialog = new AtomicReference<>(null);
        DialogTitleBuilder titleBuilder = new DialogTitleBuilder(mActivity)
                .setTitle(R.string.backup_volume)
                .setSubtitle(R.string.backup_volume_dialog_description)
                .setStartIcon(R.drawable.ic_zip_disk)
                .setEndIcon(R.drawable.ic_add, v -> new MaterialAlertDialogBuilder(mActivity)
                        .setTitle(R.string.notice)
                        .setMessage(R.string.notice_saf)
                        .setPositiveButton(R.string.go, (dialog1, which1) -> {
                            if (alertDialog.get() != null) {
                                alertDialog.get().dismiss();
                            }
                            mSafSelectBackupVolume.launch(getSafIntent("AppManager"));
                        })
                        .setNeutralButton(R.string.cancel, null)
                        .show())
                .setEndIconContentDescription(R.string.backup_volume_add_folder);

        if (storageLocations.isEmpty()) {
            alertDialog.set(new MaterialAlertDialogBuilder(mActivity)
                    .setCustomTitle(titleBuilder.build())
                    .setMessage(R.string.no_volumes_found)
                    .setNegativeButton(R.string.ok, null)
                    .show());
            return;
        }
        Uri[] backupVolumes = new Uri[storageLocations.size()];
        CharSequence[] backupVolumesStr = new CharSequence[storageLocations.size()];
        for (int i = 0; i < storageLocations.size(); ++i) {
            backupVolumes[i] = storageLocations.valueAt(i);
            backupVolumesStr[i] = new SpannableStringBuilder(storageLocations.keyAt(i)).append("\n")
                    .append(getSecondaryText(mActivity, getSmallerText(backupVolumes[i].getPath())));
        }
        alertDialog.set(new SearchableSingleChoiceDialogBuilder<>(mActivity, backupVolumes, backupVolumesStr)
                .setTitle(titleBuilder.build())
                .setSelection(mBackupVolume)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (dialog, which, selectedBackupVolume) -> {
                    if (selectedBackupVolume == null) {
                        return;
                    }
                    mBackupVolume = selectedBackupVolume;
                    Uri lastBackupVolume = BackupDestinationGrants.useDestination(mActivity, mBackupVolume);
                    if (!lastBackupVolume.equals(mBackupVolume)) {
                        Context appContext = mActivity.getApplicationContext();
                        ThreadUtils.postOnBackgroundThread(() ->
                                BackupDestinationGrants.releaseIfUnused(appContext, lastBackupVolume));
                        mModel.reloadApps();
                    }
                })
                .show());
    }

    private Intent getSafIntent(String path) {
        return new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .putExtra("android.provider.extra.SHOW_ADVANCED", true)
                .putExtra("android.provider.extra.INITIAL_URI", Paths.getPrimaryPath(path).getUri());
    }

    private void showScheduledBackupDiagnosticsDialog() {
        Context context = getContext();
        if (context == null) return;
        String diagnostics = Prefs.BackupRestore.getScheduledBackupLastDiagnostics();
        String lastResult = Prefs.BackupRestore.getScheduledBackupLastResult();
        long lastRun = Prefs.BackupRestore.getScheduledBackupLastRun();
        int freshnessDays = Prefs.BackupRestore.getScheduledBackupMinimumAgeDays();
        StringBuilder body = new StringBuilder();
        if (lastRun > 0) {
            body.append(getString(R.string.pref_backup_schedule_last_run,
                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                            .format(new java.util.Date(lastRun)),
                    lastResult == null || lastResult.isEmpty()
                            ? getString(R.string.state_unknown)
                            : lastResult));
            String originLine = getScheduledBackupOriginLine();
            if (originLine != null) {
                body.append('\n').append(originLine);
            }
            body.append("\n\n");
        }
        body.append(getString(R.string.pref_backup_schedule_diagnostics_freshness_explainer,
                freshnessDays <= 0
                        ? getString(R.string.pref_backup_schedule_minimum_age_always)
                        : getResources().getQuantityString(
                                R.plurals.pref_backup_schedule_minimum_age_days,
                                freshnessDays, freshnessDays)));
        body.append("\n\n");
        body.append(diagnostics == null || diagnostics.isEmpty()
                ? getString(R.string.auto_backup_diagnostics_unknown)
                : diagnostics);
        appendScheduledBackupSkippedDetails(body);
        new ScrollableDialogBuilder(requireActivity())
                .setTitle(R.string.pref_backup_schedule_diagnostics_title)
                .setMessage(body.toString())
                .enableAnchors()
                .setNegativeButton(R.string.close, null)
                .show();
    }

    private void appendScheduledBackupSkippedDetails(@NonNull StringBuilder body) {
        List<AutoBackupScheduler.SkippedPackage> skippedDetails = AutoBackupScheduler.getLastSkippedDetails();
        body.append("\n\n").append(getString(R.string.pref_backup_schedule_skipped_title));
        body.append('\n');
        if (skippedDetails.isEmpty()) {
            body.append(getString(R.string.pref_backup_schedule_skipped_none));
            return;
        }
        for (int i = 0; i < skippedDetails.size(); ++i) {
            AutoBackupScheduler.SkippedPackage skipped = skippedDetails.get(i);
            if (i > 0) {
                body.append('\n');
            }
            body.append(getString(R.string.pref_backup_schedule_skipped_item,
                    skipped.packageName,
                    skipped.userId,
                    getScheduledBackupSkipReasonLabel(skipped.reason),
                    skipped.lastBackupMillis > 0
                            ? DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                    .format(new java.util.Date(skipped.lastBackupMillis))
                            : getString(R.string.state_unknown)));
        }
    }

    @NonNull
    private String getScheduledBackupSkipReasonLabel(@NonNull AutoBackupScheduler.SkipReason reason) {
        switch (reason) {
            case BACKED_UP_RECENTLY:
            default:
                return getString(R.string.pref_backup_schedule_skip_reason_backed_up_recently);
        }
    }
}
