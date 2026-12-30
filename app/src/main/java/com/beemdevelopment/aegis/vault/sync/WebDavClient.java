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
    static final int MAX_BYTES = 8 * 1024 * 1024;
    private final String endpoint;
    private final String authorization;
    private final SSLSocketFactory testTrust;

    WebDavClient(String endpoint, String user, char[] password, SSLSocketFactory testTrust) {
        this.endpoint = endpoint;
        this.testTrust = testTrust;
        if (user.indexOf(':') >= 0) { throw new IllegalArgumentException("Invalid WebDAV username"); }
        char[] chars = new char[user.length() + 1 + password.length];
        java.nio.ByteBuffer encoded = null;
        byte[] bytes = null;
        try {
            user.getChars(0, user.length(), chars, 0);
            chars[user.length()] = ':';
            System.arraycopy(password, 0, chars, user.length() + 1, password.length);
            encoded = StandardCharsets.UTF_8.newEncoder().encode(java.nio.CharBuffer.wrap(chars));
            bytes = new byte[encoded.remaining()];
            encoded.get(bytes);
            // HTTP requires an immutable header; it and platform copies remain until GC.
            authorization = "Basic " + Base64.encodeToString(bytes, Base64.NO_WRAP);
        } catch (java.nio.charset.CharacterCodingException e) {
            throw new IllegalArgumentException("Invalid WebDAV credentials");
        } finally {
            java.util.Arrays.fill(chars, '\0');
            if (bytes != null) { java.util.Arrays.fill(bytes, (byte) 0); }
            if (encoded != null && encoded.hasArray()) { java.util.Arrays.fill(encoded.array(), (byte) 0); }
        }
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

    static String requireStrongEtag(String etag) throws SyncUnsupportedServerException {
        if (etag == null || !etag.matches("\\\"[!#-~]*\\\"")) {
            throw new SyncUnsupportedServerException();
        }
        return etag;
    }

    Response request(String method, byte[] data, String condition, String tag) throws IOException {
        if ("PUT".equals(method)) {
            if ("If-Match".equals(condition)) { requireStrongEtag(tag); }
            else if (!"If-None-Match".equals(condition) || !"*".equals(tag)) {
                throw new SyncUnsupportedServerException();
            }
        }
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
        java.util.Timer watchdog = new java.util.Timer(true);
        try {
            connection = (HttpsURLConnection) url.openConnection();
            HttpsURLConnection watched = connection;
            watchdog.schedule(new java.util.TimerTask() {
                @Override public void run() { watched.disconnect(); }
            }, 120_000L);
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
            String etag = connection.getHeaderField("ETag");
            if ("GET".equals(method) || etag != null) { requireStrongEtag(etag); }
            if (!"GET".equals(method)) { return new Response(new byte[0], etag, false); }
            if (contentLength(connection) > MAX_BYTES) {
                throw new SyncTransportException("Cloud file exceeds 8 MB");
            }
            try (InputStream input = connection.getInputStream()) {
                java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (output.size() + count > MAX_BYTES) {
                        throw new SyncTransportException("Cloud file exceeds 8 MB");
                    }
                    output.write(buffer, 0, count);
                }
                return new Response(output.toByteArray(), etag, false);
            }
        } catch (SSLException e) {
            throw new SyncTransportException("TLS certificate invalid " + url.getHost());
        } catch (SyncAuthException | SyncConflictException | SyncTransportException | HttpStatusException e) {
            throw e;
        } catch (IOException e) {
            // Do not retain causes: platform messages may contain URL paths or credentials.
            throw new IOException("WebDAV IO " + url.getHost());
        } finally {
            watchdog.cancel();
            if (connection != null) { connection.disconnect(); }
        }
    }
}
