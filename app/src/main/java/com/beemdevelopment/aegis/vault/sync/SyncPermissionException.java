package com.beemdevelopment.aegis.vault.sync;

import java.io.IOException;

/**
 * Thrown when persisted Storage Access Framework URI permissions are missing or revoked.
 */
public class SyncPermissionException extends IOException {
    public SyncPermissionException(String message) {
        super(message);
    }
}
