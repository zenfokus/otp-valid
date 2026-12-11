package com.beemdevelopment.aegis.updater;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.pm.PackageInfoCompat;

import com.beemdevelopment.aegis.BuildConfig;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * OTP Valid: checks a downloaded update before it is handed to the system installer. The APK
 * must match its line in SHA256SUMS, be OTP Valid itself, be newer than the installed version
 * and be signed with the OTP Valid certificate only. Android checks the signature again when
 * it installs the update.
 */
public final class UpdateVerifier {
    private UpdateVerifier() {

    }

    /**
     * Finds the checksum of a file in the text of a SHA256SUMS file ("checksum  name" per line,
     * the name optionally prefixed with "*").
     *
     * @return the checksum in lower case, or null if the file is not listed
     */
    @Nullable
    public static String findChecksum(@NonNull String sums, @NonNull String fileName) {
        for (String raw : sums.split("\n")) {
            String line = raw.trim();
            int space = line.indexOf(' ');
            if (space <= 0) {
                continue;
            }
            String hash = line.substring(0, space).toLowerCase(Locale.ROOT);
            String name = line.substring(space).trim();
            if (name.startsWith("*")) {
                name = name.substring(1);
            }
            if (name.equals(fileName) && isSha256Hex(hash)) {
                return hash;
            }
        }
        return null;
    }

    static boolean isSha256Hex(@NonNull String value) {
        if (value.length() != 64) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) {
                return false;
            }
        }
        return true;
    }

    @NonNull
    public static String sha256(@NonNull File file) throws IOException {
        MessageDigest digest = newSha256();
        try (InputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[16 * 1024];
            int read;
            while ((read = in.read(buf)) != -1) {
                digest.update(buf, 0, read);
            }
        }
        return toHex(digest.digest());
    }

    @NonNull
    public static String sha256(@NonNull byte[] data) {
        return toHex(newSha256().digest(data));
    }

    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String toHex(byte[] bytes) {
        StringBuilder builder = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            builder.append(String.format(Locale.ROOT, "%02x", b));
        }
        return builder.toString();
    }

    public static void checkChecksum(@NonNull File file, @NonNull String expected) throws IOException {
        String actual = sha256(file);
        if (!MessageDigest.isEqual(actual.getBytes(), expected.toLowerCase(Locale.ROOT).getBytes())) {
            throw new IOException("The checksum of the download does not match SHA256SUMS");
        }
    }

    /**
     * Every certificate the APK is signed with must be one of the allowed ones.
     *
     * @param certificates the encoded signing certificates of the APK
     * @param allowed the SHA-256 digests of the allowed certificates, in lower case hex
     */
    public static boolean isSignedByAllowed(@NonNull Collection<byte[]> certificates, @NonNull Set<String> allowed) {
        if (certificates.isEmpty()) {
            return false;
        }
        for (byte[] cert : certificates) {
            if (!allowed.contains(sha256(cert))) {
                return false;
            }
        }
        return true;
    }

    /**
     * The certificates an update may be signed with: the OTP Valid release certificate, and in
     * debug builds also the certificate of the running app.
     */
    @NonNull
    public static Set<String> getAllowedCertificates(@NonNull Context context) {
        Set<String> allowed = new HashSet<>();
        allowed.add(BuildConfig.UPDATE_CERT_SHA256);
        allowed.addAll(UpdateOverrides.getExtraCertificates(context));
        return allowed;
    }

    /**
     * Checks the downloaded APK with the package manager.
     */
    public static void checkApk(@NonNull Context context, @NonNull File apk) throws IOException {
        PackageManager pm = context.getPackageManager();
        int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? PackageManager.GET_SIGNING_CERTIFICATES
                : getLegacySignatureFlag();
        PackageInfo archive = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
        if (archive == null) {
            throw new IOException("The download is not a valid APK");
        }
        if (!context.getPackageName().equals(archive.packageName)) {
            throw new IOException("The download is a different app: " + archive.packageName);
        }

        long installedCode;
        try {
            installedCode = PackageInfoCompat.getLongVersionCode(pm.getPackageInfo(context.getPackageName(), 0));
        } catch (PackageManager.NameNotFoundException e) {
            throw new IOException(e);
        }
        if (PackageInfoCompat.getLongVersionCode(archive) <= installedCode) {
            throw new IOException("The download is not newer than the installed version");
        }

        if (!isSignedByAllowed(getCertificates(archive), getAllowedCertificates(context))) {
            throw new IOException("The download is not signed with the OTP Valid certificate");
        }
    }

    @SuppressWarnings("deprecation")
    private static int getLegacySignatureFlag() {
        return PackageManager.GET_SIGNATURES;
    }

    /**
     * @return the certificates the package is signed with now
     */
    @NonNull
    @SuppressWarnings("deprecation")
    public static List<byte[]> getCertificates(@NonNull PackageInfo info) {
        Signature[] signatures = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (info.signingInfo != null) {
                signatures = info.signingInfo.getApkContentsSigners();
            }
        } else {
            signatures = info.signatures;
        }

        List<byte[]> result = new ArrayList<>();
        if (signatures != null) {
            for (Signature signature : signatures) {
                result.add(signature.toByteArray());
            }
        }
        return result;
    }
}
