package com.beemdevelopment.aegis.vault;

import android.app.Activity;
import android.app.backup.BackupManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.beemdevelopment.aegis.BackupsVersioningStrategy;
import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.crypto.KeyStoreHandle;
import com.beemdevelopment.aegis.crypto.KeyStoreHandleException;
import com.beemdevelopment.aegis.database.AuditLogRepository;
import com.beemdevelopment.aegis.services.NotificationService;
import com.beemdevelopment.aegis.ui.dialogs.Dialogs;
import com.beemdevelopment.aegis.vault.slots.SlotList;
import com.beemdevelopment.aegis.vault.sync.SyncCanonical;
import com.beemdevelopment.aegis.vault.sync.SyncPolicy;
import com.beemdevelopment.aegis.vault.sync.VaultSyncManager;
import com.beemdevelopment.aegis.widgets.PinnedWidget;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

public class VaultManager {
    private final Context _context;
    private final Preferences _prefs;

    private VaultRepository _repo;

    private final VaultBackupManager _backups;
    private final VaultSyncManager _sync;
    private final BackupManager _androidBackups;

    private final List<LockListener> _lockListeners;
    private boolean _blockAutoLock;

    private final AuditLogRepository _auditLogRepository;

    public VaultManager(@NonNull Context context, AuditLogRepository auditLogRepository) {
        _context = context;
        _prefs = new Preferences(_context);
        _backups = new VaultBackupManager(_context, auditLogRepository);
        _sync = new VaultSyncManager(_context);
        _androidBackups = new BackupManager(context);
        _lockListeners = new ArrayList<>();
        _auditLogRepository = auditLogRepository;
    }

    /**
     * Initializes the vault repository with a new empty vault and the given creds. It can
     * only be called if isVaultLoaded() returns false.
     */
    @NonNull
    public VaultRepository initNew(@Nullable VaultFileCredentials creds) throws VaultRepositoryException {
        if (isVaultLoaded()) {
            throw new IllegalStateException("Vault manager is already initialized");
        }

        VaultRepository repo = new VaultRepository(_context, new Vault(), creds);
        repo.save();
        _repo = repo;

        if (getVault().isEncryptionEnabled()) {
            startNotificationService();
        }

        return getVault();
    }

    /**
     * Initializes the vault repository by decrypting the given vaultFile with the given
     * creds. It can only be called if isVaultLoaded() returns false.
     */
    @NonNull
    public VaultRepository loadFrom(@NonNull VaultFile vaultFile, @Nullable VaultFileCredentials creds) throws VaultRepositoryException {
        if (isVaultLoaded()) {
            throw new IllegalStateException("Vault manager is already initialized");
        }

        _repo = VaultRepository.fromFile(_context, vaultFile, creds);

        // OTP Valid: refresh the widget cache, for example after the app was updated
        PinnedWidget.update(_context, _repo.getEntries());

        if (getVault().isEncryptionEnabled()) {
            startNotificationService();
        }

        lastSyncPull = android.os.SystemClock.elapsedRealtime();
        scheduleSync();
        return getVault();
    }

    @NonNull
    public VaultRepository loadFrom(@NonNull VaultFile vaultFile) throws VaultRepositoryException {
        return loadFrom(vaultFile, null);
    }

    /**
     * Locks the vault and the app.
     * @param userInitiated whether or not the user initiated the lock in MainActivity.
     */
    public void lock(boolean userInitiated) {
        _sync.cancel();
        _repo = null;

        for (LockListener listener : _lockListeners) {
            listener.onLocked(userInitiated);
        }

        stopNotificationService();
    }

    public void enableEncryption(VaultFileCredentials creds) throws VaultRepositoryException {
        getVault().setCredentials(creds);
        saveAndBackup();
        startNotificationService();
    }

    public void disableEncryption() throws VaultRepositoryException {
        getVault().setCredentials(null);
        save();
        _prefs.clearSyncState();

        // remove any keys that are stored in the KeyStore
        try {
            KeyStoreHandle handle = new KeyStoreHandle();
            handle.clear();
        } catch (KeyStoreHandleException e) {
            // this cleanup operation is not strictly necessary, so we ignore any exceptions here
            e.printStackTrace();
        }

        stopNotificationService();
    }

    private long localVersion;

    public void save() throws VaultRepositoryException {
        localVersion++;
        getVault().save();
    }

    public void saveAndBackup() throws VaultRepositoryException {
        save();

        boolean backedUp = false;
        if (getVault().isEncryptionEnabled()) {
            if (_prefs.isBackupsEnabled()) {
                backedUp = true;
                try {
                    scheduleBackup();
                } catch (VaultRepositoryException e) {
                    _prefs.setBuiltInBackupResult(new Preferences.BackupResult(e));
                }
            }

            if (_prefs.isAndroidBackupsEnabled()) {
                backedUp = true;
                scheduleAndroidBackup();
            }

            if (_prefs.isSyncEnabled()) {
                scheduleSync();
            }
        }

        if (!backedUp) {
            _prefs.setIsBackupReminderNeeded(true);
        }
    }

    public void scheduleBackup() throws VaultRepositoryException {
        _prefs.setIsBackupReminderNeeded(false);

        try {
            File dir = new File(_context.getCacheDir(), "backup");
            if (!dir.exists() && !dir.mkdir()) {
                throw new IOException(String.format("Unable to create directory %s", dir));
            }

            File tempFile = File.createTempFile(VaultBackupManager.FILENAME_PREFIX, ".json", dir);
            try (OutputStream outStream = new FileOutputStream(tempFile)) {
                _repo.export(outStream);
            }
            BackupsVersioningStrategy strategy = _prefs.getBackupVersioningStrategy();
            Uri uri = _prefs.getBackupsLocation();
            int versionsToKeep = _prefs.getBackupsVersionCount();

            _backups.scheduleBackup(tempFile, strategy, uri, versionsToKeep);
        } catch (IOException e) {
            throw new VaultRepositoryException(e);
        }
    }

    public void scheduleAndroidBackup() {
        _prefs.setIsBackupReminderNeeded(false);
        _androidBackups.dataChanged();
    }

    public void scheduleSyncPush() throws VaultRepositoryException {
        if (!new SyncPolicy()
                .checkVault(getVault().isEncryptionEnabled(), getVault().getCredentials()).isAllowed()) {
            _prefs.setSyncDirty(true);
            _prefs.setSyncLastResult(new Preferences.BackupResult(
                    new IllegalStateException(_context.getString(R.string.sync_policy_push_blocked))));
            return;
        }
        scheduleSync();
    }

    public void scheduleSync() { scheduleSync(false); }

    public void scheduleSyncOverwrite() { scheduleSync(true); }

    private void scheduleSync(boolean allowRepair) {
        if (!isVaultLoaded() || !getVault().isEncryptionEnabled() || !_prefs.isSyncEnabled()) { return; }
        final VaultRepository original = _repo;
        Handler main = new Handler(Looper.getMainLooper());
        _sync.scheduleSync(new VaultSyncManager.CycleHandler() {
            public void finished() {
                main.post(() -> {
                    if (_repo == original) {
                        for (Runnable listener : new ArrayList<>(_syncListeners)) { listener.run(); }
                    }
                });
            }
            public java.util.concurrent.Future<VaultSyncManager.Snapshot> snapshot(
                    java.util.function.BooleanSupplier valid) {
                java.util.concurrent.FutureTask<VaultSyncManager.Snapshot> result =
                        new java.util.concurrent.FutureTask<>(() ->
                                valid.getAsBoolean() && _repo == original
                                ? new VaultSyncManager.Snapshot(_repo.snapshotForSync(),
                                _repo.getCredentials(), localVersion) : null);
                main.post(result);
                return result;
            }
            public java.util.concurrent.Future<Boolean> apply(
                    VaultSyncManager.Snapshot snapshot, JSONObject merged,
                    VaultFileCredentials credentials, java.util.function.BooleanSupplier valid) {
                java.util.concurrent.FutureTask<Boolean> result =
                        new java.util.concurrent.FutureTask<>(() -> {
                        if (!valid.getAsBoolean() || _repo != original
                                || snapshot.version != localVersion
                                || !SyncCanonical.hash(snapshot.content).equals(SyncCanonical.hash(_repo.snapshotForSync()))
                                || !SyncCanonical.slotsHash(snapshot.credentials.syncable().getSlots()).equals(
                                        SyncCanonical.slotsHash(_repo.getCredentials().syncable().getSlots()))) {
                            return false;
                        }
                        if (SyncCanonical.hash(snapshot.content).equals(SyncCanonical.hash(merged))
                                && SyncCanonical.slotsHash(snapshot.credentials.syncable().getSlots()).equals(
                                SyncCanonical.slotsHash(credentials.syncable().getSlots()))) {
                            return true;
                        }
                        _repo.replaceContents(merged, credentials);
                        save();
                        if (_prefs.isBackupsEnabled()) { scheduleBackup(); }
                        for (Runnable listener : new ArrayList<>(_syncListeners)) { listener.run(); }
                        return true;
                });
                main.post(result);
                return result;
            }
        }, allowRepair);
    }

    /** B7a: call prepare on a worker using a main-thread snapshot, then commit on main. */
    public File joinCloud(com.beemdevelopment.aegis.vault.sync.SyncJoin.Prepared prepared, Uri uri)
            throws Exception {
        _sync.cancel();
        File recovery = com.beemdevelopment.aegis.vault.sync.SyncJoin.commit(prepared,
                getVault(), _prefs, uri, this::scheduleBackup,
                () -> new KeyStoreHandle().clear(), () -> {
                    localVersion++;
                    scheduleJoinedBackups();
                    scheduleSync();
                });
        for (Runnable listener : new ArrayList<>(_syncListeners)) { listener.run(); }
        return recovery;
    }

    public File joinCloud(com.beemdevelopment.aegis.vault.sync.SyncJoin.Prepared prepared, Uri uri,
            com.beemdevelopment.aegis.vault.sync.WebDavCredentialStore.Credentials webDav)
            throws Exception {
        try {
            _sync.cancel();
            File recovery = com.beemdevelopment.aegis.vault.sync.SyncJoin.commit(prepared,
                    getVault(), _prefs, uri, this::scheduleBackup,
                    () -> new KeyStoreHandle().clear(), () -> {
                        localVersion++;
                        scheduleJoinedBackups();
                        scheduleSync();
                    }, webDav);
            for (Runnable listener : new ArrayList<>(_syncListeners)) { listener.run(); }
            return recovery;
        } finally {
            webDav.close();
        }
    }

    private void scheduleJoinedBackups() {
        scheduleAndroidBackup();
        if (_prefs.isBackupsEnabled()) {
            try { scheduleBackup(); }
            catch (VaultRepositoryException e) { _prefs.setBuiltInBackupResult(new Preferences.BackupResult(e)); }
        }
    }

    /** B7a Intro interface; only valid before a local vault has been created. */
    public VaultRepository importCloud(com.beemdevelopment.aegis.vault.sync.SyncJoin.Prepared prepared,
            Uri uri) throws Exception {
        if (!isVaultInitNeeded()) { throw new IllegalStateException("Vault already initialized"); }
        _sync.cancel();
        _repo = com.beemdevelopment.aegis.vault.sync.SyncJoin.commitImport(prepared,
                _context, _prefs, uri, () -> {});
        localVersion++;
        startNotificationService();
        scheduleJoinedBackups();
        scheduleSync();
        return _repo;
    }

    public VaultRepository importCloud(com.beemdevelopment.aegis.vault.sync.SyncJoin.Prepared prepared,
            Uri uri, com.beemdevelopment.aegis.vault.sync.WebDavCredentialStore.Credentials webDav)
            throws Exception {
        try {
            if (!isVaultInitNeeded()) { throw new IllegalStateException("Vault already initialized"); }
            _sync.cancel();
            _repo = com.beemdevelopment.aegis.vault.sync.SyncJoin.commitImport(prepared,
                    _context, _prefs, uri, () -> {}, webDav);
            localVersion++;
            startNotificationService();
            scheduleJoinedBackups();
            scheduleSync();
            return _repo;
        } finally {
            webDav.close();
        }
    }

    private long lastSyncPull = -30000;
    public void scheduleSyncPull() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastSyncPull < 30000) { return; }
        lastSyncPull = now;
        scheduleSync();
    }

    private final List<Runnable> _syncListeners = new ArrayList<>();
    public void registerSyncListener(Runnable listener) { _syncListeners.add(listener); }
    public void unregisterSyncListener(Runnable listener) { _syncListeners.remove(listener); }

    public boolean isAutoLockEnabled(int autoLockType) {
        return _prefs.isAutoLockTypeEnabled(autoLockType)
                && isVaultLoaded()
                && getVault().isEncryptionEnabled();
    }

    public void registerLockListener(LockListener listener) {
        _lockListeners.add(listener);
    }

    public void unregisterLockListener(LockListener listener) {
        _lockListeners.remove(listener);
    }

    /**
     * Sets whether to block automatic lock on minimization. This should only be called
     * by activities before invoking an intent that shows a DocumentsUI, because that
     * action leads AppLifecycleObserver to believe that the app has been minimized.
     */
    public void setBlockAutoLock(boolean block) {
        _blockAutoLock = block;
    }

    /**
     * Reports whether automatic lock on minimization is currently blocked.
     */
    public boolean isAutoLockBlocked() {
        return _blockAutoLock;
    }

    public boolean isVaultLoaded() {
        return _repo != null;
    }

    public boolean isVaultInitNeeded() {
        return !isVaultLoaded() && !VaultRepository.fileExists(_context);
    }

    @NonNull
    public VaultRepository getVault() {
        if (!isVaultLoaded()) {
            throw new IllegalStateException("Vault manager is not initialized");
        }

        return _repo;
    }

    /**
     * Starts an external activity, temporarily blocks automatic lock of Aegis and
     * shows an error dialog if the target activity is not found.
     */
    public void fireIntentLauncher(Activity activity, Intent intent, ActivityResultLauncher<Intent> resultLauncher) {
        setBlockAutoLock(true);

        try {
            resultLauncher.launch(intent);
        } catch (ActivityNotFoundException e) {
            e.printStackTrace();

            if (isDocsAction(intent.getAction())) {
                Dialogs.showErrorDialog(activity, R.string.documentsui_error, e);
            } else {
                throw e;
            }
        }
    }

    /**
     * Starts an external activity, temporarily blocks automatic lock of Aegis and
     * shows an error dialog if the target activity is not found.
     */
    public void fireIntentLauncher(Fragment fragment, Intent intent, ActivityResultLauncher<Intent> resultLauncher) {
        setBlockAutoLock(true);

        try {
            resultLauncher.launch(intent);
        } catch (ActivityNotFoundException e) {
            e.printStackTrace();

            if (isDocsAction(intent.getAction())) {
                Dialogs.showErrorDialog(fragment.requireContext(), R.string.documentsui_error, e);
            } else {
                throw e;
            }
        }
    }

    private void startNotificationService() {
        // NOTE: Disabled for now. See issue: #1047
        /*if (PermissionHelper.granted(_context, Manifest.permission.POST_NOTIFICATIONS)) {
            _context.startService(getNotificationServiceIntent());
        }*/
    }

    private void stopNotificationService() {
        // NOTE: Disabled for now. See issue: #1047
        //_context.stopService(getNotificationServiceIntent());
    }

    private Intent getNotificationServiceIntent() {
        return new Intent(_context, NotificationService.class);
    }

    private static boolean isDocsAction(@Nullable String action) {
        return action != null && (action.equals(Intent.ACTION_GET_CONTENT)
                || action.equals(Intent.ACTION_CREATE_DOCUMENT)
                || action.equals(Intent.ACTION_OPEN_DOCUMENT)
                || action.equals(Intent.ACTION_OPEN_DOCUMENT_TREE));
    }

    public interface LockListener {
        /**
         * Called when the vault lock status changes
         * @param userInitiated whether or not the user initiated the lock in MainActivity.
         */
        void onLocked(boolean userInitiated);
    }
}
