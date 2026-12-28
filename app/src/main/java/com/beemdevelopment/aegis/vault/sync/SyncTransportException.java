package com.beemdevelopment.aegis.vault.sync;

import java.io.IOException;

/** Permanent transport failure requiring user action. Messages contain no URL paths. */
public class SyncTransportException extends IOException {
    public SyncTransportException(String message) { super(message); }
}
