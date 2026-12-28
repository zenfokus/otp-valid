package com.beemdevelopment.aegis.vault.sync;

import com.beemdevelopment.aegis.BuildConfig;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLSocketFactory;
import android.util.Base64;

/** One fixed HTTPS endpoint; never follows redirects or exposes network exception causes. */
final class WebDavClient {
    private final String endpoint;
    private final String authorization;
    private final SSLSocketFactory testTrust;

    WebDavClient(String endpoint, String user, char[] password, SSLSocketFactory testTrust) {
        this.endpoint = endpoint;
        this.testTrust = testTrust;
        if (user.indexOf(':') >= 0) { throw new IllegalArgumentException("Invalid WebDAV username"); }
        authorization = "Basic " + Base64.encodeToString(
                (user + ":" + new String(password)).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
    }

    private static final class HttpStatusException extends IOException {
        HttpStatusException(String message) { super(message); }
    }

    /** Android 23 also trusts user CAs by default; explicitly select system anchors. */
    private static SSLSocketFactory systemTrust() throws SyncTransportException {
        try {
            java.security.KeyStore android = java.security.KeyStore.getInstance("AndroidCAStore");
            android.load(null);
            java.security.KeyStore roots = java.security.KeyStore.getInstance(java.security.KeyStore.getDefaultType());
            roots.load(null);
            java.util.Enumeration<String> aliases = android.aliases();
            while (aliases.hasMoreElements()) {
                String alias = aliases.nextElement();
                if (alias.startsWith("system:")) { roots.setCertificateEntry(alias, android.getCertificate(alias)); }
            }
            javax.net.ssl.TrustManagerFactory managers = javax.net.ssl.TrustManagerFactory.getInstance(
                    javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm());
            managers.init(roots);
            javax.net.ssl.SSLContext context = javax.net.ssl.SSLContext.getInstance("TLS");
            context.init(null, managers.getTrustManagers(), null);
            return context.getSocketFactory();
        } catch (Exception e) { throw new SyncTransportException("TLS system trust unavailable"); }
    }

    private static long contentLength(HttpsURLConnection connection) {
        try { return Long.parseLong(connection.getHeaderField("Content-Length")); }
        catch (NumberFormatException e) { return -1; }
    }

    static final class Response {
        final byte[] bytes;
        final String etag;
        final boolean missing;
        Response(byte[] bytes, String etag, boolean missing) {
            this.bytes = bytes; this.etag = etag; this.missing = missing;
        }
    }

    Response request(String method, byte[] data, String condition, String tag) throws IOException {
        // Validate immediately before every connection, including verification GETs.
        URL url;
        try {
            URI uri = new URI(endpoint);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getRawUserInfo() != null
                    || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || uri.getHost() == null) {
                throw new SyncTransportException("Invalid WebDAV HTTPS endpoint");
            }
            url = uri.toURL();
        } catch (java.net.URISyntaxException | java.net.MalformedURLException e) {
            throw new SyncTransportException("Invalid WebDAV HTTPS endpoint");
        }
        HttpsURLConnection connection = null;
        try {
            connection = (HttpsURLConnection) url.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setUseCaches(false);
            connection.setSSLSocketFactory(testTrust != null ? testTrust : systemTrust());
            connection.setRequestMethod(method);
            connection.setRequestProperty("Authorization", authorization);
            connection.setRequestProperty("User-Agent", "OTP-Valid/" + BuildConfig.VERSION_NAME);
            connection.setRequestProperty("Accept-Encoding", "identity");
            if (condition != null) { connection.setRequestProperty(condition, tag); }
            if (data != null) {
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(data.length);
                connection.setRequestProperty("Content-Type", "application/octet-stream");
                try (java.io.OutputStream out = connection.getOutputStream()) { out.write(data); }
            }
            int status = connection.getResponseCode();
            String safe = "HTTP " + status + " " + url.getHost();
            if (status == 401 || status == 403) { throw new SyncAuthException(safe); }
            if (status == 412) { throw new SyncConflictException(safe); }
            if (status >= 300 && status < 400) {
                String host = "unknown";
                try {
                    String location = connection.getHeaderField("Location");
                    if (location != null) { host = new URI(endpoint).resolve(location).getHost(); }
                } catch (Exception ignored) { /* Never include the untrusted Location value. */ }
                throw new SyncTransportException(safe + " redirect " + host);
            }
            if (status == 404 && "GET".equals(method)) { return new Response(new byte[0], null, true); }
            if (status == 409 || status == 507 || status == 404) {
                throw new SyncTransportException(safe + (status == 507 ? " storage full" : " directory missing"));
            }
            if (status < 200 || status >= 300) { throw new HttpStatusException(safe); }
            if (!"GET".equals(method)) { return new Response(new byte[0], null, false); }
            if (contentLength(connection) > SafSyncTarget.MAX_BYTES) {
                throw new SyncTransportException("Cloud file exceeds 64 MB");
            }
            try (InputStream input = connection.getInputStream()) {
                return new Response(SafSyncTarget.readLimited(input), connection.getHeaderField("ETag"), false);
            }
        } catch (SSLException e) {
            throw new SyncTransportException("TLS certificate invalid " + url.getHost());
        } catch (SyncAuthException | SyncConflictException | SyncTransportException | HttpStatusException e) {
            throw e;
        } catch (IOException e) {
            // Do not retain causes: platform messages may contain URL paths or credentials.
            throw new IOException("WebDAV IO " + url.getHost());
        } finally {
            if (connection != null) { connection.disconnect(); }
        }
    }
}
