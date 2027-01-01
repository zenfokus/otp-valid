package com.beemdevelopment.aegis.vault.sync;

import android.net.Uri;
import androidx.annotation.Nullable;
import java.io.IOException;
import java.util.Arrays;
import java.util.Objects;
import javax.net.ssl.SSLSocketFactory;

/** WebDAV GET/conditional PUT transport. Credentials remain in memory only. */
public final class WebDavSyncTarget implements SyncTarget {
    private final WebDavClient client;
    private boolean strongEtag;

    public WebDavSyncTarget(Uri uri, String username, char[] password) {
        this(uri, username, password, null);
    }

    // Test-only trust injection; production always uses platform trust and hostname verification.
    WebDavSyncTarget(Uri uri, String username, char[] password, SSLSocketFactory testTrust) {
        client = new WebDavClient(uri.toString(), username, password, testTrust);
    }

    public boolean hasStrongEtag() { return strongEtag; }

    /** Probe existing bytes only: a conforming server must reject this PUT. */
    public Remote testConnection() throws IOException {
        Remote remote = read();
        if (remote.tag != null) {
            try {
                client.request("PUT", remote.bytes, "If-None-Match", "*");
            } catch (SyncConflictException expected) {
                return remote;
            }
            throw new SyncUnsupportedServerException();
        }
        return remote;
    }

    @Override public Remote read() throws IOException {
        WebDavClient.Response response = client.request("GET", null, null, null);
        strongEtag = false;
        if (response.missing) { return new Remote(response.bytes, null); }
        String etag = WebDavClient.requireStrongEtag(response.etag);
        strongEtag = true;
        return new Remote(response.bytes, "etag:" + etag);
    }

    @Override public void write(byte[] data, @Nullable String expectedTag) throws IOException {
        Objects.requireNonNull(data);
        if (data.length > WebDavClient.MAX_BYTES) { throw new SyncTransportException("Cloud file exceeds 8 MB"); }
        String condition;
        String value;
        if (expectedTag == null) { condition = "If-None-Match"; value = "*"; }
        else if (expectedTag.startsWith("etag:")) {
            condition = "If-Match";
            value = WebDavClient.requireStrongEtag(expectedTag.substring(5));
        } else { throw new SyncUnsupportedServerException(); }
        client.request("PUT", data, condition, value);
        // Verification GET also loads the validator when the PUT response omitted it.
        Remote verified = read();
        if (verified.tag == null) { throw new SyncUnsupportedServerException(); }
        if (!Arrays.equals(data, verified.bytes)) { throw new IOException("WebDAV write verification failed"); }
    }
}
