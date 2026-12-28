package com.beemdevelopment.aegis.vault.sync;

import android.net.Uri;
import androidx.core.util.AtomicFile;
import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.crypto.*;
import org.json.JSONObject;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Masterkey-bound storage. Callers must close loaded credentials and wipe input passwords. */
public final class WebDavCredentialStore {
    private static final java.util.concurrent.atomic.AtomicLong revision = new java.util.concurrent.atomic.AtomicLong();
    static long revision() { return revision.get(); }
    private final AtomicFile file;
    public WebDavCredentialStore(Preferences prefs) {
        file = new AtomicFile(new File(prefs.getSyncDirectory(), "webdav-credentials.json"));
    }
    public static final class Credentials implements AutoCloseable {
        public final String user;
        public final char[] password;
        public Credentials(String user, char[] password) { this.user = user; this.password = password.clone(); Arrays.fill(password, '\0'); }
        @Override public void close() { Arrays.fill(password, '\0'); }
    }
    public static String canonicalTarget(Uri uri) throws Exception {
        URI u = new URI(uri.toString()).normalize();
        if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null
                || u.getRawUserInfo() != null || u.getRawFragment() != null) {
            throw new IllegalArgumentException("Invalid WebDAV target");
        }
        return "https://" + u.getHost().toLowerCase(Locale.ROOT)
                + (u.getPort() == -1 || u.getPort() == 443 ? "" : ":" + u.getPort())
                + (u.getRawPath().isEmpty() ? "/" : u.getRawPath())
                + (u.getRawQuery() == null ? "" : "?" + u.getRawQuery());
    }
    private Cipher cipher(MasterKey key, Uri uri, byte[] nonce) throws Exception {
        Objects.requireNonNull(key, "Unlocked masterkey required");
        byte[] raw = key.getBytes();
        try {
            SecretKeySpec secret = new SecretKeySpec(raw, "AES");
            Cipher c = nonce == null ? CryptoUtils.createEncryptCipher(secret)
                    : CryptoUtils.createDecryptCipher(secret, nonce);
            c.updateAAD(canonicalTarget(uri).getBytes(StandardCharsets.UTF_8));
            return c;
        } finally { Arrays.fill(raw, (byte) 0); }
    }
    /** Takes ownership of password, including on failure. No immutable password String. */
    public synchronized void save(Uri uri, MasterKey key, String user, char[] password) throws Exception {
        byte[] plain = null;
        FileOutputStream out = null;
        try {
            byte[] prefix = ("{\"user\":" + JSONObject.quote(user) + ",\"password\":\"").getBytes(StandardCharsets.UTF_8);
            plain = new byte[prefix.length + password.length * 6 + 2];
            System.arraycopy(prefix, 0, plain, 0, prefix.length);
            byte[] hex = "0123456789abcdef".getBytes(StandardCharsets.US_ASCII);
            int pos = prefix.length;
            for (char ch : password) {
                plain[pos++] = '\\'; plain[pos++] = 'u';
                for (int shift = 12; shift >= 0; shift -= 4) { plain[pos++] = hex[(ch >> shift) & 15]; }
            }
            plain[pos++] = '"'; plain[pos] = '}';
            CryptResult encrypted = CryptoUtils.encrypt(plain, cipher(key, uri, null));
            JSONObject json = encrypted.getParams().toJson();
            json.put("v", 1);
            json.put("data", Base64.getEncoder().encodeToString(encrypted.getData()));
            File dir = file.getBaseFile().getParentFile();
            if (!dir.isDirectory() && !dir.mkdirs()) { throw new IOException("Credential directory unavailable"); }
            out = file.startWrite(); out.write(json.toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out); out = null;
            revision.incrementAndGet();
        } finally {
            if (out != null) { file.failWrite(out); }
            if (plain != null) { Arrays.fill(plain, (byte) 0); }
            Arrays.fill(password, '\0');
        }
    }
    public synchronized Credentials load(Uri uri, MasterKey key) throws Exception {
        JSONObject json = new JSONObject(new String(file.readFully(), StandardCharsets.UTF_8));
        if (json.getInt("v") != 1) { throw new IOException("Unsupported credential version"); }
        CryptParameters params = CryptParameters.fromJson(json);
        byte[] plain = CryptoUtils.decrypt(Base64.getDecoder().decode(json.getString("data")),
                cipher(key, uri, params.getNonce()), params).getData();
        char[] password = null;
        try {
            // Password uses fixed-width JSON unicode escapes; only the public username becomes a String.
            int end = plain.length - 2, start = end;
            while (start > 0 && plain[start - 1] != '"') { start--; }
            if ((end - start) % 6 != 0) { throw new IOException("Invalid credentials"); }
            password = new char[(end - start) / 6];
            for (int i = 0; i < password.length; i++) {
                int pos = start + i * 6;
                if (plain[pos] != '\\' || plain[pos + 1] != 'u') { throw new IOException("Invalid credentials"); }
                int value = 0;
                for (int j = 2; j < 6; j++) {
                    int digit = Character.digit((char) plain[pos + j], 16);
                    if (digit < 0) { throw new IOException("Invalid credentials"); }
                    value = value * 16 + digit;
                }
                password[i] = (char) value;
            }
            JSONObject header = new JSONObject(new String(plain, 0, start, StandardCharsets.UTF_8) + "\"}");
            return new Credentials(header.getString("user"), password);
        } finally {
            Arrays.fill(plain, (byte) 0);
            if (password != null) { Arrays.fill(password, '\0'); }
        }
    }
    public synchronized boolean exists() { return file.getBaseFile().exists(); }
    public synchronized void delete() { file.delete(); }
}
