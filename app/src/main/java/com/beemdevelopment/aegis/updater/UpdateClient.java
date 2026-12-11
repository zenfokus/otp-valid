package com.beemdevelopment.aegis.updater;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * OTP Valid: talks to GitHub for the updater. It asks for the latest release and downloads its
 * files: only to the allowed addresses (redirects included), with timeouts and size limits.
 */
public class UpdateClient {
    static final long MAX_JSON_SIZE = 1024 * 1024;
    static final long MAX_SUMS_SIZE = 64 * 1024;
    static final long MAX_APK_SIZE = 64L * 1024 * 1024;
    private static final int MAX_REDIRECTS = 5;
    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 30_000;
    private static final String USER_AGENT = "OTP Valid";

    private final UpdateEndpoints _endpoints;
    private final AtomicBoolean _cancelled = new AtomicBoolean(false);

    public UpdateClient(@NonNull UpdateEndpoints endpoints) {
        _endpoints = endpoints;
    }

    /**
     * The client for this build: GitHub, or in debug builds a local test server if one is set.
     */
    public static UpdateClient create(@NonNull Context context) {
        UpdateEndpoints endpoints = UpdateOverrides.getEndpoints(context);
        return new UpdateClient(endpoints != null ? endpoints : UpdateEndpoints.github());
    }

    public interface ProgressListener {
        /**
         * @param total the size of the download or -1 if unknown
         */
        void onProgress(long done, long total);
    }

    /**
     * Thrown when there is no release to look at, e.g. none was published yet.
     */
    public static class NoReleaseException extends IOException {
        NoReleaseException() {
            super("No release found");
        }
    }

    public void cancel() {
        _cancelled.set(true);
    }

    public boolean isCancelled() {
        return _cancelled.get();
    }

    /**
     * @return the latest release, or null if it offers no usable APK
     */
    @Nullable
    public UpdateInfo fetchLatest() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        get(_endpoints.getLatestReleaseUrl(), "application/vnd.github+json", out, MAX_JSON_SIZE, null);
        try {
            return UpdateInfo.fromJson(new JSONObject(out.toString(StandardCharsets.UTF_8.name())), _endpoints);
        } catch (JSONException e) {
            throw new IOException("Unreadable answer about the latest release", e);
        }
    }

    /**
     * Downloads the APK of the release and checks it against SHA256SUMS. The package itself is
     * checked by {@link UpdateVerifier#checkApk}.
     */
    public void downloadApk(@NonNull UpdateInfo info, @NonNull File outFile, @Nullable ProgressListener listener) throws IOException {
        ByteArrayOutputStream sums = new ByteArrayOutputStream();
        get(info.getSumsUrl(), "application/octet-stream", sums, MAX_SUMS_SIZE, null);
        String expected = UpdateVerifier.findChecksum(sums.toString(StandardCharsets.UTF_8.name()), info.getApkName());
        if (expected == null) {
            throw new IOException("SHA256SUMS does not list " + info.getApkName());
        }

        try (OutputStream out = new FileOutputStream(outFile)) {
            get(info.getApkUrl(), "application/octet-stream", out, MAX_APK_SIZE, listener);
        }
        UpdateVerifier.checkChecksum(outFile, expected);
    }

    private void get(@NonNull String address, @NonNull String accept, @NonNull OutputStream out,
                     long maxSize, @Nullable ProgressListener listener) throws IOException {
        URL url = new URL(address);
        for (int i = 0; i <= MAX_REDIRECTS; i++) {
            if (!_endpoints.isAllowed(url)) {
                throw new IOException("Blocked address: " + url.getHost());
            }
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            try {
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
                conn.setReadTimeout(READ_TIMEOUT_MS);
                conn.setUseCaches(false);
                conn.setRequestProperty("User-Agent", USER_AGENT);
                conn.setRequestProperty("Accept", accept);

                int code = conn.getResponseCode();
                if (code >= 300 && code < 400) {
                    String location = conn.getHeaderField("Location");
                    if (location == null) {
                        throw new IOException("Redirect without a location");
                    }
                    url = new URL(url, location);
                    continue;
                }
                if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                    throw new NoReleaseException();
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    throw new IOException("Unexpected response: " + code);
                }

                long total = parseLength(conn.getHeaderField("Content-Length"));
                if (total > maxSize) {
                    throw new IOException("The download is too large");
                }
                try (InputStream in = conn.getInputStream()) {
                    copy(in, out, total, maxSize, listener);
                }
                return;
            } finally {
                conn.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    static long parseLength(@Nullable String value) {
        if (value == null) {
            return -1;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void copy(InputStream in, OutputStream out, long total, long maxSize, @Nullable ProgressListener listener) throws IOException {
        byte[] buf = new byte[16 * 1024];
        long done = 0;
        int read;
        while ((read = in.read(buf)) != -1) {
            if (_cancelled.get()) {
                throw new InterruptedIOException("Cancelled");
            }
            done += read;
            if (done > maxSize) {
                throw new IOException("The download is too large");
            }
            out.write(buf, 0, read);
            if (listener != null) {
                listener.onProgress(done, total);
            }
        }
    }
}
