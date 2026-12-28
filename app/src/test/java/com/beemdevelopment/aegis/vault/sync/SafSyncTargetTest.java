package com.beemdevelopment.aegis.vault.sync;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.IOException;
import java.util.Arrays;
import static org.junit.Assert.*;

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner.class)
public class SafSyncTargetTest {
    private byte[] stored = new byte[0];
    private SafSyncTarget target() {
        android.content.Context context = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        android.net.Uri uri = android.net.Uri.parse("content://sync/test");
        org.robolectric.Shadows.shadowOf(context.getContentResolver()).registerOutputStream(uri,
                new java.io.ByteArrayOutputStream() {
                    @Override public void close() { stored = toByteArray(); reset(); }
                });
        return new SafSyncTarget(context, uri) {
            @Override public boolean hasPermissionsAt(android.net.Uri value) { return true; }
            @Override public Remote read() {
                return new Remote(stored, stored.length == 0 ? null : VaultSyncManager.sha256Hex(stored));
            }
        };
    }
    @Test public void conditionalWriteKeepsReadbackVerification() throws Exception {
        SafSyncTarget target = target();
        target.write(new byte[]{1, 2}, null);
        assertArrayEquals(new byte[]{1, 2}, stored);
        String tag = target.read().tag;
        target.write(new byte[]{3}, tag);
        assertArrayEquals(new byte[]{3}, stored);
    }
    @Test public void staleTagNeverOverwritesSafFile() {
        SafSyncTarget target = target(); stored = new byte[]{9};
        assertThrows(SyncConflictException.class, () -> target.write(new byte[]{1}, null));
        assertArrayEquals(new byte[]{9}, stored);
    }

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
