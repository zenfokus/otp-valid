package com.beemdevelopment.aegis.vault.sync;

/** Server cannot provide the strong validators required for safe conditional writes. */
public final class SyncUnsupportedServerException extends SyncTransportException {
    public static final String SAFE_MESSAGE = "Server not supported: strong ETags required";

    public SyncUnsupportedServerException() { super(SAFE_MESSAGE); }
}
