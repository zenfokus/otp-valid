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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class OnePasswordImporter extends DatabaseImporter {
    public OnePasswordImporter(Context context) {
        super(context);
    }

    @Override
    protected SuFile getAppPath() {
        throw new UnsupportedOperationException();
    }

    @Override
    protected @NonNull State read(@NonNull InputStream stream, boolean isInternal) throws DatabaseImporterException {
        byte[] bytes;
        try {
            bytes = IOUtils.readAll(stream);
        } catch (IOException e) {
            throw new DatabaseImporterException(e);
        }

        if (isZipArchive(bytes)) {
            bytes = extractExportDataFromZip(bytes);
        }

        String contents = new String(bytes, UTF_8);
        try {
            JSONObject json = new JSONObject(contents);
            List<RawEntry> entries = parse1PuxJson(json);
            return new State(entries);
        } catch (JSONException e) {
            try {
                List<RawEntry> entries = parse1Pif(contents);
                return new State(entries);
            } catch (JSONException e2) {
                throw new DatabaseImporterException(e);
            }
        }
    }

    private static boolean isZipArchive(byte[] bytes) {
        return bytes.length >= 4
                && bytes[0] == 'P'
                && bytes[1] == 'K'
                && (bytes[2] == 3 || bytes[2] == 5);
    }

    private static byte[] extractExportDataFromZip(byte[] zipBytes) throws DatabaseImporterException {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName();
                if (name.equals("export.data") || name.endsWith("/export.data")) {
                    return IOUtils.readAll(zis);
                }
            }
        } catch (IOException e) {
            throw new DatabaseImporterException(e);
        }

        throw new DatabaseImporterException("No export.data found in 1Password archive");
    }

    private static List<RawEntry> parse1PuxJson(JSONObject json) throws JSONException {
        List<RawEntry> entries = new ArrayList<>();
        JSONArray accounts = json.getJSONArray("accounts");
        for (int a = 0; a < accounts.length(); a++) {
            JSONObject account = accounts.getJSONObject(a);
            JSONArray vaults = account.optJSONArray("vaults");
            if (vaults == null) {
                continue;
            }
            for (int v = 0; v < vaults.length(); v++) {
                JSONObject vault = vaults.getJSONObject(v);
                JSONArray items = vault.optJSONArray("items");
                if (items == null) {
                    continue;
                }
                for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.getJSONObject(i);
                    JSONObject overview = item.optJSONObject("overview");
                    String title = overview != null ? JsonUtils.optString(overview, "title") : null;

                    JSONObject details = item.optJSONObject("details");
                    if (details == null) {
                        continue;
                    }
                    JSONArray sections = details.optJSONArray("sections");
                    if (sections == null) {
                        continue;
                    }
                    for (int s = 0; s < sections.length(); s++) {
                        JSONObject section = sections.optJSONObject(s);
                        if (section == null) {
                            continue;
                        }
                        JSONArray fields = section.optJSONArray("fields");
                        if (fields == null) {
                            continue;
                        }
                        for (int f = 0; f < fields.length(); f++) {
                            JSONObject field = fields.optJSONObject(f);
                            if (field == null) {
                                continue;
                            }
                            JSONObject value = field.optJSONObject("value");
                            if (value == null) {
                                continue;
                            }
                            String totp = JsonUtils.optString(value, "totp");
                            if (totp == null || totp.trim().isEmpty()) {
                                totp = JsonUtils.optString(value, "otpauth");
                            }
                            if (totp != null && !totp.trim().isEmpty()) {
                                entries.add(new RawEntry(totp.trim(), title));
                            }
                        }
                    }
                }
            }
        }
        return entries;
    }

    private static List<RawEntry> parse1Pif(String contents) throws JSONException {
        List<RawEntry> entries = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int parsedItems = 0;

        for (String line : contents.split("\\r?\\n")) {
            if (line.startsWith("***")) {
                if (current.length() > 0) {
                    parse1PifItem(new JSONObject(current.toString()), entries);
                    parsedItems++;
                    current.setLength(0);
                }
            } else if (!line.trim().isEmpty()) {
                current.append(line).append('\n');
            }
        }

        if (current.length() > 0) {
            parse1PifItem(new JSONObject(current.toString()), entries);
            parsedItems++;
        }

        if (parsedItems == 0) {
            throw new JSONException("Empty or invalid 1PIF file");
        }
        return entries;
    }

    private static void parse1PifItem(JSONObject item, List<RawEntry> entries) {
        String title = JsonUtils.optString(item, "title");
        JSONObject secureContents = item.optJSONObject("secureContents");
        if (secureContents == null) {
            return;
        }
        JSONArray sections = secureContents.optJSONArray("sections");
        if (sections == null) {
            return;
        }
        for (int s = 0; s < sections.length(); s++) {
            JSONObject section = sections.optJSONObject(s);
            if (section == null) {
                continue;
            }
            JSONArray fields = section.optJSONArray("fields");
            if (fields == null) {
                continue;
            }
            for (int f = 0; f < fields.length(); f++) {
                JSONObject field = fields.optJSONObject(f);
                if (field == null) {
                    continue;
                }
                String value = JsonUtils.optString(field, "v");
                if (value == null || value.trim().isEmpty()) {
                    continue;
                }
                String trimmed = value.trim();
                String fieldName = JsonUtils.optString(field, "n");
                boolean isTotpField = (fieldName != null && fieldName.startsWith("TOTP_"))
                        || trimmed.startsWith("otpauth://");
                if (isTotpField) {
                    entries.add(new RawEntry(trimmed, title));
                }
            }
        }
    }

    private static class RawEntry {
        final String totp;
        final @Nullable String name;

        RawEntry(String totp, @Nullable String name) {
            this.totp = totp;
            this.name = name;
        }
    }

    public static class State extends DatabaseImporter.State {
        private final List<RawEntry> _entries;

        public State(List<RawEntry> entries) {
            super(false);
            _entries = entries;
        }

        @Override
        public @NonNull Result convert() {
            Result result = new Result();

            for (RawEntry raw : _entries) {
                try {
                    result.addEntry(convertEntry(raw));
                } catch (DatabaseImporterEntryException e) {
                    result.addError(e);
                }
            }

            return result;
        }

        private static @NonNull VaultEntry convertEntry(RawEntry raw) throws DatabaseImporterEntryException {
            try {
                Uri uri = Uri.parse(raw.totp);
                String scheme = uri.getScheme();
                if (scheme == null) {
                    byte[] secret = Base32.decode(raw.totp.replaceAll("\\s+", ""));
                    String fallbackName = raw.name != null ? raw.name : "";
                    return new VaultEntry(new TotpInfo(secret), fallbackName, "");
                }
                if (Objects.equals(scheme, "steam") && uri.getAuthority() != null) {
                    byte[] secret = Base32.decode(uri.getAuthority());
                    String name = raw.name != null && !raw.name.isEmpty() ? raw.name : "Steam account";
                    return new VaultEntry(new SteamInfo(secret), name, "Steam");
                }

                GoogleAuthInfo info = GoogleAuthInfo.parseUri(uri);
                if (info.getAccountName().isEmpty() && raw.name != null && !raw.name.isEmpty()) {
                    return new VaultEntry(info.getOtpInfo(), raw.name, info.getIssuer());
                }
                return new VaultEntry(info);
            } catch (GoogleAuthInfoException | OtpInfoException | EncodingException e) {
                throw new DatabaseImporterEntryException(e, raw.totp);
            }
        }
    }
}
