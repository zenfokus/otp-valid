package com.beemdevelopment.aegis.vault.sync;

import java.io.IOException;

/** Remote version changed before writing. */
public class SyncConflictException extends IOException {
    public SyncConflictException(String message) { super(message); }
}
