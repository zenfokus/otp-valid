package com.beemdevelopment.aegis.vault.sync;

import androidx.annotation.Nullable;

import java.io.IOException;

/**
 * Abstraction for a remote or external vault sync file target.
 */
public interface SyncTarget {
    byte[] read() throws IOException;

    void write(byte[] data) throws IOException;

    @Nullable
    String fingerprint() throws IOException;
}
