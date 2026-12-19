package com.beemdevelopment.aegis.vault.sync;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;

import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.encoding.Hex;
import com.beemdevelopment.aegis.vault.VaultFile;
import com.beemdevelopment.aegis.vault.VaultFileException;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Coordinates pushing encrypted exportable vault snapshots to a {@link SyncTarget}.
 */
public class VaultSyncManager {
    private static final String TAG = VaultSyncManager.class.getSimpleName();

    public interface TargetFactory {
        SyncTarget create(Uri uri);
    }

    private final Preferences _prefs;
    private final ExecutorService _executor;
    private final TargetFactory _targetFactory;

    public VaultSyncManager(@NonNull Context context) {
        this(
                new Preferences(context),
                Executors.newSingleThreadExecutor(),
                uri -> new SafSyncTarget(context, uri)
        );
    }

    VaultSyncManager(
            @NonNull Preferences prefs,
            @NonNull ExecutorService executor,
            @NonNull TargetFactory targetFactory
    ) {
        _prefs = Objects.requireNonNull(prefs, "prefs");
        _executor = Objects.requireNonNull(executor, "executor");
        _targetFactory = Objects.requireNonNull(targetFactory, "targetFactory");
    }

    /**
     * Schedules an asynchronous push of the given exported encrypted vault bytes
     * if sync is currently enabled.
     */
    public void schedulePush(byte[] exportedVaultBytes) {
        Uri uri = _prefs.getSyncUri();
        if (uri == null) {
            return;
        }

        _prefs.setSyncDirty(true);
        _executor.execute(() -> pushInternal(uri, exportedVaultBytes));
    }

    private void pushInternal(Uri uri, byte[] exportedVaultBytes) {
        try {
            if (exportedVaultBytes == null || exportedVaultBytes.length == 0) {
                throw new IllegalArgumentException("Exported vault payload is empty");
            }
            VaultFile vaultFile = VaultFile.fromBytes(exportedVaultBytes);
            if (!vaultFile.isEncrypted()) {
                throw new IllegalStateException("Refusing to sync unencrypted vault");
            }

            SyncTarget target = _targetFactory.create(uri);
            target.write(exportedVaultBytes);

            _prefs.setSyncBaseHash(sha256Hex(exportedVaultBytes));
            _prefs.setSyncDirty(false);
            _prefs.setSyncLastResult(new Preferences.BackupResult(null));
        } catch (IOException | VaultFileException | RuntimeException e) {
            Log.e(TAG, "Unable to push vault sync: " + e.getClass().getSimpleName());
            _prefs.setSyncDirty(true);
            _prefs.setSyncLastResult(new Preferences.BackupResult(e));
        }
    }

    public static String sha256Hex(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return Hex.encode(digest.digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
