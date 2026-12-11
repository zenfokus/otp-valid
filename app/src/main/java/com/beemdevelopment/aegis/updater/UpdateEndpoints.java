package com.beemdevelopment.aegis.updater;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.net.MalformedURLException;
import java.net.URL;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * OTP Valid: where the updater looks for new versions, and which addresses it may load from.
 * Only HTTPS to a fixed list of GitHub hosts, redirects included. The APK and its checksums
 * must belong to a release of the OTP Valid repository.
 */
public class UpdateEndpoints {
    public static final String LATEST_RELEASE_URL =
            "https://api.github.com/repos/zenfokus/otp-valid/releases/latest";

    static final String RELEASE_DOWNLOAD_PATH = "/zenfokus/otp-valid/releases/download/";

    static final Set<String> ALLOWED_HOSTS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "api.github.com",
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com"
    )));

    private static final UpdateEndpoints GITHUB = new UpdateEndpoints();

    public static UpdateEndpoints github() {
        return GITHUB;
    }

    @NonNull
    public String getLatestReleaseUrl() {
        return LATEST_RELEASE_URL;
    }

    /**
     * Whether a request or a redirect may go to this address.
     */
    public boolean isAllowed(@Nullable URL url) {
        return url != null
                && "https".equals(url.getProtocol())
                && url.getUserInfo() == null
                && (url.getPort() == -1 || url.getPort() == 443)
                && url.getHost() != null
                && ALLOWED_HOSTS.contains(url.getHost().toLowerCase(Locale.ROOT));
    }

    public final boolean isAllowed(@Nullable String url) {
        try {
            return url != null && isAllowed(new URL(url));
        } catch (MalformedURLException e) {
            return false;
        }
    }

    /**
     * Whether a file of a release (the APK or SHA256SUMS) may be downloaded from this address:
     * it must be a release download of the OTP Valid repository on github.com.
     */
    public boolean isReleaseAsset(@Nullable String url) {
        try {
            URL parsed = new URL(url);
            return isAllowed(parsed)
                    && "github.com".equals(parsed.getHost().toLowerCase(Locale.ROOT))
                    && parsed.getQuery() == null
                    && parsed.getPath().startsWith(RELEASE_DOWNLOAD_PATH)
                    && !parsed.getPath().contains("/../");
        } catch (MalformedURLException | NullPointerException e) {
            return false;
        }
    }
}
