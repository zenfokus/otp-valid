package com.beemdevelopment.aegis.updater;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * OTP Valid, debug builds only: for testing, the updater can be pointed at a local server by
 * writing its address (e.g. "http://localhost:8765/") to update-base.txt in the external files
 * folder of the app. The server must offer latest.json in the format of the GitHub API, and the
 * release files below the same address. Debug builds also accept updates signed with their
 * own (debug) certificate. None of this exists in release builds.
 */
final class UpdateOverrides {
    private static final String FILE_NAME = "update-base.txt";

    private UpdateOverrides() {

    }

    @Nullable
    static UpdateEndpoints getEndpoints(@NonNull Context context) {
        File dir = context.getExternalFilesDir(null);
        if (dir == null) {
            return null;
        }
        File file = new File(dir, FILE_NAME);
        if (!file.isFile() || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return null;
        }
        try {
            String base = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).trim();
            if (!base.endsWith("/")) {
                base += "/";
            }
            return new LocalEndpoints(new URL(base));
        } catch (IOException e) {
            return null;
        }
    }

    @NonNull
    @SuppressWarnings("deprecation")
    static Set<String> getExtraCertificates(@NonNull Context context) {
        try {
            int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? PackageManager.GET_SIGNING_CERTIFICATES
                    : PackageManager.GET_SIGNATURES;
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), flags);
            Set<String> result = new HashSet<>();
            for (byte[] cert : UpdateVerifier.getCertificates(info)) {
                result.add(UpdateVerifier.sha256(cert));
            }
            return result;
        } catch (PackageManager.NameNotFoundException e) {
            return Collections.emptySet();
        }
    }

    private static class LocalEndpoints extends UpdateEndpoints {
        private final URL _base;

        LocalEndpoints(URL base) {
            _base = base;
        }

        @NonNull
        @Override
        public String getLatestReleaseUrl() {
            return _base + "latest.json";
        }

        private boolean isLocal(@Nullable URL url) {
            return url != null
                    && url.getProtocol().equals(_base.getProtocol())
                    && url.getHost().toLowerCase(Locale.ROOT).equals(_base.getHost().toLowerCase(Locale.ROOT))
                    && url.getPort() == _base.getPort();
        }

        @Override
        public boolean isAllowed(@Nullable URL url) {
            return isLocal(url) || super.isAllowed(url);
        }

        @Override
        public boolean isReleaseAsset(@Nullable String url) {
            try {
                return url != null && isLocal(new URL(url)) && url.startsWith(_base.toString());
            } catch (MalformedURLException e) {
                return false;
            }
        }
    }
}
