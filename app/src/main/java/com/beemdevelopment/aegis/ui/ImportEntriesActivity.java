package com.beemdevelopment.aegis.ui;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.CheckBox;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.helpers.BitmapHelper;
import com.beemdevelopment.aegis.helpers.ViewHelper;
import com.beemdevelopment.aegis.ui.dialogs.AssignIconsPrompt;
import com.beemdevelopment.aegis.icons.IconType;
import com.beemdevelopment.aegis.importers.DatabaseImporter;
import com.beemdevelopment.aegis.importers.DatabaseImporterEntryException;
import com.beemdevelopment.aegis.importers.DatabaseImporterException;
import com.beemdevelopment.aegis.ui.dialogs.Dialogs;
import com.beemdevelopment.aegis.ui.fragments.preferences.BackupsPreferencesFragment;
import com.beemdevelopment.aegis.ui.models.ImportEntry;
import com.beemdevelopment.aegis.ui.models.ImportSelection;
import com.beemdevelopment.aegis.ui.tasks.IconOptimizationTask;
import com.beemdevelopment.aegis.ui.tasks.RootShellTask;
import com.beemdevelopment.aegis.ui.views.ImportEntriesAdapter;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.beemdevelopment.aegis.vault.VaultEntryIcon;
import com.beemdevelopment.aegis.vault.VaultImport;
import com.beemdevelopment.aegis.vault.VaultRepository;
import com.beemdevelopment.aegis.vault.VaultRepositoryException;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

public class ImportEntriesActivity extends AegisActivity implements ImportEntriesAdapter.Listener {
    private RecyclerView _entriesView;
    private ImportEntriesAdapter _adapter;
    private MaterialButton _importButton;

    private ImportSelection _selection;
    private boolean _replaceContents;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (abortIfOrphan(savedInstanceState)) {
            return;
        }
        setContentView(R.layout.activity_import_entries);
        setSupportActionBar(findViewById(R.id.toolbar));
        ViewHelper.setupAppBarInsets(findViewById(R.id.app_bar_layout));

        ActionBar bar = getSupportActionBar();
        // The label from the manifest is not always resolved in the language chosen in the app
        bar.setTitle(R.string.title_activity_import_entries);
        bar.setHomeAsUpIndicator(R.drawable.ic_outline_close_24);
        bar.setDisplayHomeAsUpEnabled(true);

        _adapter = new ImportEntriesAdapter(this);
        _entriesView = findViewById(R.id.list_entries);
        _entriesView.setLayoutManager(new LinearLayoutManager(this));
        _entriesView.setAdapter(_adapter);

        View importBar = findViewById(R.id.import_bar);
        int importBarPaddingBottom = importBar.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(importBar, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), importBarPaddingBottom + bars.bottom);
            return insets;
        });

        _importButton = findViewById(R.id.button_import);
        _importButton.setOnClickListener(v -> {
            if (_replaceContents && !_vaultManager.getVault().getEntries().isEmpty()) {
                showReplaceDialog();
            } else {
                saveAndFinish();
            }
        });

        DatabaseImporter.Definition importerDef = (DatabaseImporter.Definition) getIntent().getSerializableExtra("importerDef");
        startImport(importerDef, (File) getIntent().getSerializableExtra("file"));
    }

    private void startImport(DatabaseImporter.Definition importerDef, @Nullable File file) {
        DatabaseImporter importer = DatabaseImporter.create(this, importerDef.getType());
        if (file == null) {
            if (importer.isInstalledAppVersionSupported()) {
                startImportApp(importer);
            } else {
                Dialogs.showSecureDialog(new MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_Aegis_AlertDialog_Warning)
                        .setTitle(R.string.warning)
                        .setMessage(getString(R.string.app_version_error, importerDef.getName()))
                        .setCancelable(false)
                        .setIconAttribute(android.R.attr.alertDialogIcon)
                        .setPositiveButton(R.string.yes, (dialog1, which) -> {
                            startImportApp(importer);
                        })
                        .setNegativeButton(R.string.no, (dialog1, which) -> {
                            finish();
                        })
                        .create());
            }
        } else {
            startImportFile(importer, file);
        }
    }

    private void startImportFile(@NonNull DatabaseImporter importer, @NonNull File file) {
        try (InputStream stream = new FileInputStream(file)) {
            DatabaseImporter.State state = importer.read(stream);
            processImporterState(state);
        } catch (FileNotFoundException e) {
            Toast.makeText(this, R.string.file_not_found, Toast.LENGTH_SHORT).show();
        } catch (DatabaseImporterException | IOException e) {
            e.printStackTrace();
            Dialogs.showErrorDialog(this, R.string.reading_file_error, e, (dialog, which) -> finish());
        }
    }

    private void startImportApp(@NonNull DatabaseImporter importer) {
        RootShellTask task = new RootShellTask(this, shell -> {
            if (isFinishing()) {
                return;
            }

            if (shell == null || !shell.isRoot()) {
                Toast.makeText(this, R.string.root_error, Toast.LENGTH_SHORT).show();
                finish();
                return;
            }

            try {
                DatabaseImporter.State state = importer.readFromApp(shell);
                processImporterState(state);
            } catch (PackageManager.NameNotFoundException e) {
                e.printStackTrace();
                Toast.makeText(this, R.string.app_lookup_error, Toast.LENGTH_SHORT).show();
                finish();
            } catch (DatabaseImporterException e) {
                e.printStackTrace();
                Dialogs.showErrorDialog(this, R.string.reading_file_error, e, (dialog, which) -> finish());
            } finally {
                try {
                    shell.close();
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }
        });
        task.execute(this);
    }

    private void processImporterState(DatabaseImporter.State state) {
        try {
            if (state.isEncrypted()) {
                state.decrypt(this, new DatabaseImporter.DecryptListener() {
                    @Override
                    public void onStateDecrypted(DatabaseImporter.State state) {
                        processDecryptedImporterState(state);
                    }

                    @Override
                    public void onError(Exception e) {
                        e.printStackTrace();
                        Dialogs.showErrorDialog(ImportEntriesActivity.this, R.string.decryption_error, e, (dialog, which) -> finish());
                    }

                    @Override
                    public void onCanceled() {
                        finish();
                    }
                });
            } else {
                processDecryptedImporterState(state);
            }
        } catch (DatabaseImporterException e) {
            e.printStackTrace();
            Dialogs.showErrorDialog(this, R.string.parsing_file_error, e, (dialog, which) -> finish());
        }
    }

    private void processDecryptedImporterState(DatabaseImporter.State state) {
        DatabaseImporter.Result result;
        try {
            result = state.convert();
        } catch (DatabaseImporterException e) {
            e.printStackTrace();
            Dialogs.showErrorDialog(this, R.string.parsing_file_error, e, (dialog, which) -> finish());
            return;
        }

        Map<UUID, VaultEntryIcon> icons = result.getEntries().getValues().stream()
                .filter(e -> e.getIcon() != null
                        && !e.getIcon().getType().equals(IconType.SVG)
                        && !BitmapHelper.isVaultEntryIconOptimized(e.getIcon()))
                .collect(Collectors.toMap(VaultEntry::getUUID, VaultEntry::getIcon));
        if (!icons.isEmpty()) {
            IconOptimizationTask task = new IconOptimizationTask(this, newIcons -> {
                for (Map.Entry<UUID, VaultEntryIcon> mapEntry : newIcons.entrySet()) {
                    VaultEntry entry = result.getEntries().getByUUID(mapEntry.getKey());
                    entry.setIcon(mapEntry.getValue());
                }

                processImporterResult(result);
            });
            task.execute(getLifecycle(), icons);
        } else {
            processImporterResult(result);
        }
    }

    private void processImporterResult(DatabaseImporter.Result result) {
        List<ImportEntry> importEntries = new ArrayList<>();
        for (VaultEntry entry : result.getEntries().getValues()) {
            ImportEntry importEntry = new ImportEntry(entry);
            // Entries that are already in the vault are left out by default
            if (isAlreadyInVault(entry)) {
                importEntry.setIsDuplicate(true);
                importEntry.setIsChecked(false);
            }
            importEntries.add(importEntry);
        }

        _selection = new ImportSelection(importEntries, result.getGroups().getValues());
        _adapter.setSelection(_selection);
        updateImportButton();

        List<DatabaseImporterEntryException> errors = result.getErrors();
        if (errors.size() > 0) {
            String message = getResources().getQuantityString(R.plurals.import_error_dialog, errors.size(), errors.size());
            Dialogs.showMultiExceptionDialog(this, R.string.import_error_title, message, errors, null);
        }
    }

    private boolean isAlreadyInVault(VaultEntry importEntry) {
        return _vaultManager.getVault().getEntries().stream().anyMatch(item ->
                item.getIssuer().equals(importEntry.getIssuer()) &&
                Arrays.equals(item.getInfo().getSecret(), importEntry.getInfo().getSecret()));
    }

    @Override
    public void onSelectionChanged() {
        _adapter.refreshSelectionState();
        updateImportButton();
    }

    @Override
    public void onReplaceContentsChanged(boolean replace) {
        _replaceContents = replace;
        _adapter.setReplaceContents(replace);
        // When everything is replaced, the accounts that already exist would otherwise be lost
        _selection.setDuplicatesChecked(replace);
        _adapter.notifyItemRangeChanged(0, _adapter.getItemCount(), Boolean.TRUE);
        updateImportButton();
    }

    private void updateImportButton() {
        int count = _selection == null ? 0 : _selection.getCheckedCount();
        _importButton.setText(getResources().getQuantityString(R.plurals.import_button, count, count));
        _importButton.setEnabled(count > 0);
    }

    private boolean canBackupBeforeReplace() {
        return _vaultManager.getVault().isEncryptionEnabled() && _prefs.isBackupsEnabled();
    }

    private void showReplaceDialog() {
        int existing = _vaultManager.getVault().getEntries().size();
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_Aegis_AlertDialog_Warning)
                .setTitle(R.string.import_replace_title)
                .setMessage(getResources().getQuantityString(R.plurals.import_replace_message, existing, existing))
                .setIconAttribute(android.R.attr.alertDialogIcon)
                .setNegativeButton(android.R.string.cancel, null);

        if (canBackupBeforeReplace()) {
            View view = getLayoutInflater().inflate(R.layout.dialog_checkbox, null);
            // the message above already has enough space below it
            view.setPadding(view.getPaddingLeft(), 0, view.getPaddingRight(), view.getPaddingBottom());
            CheckBox backupBox = view.findViewById(R.id.checkbox);
            backupBox.setText(R.string.import_replace_backup);
            backupBox.setChecked(true);
            builder.setView(view);
            builder.setPositiveButton(R.string.import_replace_confirm, (dialog, which) -> {
                if (backupBox.isChecked() && !backupBeforeReplace()) {
                    return;
                }
                saveAndFinish();
            });
        } else {
            builder.setPositiveButton(R.string.import_replace_confirm, (dialog, which) -> saveAndFinish());
            builder.setNeutralButton(R.string.import_replace_backup, (dialog, which) -> {
                Intent intent = new Intent(this, PreferencesActivity.class);
                intent.putExtra("fragment", BackupsPreferencesFragment.class);
                intent.putExtra("pref", "pref_backups");
                startActivity(intent);
            });
        }

        Dialogs.showSecureDialog(builder.create());
    }

    /**
     * Writes a backup of the vault as it is now, before its contents are replaced.
     */
    private boolean backupBeforeReplace() {
        try {
            _vaultManager.scheduleBackup();
            return true;
        } catch (VaultRepositoryException e) {
            e.printStackTrace();
            Dialogs.showErrorDialog(this, R.string.backup_error, e);
            return false;
        }
    }

    private void saveAndFinish() {
        VaultRepository vault = _vaultManager.getVault();
        List<ImportEntry> selectedEntries = _selection.getCheckedEntries();
        List<VaultEntry> entries = selectedEntries.stream().map(ImportEntry::getEntry).collect(Collectors.toList());
        VaultImport.apply(vault, entries, _selection.getSelectedGroups(), _replaceContents);

        if (saveAndBackupVault()) {
            String toastMessage = getResources().getQuantityString(R.plurals.imported_entries_count, selectedEntries.size(), selectedEntries.size());
            Toast.makeText(this, toastMessage, Toast.LENGTH_SHORT).show();

            setResult(RESULT_OK, null);

            AssignIconsPrompt.show(this, _iconPackManager.getIconPacks(), entries, this::saveAndBackupVault,
                    () -> offerManualIcons(entries));
        }
    }

    private void offerManualIcons(List<VaultEntry> entries) {
        List<VaultEntry> withoutIcon = entries.stream().filter(e -> !e.hasIcon()).collect(Collectors.toList());
        if (!_iconPackManager.hasIconPack() && !withoutIcon.isEmpty()) {
            _prefs.setIconPackOfferPending(true);
        }
        if (_iconPackManager.hasIconPack() && !withoutIcon.isEmpty()) {
            ArrayList<UUID> assignIconEntriesIds = new ArrayList<>();
            Intent assignIconIntent = new Intent(getBaseContext(), AssignIconsActivity.class);
            for (VaultEntry entry : withoutIcon) {
                assignIconEntriesIds.add(entry.getUUID());
            }

            assignIconIntent.putExtra("entries", assignIconEntriesIds);

            Dialogs.showSecureDialog(new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.import_assign_icons_dialog_title)
                    .setMessage(R.string.import_assign_icons_dialog_text)
                    .setPositiveButton(android.R.string.yes, (dialog, which) -> {
                        startActivity(assignIconIntent);
                        finish();
                    })
                    .setNegativeButton(android.R.string.no, ((dialogInterface, i) -> finish()))
                    .create());
        } else {
            finish();
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

}
