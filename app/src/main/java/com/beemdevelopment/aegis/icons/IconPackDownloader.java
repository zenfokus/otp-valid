package com.beemdevelopment.aegis.icons;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import javax.net.ssl.HttpsURLConnection;

/**
 * OTP Valid: downloads the official aegis-icons pack when the user asks for it. This is the
 * only network access of the app: HTTPS only, to a fixed list of GitHub hosts, redirects
 * included, with a size limit. The pack is checked before it is installed.
 */
public class IconPackDownloader {
    public static final String DOWNLOAD_URL =
            "https://github.com/aegis-icons/aegis-icons/releases/latest/download/aegis-icons.zip";

    static final Set<String> ALLOWED_HOSTS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com"
    )));

    static final long MAX_DOWNLOAD_SIZE = 20L * 1024 * 1024;
    static final long MAX_UNPACKED_SIZE = 60L * 1024 * 1024;
    private static final int MAX_REDIRECTS = 5;
    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 30_000;
    private static final String USER_AGENT = "OTP Valid";
    private static final String PACK_DEF_FILENAME = "pack.json";

    private final AtomicBoolean _cancelled = new AtomicBoolean(false);

    public interface ProgressListener {
        /**
         * @param total the size of the download or -1 if the server did not say
         */
        void onProgress(long done, long total);
    }

    public void cancel() {
        _cancelled.set(true);
    }

    public boolean isCancelled() {
        return _cancelled.get();
    }

    /**
     * Downloads the pack to the given file and checks it. Runs on a background thread.
     */
    public void download(@NonNull File outFile, @Nullable ProgressListener listener) throws IOException {
        URL url = new URL(DOWNLOAD_URL);
        for (int i = 0; i <= MAX_REDIRECTS; i++) {
            checkAllowed(url);
            HttpsURLConnection conn = (HttpsURLConnection) url.openConnection();
            try {
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
                conn.setReadTimeout(READ_TIMEOUT_MS);
                conn.setUseCaches(false);
                conn.setRequestProperty("User-Agent", USER_AGENT);
                conn.setRequestProperty("Accept", "application/octet-stream");

                int code = conn.getResponseCode();
                if (code >= 300 && code < 400) {
                    String location = conn.getHeaderField("Location");
                    if (location == null) {
                        throw new IOException("Redirect without a location");
                    }
                    url = new URL(url, location);
                    continue;
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    throw new IOException("Unexpected response: " + code);
                }

                long total = parseLength(conn.getHeaderField("Content-Length"));
                if (total > MAX_DOWNLOAD_SIZE) {
                    throw new IOException("The icon pack is too large");
                }
                try (InputStream in = conn.getInputStream(); OutputStream out = new FileOutputStream(outFile)) {
                    copy(in, out, total, listener);
                }
                validatePack(outFile);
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

    private void copy(InputStream in, OutputStream out, long total, @Nullable ProgressListener listener) throws IOException {
        byte[] buf = new byte[16 * 1024];
        long done = 0;
        int read;
        while ((read = in.read(buf)) != -1) {
            if (_cancelled.get()) {
                throw new InterruptedIOException("Cancelled");
            }
            done += read;
            if (done > MAX_DOWNLOAD_SIZE) {
                throw new IOException("The icon pack is too large");
            }
            out.write(buf, 0, read);
            if (listener != null) {
                listener.onProgress(done, total);
            }
        }
    }

    /**
     * Only HTTPS to one of the allowed hosts.
     */
    static void checkAllowed(@NonNull URL url) throws IOException {
        if (!isAllowed(url)) {
            throw new IOException("Blocked address: " + url.getHost());
        }
    }

    static boolean isAllowed(@Nullable URL url) {
        return url != null
                && "https".equals(url.getProtocol())
                && url.getUserInfo() == null
                && (url.getPort() == -1 || url.getPort() == 443)
                && url.getHost() != null
                && ALLOWED_HOSTS.contains(url.getHost().toLowerCase(Locale.ROOT));
    }

    static boolean isAllowed(@NonNull String url) {
        try {
            return isAllowed(new URL(url));
        } catch (MalformedURLException e) {
            return false;
        }
    }

    /**
     * Checks that the file is a ZIP with a pack.json at its root, without entries that point
     * outside of the pack, and that it does not unpack to more than the limit.
     */
    public static void validatePack(@NonNull File file) throws IOException {
        boolean hasDef = false;
        long unpacked = 0;
        try (ZipFile zip = new ZipFile(file)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!isSafeEntryName(name)) {
                    throw new IOException("Unsafe entry in the icon pack: " + name);
                }
                if (name.equals(PACK_DEF_FILENAME)) {
                    hasDef = true;
                }
                if (entry.getSize() > 0) {
                    unpacked += entry.getSize();
                }
                if (unpacked > MAX_UNPACKED_SIZE) {
                    throw new IOException("The icon pack is too large");
                }
            }
        }
        if (!hasDef) {
            throw new IOException("Unable to find pack.json in the root of the ZIP file");
        }
    }

    static boolean isSafeEntryName(@NonNull String name) {
        if (name.isEmpty() || name.startsWith("/") || name.contains("\\") || name.contains(":") || name.indexOf('\0') >= 0) {
            return false;
        }
        for (String part : name.split("/")) {
            if (part.equals("..")) {
                return false;
            }
        }
        return true;
    }
}
