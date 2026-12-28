package com.beemdevelopment.aegis.vault.sync;

import android.content.ContentResolver;
import android.content.Context;
import android.content.UriPermission;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Objects;

/**
 * Storage Access Framework implementation of {@link SyncTarget} backed by a persisted document URI.
 */
public class SafSyncTarget implements SyncTarget {
    private final Context _context;
    private final Uri _uri;

    public SafSyncTarget(@NonNull Context context, @NonNull Uri uri) {
        _context = Objects.requireNonNull(context, "context");
        _uri = Objects.requireNonNull(uri, "uri");
    }

    @Override
    public Remote read() throws IOException {
        requirePermissions();
        ContentResolver resolver = _context.getContentResolver();
        try (InputStream inStream = resolver.openInputStream(_uri)) {
            if (inStream == null) {
                throw new IOException("openInputStream returned null");
            }
            byte[] bytes = readLimited(inStream);
            return new Remote(bytes, bytes.length == 0 ? null : VaultSyncManager.sha256Hex(bytes));
        }
    }

    static final int MAX_BYTES = 64 * 1024 * 1024;

    static byte[] readLimited(InputStream input) throws IOException {
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (count > MAX_BYTES - output.size()) { throw new IOException("Cloud file exceeds 64 MB"); }
            output.write(buffer, 0, count);
        }
        return output.toByteArray();
    }

    @Override
    public void write(byte[] data, @Nullable String expectedTag) throws IOException {
        Objects.requireNonNull(data, "data");
        requirePermissions();

        if (!Objects.equals(expectedTag, read().tag)) {
            throw new SyncConflictException("Sync target changed before write");
        }
        String expectedHash = VaultSyncManager.sha256Hex(data);
        ContentResolver resolver = _context.getContentResolver();
        try (OutputStream outStream = resolver.openOutputStream(_uri, "wt")) {
            if (outStream == null) {
                throw new IOException("openOutputStream returned null");
            }
            outStream.write(data);
            outStream.flush();
        }

        byte[] readBack = read().bytes;
        String actualHash = VaultSyncManager.sha256Hex(readBack);
        if (readBack.length != data.length || !expectedHash.equals(actualHash)) {
            throw new IOException("Sync write verification failed: read-back hash mismatch");
        }
    }

    private void requirePermissions() throws SyncPermissionException {
        if (!hasPermissionsAt(_uri)) {
            throw new SyncPermissionException("No persisted URI permissions");
        }
    }

    public boolean hasPermissionsAt(Uri uri) {
        for (UriPermission perm : _context.getContentResolver().getPersistedUriPermissions()) {
            if (perm.getUri().equals(uri)) {
                return perm.isReadPermission() && perm.isWritePermission();
            }
        }
        return false;
    }
}
