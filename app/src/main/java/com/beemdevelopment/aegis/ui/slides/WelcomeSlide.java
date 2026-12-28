package com.beemdevelopment.aegis.ui.slides;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.importers.AegisImporter;
import com.beemdevelopment.aegis.importers.DatabaseImporter;
import com.beemdevelopment.aegis.importers.DatabaseImporterException;
import com.beemdevelopment.aegis.ui.dialogs.Dialogs;
import com.beemdevelopment.aegis.ui.dialogs.WebDavDialog;
import com.beemdevelopment.aegis.ui.intro.SlideFragment;
import com.beemdevelopment.aegis.ui.tasks.ImportFileTask;
import com.beemdevelopment.aegis.ui.tasks.SyncJoinTask;
import com.beemdevelopment.aegis.vault.VaultFileCredentials;
import com.beemdevelopment.aegis.vault.VaultManager;
import com.beemdevelopment.aegis.vault.VaultRepository;
import com.beemdevelopment.aegis.vault.sync.SyncJoin;
import com.beemdevelopment.aegis.vault.sync.WebDavCredentialStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Arrays;

import javax.inject.Inject;

import dagger.hilt.android.AndroidEntryPoint;

@AndroidEntryPoint
public class WelcomeSlide extends SlideFragment {
    @Inject
    VaultManager _vaultManager;

    private boolean _imported;
    private boolean _cloudImported;
    private VaultFileCredentials _creds;

    private final ActivityResultLauncher<Intent> vaultImportResultLauncher =
            registerForActivityResult(new StartActivityForResult(), activityResult -> {
                Intent data = activityResult.getData();
                if (data != null && data.getData() != null) {
                    startImportVault(data.getData());
                }
            });

    private final ActivityResultLauncher<Intent> cloudImportResultLauncher =
            registerForActivityResult(new StartActivityForResult(), activityResult -> {
                Intent data = activityResult.getData();
                if (activityResult.getResultCode() == Activity.RESULT_OK
                        && data != null && data.getData() != null) {
                    onSelectCloudFile(data.getData());
                }
            });

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_welcome_slide, container, false);
        view.findViewById(R.id.btnImport).setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("*/*");
            vaultImportResultLauncher.launch(intent);
        });
        view.findViewById(R.id.btnImportCloud).setOnClickListener(v -> {
            WebDavDialog.showTargetChoiceDialog(requireContext(), R.string.sync_join_target_choose_title,
                    () -> {
                        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                .addCategory(Intent.CATEGORY_OPENABLE)
                                .setType("*/*")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                        cloudImportResultLauncher.launch(intent);
                    },
                    this::startWebDavCloudImport);
        });
        return view;
    }

    @Override
    public void onSaveIntroState(@NonNull Bundle introState) {
        introState.putBoolean("imported", _imported);
        introState.putBoolean("cloudImported", _cloudImported);
        introState.putSerializable("creds", _creds);
    }

    private void releaseJoinPermission(android.content.ContentResolver resolver, Uri uri) {
        try { resolver.releasePersistableUriPermission(uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION); }
        catch (SecurityException ignored) { }
    }

    private void onSelectCloudFile(Uri uri) {
        int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        try {
            requireContext().getContentResolver().takePersistableUriPermission(uri, flags);
        } catch (SecurityException e) {
            Dialogs.showErrorDialog(requireContext(), R.string.intro_import_cloud_error_title, e);
            return;
        }

        Dialogs.showPasswordInputDialog(requireContext(), R.string.sync_join_password_title,
                R.string.sync_join_password_message, password -> startImportCloud(uri, password, null),
                dialog -> releaseJoinPermission(requireContext().getContentResolver(), uri));
    }

    private void startWebDavCloudImport() {
        WebDavDialog.show(requireContext(), R.string.webdav_setup_title, null, null, (uri, user, password) -> {
            WebDavCredentialStore.Credentials webDav = new WebDavCredentialStore.Credentials(user, password);
            Dialogs.showPasswordInputDialog(requireContext(), R.string.sync_join_password_title,
                    R.string.sync_join_password_message,
                    cloudPassword -> startImportCloud(uri, cloudPassword, webDav),
                    dialog -> webDav.close());
        });
    }

    private void startImportCloud(Uri uri, char[] password, @Nullable WebDavCredentialStore.Credentials webDav) {
        android.content.ContentResolver resolver = requireContext().getContentResolver();
        SyncJoinTask task = new SyncJoinTask(requireContext(), getString(R.string.intro_import_cloud_progress), result -> {
            if (!isAdded()) {
                releaseJoinPermission(resolver, uri);
                if (webDav != null) { webDav.close(); }
                return;
            }
            if (result.error != null || result.prepared == null) {
                releaseJoinPermission(resolver, uri);
                if (webDav != null) { webDav.close(); }
                SyncJoinTask.showError(requireContext(), R.string.intro_import_cloud_error_title,
                        result.error != null ? result.error : new IllegalStateException("Cloud import failed"));
                return;
            }
            commitCloudImport(uri, result.prepared, webDav);
        });
        try {
            SyncJoinTask.Params params = webDav == null
                    ? new SyncJoinTask.Params(uri, password, null, null)
                    : new SyncJoinTask.Params(uri, password, null, null, webDav.user, webDav.password.clone());
            task.execute(getLifecycle(), params);
        } catch (RuntimeException e) {
            releaseJoinPermission(resolver, uri);
            if (webDav != null) { webDav.close(); }
            Arrays.fill(password, '\0');
            Dialogs.showErrorDialog(requireContext(), R.string.intro_import_cloud_error_title, e);
        }
    }

    private void commitCloudImport(Uri uri, SyncJoin.Prepared prepared,
            @Nullable WebDavCredentialStore.Credentials webDav) {
        try {
            if (webDav != null) {
                _vaultManager.importCloud(prepared, uri, webDav);
            } else {
                _vaultManager.importCloud(prepared, uri);
            }
        } catch (Exception e) {
            releaseJoinPermission(requireContext().getContentResolver(), uri);
            SyncJoinTask.showError(requireContext(), R.string.intro_import_cloud_error_title, e);
            return;
        }

        _imported = true;
        _cloudImported = true;
        goToNextSlide();
    }

    private void startImportVault(Uri uri) {
        ImportFileTask.Params params = new ImportFileTask.Params(uri, "intro-import", null);
        ImportFileTask task = new ImportFileTask(requireContext(), result -> {
            if (result.getError() != null) {
                Dialogs.showErrorDialog(requireContext(), R.string.reading_file_error, result.getError());
                return;
            }

            try (FileInputStream inStream = new FileInputStream(result.getFile())) {
                AegisImporter importer = new AegisImporter(requireContext());
                DatabaseImporter.State state = importer.read(inStream, false);
                if (state.isEncrypted()) {
                    state.decrypt(requireContext(), new DatabaseImporter.DecryptListener() {
                        @Override
                        protected void onStateDecrypted(DatabaseImporter.State state) {
                            _creds = ((AegisImporter.DecryptedState) state).getCredentials();
                            importVault(result.getFile());
                        }

                        @Override
                        protected void onError(Exception e) {
                            e.printStackTrace();
                            Dialogs.showErrorDialog(requireContext(), R.string.decryption_error, e);
                        }

                        @Override
                        protected void onCanceled() {

                        }
                    });
                } else {
                    importVault(result.getFile());
                }
            } catch (DatabaseImporterException | IOException e) {
                e.printStackTrace();
                Dialogs.showErrorDialog(requireContext(), R.string.intro_import_error_title, e);
            }
        });
        task.execute(getLifecycle(), params);
    }

    private void importVault(File file) {
        try (FileInputStream inStream = new FileInputStream(file)) {
            VaultRepository.writeToFile(requireContext(), inStream);
        } catch (IOException e) {
            e.printStackTrace();
            Dialogs.showErrorDialog(requireContext(), R.string.intro_import_error_title, e);
            return;
        }

        _imported = true;
        goToNextSlide();
    }
}
