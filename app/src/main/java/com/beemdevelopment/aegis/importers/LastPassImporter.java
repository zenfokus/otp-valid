package com.beemdevelopment.aegis.importers;

import static java.nio.charset.StandardCharsets.UTF_8;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.beemdevelopment.aegis.encoding.Base32;
import com.beemdevelopment.aegis.encoding.EncodingException;
import com.beemdevelopment.aegis.otp.GoogleAuthInfo;
import com.beemdevelopment.aegis.otp.GoogleAuthInfoException;
import com.beemdevelopment.aegis.otp.OtpInfo;
import com.beemdevelopment.aegis.otp.OtpInfoException;
import com.beemdevelopment.aegis.otp.SteamInfo;
import com.beemdevelopment.aegis.otp.TotpInfo;
import com.beemdevelopment.aegis.util.IOUtils;
import com.beemdevelopment.aegis.util.JsonUtils;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.topjohnwu.superuser.io.SuFile;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.simpleflatmapper.csv.CsvParser;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

public class LastPassImporter extends DatabaseImporter {
    public LastPassImporter(Context context) {
        super(context);
    }

    @Override
    protected SuFile getAppPath() {
        throw new UnsupportedOperationException();
    }

    @Override
    protected @NonNull State read(@NonNull InputStream stream, boolean isInternal) throws DatabaseImporterException {
        String contents;
        try {
            contents = new String(IOUtils.readAll(stream), UTF_8);
        } catch (IOException e) {
            throw new DatabaseImporterException(e);
        }

        if (contents.startsWith("\uFEFF")) {
            contents = contents.substring(1);
        }

        try {
            JSONObject json = new JSONObject(contents);
            List<VaultEntry> entries = parseJson(json);
            return new State(entries);
        } catch (JSONException e) {
            try {
                List<VaultEntry> entries = parseCsv(contents);
                return new State(entries);
            } catch (IOException | IllegalArgumentException e2) {
                throw new DatabaseImporterException(e2);
            }
        }
    }

    private static List<VaultEntry> parseJson(JSONObject json) throws JSONException {
        List<VaultEntry> entries = new ArrayList<>();
        JSONArray accounts = json.getJSONArray("accounts");
        for (int i = 0; i < accounts.length(); i++) {
            JSONObject account = accounts.optJSONObject(i);
            if (account == null) {
                continue;
            }

            byte[] secret = decodeSecret(JsonUtils.optString(account, "secret"));
            if (secret == null) {
                continue;
            }

            String issuer = firstNonEmpty(
                    JsonUtils.optString(account, "issuerName"),
                    JsonUtils.optString(account, "originalIssuerName"));
            String name = firstNonEmpty(
                    JsonUtils.optString(account, "userName"),
                    JsonUtils.optString(account, "originalUserName"));
            int digits = account.optInt("digits", OtpInfo.DEFAULT_DIGITS);
            int timeStep = account.optInt("timeStep", TotpInfo.DEFAULT_PERIOD);
            String algorithm = firstNonEmpty(
                    JsonUtils.optString(account, "algorithm"),
                    OtpInfo.DEFAULT_ALGORITHM);

            try {
                TotpInfo info = new TotpInfo(secret, algorithm, digits, timeStep);
                entries.add(new VaultEntry(info, name, issuer));
            } catch (OtpInfoException ignored) {
                // Skip entries with invalid OTP parameters
            }
        }
        return entries;
    }

    private static List<VaultEntry> parseCsv(String contents) throws IOException, DatabaseImporterException {
        List<VaultEntry> entries = new ArrayList<>();
        Iterator<String[]> iterator = CsvParser.separator(',').iterator(contents);
        if (!iterator.hasNext()) {
            throw new DatabaseImporterException("Empty or invalid CSV file");
        }

        String[] headers = iterator.next();
        int totpIndex = findColumnIndex(headers, "totp");
        if (totpIndex < 0) {
            throw new DatabaseImporterException("CSV file does not contain a 'totp' column");
        }
        int nameIndex = findColumnIndex(headers, "name");
        int usernameIndex = findColumnIndex(headers, "username");

        while (iterator.hasNext()) {
            String[] row = iterator.next();
            if (totpIndex >= row.length) {
                continue;
            }
            String totp = row[totpIndex] != null ? row[totpIndex].trim() : "";
            if (totp.isEmpty()) {
                continue;
            }

            String name = nameIndex >= 0 && nameIndex < row.length && row[nameIndex] != null
                    ? row[nameIndex].trim() : "";
            String username = usernameIndex >= 0 && usernameIndex < row.length && row[usernameIndex] != null
                    ? row[usernameIndex].trim() : "";

            VaultEntry entry = parseCsvTotp(totp, name, username);
            if (entry != null) {
                entries.add(entry);
            }
        }
        return entries;
    }

    @Nullable
    private static VaultEntry parseCsvTotp(String totp, String name, String username) {
        try {
            Uri uri = Uri.parse(totp);
            String scheme = uri.getScheme();
            if (scheme == null) {
                byte[] secret = decodeSecret(totp);
                if (secret == null) {
                    return null;
                }
                String entryName = !username.isEmpty() ? username : name;
                String entryIssuer = !username.isEmpty() ? name : "";
                return new VaultEntry(new TotpInfo(secret), entryName, entryIssuer);
            }
            if (Objects.equals(scheme, "steam") && uri.getAuthority() != null) {
                byte[] secret = decodeSecret(uri.getAuthority());
                if (secret == null) {
                    return null;
                }
                String entryName = !username.isEmpty() ? username : (!name.isEmpty() ? name : "Steam account");
                return new VaultEntry(new SteamInfo(secret), entryName, "Steam");
            }

            GoogleAuthInfo info = GoogleAuthInfo.parseUri(uri);
            byte[] secret = info.getOtpInfo().getSecret();
            if (secret == null || secret.length == 0) {
                return null;
            }
            String entryName = !info.getAccountName().isEmpty()
                    ? info.getAccountName()
                    : (!username.isEmpty() ? username : name);
            String entryIssuer = !info.getIssuer().isEmpty() ? info.getIssuer() : name;
            return new VaultEntry(info.getOtpInfo(), entryName, entryIssuer);
        } catch (GoogleAuthInfoException | OtpInfoException e) {
            return null;
        }
    }

    @Nullable
    private static byte[] decodeSecret(@Nullable String rawSecret) {
        if (rawSecret == null) {
            return null;
        }
        String normalized = rawSecret.replaceAll("\\s+", "");
        if (normalized.isEmpty()) {
            return null;
        }
        try {
            byte[] decoded = Base32.decode(normalized);
            return decoded.length > 0 ? decoded : null;
        } catch (EncodingException e) {
            return null;
        }
    }

    private static int findColumnIndex(String[] headers, String target) {
        for (int i = 0; i < headers.length; i++) {
            if (headers[i] != null && headers[i].trim().equalsIgnoreCase(target)) {
                return i;
            }
        }
        return -1;
    }

    private static String firstNonEmpty(@Nullable String primary, @Nullable String fallback) {
        if (primary != null && !primary.trim().isEmpty()) {
            return primary.trim();
        }
        if (fallback != null && !fallback.trim().isEmpty()) {
            return fallback.trim();
        }
        return "";
    }

    public static class State extends DatabaseImporter.State {
        private final List<VaultEntry> _entries;

        public State(List<VaultEntry> entries) {
            super(false);
            _entries = entries;
        }

        @Override
        public @NonNull Result convert() {
            Result result = new Result();
            for (VaultEntry entry : _entries) {
                result.addEntry(entry);
            }
            return result;
        }
    }
}
