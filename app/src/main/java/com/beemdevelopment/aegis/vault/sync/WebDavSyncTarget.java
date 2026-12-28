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

    @Override public Remote read() throws IOException {
        WebDavClient.Response response = client.request("GET", null, null, null);
        String etag = response.etag;
        strongEtag = etag != null && etag.matches("\"[!#-~]*\"");
        if (response.missing) { return new Remote(response.bytes, null); }
        return new Remote(response.bytes, strongEtag ? "etag:" + etag
                : "hash:" + VaultSyncManager.sha256Hex(response.bytes));
    }

    @Override public void write(byte[] data, @Nullable String expectedTag) throws IOException {
        Objects.requireNonNull(data);
        if (data.length > SafSyncTarget.MAX_BYTES) { throw new SyncTransportException("Cloud file exceeds 64 MB"); }
        String condition = null;
        String value = null;
        if (expectedTag == null) { condition = "If-None-Match"; value = "*"; }
        else if (expectedTag.startsWith("etag:")) { condition = "If-Match"; value = expectedTag.substring(5); }
        else if (!Objects.equals(expectedTag, read().tag)) {
            throw new SyncConflictException("WebDAV changed before write");
        }
        client.request("PUT", data, condition, value);
        if (!Arrays.equals(data, read().bytes)) { throw new IOException("WebDAV write verification failed"); }
    }
}
