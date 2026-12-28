package com.beemdevelopment.aegis.ui.tasks;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.ui.dialogs.Dialogs;
import com.beemdevelopment.aegis.vault.VaultFileCredentials;
import com.beemdevelopment.aegis.vault.VaultFileException;
import com.beemdevelopment.aegis.vault.sync.SafSyncTarget;
import com.beemdevelopment.aegis.vault.sync.SyncAuthException;
import com.beemdevelopment.aegis.vault.sync.SyncCredentialException;
import com.beemdevelopment.aegis.vault.sync.SyncJoin;
import com.beemdevelopment.aegis.vault.sync.SyncTarget;
import com.beemdevelopment.aegis.vault.sync.SyncTransportException;
import com.beemdevelopment.aegis.vault.sync.WebDavSyncTarget;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONObject;

import java.util.Arrays;

/**
 * Reads a cloud sync file via SAF and prepares a {@link SyncJoin} on a background thread.
 * Always wipes the supplied password array.
 */
public class SyncJoinTask extends ProgressDialogTask<SyncJoinTask.Params, SyncJoinTask.Result> {
    private final Context _context;
    private final Callback _callback;

    public SyncJoinTask(Context context, String message, Callback callback) {
        super(context, message);
        _context = context.getApplicationContext();
        _callback = callback;
    }

    @Override
    protected Result doInBackground(Params... args) {
        setPriority();
        Params params = args[0];
        try {
            byte[] remote;
            if ("https".equals(params.uri.getScheme())) {
                if (params.webDavUser == null || params.webDavPassword == null) {
                    throw new SyncCredentialException();
                }
                SyncTarget.Remote observed = new WebDavSyncTarget(params.uri, params.webDavUser, params.webDavPassword).read();
                if (observed.tag == null) {
                    throw new SyncTransportException("Cloud file missing");
                }
                remote = observed.bytes;
            } else {
                remote = new SafSyncTarget(_context, params.uri).read().bytes;
            }
            SyncJoin.Prepared prepared = params.localSnapshot == null
                    ? SyncJoin.importCloud(remote, params.password)
                    : SyncJoin.prepare(remote, params.localSnapshot, params.localCredentials, params.password);
            return new Result(prepared, null);
        } catch (Exception e) {
            return new Result(null, e);
        } finally {
            if (params.password != null) {
                Arrays.fill(params.password, '\0');
            }
            if (params.webDavPassword != null) {
                Arrays.fill(params.webDavPassword, '\0');
            }
        }
    }

    @Override
    protected void onPostExecute(Result result) {
        super.onPostExecute(result);
        _callback.onTaskFinished(result);
    }

    @StringRes
    public static int mapErrorMessageRes(@Nullable Exception error) {
        if (error == null) {
            return 0;
        }
        String msg = error.getMessage();
        if ("Cloud password rejected".equals(msg)) {
            return R.string.sync_join_error_password;
        }
        if (msg != null && (msg.equals("Remote slots rejected by sync policy")
                || msg.startsWith("Sync policy rejected"))) {
            return R.string.sync_join_error_policy;
        }
        if ("Unresolved remote password changes".equals(msg)) {
            return R.string.sync_join_error_unresolved_passwords;
        }
        if ("Remote header authentication failed".equals(msg)
                || "Authenticated slots hash required for join".equals(msg)
                || "Cloud file belongs to another vault (GCM authentication failed)".equals(msg)
                || "Unencrypted remote vault".equals(msg)
                || error instanceof VaultFileException) {
            return R.string.sync_join_error_tampered;
        }
        if (error instanceof SyncCredentialException) {
            return R.string.sync_error_credentials_missing;
        }
        if (error instanceof SyncAuthException) {
            return R.string.webdav_test_error_auth;
        }
        if (error instanceof SyncTransportException) {
            if ("Cloud file missing".equals(msg)) {
                return R.string.sync_join_error_file_missing;
            }
            if (msg != null) {
                if (msg.startsWith("TLS certificate invalid")) {
                    return R.string.webdav_test_error_tls;
                }
                if (msg.endsWith("directory missing")) {
                    return R.string.webdav_test_error_dir_missing;
                }
                if (msg.endsWith("storage full")) {
                    return R.string.webdav_test_error_storage_full;
                }
                if (msg.contains(" redirect ")) {
                    return R.string.webdav_test_error_redirect;
                }
            }
            return R.string.webdav_test_error_connection;
        }
        return 0;
    }

    public static void showError(Context context, @StringRes int fallbackTitleRes, Exception error) {
        int messageRes = mapErrorMessageRes(error);
        if (messageRes != 0) {
            Dialogs.showSecureDialog(new MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_Aegis_AlertDialog_Error)
                    .setTitle(fallbackTitleRes)
                    .setMessage(messageRes)
                    .setIconAttribute(android.R.attr.alertDialogIcon)
                    .setPositiveButton(android.R.string.ok, null)
                    .create());
        } else {
            Dialogs.showErrorDialog(context, fallbackTitleRes, error);
        }
    }

    public interface Callback {
        void onTaskFinished(Result result);
    }

    public static final class Params {
        public final Uri uri;
        public final char[] password;
        @Nullable
        public final JSONObject localSnapshot;
        @Nullable
        public final VaultFileCredentials localCredentials;
        @Nullable
        public final String webDavUser;
        @Nullable
        public final char[] webDavPassword;

        public Params(Uri uri, char[] password, @Nullable JSONObject localSnapshot,
                @Nullable VaultFileCredentials localCredentials) {
            this(uri, password, localSnapshot, localCredentials, null, null);
        }

        public Params(Uri uri, char[] password, @Nullable JSONObject localSnapshot,
                @Nullable VaultFileCredentials localCredentials,
                @Nullable String webDavUser, @Nullable char[] webDavPassword) {
            this.uri = uri;
            this.password = password;
            this.localSnapshot = localSnapshot;
            this.localCredentials = localCredentials;
            this.webDavUser = webDavUser;
            this.webDavPassword = webDavPassword;
        }
    }

    public static final class Result {
        @Nullable
        public final SyncJoin.Prepared prepared;
        @Nullable
        public final Exception error;

        public Result(@Nullable SyncJoin.Prepared prepared, @Nullable Exception error) {
            this.prepared = prepared;
            this.error = error;
        }
    }
}
