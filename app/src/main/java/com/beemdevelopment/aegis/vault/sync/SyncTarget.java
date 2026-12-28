package com.beemdevelopment.aegis.vault.sync;

import androidx.annotation.Nullable;
import java.io.IOException;

/** External vault storage with a transport-specific version tag. */
public interface SyncTarget {
    final class Remote {
        public final byte[] bytes;
        @Nullable public final String tag;
        public Remote(byte[] bytes, @Nullable String tag) {
            this.bytes = java.util.Objects.requireNonNull(bytes);
            this.tag = tag;
        }
    }

    Remote read() throws IOException;

    /** Write only if the remote version still matches expectedTag (null for an empty target). */
    void write(byte[] data, @Nullable String expectedTag) throws IOException;
}
