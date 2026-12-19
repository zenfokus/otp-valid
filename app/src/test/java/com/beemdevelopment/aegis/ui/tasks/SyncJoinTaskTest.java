package com.beemdevelopment.aegis.ui.tasks;

import static org.junit.Assert.assertEquals;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.vault.VaultFileException;

import org.junit.Test;

import java.io.IOException;

public class SyncJoinTaskTest {
    @Test
    public void mapErrorMessageRes_mapsKnownErrorsAndFallsBack() {
        assertEquals(R.string.sync_join_error_password,
                SyncJoinTask.mapErrorMessageRes(new IllegalArgumentException("Cloud password rejected")));
        assertEquals(R.string.sync_join_error_policy,
                SyncJoinTask.mapErrorMessageRes(new IllegalStateException("Remote slots rejected by sync policy")));
        assertEquals(R.string.sync_join_error_policy,
                SyncJoinTask.mapErrorMessageRes(new IllegalStateException("Sync policy rejected join")));
        assertEquals(R.string.sync_join_error_unresolved_passwords,
                SyncJoinTask.mapErrorMessageRes(new IllegalStateException("Unresolved remote password changes")));
        assertEquals(R.string.sync_join_error_tampered,
                SyncJoinTask.mapErrorMessageRes(new IllegalStateException("Remote header authentication failed")));
        assertEquals(R.string.sync_join_error_tampered,
                SyncJoinTask.mapErrorMessageRes(new IllegalStateException("Authenticated slots hash required for join")));
        assertEquals(R.string.sync_join_error_tampered,
                SyncJoinTask.mapErrorMessageRes(new IllegalStateException("Cloud file belongs to another vault (GCM authentication failed)")));
        assertEquals(R.string.sync_join_error_tampered,
                SyncJoinTask.mapErrorMessageRes(new VaultFileException("Invalid JSON")));
        assertEquals(0, SyncJoinTask.mapErrorMessageRes(new IOException("Network error")));
        assertEquals(0, SyncJoinTask.mapErrorMessageRes(null));
    }
}
