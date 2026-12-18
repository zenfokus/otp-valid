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
import org.simpleflatmapper.csv.CsvParser;
import org.simpleflatmapper.lightningcsv.Row;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class ProtonPassImporter extends DatabaseImporter {
    private static final String PGP_ARMOR_HEADER = "-----BEGIN PGP MESSAGE-----";

    public ProtonPassImporter(Context context) {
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
            bytes = extractJsonFromZip(bytes);
        }

        String contents = new String(bytes, UTF_8);
        String trimmed = contents.trim();
        if (trimmed.startsWith(PGP_ARMOR_HEADER)) {
            throw new DatabaseImporterException("PGP-encrypted Proton Pass exports are not supported");
        }

        try {
            JSONObject json = new JSONObject(contents);
            List<RawEntry> entries = parseJson(json);
            return new State(entries);
        } catch (JSONException e) {
            try {
                List<RawEntry> entries = parseCsv(contents);
                return new State(entries);
            } catch (IOException | IllegalArgumentException e2) {
                throw new DatabaseImporterException(e2);
            }
        }
    }

    private static boolean isZipArchive(byte[] bytes) {
        return bytes.length >= 4
                && bytes[0] == 'P'
                && bytes[1] == 'K'
                && (bytes[2] == 3 || bytes[2] == 5);
    }

    private static byte[] extractJsonFromZip(byte[] zipBytes) throws DatabaseImporterException {
        byte[] fallbackJson = null;
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName();
                if (name.endsWith(".pgp")) {
                    throw new DatabaseImporterException("PGP-encrypted Proton Pass exports are not supported");
                }
                if (name.equals("data.json") || name.endsWith("/data.json")) {
                    return IOUtils.readAll(zis);
                }
                if (fallbackJson == null && name.endsWith(".json")) {
                    fallbackJson = IOUtils.readAll(zis);
                }
            }
        } catch (IOException e) {
            throw new DatabaseImporterException(e);
        }

        if (fallbackJson != null) {
            return fallbackJson;
        }
        throw new DatabaseImporterException("No data.json found in Proton Pass archive");
    }

    private static List<RawEntry> parseJson(JSONObject json) throws JSONException {
        List<RawEntry> entries = new ArrayList<>();
        JSONObject vaults = json.getJSONObject("vaults");
        Iterator<String> vaultKeys = vaults.keys();
        while (vaultKeys.hasNext()) {
            String vaultKey = vaultKeys.next();
            JSONObject vault = vaults.getJSONObject(vaultKey);
            JSONArray items = vault.optJSONArray("items");
            if (items == null) {
                continue;
            }
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.getJSONObject(i);
                JSONObject data = item.optJSONObject("data");
                if (data == null) {
                    continue;
                }

                JSONObject metadata = data.optJSONObject("metadata");
                String name = metadata != null ? JsonUtils.optString(metadata, "name") : null;

                JSONObject content = data.optJSONObject("content");
                if (content != null) {
                    String totpUri = JsonUtils.optString(content, "totpUri");
                    if (totpUri != null && !totpUri.trim().isEmpty()) {
                        entries.add(new RawEntry(totpUri.trim(), name));
                    }
                }

                JSONArray extraFields = data.optJSONArray("extraFields");
                if (extraFields != null) {
                    for (int j = 0; j < extraFields.length(); j++) {
                        JSONObject field = extraFields.optJSONObject(j);
                        if (field == null || !"totp".equals(JsonUtils.optString(field, "type"))) {
                            continue;
                        }
                        JSONObject fieldData = field.optJSONObject("data");
                        String extraTotp = fieldData != null ? JsonUtils.optString(fieldData, "totpUri") : null;
                        if (extraTotp != null && !extraTotp.trim().isEmpty()) {
                            entries.add(new RawEntry(extraTotp.trim(), name));
                        }
                    }
                }
            }
        }
        return entries;
    }

    private static List<RawEntry> parseCsv(String contents) throws IOException, DatabaseImporterException {
        List<RawEntry> entries = new ArrayList<>();
        Iterator<Row> rowIterator = CsvParser.separator(',').rowIterator(contents);
        boolean hasRows = false;
        while (rowIterator.hasNext()) {
            hasRows = true;
            Row row = rowIterator.next();
            String totp = row.get("totp");
            if (totp != null && !totp.trim().isEmpty()) {
                String name = row.get("name");
                entries.add(new RawEntry(totp.trim(), name));
            }
        }
        if (!hasRows) {
            throw new DatabaseImporterException("Empty or invalid CSV file");
        }
        return entries;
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
