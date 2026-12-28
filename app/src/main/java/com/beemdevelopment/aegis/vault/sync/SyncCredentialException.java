package com.beemdevelopment.aegis.vault.sync;

/** Stored credentials are unavailable for the unlocked vault and selected target. */
public final class SyncCredentialException extends SyncAuthException {
    public static final String SAFE_MESSAGE =
            "WebDAV sync paused: credentials missing or cannot be decrypted; save credentials again";

    public SyncCredentialException() { super(SAFE_MESSAGE); }
}
