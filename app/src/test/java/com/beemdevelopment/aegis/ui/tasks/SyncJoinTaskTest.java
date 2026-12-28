package com.beemdevelopment.aegis.ui.tasks;

import static org.junit.Assert.assertEquals;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.vault.VaultFileException;
import com.beemdevelopment.aegis.vault.sync.SyncAuthException;
import com.beemdevelopment.aegis.vault.sync.SyncCredentialException;
import com.beemdevelopment.aegis.vault.sync.SyncTransportException;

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

    @Test
    public void mapErrorMessageRes_mapsWebDavErrors() {
        assertEquals(R.string.sync_error_credentials_missing,
                SyncJoinTask.mapErrorMessageRes(new SyncCredentialException()));
        assertEquals(R.string.webdav_test_error_auth,
                SyncJoinTask.mapErrorMessageRes(new SyncAuthException("HTTP 401 cloud.example")));
        assertEquals(R.string.sync_join_error_file_missing,
                SyncJoinTask.mapErrorMessageRes(new SyncTransportException("Cloud file missing")));
        assertEquals(R.string.webdav_test_error_tls,
                SyncJoinTask.mapErrorMessageRes(new SyncTransportException("TLS certificate invalid cloud.example")));
        assertEquals(R.string.webdav_test_error_dir_missing,
                SyncJoinTask.mapErrorMessageRes(new SyncTransportException("HTTP 409 cloud.example directory missing")));
        assertEquals(R.string.webdav_test_error_storage_full,
                SyncJoinTask.mapErrorMessageRes(new SyncTransportException("HTTP 507 cloud.example storage full")));
        assertEquals(R.string.webdav_test_error_redirect,
                SyncJoinTask.mapErrorMessageRes(new SyncTransportException("HTTP 302 cloud.example redirect other.example")));
    }
}
