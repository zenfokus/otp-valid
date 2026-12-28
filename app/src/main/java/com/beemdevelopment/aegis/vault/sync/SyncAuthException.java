package com.beemdevelopment.aegis.vault.sync;

import java.io.IOException;

/** Transport authentication failed. */
public class SyncAuthException extends IOException {
    public SyncAuthException(String message) { super(message); }
}
