package com.beemdevelopment.aegis.vault.sync;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.IOException;
import java.util.Arrays;
import static org.junit.Assert.*;

public class SafSyncTargetTest {
    @Test public void readsSmallFiles() throws Exception {
        byte[] bytes = {1, 2, 3};
        assertArrayEquals(bytes, SafSyncTarget.readLimited(new ByteArrayInputStream(bytes)));
    }
    @Test public void rejectsFileOver64Mb() {
        InputStream input = new InputStream() {
            private int remaining = SafSyncTarget.MAX_BYTES + 1;
            public int read() { return remaining-- > 0 ? 0 : -1; }
            public int read(byte[] b, int offset, int length) {
                if (remaining == 0) { return -1; }
                int count = Math.min(length, remaining);
                Arrays.fill(b, offset, offset + count, (byte) 0);
                remaining -= count;
                return count;
            }
        };
        assertThrows(IOException.class, () -> SafSyncTarget.readLimited(input));
    }
}
