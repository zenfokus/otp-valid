package com.beemdevelopment.aegis.ui.fragments.preferences;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.beemdevelopment.aegis.BackupsVersioningStrategy;
import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.helpers.SafHelper;
import com.beemdevelopment.aegis.ui.dialogs.Dialogs;
import com.beemdevelopment.aegis.ui.dialogs.WebDavDialog;
import com.beemdevelopment.aegis.ui.tasks.PasswordSlotDecryptTask;
import com.beemdevelopment.aegis.ui.tasks.SyncJoinTask;
import com.beemdevelopment.aegis.vault.VaultBackupManager;
import com.beemdevelopment.aegis.vault.VaultFileCredentials;
import com.beemdevelopment.aegis.vault.VaultRepositoryException;
import com.beemdevelopment.aegis.vault.slots.PasswordSlot;
import com.beemdevelopment.aegis.vault.sync.SyncJoin;
import com.beemdevelopment.aegis.vault.sync.SyncPolicy;
import com.beemdevelopment.aegis.vault.sync.SyncTarget;
import com.beemdevelopment.aegis.vault.sync.WebDavCredentialStore;
import com.beemdevelopment.aegis.vault.sync.WebDavSyncTarget;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONObject;

import java.util.Arrays;
import java.util.List;

public class BackupsPreferencesFragment extends PreferencesFragment {
    private SwitchPreferenceCompat _androidBackupsPreference;
    private SwitchPreferenceCompat _backupsPreference;
    private SwitchPreferenceCompat _backupReminderPreference;
    private Preference _versioningStrategyPreference;
    private Preference _backupsLocationPreference;
    private Preference _backupsTriggerPreference;
    private Preference _backupsVersionsPreference;
    private Preference _backupsPasswordWarningPreference;

    private Preference _builtinBackupStatusPreference;
    private Preference _androidBackupStatusPreference;

    private SwitchPreferenceCompat _syncPreference;
    private Preference _syncLocationPreference;
    private Preference _syncCredentialsPreference;
    private Preference _syncJoinPreference;
    private Preference _syncTriggerPreference;
    private Preference _syncStatusPreference;
    private final SyncPolicy _syncPolicy = new SyncPolicy();

    private final ActivityResultLauncher<Intent> backupsResultLauncher =
            registerForActivityResult(new StartActivityForResult(), activityResult -> {
                Intent data = activityResult.getData();
                int resultCode = activityResult.getResultCode();
                if (data != null) {
                    onSelectBackupsLocationResult(resultCode, data);
                }
            });

    private final ActivityResultLauncher<Intent> syncResultLauncher =
            registerForActivityResult(new StartActivityForResult(), activityResult -> {
                Intent data = activityResult.getData();
                int resultCode = activityResult.getResultCode();
                if (data != null) {
                    onSelectSyncLocationResult(resultCode, data);
                }
            });

    private final ActivityResultLauncher<Intent> syncJoinResultLauncher =
            registerForActivityResult(new StartActivityForResult(), activityResult -> {
                Intent data = activityResult.getData();
                int resultCode = activityResult.getResultCode();
                if (data != null) {
                    onSelectSyncJoinResult(resultCode, data);
                }
            });

    @Override public void onSaveInstanceState(android.os.Bundle state) {
        super.onSaveInstanceState(state); state.putString("recoveryExportName", recoveryExportName);
    }

    private String recoveryExportName;
    private final ActivityResultLauncher<Intent> recoveryExportLauncher =
            registerForActivityResult(new StartActivityForResult(), result -> {
                if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null
                        || recoveryExportName == null) { return; }
                java.io.File source = new java.io.File(_prefs.getSyncDirectory(), recoveryExportName);
                try (java.io.InputStream in = new java.io.FileInputStream(source);
                     java.io.OutputStream out = requireContext().getContentResolver()
                             .openOutputStream(result.getData().getData(), "wt")) {
                    if (out == null) { throw new java.io.IOException("No export stream"); }
                    byte[] buffer = new byte[8192]; int count;
                    while ((count = in.read(buffer)) != -1) { out.write(buffer, 0, count); }
                } catch (Exception e) {
                    Dialogs.showErrorDialog(requireContext(), R.string.sync_join_error, e);
                }
            });

    private void exportRecovery() {
        java.io.File[] files = _prefs.getSyncDirectory().listFiles((dir, name) ->
                name.startsWith("pre-join-") && name.endsWith(".json"));
        if (files == null || files.length == 0) {
            Toast.makeText(requireContext(), R.string.sync_recovery_none, Toast.LENGTH_LONG).show(); return;
        }
        Arrays.sort(files, java.util.Comparator.comparing(java.io.File::getName));
        String[] names = Arrays.stream(files).map(java.io.File::getName).toArray(String[]::new);
        Dialogs.showSecureDialog(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.sync_recovery_export).setItems(names, (dialog, which) -> {
                    recoveryExportName = names[which];
                    recoveryExportLauncher.launch(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
                            .putExtra(Intent.EXTRA_TITLE, recoveryExportName));
                }).create());
    }

    @Override
    public void onResume() {
        super.onResume();
        updateBackupPreference();
        updateSyncPreference();
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.preferences_backups);
        if (savedInstanceState != null) { recoveryExportName = savedInstanceState.getString("recoveryExportName"); }
        requirePreference("pref_sync_recovery_export").setOnPreferenceClickListener(p -> { exportRecovery(); return true; });

        _backupsPasswordWarningPreference = requirePreference("pref_backups_warning_password");
        _builtinBackupStatusPreference = requirePreference("pref_status_backup_builtin");
        _builtinBackupStatusPreference.setOnPreferenceClickListener(preference -> {
            Preferences.BackupResult backupRes = _prefs.getBuiltInBackupResult();
            if (backupRes != null && !backupRes.isSuccessful()) {
                Dialogs.showBackupErrorDialog(requireContext(), backupRes, null);
            }
            return true;
        });
        _androidBackupStatusPreference = requirePreference("pref_status_backup_android");
        _androidBackupStatusPreference.setOnPreferenceClickListener(preference -> {
            Preferences.BackupResult backupRes = _prefs.getAndroidBackupResult();
            if (backupRes != null && !backupRes.isSuccessful()) {
                Dialogs.showBackupErrorDialog(requireContext(), backupRes, null);
            }
            return true;
        });

        _backupsPreference = requirePreference("pref_backups");
        _backupsPreference.setOnPreferenceChangeListener((preference, newValue) -> {
            if ((boolean) newValue) {
                Dialogs.showBackupsVersioningStrategy(requireContext(), BackupsVersioningStrategy.MULTIPLE_BACKUPS, strategy -> {
                    if (strategy == BackupsVersioningStrategy.MULTIPLE_BACKUPS) {
                        selectBackupsLocation();
                    } else if (strategy == BackupsVersioningStrategy.SINGLE_BACKUP) {
                        createBackupFile();
                    }
                });
            } else {
                _prefs.setIsBackupsEnabled(false);
                updateBackupPreference();
            }

            return false;
        });

        _backupReminderPreference = requirePreference("pref_backup_reminder");
        _backupReminderPreference.setOnPreferenceChangeListener((preference, newValue) -> {
            if (!(boolean)newValue) {
                Dialogs.showCheckboxDialog(getContext(), R.string.pref_backups_reminder_dialog_title,
                        R.string.pref_backups_reminder_dialog_summary,
                        R.string.understand_risk_accept,
                        this::saveAndDisableBackupReminder
                );
            } else {
                _prefs.setIsBackupReminderEnabled(true);
                return true;
            }

            return false;
        });

        _versioningStrategyPreference = requirePreference("pref_versioning_strategy");
        updateBackupsVersioningStrategySummary();
        _versioningStrategyPreference.setOnPreferenceClickListener(preference -> {
            BackupsVersioningStrategy currentStrategy = _prefs.getBackupVersioningStrategy();
            Dialogs.showBackupsVersioningStrategy(requireContext(), currentStrategy, strategy -> {
                if (strategy == currentStrategy) {
                    return;
                }
                if (strategy == BackupsVersioningStrategy.MULTIPLE_BACKUPS) {
                    selectBackupsLocation();
                } else if (strategy == BackupsVersioningStrategy.SINGLE_BACKUP) {
                    createBackupFile();
                }
            });
            return true;
        });


        _androidBackupsPreference = requirePreference("pref_android_backups");
        _androidBackupsPreference.setOnPreferenceChangeListener((preference, newValue) -> {
            _prefs.setIsAndroidBackupsEnabled((boolean) newValue);
            updateBackupPreference();
            if ((boolean) newValue) {
                _vaultManager.scheduleAndroidBackup();
            }
            return false;
        });

        _backupsLocationPreference = requirePreference("pref_backups_location");
        updateBackupsLocationSummary();
        _backupsLocationPreference.setOnPreferenceClickListener(preference -> {
            BackupsVersioningStrategy currentStrategy = _prefs.getBackupVersioningStrategy();
            if (currentStrategy == BackupsVersioningStrategy.MULTIPLE_BACKUPS) {
                selectBackupsLocation();
            } else if (currentStrategy == BackupsVersioningStrategy.SINGLE_BACKUP) {
                createBackupFile();
            }
            return false;
        });

        _backupsTriggerPreference = requirePreference("pref_backups_trigger");
        _backupsTriggerPreference.setOnPreferenceClickListener(preference -> {
            if (_prefs.isBackupsEnabled()) {
                scheduleBackup();
                _builtinBackupStatusPreference.setVisible(false);
            }
            return true;
        });

        _backupsVersionsPreference = requirePreference("pref_backups_versions");
        updateBackupsVersionsSummary();
        _backupsVersionsPreference.setOnPreferenceClickListener(preference -> {
            Dialogs.showBackupVersionsPickerDialog(requireContext(), _prefs.getBackupsVersionCount(), number -> {
                _prefs.setBackupsVersionCount(number);
                updateBackupsVersionsSummary();
            });
            return false;
        });

        _syncStatusPreference = requirePreference("pref_status_sync");
        _syncStatusPreference.setOnPreferenceClickListener(preference -> {
            Preferences.BackupResult syncRes = _prefs.getSyncLastResult();
            if (syncRes != null && !syncRes.isSuccessful()) {
                Dialogs.showSyncErrorDialog(requireContext(), syncRes, null);
            }
            return true;
        });

        _syncPreference = requirePreference("pref_sync");
        _syncPreference.setOnPreferenceChangeListener((preference, newValue) -> {
            if ((boolean) newValue) {
                startEnableSyncFlow();
            } else {
                _prefs.clearSyncState();
                Toast.makeText(requireContext(), R.string.sync_old_file_remains, Toast.LENGTH_LONG).show();
                updateSyncPreference();
            }
            return false;
        });

        _syncLocationPreference = requirePreference("pref_sync_location");
        _syncLocationPreference.setOnPreferenceClickListener(preference -> {
            chooseSyncTarget();
            return true;
        });

        _syncCredentialsPreference = requirePreference("pref_sync_credentials");
        _syncCredentialsPreference.setOnPreferenceClickListener(preference -> {
            changeWebDavCredentials();
            return true;
        });

        _syncJoinPreference = requirePreference("pref_sync_join");
        _syncJoinPreference.setOnPreferenceClickListener(preference -> {
            chooseSyncJoinTarget();
            return true;
        });

        _syncTriggerPreference = requirePreference("pref_sync_trigger");
        _syncTriggerPreference.setOnPreferenceClickListener(preference -> {
            if (_prefs.isSyncEnabled()) {
                scheduleSyncPush();
                _syncStatusPreference.setVisible(false);
            }
            return true;
        });
    }

    private void saveAndDisableBackupReminder(boolean understand) {
        if (understand) {
            _prefs.setIsBackupReminderEnabled(false);
            updateBackupPreference();
        }
    }

    private void onSelectBackupsLocationResult(int resultCode, Intent data) {
        Uri uri = data == null ? null : data.getData();
        if (resultCode != Activity.RESULT_OK || uri == null) {
            return;
        }

        int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        requireContext().getContentResolver().takePersistableUriPermission(data.getData(), flags);

        _prefs.setBackupsLocation(uri);
        _prefs.setIsBackupsEnabled(true);
        updateBackupPreference();
        scheduleBackup();
        updateBackupsVersioningStrategySummary();
        updateBackupsLocationSummary();
    }

    private void updateBackupPreference() {
        boolean encrypted = _vaultManager.getVault().isEncryptionEnabled();
        boolean androidBackupEnabled = _prefs.isAndroidBackupsEnabled() && encrypted;
        boolean backupEnabled = _prefs.isBackupsEnabled() && encrypted;
        boolean backupReminderEnabled = _prefs.isBackupReminderEnabled();
        _backupsPasswordWarningPreference.setVisible(_vaultManager.getVault().isBackupPasswordSet());
        _androidBackupsPreference.setChecked(androidBackupEnabled);
        _androidBackupsPreference.setEnabled(encrypted);
        _backupsPreference.setChecked(backupEnabled);
        _backupsPreference.setEnabled(encrypted);
        _backupReminderPreference.setChecked(backupReminderEnabled);
        _versioningStrategyPreference.setVisible(backupEnabled);
        _backupsLocationPreference.setVisible(backupEnabled);
        _backupsTriggerPreference.setVisible(backupEnabled);
        _backupsVersionsPreference.setVisible(backupEnabled && _prefs.getBackupVersioningStrategy() != BackupsVersioningStrategy.SINGLE_BACKUP);
        if (backupEnabled) {
            updateBackupStatus(_builtinBackupStatusPreference, _prefs.getBuiltInBackupResult());
        }
        if (androidBackupEnabled) {
            updateBackupStatus(_androidBackupStatusPreference, _prefs.getAndroidBackupResult());
        }
        _builtinBackupStatusPreference.setVisible(backupEnabled);
        _androidBackupStatusPreference.setVisible(androidBackupEnabled);
    }

    private void updateBackupStatus(Preference pref, Preferences.BackupResult res) {
        updateStatusPreference(pref, res, R.string.backup_status_none, R.string.backup_status_success, R.string.backup_status_failed);
    }

    private void updateStatusPreference(
            Preference pref,
            @Nullable Preferences.BackupResult res,
            @StringRes int noneRes,
            @StringRes int successRes,
            @StringRes int failedRes
    ) {
        boolean failed = res != null && !res.isSuccessful();
        pref.setSummary(getStatusMessage(res, noneRes, successRes, failedRes));
        pref.setSelectable(failed);

        // TODO: Find out why setting the tint of the icon doesn't work
        if (failed) {
            pref.setIcon(R.drawable.ic_outline_error_24);
        } else if (res != null) {
            pref.setIcon(R.drawable.ic_outline_check_24);
        } else {
            pref.setIcon(null);
        }
    }

    private CharSequence getStatusMessage(
            @Nullable Preferences.BackupResult res,
            @StringRes int noneRes,
            @StringRes int successRes,
            @StringRes int failedRes
    ) {
        String message;
        int colorAttr = androidx.appcompat.R.attr.colorError;
        if (res == null) {
            message = getString(noneRes);
        } else if (res.isSuccessful()) {
            colorAttr = R.attr.colorSuccess;
            message = getString(successRes, res.getElapsedSince(requireContext()));
        } else {
            message = getString(failedRes, res.getElapsedSince(requireContext()));
        }

        int color = MaterialColors.getColor(requireContext(), colorAttr, getClass().getCanonicalName());
        Spannable spannable = new SpannableString(message);
        spannable.setSpan(new ForegroundColorSpan(color), 0, message.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        spannable.setSpan(new StyleSpan(Typeface.BOLD), 0, message.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        return spannable;
    }

    private void startEnableSyncFlow() {
        boolean encrypted = _vaultManager.getVault().isEncryptionEnabled();
        VaultFileCredentials creds = _vaultManager.getVault().getCredentials();
        SyncPolicy.Status vaultStatus = _syncPolicy.checkVault(encrypted, creds);
        if (!vaultStatus.isAllowed()) {
            showSyncPolicyError(vaultStatus);
            return;
        }

        Dialogs.showPasswordInputDialog(requireContext(), R.string.set_password_confirm, R.string.sync_password_confirm_message, password -> {
            SyncPolicy.Status primaryStatus = _syncPolicy.checkPassword(password, false);
            List<PasswordSlot> slots = creds.getSlots().findRegularPasswordSlots();
            PasswordSlotDecryptTask.Params params = new PasswordSlotDecryptTask.Params(slots, password);
            PasswordSlotDecryptTask task = new PasswordSlotDecryptTask(requireContext(), result -> {
                if (result == null) {
                    Arrays.fill(password, '\0');
                    showSimpleErrorDialog(R.string.unlock_vault_error, R.string.invalid_password);
                    return;
                }

                SyncPolicy.Status passwordStatus = primaryStatus;
                if (!passwordStatus.isAllowed()) {
                    Arrays.fill(password, '\0');
                    showSyncPolicyError(passwordStatus);
                    return;
                }
                List<PasswordSlot> backupSlots = creds.getSlots().findBackupPasswordSlots();
                if (backupSlots.isEmpty()) {
                    chooseSyncTarget();
                } else {
                    Arrays.fill(password, '\0');
                    Dialogs.showPasswordInputDialog(requireContext(), R.string.set_password_confirm, R.string.sync_backup_password_confirm_message, backupPassword -> {
                        SyncPolicy.Status backupStatus = _syncPolicy.checkPassword(backupPassword, false);
                        PasswordSlotDecryptTask.Params backupParams = new PasswordSlotDecryptTask.Params(backupSlots, backupPassword);
                        PasswordSlotDecryptTask backupTask = new PasswordSlotDecryptTask(requireContext(), backupResult -> {
                            if (backupResult == null) {
                                Arrays.fill(password, '\0');
                                Arrays.fill(backupPassword, '\0');
                                showSimpleErrorDialog(R.string.unlock_vault_error, R.string.invalid_password);
                                return;
                            }
                            SyncPolicy.Status status;
                            try {
                                status = backupStatus;
                            } finally {
                                Arrays.fill(backupPassword, '\0');
                            }
                            if (status.isAllowed()) {
                                chooseSyncTarget();
                            } else {
                                showSyncPolicyError(SyncPolicy.Status.BACKUP_PASSWORD_TOO_WEAK);
                            }
                        }) {
                            @Override
                            protected Result doInBackground(Params... args) {
                                try {
                                    return super.doInBackground(args);
                                } catch (RuntimeException e) {
                                    return null;
                                } finally {
                                    Arrays.fill(backupPassword, '\0');
                                }
                            }
                        };
                        executeSyncPasswordTask(backupTask, backupParams, backupPassword);
                    }, dialog -> Arrays.fill(password, '\0'));
                }
            }) {
                @Override
                protected Result doInBackground(Params... args) {
                    try {
                        return super.doInBackground(args);
                    } catch (RuntimeException e) {
                        return null;
                    } finally {
                        Arrays.fill(password, '\0');
                    }
                }
            };
            executeSyncPasswordTask(task, params, password);
        }, null);
    }

    private void executeSyncPasswordTask(PasswordSlotDecryptTask task,
            PasswordSlotDecryptTask.Params params, char[] password) {
        try {
            task.execute(getLifecycle(), params);
        } catch (RuntimeException e) {
            Arrays.fill(password, '\0');
            Dialogs.showErrorDialog(requireContext(), R.string.sync_push_error, e);
        }
    }

    private void showSyncPolicyError(SyncPolicy.Status status) {
        @StringRes int messageRes;
        switch (status) {
            case VAULT_NOT_ENCRYPTED:
                messageRes = R.string.sync_policy_vault_not_encrypted;
                break;
            case NO_PASSWORD_SLOT:
                messageRes = R.string.sync_policy_no_password_slot;
                break;
            case TOO_MANY_PASSWORD_SLOTS:
                messageRes = R.string.sync_policy_too_many_password_slots;
                break;
            case SLOT_KDF_TOO_WEAK:
                messageRes = R.string.sync_policy_slot_kdf_too_weak;
                break;
            case PASSWORD_EMPTY:
                messageRes = R.string.sync_policy_password_empty;
                break;
            case PASSWORD_TOO_WEAK:
                messageRes = R.string.sync_policy_password_too_weak;
                break;
            case BACKUP_PASSWORD_REQUIRED:
                messageRes = R.string.sync_policy_backup_password_required;
                break;
            case BACKUP_PASSWORD_TOO_WEAK:
            default:
                messageRes = R.string.sync_policy_backup_password_too_weak;
                break;
        }
        showSimpleErrorDialog(R.string.sync_policy_error_title, messageRes);
    }

    private void showSimpleErrorDialog(@StringRes int titleRes, @StringRes int messageRes) {
        Dialogs.showSecureDialog(new MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_Aegis_AlertDialog_Error)
                .setTitle(titleRes)
                .setMessage(messageRes)
                .setIconAttribute(android.R.attr.alertDialogIcon)
                .setPositiveButton(android.R.string.ok, null)
                .create());
    }

    private void chooseSyncTarget() {
        WebDavDialog.showTargetChoiceDialog(requireContext(), R.string.sync_target_choose_title,
                this::createSyncFile, this::setupWebDavTarget);
    }

    private void setupWebDavTarget() {
        WebDavDialog.show(requireContext(), R.string.webdav_setup_title, null, null, (uri, user, password) -> {
            android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
            java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newSingleThreadExecutor();
            androidx.appcompat.app.AlertDialog progress = new MaterialAlertDialogBuilder(requireContext())
                    .setMessage(R.string.webdav_checking_remote)
                    .setCancelable(false)
                    .create();
            Dialogs.showSecureDialog(progress);
            executor.execute(() -> {
                boolean fileExists = false;
                Exception error = null;
                try {
                    SyncTarget.Remote observed = new WebDavSyncTarget(uri, user, password).read();
                    fileExists = observed.tag != null;
                } catch (Exception e) {
                    error = e;
                }
                final boolean exists = fileExists;
                final Exception err = error;
                mainHandler.post(() -> {
                    executor.shutdownNow();
                    if (progress.isShowing()) {
                        progress.dismiss();
                    }
                    if (!isAdded()) {
                        Arrays.fill(password, '\0');
                        return;
                    }
                    if (err != null) {
                        Arrays.fill(password, '\0');
                        showSimpleErrorDialog(R.string.sync_push_error, WebDavDialog.mapTestError(err));
                        return;
                    }
                    if (exists) {
                        WebDavCredentialStore.Credentials webDav = new WebDavCredentialStore.Credentials(user, password);
                        Dialogs.showPasswordInputDialog(requireContext(), R.string.sync_join_password_title,
                                R.string.sync_join_password_message,
                                cloudPassword -> prepareSyncJoin(uri, cloudPassword, webDav),
                                dialog -> webDav.close());
                    } else {
                        Uri oldUri = _prefs.getSyncUri();
                        if (oldUri != null && !oldUri.equals(uri)) {
                            Toast.makeText(requireContext(), R.string.sync_old_file_remains, Toast.LENGTH_LONG).show();
                        }
                        // Set URI before saving credentials because setSyncUri() deletes stored credentials on target change.
                        _prefs.setSyncUri(uri);
                        try {
                            new WebDavCredentialStore(_prefs).save(uri,
                                    _vaultManager.getVault().getCredentials().getKey(), user, password);
                        } catch (Exception e) {
                            _prefs.setSyncUri(oldUri);
                            Dialogs.showErrorDialog(requireContext(), R.string.sync_push_error, e);
                            return;
                        }
                        updateSyncPreference();
                        scheduleSyncPush();
                    }
                });
            });
        });
    }

    private void changeWebDavCredentials() {
        Uri syncUri = _prefs.getSyncUri();
        if (syncUri == null || !"https".equals(syncUri.getScheme()) || !_vaultManager.isVaultLoaded()) {
            return;
        }
        String initialUser = null;
        try (WebDavCredentialStore.Credentials existing = new WebDavCredentialStore(_prefs)
                .load(syncUri, _vaultManager.getVault().getCredentials().getKey())) {
            initialUser = existing.user;
        } catch (Exception ignored) {
        }
        WebDavDialog.show(requireContext(), R.string.pref_sync_credentials_title, syncUri, initialUser,
                (uri, user, password) -> {
                    try {
                        new WebDavCredentialStore(_prefs).save(uri,
                                _vaultManager.getVault().getCredentials().getKey(), user, password);
                    } catch (Exception e) {
                        Dialogs.showErrorDialog(requireContext(), R.string.sync_push_error, e);
                        return;
                    }
                    Toast.makeText(requireContext(), R.string.webdav_credentials_saved, Toast.LENGTH_SHORT).show();
                    _vaultManager.scheduleSync();
                    updateSyncPreference();
                });
    }

    private void chooseSyncJoinTarget() {
        if (!_vaultManager.getVault().isEncryptionEnabled()) {
            showSyncPolicyError(SyncPolicy.Status.VAULT_NOT_ENCRYPTED);
            return;
        }
        WebDavDialog.showTargetChoiceDialog(requireContext(), R.string.sync_join_target_choose_title,
                this::openSyncJoinFile, this::joinWebDavTarget);
    }

    private void joinWebDavTarget() {
        WebDavDialog.show(requireContext(), R.string.webdav_setup_title, null, null, (uri, user, password) -> {
            WebDavCredentialStore.Credentials webDav = new WebDavCredentialStore.Credentials(user, password);
            Dialogs.showPasswordInputDialog(requireContext(), R.string.sync_join_password_title,
                    R.string.sync_join_password_message,
                    cloudPassword -> prepareSyncJoin(uri, cloudPassword, webDav),
                    dialog -> webDav.close());
        });
    }

    private void createSyncFile() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "otp-valid-sync.json")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        _vaultManager.fireIntentLauncher(this, intent, syncResultLauncher);
    }

    private void onSelectSyncLocationResult(int resultCode, Intent data) {
        Uri uri = data == null ? null : data.getData();
        if (resultCode != Activity.RESULT_OK || uri == null) {
            return;
        }

        int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        try {
            requireContext().getContentResolver().takePersistableUriPermission(uri, flags);
        } catch (SecurityException e) {
            _prefs.clearSyncState();
            updateSyncPreference();
            Dialogs.showErrorDialog(requireContext(), R.string.sync_push_error, e);
            return;
        }

        if (_prefs.getSyncUri() != null && !_prefs.getSyncUri().equals(uri)) {
            Toast.makeText(requireContext(), R.string.sync_old_file_remains, Toast.LENGTH_LONG).show();
        }
        _prefs.setSyncUri(uri);
        updateSyncPreference();
        scheduleSyncPush();
    }

    private void releaseJoinPermission(android.content.ContentResolver resolver, Uri uri) {
        if (uri.equals(_prefs.getSyncUri())) { return; }
        try { resolver.releasePersistableUriPermission(uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION); }
        catch (SecurityException ignored) { }
    }

    private void openSyncJoinFile() {
        if (!_vaultManager.getVault().isEncryptionEnabled()) {
            showSyncPolicyError(SyncPolicy.Status.VAULT_NOT_ENCRYPTED);
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        _vaultManager.fireIntentLauncher(this, intent, syncJoinResultLauncher);
    }

    private void onSelectSyncJoinResult(int resultCode, Intent data) {
        Uri uri = data == null ? null : data.getData();
        if (resultCode != Activity.RESULT_OK || uri == null) {
            return;
        }

        int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        try {
            requireContext().getContentResolver().takePersistableUriPermission(uri, flags);
        } catch (SecurityException e) {
            Dialogs.showErrorDialog(requireContext(), R.string.sync_join_error, e);
            return;
        }

        Dialogs.showPasswordInputDialog(requireContext(), R.string.sync_join_password_title,
                R.string.sync_join_password_message, password -> prepareSyncJoin(uri, password, null),
                dialog -> releaseJoinPermission(requireContext().getContentResolver(), uri));
    }

    private void prepareSyncJoin(Uri uri, char[] password, @Nullable WebDavCredentialStore.Credentials webDav) {
        android.content.ContentResolver resolver = requireContext().getContentResolver();
        JSONObject localSnapshot;
        VaultFileCredentials localCredentials;
        try {
            localSnapshot = _vaultManager.getVault().snapshotForSync();
            localCredentials = _vaultManager.getVault().getCredentials().clone();
        } catch (Exception e) {
            releaseJoinPermission(resolver, uri);
            if (webDav != null) { webDav.close(); }
            Arrays.fill(password, '\0');
            Dialogs.showErrorDialog(requireContext(), R.string.sync_join_error, e);
            return;
        }

        SyncJoinTask task = new SyncJoinTask(requireContext(), getString(R.string.sync_join_progress), result -> {
            if (!isAdded()) {
                releaseJoinPermission(resolver, uri);
                if (webDav != null) { webDav.close(); }
                return;
            }
            if (result.error != null || result.prepared == null) {
                releaseJoinPermission(resolver, uri);
                if (webDav != null) { webDav.close(); }
                SyncJoinTask.showError(requireContext(), R.string.sync_join_error,
                        result.error != null ? result.error : new IllegalStateException("Join preparation failed"));
                return;
            }
            confirmSyncJoin(uri, result.prepared, webDav);
        });
        try {
            SyncJoinTask.Params params = webDav == null
                    ? new SyncJoinTask.Params(uri, password, localSnapshot, localCredentials)
                    : new SyncJoinTask.Params(uri, password, localSnapshot, localCredentials,
                            webDav.user, webDav.password.clone());
            task.execute(getLifecycle(), params);
        } catch (RuntimeException e) {
            releaseJoinPermission(resolver, uri);
            if (webDav != null) { webDav.close(); }
            Arrays.fill(password, '\0');
            Dialogs.showErrorDialog(requireContext(), R.string.sync_join_error, e);
        }
    }

    private void confirmSyncJoin(Uri uri, SyncJoin.Prepared prepared,
            @Nullable WebDavCredentialStore.Credentials webDav) {
        int entryCount;
        try {
            entryCount = prepared.getContents().getJSONArray("entries").length();
        } catch (Exception e) {
            releaseJoinPermission(requireContext().getContentResolver(), uri);
            if (webDav != null) { webDav.close(); }
            Dialogs.showErrorDialog(requireContext(), R.string.sync_join_error, e);
            return;
        }

        int messageRes = prepared.isSameVault()
                ? R.string.sync_join_confirm_same_message
                : R.string.sync_join_confirm_message;
        Dialogs.showSecureDialog(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.sync_join_confirm_title)
                .setMessage(getString(messageRes, entryCount, prepared.getDiscardedCount(), prepared.getConflictCount()))
                .setPositiveButton(R.string.sync_join_confirm_positive, (dialog, which) -> commitSyncJoin(uri, prepared, webDav))
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> {
                    releaseJoinPermission(requireContext().getContentResolver(), uri);
                    if (webDav != null) { webDav.close(); }
                })
                .setOnCancelListener(dialog -> {
                    releaseJoinPermission(requireContext().getContentResolver(), uri);
                    if (webDav != null) { webDav.close(); }
                })
                .create());
    }

    private void commitSyncJoin(Uri uri, SyncJoin.Prepared prepared,
            @Nullable WebDavCredentialStore.Credentials webDav) {
        try {
            if (webDav != null) {
                _vaultManager.joinCloud(prepared, uri, webDav);
            } else {
                _vaultManager.joinCloud(prepared, uri);
            }
        } catch (Exception e) {
            releaseJoinPermission(requireContext().getContentResolver(), uri);
            SyncJoinTask.showError(requireContext(), R.string.sync_join_error, e);
            return;
        }

        updateSyncPreference();
        if ("join_cleanup_failed".equals(_prefs.getSyncNotice())) {
            Dialogs.showSecureDialog(new MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_Aegis_AlertDialog_Warning)
                    .setTitle(R.string.sync_join_success_title)
                    .setMessage(R.string.sync_join_cleanup_failed)
                    .setIconAttribute(android.R.attr.alertDialogIcon)
                    .setPositiveButton(android.R.string.ok, null)
                    .create());
        } else if (!prepared.isSameVault()) {
            Dialogs.showSecureDialog(new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.sync_join_success_title)
                    .setMessage(R.string.sync_join_biometrics_hint)
                    .setPositiveButton(android.R.string.ok, null)
                    .create());
        } else {
            Toast.makeText(requireContext(), R.string.sync_push_scheduled, Toast.LENGTH_LONG).show();
        }
    }

    private void scheduleSyncPush() {
        try {
            _vaultManager.scheduleSyncPush();
            Toast.makeText(requireContext(), R.string.sync_push_scheduled, Toast.LENGTH_LONG).show();
        } catch (VaultRepositoryException e) {
            e.printStackTrace();
            _prefs.setSyncLastResult(new Preferences.BackupResult(e));
            updateSyncPreference();
            Dialogs.showErrorDialog(requireContext(), R.string.sync_push_error, e);
        }
    }

    private void updateSyncPreference() {
        boolean encrypted = _vaultManager.getVault().isEncryptionEnabled();
        boolean syncEnabled = _prefs.isSyncEnabled() && encrypted;
        Uri syncUri = _prefs.getSyncUri();
        boolean isWebDav = syncEnabled && syncUri != null && "https".equals(syncUri.getScheme());
        _syncPreference.setChecked(syncEnabled);
        _syncPreference.setEnabled(encrypted);
        _syncJoinPreference.setEnabled(encrypted);
        _syncLocationPreference.setVisible(syncEnabled);
        _syncCredentialsPreference.setVisible(isWebDav);
        _syncTriggerPreference.setVisible(syncEnabled);
        _syncStatusPreference.setVisible(syncEnabled);
        if (syncEnabled) {
            if (syncUri != null) {
                String displayName = isWebDav
                        ? WebDavDialog.formatHostAndFile(syncUri)
                        : SafHelper.getFileDisplayName(requireContext(), syncUri);
                String summary = String.format("%s: %s", getString(R.string.pref_sync_location_summary), displayName);
                _syncLocationPreference.setSummary(summary);
            }
            updateStatusPreference(_syncStatusPreference, _prefs.getSyncLastResult(),
                    R.string.sync_status_none, R.string.sync_status_success, R.string.sync_status_failed);
        }
    }

    private void createBackupFile() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, VaultBackupManager.FILENAME_SINGLE);
        _vaultManager.fireIntentLauncher(this, intent, backupsResultLauncher);
    }

    private void selectBackupsLocation() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);

        _vaultManager.fireIntentLauncher(this, intent, backupsResultLauncher);
    }

    private void scheduleBackup() {
        try {
            _vaultManager.scheduleBackup();
            Toast.makeText(requireContext(), R.string.backup_successful, Toast.LENGTH_LONG).show();
        } catch (VaultRepositoryException e) {
            e.printStackTrace();
            Dialogs.showErrorDialog(requireContext(), R.string.backup_error, e);
        }
    }

    private void updateBackupsVersioningStrategySummary() {
        BackupsVersioningStrategy currentStrategy = _prefs.getBackupVersioningStrategy();
        if (currentStrategy == BackupsVersioningStrategy.MULTIPLE_BACKUPS) {
            _versioningStrategyPreference.setSummary(R.string.pref_backups_versioning_strategy_keep_x_versions);
        } else if (currentStrategy == BackupsVersioningStrategy.SINGLE_BACKUP) {
            _versioningStrategyPreference.setSummary(R.string.pref_backups_versioning_strategy_single_backup);
        }
    }

    private void updateBackupsLocationSummary() {
        Uri backupsLocation = _prefs.getBackupsLocation();
        BackupsVersioningStrategy currentStrategy = _prefs.getBackupVersioningStrategy();
        String text;
        if (currentStrategy == BackupsVersioningStrategy.MULTIPLE_BACKUPS) {
            text = getString(R.string.pref_backups_location_summary);
        } else if (currentStrategy == BackupsVersioningStrategy.SINGLE_BACKUP) {
            text = getString(R.string.pref_backup_location_summary);
        } else {
            return;
        }
        String summary = String.format("%s: %s", text, Uri.decode(backupsLocation.toString()));
        _backupsLocationPreference.setSummary(summary);
    }

    private void updateBackupsVersionsSummary() {
        int count = _prefs.getBackupsVersionCount();
        if (count == Preferences.BACKUPS_VERSIONS_INFINITE) {
            _backupsVersionsPreference.setSummary(R.string.pref_backups_versions_infinite_summary);
        } else {
            String summary = getResources().getQuantityString(R.plurals.pref_backups_versions_summary, count, count);
            _backupsVersionsPreference.setSummary(summary);
        }
    }
}
