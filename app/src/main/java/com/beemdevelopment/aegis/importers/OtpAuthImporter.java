package com.beemdevelopment.aegis.importers;

import android.content.Context;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.importers.otpauth.BinaryPlist;
import com.beemdevelopment.aegis.importers.otpauth.KeyedArchive;
import com.beemdevelopment.aegis.importers.otpauth.RNCryptor;
import com.beemdevelopment.aegis.otp.HotpInfo;
import com.beemdevelopment.aegis.otp.OtpInfo;
import com.beemdevelopment.aegis.otp.OtpInfoException;
import com.beemdevelopment.aegis.otp.TotpInfo;
import com.beemdevelopment.aegis.ui.dialogs.Dialogs;
import com.beemdevelopment.aegis.util.IOUtils;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.beemdevelopment.aegis.vault.VaultGroup;
import com.topjohnwu.superuser.io.SuFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Imports backups (.otpauthdb) and single account exports (.otpauth) of OTP Auth for iOS.
 *
 * The file format is documented by the MIT licensed decrypt-otpauth-files project
 * (https://github.com/CooperRS/decrypt-otpauth-files, Copyright (c) 2017 Roland Moers).
 * This is an independent implementation based on that description.
 */
public class OtpAuthImporter extends DatabaseImporter {
    private static final String BACKUP_OUTER_KEY = "Authenticator";
    private static final String ACCOUNT_OUTER_KEY = "OTPAuth";

    private static final int TYPE_HOTP = 1;
    private static final int TYPE_TOTP = 2;

    public OtpAuthImporter(Context context) {
        super(context);
    }

    @Override
    protected SuFile getAppPath() {
        throw new UnsupportedOperationException();
    }

    @Override
    protected State read(InputStream stream, boolean isInternal) throws DatabaseImporterException {
        byte[] data;
        try {
            data = IOUtils.readAll(stream);
        } catch (IOException e) {
            throw new DatabaseImporterException(e);
        }

        Map<?, ?> backup = readOuter(data, BACKUP_OUTER_KEY);
        if (backup != null) {
            return new EncryptedState(backup, false);
        }
        Map<?, ?> account = readOuter(data, ACCOUNT_OUTER_KEY);
        if (account != null) {
            return new EncryptedState(account, true);
        }
        throw new DatabaseImporterException("Not an OTP Auth backup or account file");
    }

    private static Map<?, ?> readOuter(byte[] data, String keyString) {
        if (data.length == 0 || data.length % 16 != 0) {
            return null;
        }
        try {
            byte[] key = sha256(keyString.getBytes(StandardCharsets.UTF_8));
            byte[] plist = aesCbcDecrypt(key, new byte[16], data);
            Object archive = KeyedArchive.decode(plist);
            if (archive instanceof Map && ((Map<?, ?>) archive).get("Version") instanceof Number) {
                return (Map<?, ?>) archive;
            }
        } catch (GeneralSecurityException | BinaryPlist.PlistException e) {
            return null;
        }
        return null;
    }

    static byte[] aesCbcDecrypt(byte[] key, byte[] iv, byte[] data) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
        return cipher.doFinal(data);
    }

    private static byte[] sha256(byte[] data) {
        return digest("SHA-256", data);
    }

    private static byte[] digest(String algorithm, byte[] data) {
        try {
            return MessageDigest.getInstance(algorithm).digest(data);
        } catch (GeneralSecurityException e) {
            throw new RuntimeException(e);
        }
    }

    public static class EncryptedState extends DatabaseImporter.State {
        private final Map<?, ?> _outer;
        private final boolean _isSingleAccount;

        private EncryptedState(Map<?, ?> outer, boolean isSingleAccount) {
            super(true);
            _outer = outer;
            _isSingleAccount = isSingleAccount;
        }

        public DecryptedState decrypt(char[] password) throws DatabaseImporterException {
            double version = ((Number) _outer.get("Version")).doubleValue();
            String dataKey = _isSingleAccount ? "Data" : "WrappedData";
            byte[] wrapped = getBytes(_outer, dataKey);
            if (wrapped == null) {
                throw new DatabaseImporterException("Missing encrypted data");
            }

            byte[] plain;
            boolean saltScheme = _isSingleAccount ? version == 1.1 : version == 1.0;
            boolean rnCryptorScheme = _isSingleAccount ? version == 1.2 : version == 1.1;
            try {
                if (rnCryptorScheme) {
                    plain = RNCryptor.decrypt(wrapped, password);
                } else if (saltScheme) {
                    plain = decryptSaltScheme(wrapped, password);
                } else {
                    throw new DatabaseImporterException(String.format("Unsupported OTP Auth file version: %s", version));
                }
            } catch (RNCryptor.RNCryptorException e) {
                throw new DatabaseImporterException(e);
            }

            try {
                return new DecryptedState(KeyedArchive.decode(plain), _isSingleAccount);
            } catch (BinaryPlist.PlistException e) {
                throw new DatabaseImporterException(e);
            }
        }

        private byte[] decryptSaltScheme(byte[] wrapped, char[] password) throws DatabaseImporterException {
            Object salt = _outer.get("Salt");
            Object ivSource = _outer.get("IV");
            if (!(salt instanceof String) || ivSource == null) {
                throw new DatabaseImporterException("Missing salt or IV");
            }
            byte[] ivBytes = ivSource instanceof byte[]
                    ? (byte[]) ivSource
                    : String.valueOf(ivSource).getBytes(StandardCharsets.UTF_8);
            byte[] iv = Arrays.copyOf(digest("SHA-1", ivBytes), 16);

            byte[] keyMaterial = (salt + "-" + new String(password)).getBytes(StandardCharsets.UTF_8);
            byte[] key = sha256(keyMaterial);
            Arrays.fill(keyMaterial, (byte) 0);
            try {
                return aesCbcDecrypt(key, iv, wrapped);
            } catch (GeneralSecurityException e) {
                throw new DatabaseImporterException("Wrong password or damaged file");
            } finally {
                Arrays.fill(key, (byte) 0);
            }
        }

        @Override
        public void decrypt(Context context, DecryptListener listener) {
            Dialogs.showPasswordInputDialog(context, R.string.enter_password_otpauth_message, password -> {
                try {
                    listener.onStateDecrypted(decrypt(password));
                } catch (DatabaseImporterException e) {
                    listener.onError(e);
                }
            }, dialog -> listener.onCanceled());
        }
    }

    public static class DecryptedState extends DatabaseImporter.State {
        private final Object _archive;
        private final boolean _isSingleAccount;

        private DecryptedState(Object archive, boolean isSingleAccount) {
            super(false);
            _archive = archive;
            _isSingleAccount = isSingleAccount;
        }

        @Override
        public Result convert() throws DatabaseImporterException {
            Result result = new Result();
            if (!(_archive instanceof Map)) {
                throw new DatabaseImporterException("Unexpected archive contents");
            }
            Map<?, ?> root = (Map<?, ?>) _archive;

            if (_isSingleAccount) {
                addAccount(result, root, null);
                return result;
            }

            Object folders = root.get("Folders");
            if (!(folders instanceof List)) {
                throw new DatabaseImporterException("Backup contains no folders");
            }
            for (Object folderObj : (List<?>) folders) {
                if (!(folderObj instanceof Map)) {
                    continue;
                }
                Map<?, ?> folder = (Map<?, ?>) folderObj;
                Object name = folder.get("name");
                List<?> accounts = folder.get("accounts") instanceof List ? (List<?>) folder.get("accounts") : Collections.emptyList();

                VaultGroup group = null;
                if (name instanceof String && !((String) name).trim().isEmpty() && !accounts.isEmpty()) {
                    group = findGroup(result, ((String) name).trim());
                    if (group == null) {
                        group = new VaultGroup(((String) name).trim());
                        result.addGroup(group);
                    }
                }

                for (Object account : accounts) {
                    if (account instanceof Map) {
                        addAccount(result, (Map<?, ?>) account, group);
                    }
                }
            }
            return result;
        }

        private static VaultGroup findGroup(Result result, String name) {
            for (VaultGroup group : result.getGroups()) {
                if (group.getName().equals(name)) {
                    return group;
                }
            }
            return null;
        }

        private static void addAccount(Result result, Map<?, ?> account, VaultGroup group) {
            try {
                VaultEntry entry = convertAccount(account);
                if (group != null) {
                    entry.addGroup(group.getUUID());
                }
                result.addEntry(entry);
            } catch (DatabaseImporterEntryException e) {
                result.addError(e);
            }
        }

        private static VaultEntry convertAccount(Map<?, ?> account) throws DatabaseImporterEntryException {
            String label = getString(account, "label");
            String issuer = getString(account, "issuer");
            String description = describe(issuer, label);
            try {
                byte[] secret = getBytes(account, "secret");
                if (secret == null || secret.length == 0) {
                    throw new DatabaseImporterException("Missing secret");
                }
                String algorithm = convertAlgorithm(getInt(account, "algorithm", 1));
                int digits = getInt(account, "digits", OtpInfo.DEFAULT_DIGITS);

                OtpInfo info;
                int type = getInt(account, "type", TYPE_TOTP);
                switch (type) {
                    case TYPE_HOTP:
                        info = new HotpInfo(secret, algorithm, digits, getLong(account, "counter", 0));
                        break;
                    case TYPE_TOTP:
                        info = new TotpInfo(secret, algorithm, digits, getInt(account, "period", TotpInfo.DEFAULT_PERIOD));
                        break;
                    default:
                        throw new DatabaseImporterException(String.format("Unsupported OTP type: %d", type));
                }

                return new VaultEntry(info, label == null ? "" : label, issuer == null ? "" : issuer);
            } catch (DatabaseImporterException | OtpInfoException e) {
                throw new DatabaseImporterEntryException(e, description);
            }
        }

        private static String convertAlgorithm(int algorithm) throws DatabaseImporterException {
            switch (algorithm) {
                case 0:
                case 1:
                    return "SHA1";
                case 2:
                    return "SHA256";
                case 3:
                    return "SHA512";
                case 4:
                    throw new DatabaseImporterException("MD5 is not supported");
                default:
                    throw new DatabaseImporterException(String.format("Unsupported algorithm: %d", algorithm));
            }
        }

        private static String describe(String issuer, String label) {
            List<String> parts = new ArrayList<>();
            if (issuer != null && !issuer.isEmpty()) {
                parts.add(issuer);
            }
            if (label != null && !label.isEmpty()) {
                parts.add(label);
            }
            return String.join(" / ", parts);
        }
    }

    private static String getString(Map<?, ?> map, String key) {
        Object value = map.get(key);
        return value instanceof String ? (String) value : null;
    }

    private static byte[] getBytes(Map<?, ?> map, String key) {
        Object value = map.get(key);
        return value instanceof byte[] ? (byte[]) value : null;
    }

    private static int getInt(Map<?, ?> map, String key, int def) {
        Object value = map.get(key);
        return value instanceof Number ? ((Number) value).intValue() : def;
    }

    private static long getLong(Map<?, ?> map, String key, long def) {
        Object value = map.get(key);
        return value instanceof Number ? ((Number) value).longValue() : def;
    }
}
