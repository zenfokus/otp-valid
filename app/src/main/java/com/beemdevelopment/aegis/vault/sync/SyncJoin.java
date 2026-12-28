package com.beemdevelopment.aegis.vault.sync;

import android.net.Uri;
import android.os.Looper;
import androidx.core.util.AtomicFile;
import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.crypto.CryptoUtils;
import com.beemdevelopment.aegis.crypto.MasterKey;
import com.beemdevelopment.aegis.ui.tasks.PasswordSlotDecryptTask;
import com.beemdevelopment.aegis.vault.*;
import com.beemdevelopment.aegis.vault.slots.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import javax.crypto.SecretKey;

/** B7a bridge. Prepare on a worker; commit on main. URI permissions belong to the caller.
 * Password ownership transfers to prepare/importCloud: the supplied array is always wiped.
 * Prepared objects are detached, and commit rejects edits made while preparing.
 */
public final class SyncJoin {
    private SyncJoin() {}

    public interface Action { void run() throws Exception; }

    public static final class Prepared {
        private final JSONObject original, merged;
        private final VaultFileCredentials oldCredentials, credentials;
        private final byte[] remote;
        private final boolean sameVault;
        private final int conflicts;
        private Prepared(JSONObject original, VaultFileCredentials oldCredentials,
                         JSONObject merged, VaultFileCredentials credentials, byte[] remote,
                         boolean sameVault, int conflicts) throws Exception {
            this.original = original == null ? null : new JSONObject(original.toString());
            this.oldCredentials = oldCredentials == null ? null : oldCredentials.clone();
            this.merged = new JSONObject(merged.toString());
            this.credentials = credentials.clone();
            this.remote = remote.clone();
            this.sameVault = sameVault;
            this.conflicts = conflicts;
        }
        public boolean isSameVault() { return sameVault; }
        public int getConflictCount() { return conflicts; }
        public int getDiscardedCount() { return 0; }
        public JSONObject getContents() throws Exception { return new JSONObject(merged.toString()); }
    }

    public static Prepared prepare(byte[] remote, JSONObject local,
                                   VaultFileCredentials localCredentials, char[] password) throws Exception {
        try {
            if (local == null || localCredentials == null) {
                throw new IllegalArgumentException("Encrypted local vault required");
            }
            return prepareInternal(remote.clone(), new JSONObject(local.toString()),
                    localCredentials.clone(), password);
        } finally { if (password != null) { Arrays.fill(password, '\0'); } }
    }

    /** New-device interface: no existing vault; exact imported bytes become the initial base. */
    public static Prepared importCloud(byte[] remote, char[] password) throws Exception {
        try { return prepareInternal(remote.clone(), null, null, password); }
        finally { if (password != null) { Arrays.fill(password, '\0'); } }
    }

    private static Prepared prepareInternal(byte[] remote, JSONObject local,
            VaultFileCredentials old, char[] password) throws Exception {
        VaultFile file = VaultFile.fromBytes(remote);
        if (!file.isEncrypted()) { throw new IllegalArgumentException("Encrypted remote vault required"); }
        SlotList slots = file.getHeader().getSlots();
        // Bound slot cost before attempting any remote KDF. Authenticate the full header below.
        if (!new SyncPolicy().checkSlots(slots).isAllowed()) {
            throw new IllegalStateException("Remote slots rejected by sync policy");
        }
        boolean same = false;
        if (old != null) {
            try { file.getContent(old); same = true; }
            catch (VaultFileException e) {
                boolean authentication = false;
                for (Throwable cause = e; cause != null; cause = cause.getCause()) {
                    authentication |= cause instanceof javax.crypto.BadPaddingException;
                }
                if (!authentication) { throw e; }
            }
        }
        VaultFileCredentials credentials = same ? old : new VaultFileCredentials(
                unlock(slots, password), slots.syncable());
        RemoteState state = RemoteState.inspect(remote, null, credentials, null);
        if (!same && state.meta == null) {
            throw new IllegalStateException("Authenticated slots hash required for join");
        }
        if (same && !SyncCanonical.slotsHash(old.syncable().getSlots()).equals(
                SyncCanonical.slotsHash(slots))) {
            // B6b: UNKNOWN must not acknowledge unrelated password changes.
            throw new IllegalStateException("Unresolved remote password changes");
        }
        JSONObject merged = state.content;
        int conflicts = 0;
        if (local != null) {
            JSONObject filtered = new JSONObject(local.toString());
            if (!same) { alignLocalDuplicates(filtered, state.content); }
            MergeResult result = new VaultMerger().merge(null, filtered, state.content,
                    System.currentTimeMillis() / 1000);
            merged = result.getVaultJson();
            conflicts = result.getConflictCount();
        }
        return new Prepared(local, old, merged, credentials, remote, same, conflicts);
    }

    private static MasterKey unlock(SlotList slots, char[] password) throws Exception {
        if (password == null) { throw new IllegalArgumentException("Cloud password required"); }
        for (PasswordSlot slot : slots.findAll(PasswordSlot.class)) {
            SecretKey key = slot.deriveKey(password);
            try { return PasswordSlotDecryptTask.decryptPasswordSlot(slot, key); }
            catch (SlotIntegrityException e) {
                // Match the unlock task's legacy encoding fallback, without repairing header slots:
                // repairs would invalidate the authenticated slots_hash.
                byte[] legacy = CryptoUtils.toBytesOld(password);
                try {
                    if (!slot.isRepaired() && legacy.length > 64) {
                        try { return PasswordSlotDecryptTask.decryptPasswordSlot(slot, slot.deriveKey(legacy)); }
                        catch (SlotIntegrityException ignored) { }
                    }
                } finally { Arrays.fill(legacy, (byte) 0); }
            }
        }
        char[] normalized = RecoveryUnlockHelper.normalizeRecoveryInput(password);
        try {
            if (!Arrays.equals(password, normalized)) {
                for (PasswordSlot slot : slots.findAll(PasswordSlot.class)) {
                    if (!slot.isRecovery()) { continue; }
                    try { return PasswordSlotDecryptTask.decryptPasswordSlot(slot, slot.deriveKey(normalized)); }
                    catch (SlotIntegrityException ignored) { }
                }
            }
        } finally { Arrays.fill(normalized, '\0'); }
        throw new IllegalArgumentException("Cloud password rejected");
    }

    private static void alignLocalDuplicates(JSONObject local, JSONObject remote) throws Exception {
        JSONArray entries = local.getJSONArray("entries"), others = remote.getJSONArray("entries");
        java.util.Set<String> remoteIds = new java.util.HashSet<>();
        for (int i = 0; i < others.length(); i++) { remoteIds.add(others.getJSONObject(i).getString("uuid")); }
        java.util.Set<String> used = new java.util.HashSet<>();
        for (int i = 0; i < entries.length(); i++) { used.add(entries.getJSONObject(i).getString("uuid")); }
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.getJSONObject(i);
            if (remoteIds.contains(entry.getString("uuid"))) { continue; }
            for (int j = 0; j < others.length(); j++) {
                JSONObject other = others.getJSONObject(j);
                String id = other.getString("uuid");
                if (!used.contains(id) && entry.getString("name").equals(other.getString("name"))
                        && entry.getString("issuer").equals(other.getString("issuer"))
                        && entry.getString("type").equals(other.getString("type"))
                        && SyncCanonical.equal(entry.getJSONObject("info"), other.getJSONObject("info"))) {
                    used.remove(entry.getString("uuid"));
                    entry.put("uuid", id); used.add(id); break;
                }
            }
        }
    }

    /** Local commit boundary. Failures after replaceAndSave are reported, never rolled back.
     * Backup callback must snapshot the old repository; cleanup clears the device keystore.
     */
    public static File commit(Prepared prepared, VaultRepository repository, Preferences prefs,
                              Uri uri, Action backup, Action cleanup, Runnable schedule) throws Exception {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            throw new IllegalStateException("Join commit requires main thread");
        }
        if (uri == null) { throw new IllegalArgumentException("Sync URI required"); }
        if (!new SyncPolicy().checkSlots(prepared.credentials.syncable().getSlots()).isAllowed()) {
            throw new IllegalStateException("Sync policy rejected join");
        }
        if (prepared.original == null) {
            if (repository != null) { throw new IllegalStateException("Import requires a new device"); }
            throw new IllegalArgumentException("Use commitImport for a new device");
        }
        if (!SyncCanonical.equal(prepared.original, repository.snapshotForSync())
                || !SyncCanonical.slotsHash(prepared.oldCredentials.getSlots()).equals(
                        SyncCanonical.slotsHash(repository.getCredentials().getSlots()))) {
            throw new IllegalStateException("Local vault changed during join");
        }
        if (uri.equals(prefs.getSyncUri())) {
            throw new IllegalStateException("Already connected; use normal sync");
        }
        WebDavCredentialStore credentialStore = new WebDavCredentialStore(prefs);
        WebDavCredentialStore.Credentials webDav = credentialStore.exists() && sameOrigin(prefs.getSyncUri(), uri)
                ? credentialStore.load(prefs.getSyncUri() == null ? uri : prefs.getSyncUri(),
                        prepared.oldCredentials.getKey()) : null;
        try {
            File recovery = saveRecovery(prepared, prefs);
            if (prefs.isBackupsEnabled()) { backup.run(); }
            synchronized (SyncBaseStore.class) {
                prefs.setSyncUri(null);
                new SyncBaseStore(prefs).resetTracking();
            }
            repository.replaceAndSave(prepared.merged, prepared.credentials);
            afterCommit(prepared, prefs, uri, cleanup, () -> {}, false);
            if (webDav != null && "https".equals(uri.getScheme())) {
                credentialStore.save(uri, prepared.credentials.getKey(), webDav.user, webDav.password);
            }
            try { schedule.run(); } catch (Exception e) { prefs.setSyncLastResult(Preferences.BackupResult.syncFailure(e)); }
            return recovery;
        } finally { if (webDav != null) { webDav.close(); } }
    }

    static boolean sameOrigin(Uri oldTarget, Uri newTarget) {
        if (oldTarget == null) { return false; }
        try {
            java.net.URI a = new java.net.URI(oldTarget.toString());
            java.net.URI b = new java.net.URI(newTarget.toString());
            return a.getScheme() != null && a.getScheme().equalsIgnoreCase(b.getScheme())
                    && a.getHost() != null && a.getHost().equalsIgnoreCase(b.getHost())
                    && (a.getPort() == -1 ? 443 : a.getPort())
                        == (b.getPort() == -1 ? 443 : b.getPort());
        } catch (java.net.URISyntaxException e) { return false; }
    }

    public static VaultRepository commitImport(Prepared prepared, android.content.Context context,
            Preferences prefs, Uri uri, Runnable schedule) throws Exception {
        if (Looper.myLooper() != Looper.getMainLooper() || prepared.original != null
                || VaultRepository.fileExists(context) || uri == null) {
            throw new IllegalStateException("Import requires an uninitialized device on main");
        }
        if (!new SyncPolicy().checkSlots(prepared.credentials.getSlots()).isAllowed()) {
            throw new IllegalStateException("Sync policy rejected import");
        }
        VaultRepository repository = new VaultRepository(context, new Vault(), prepared.credentials);
        synchronized (SyncBaseStore.class) {
            prefs.setSyncUri(null);
            new SyncBaseStore(prefs).resetTracking();
        }
        repository.replaceAndSave(prepared.merged, prepared.credentials);
        afterCommit(prepared, prefs, uri, () -> {}, schedule, true);
        return repository;
    }

    /** Consumes transient WebDAV credentials supplied by the join UI. */
    public static File commit(Prepared prepared, VaultRepository repository, Preferences prefs,
            Uri uri, Action backup, Action cleanup, Runnable schedule,
            WebDavCredentialStore.Credentials webDav) throws Exception {
        try {
            File recovery = commit(prepared, repository, prefs, uri, backup, cleanup, () -> {});
            new WebDavCredentialStore(prefs).save(uri, prepared.credentials.getKey(),
                    webDav.user, webDav.password);
            schedule.run();
            return recovery;
        } finally { webDav.close(); }
    }

    /** Consumes transient new-device WebDAV credentials, even when import fails. */
    public static VaultRepository commitImport(Prepared prepared, android.content.Context context,
            Preferences prefs, Uri uri, Runnable schedule,
            WebDavCredentialStore.Credentials webDav) throws Exception {
        try {
            VaultRepository repository = commitImport(prepared, context, prefs, uri, () -> {});
            new WebDavCredentialStore(prefs).save(uri, prepared.credentials.getKey(),
                    webDav.user, webDav.password);
            schedule.run();
            return repository;
        } finally { webDav.close(); }
    }

    private static File saveRecovery(Prepared prepared, Preferences prefs) throws Exception {
        File dir = prefs.getSyncDirectory();
        if (!dir.isDirectory() && !dir.mkdirs()) { throw new IOException("Cannot create recovery directory"); }
        File path = File.createTempFile("pre-join-" + System.currentTimeMillis() + "-", ".json", dir);
        AtomicFile atomic = new AtomicFile(path);
        VaultFile file = new VaultFile();
        file.setContent(prepared.original, prepared.oldCredentials);
        FileOutputStream out = null;
        try {
            out = atomic.startWrite(); out.write(file.toBytes()); atomic.finishWrite(out); out = null;
            JSONObject recovered = VaultFile.fromBytes(atomic.readFully()).getContent(prepared.oldCredentials);
            Vault.fromJson(recovered);
            if (!SyncCanonical.equal(prepared.original, recovered)) {
                throw new IOException("Recovery verification failed");
            }
            return path;
        } catch (Exception e) {
            if (out != null) { atomic.failWrite(out); }
            atomic.delete(); throw e;
        }
    }

    private static void afterCommit(Prepared prepared, Preferences prefs, Uri uri,
            Action cleanup, Runnable schedule, boolean imported) {
        prefs.setSyncDirty(true);
        Exception warning = null;
        try {
            synchronized (SyncBaseStore.class) {
                SyncBaseStore store = new SyncBaseStore(prefs);
                prefs.setSyncUri(uri);
                prefs.setSyncConflicts(prepared.conflicts);
                prefs.setSyncLastSuccess(0);
                prefs.setSyncNotice(null);
                if (imported) { store.commit(prepared.remote, RemoteState.metadata(
                        VaultFile.fromBytes(prepared.remote).getContent(prepared.credentials))); }
            }
        } catch (Exception e) { warning = e; }
        if (!prepared.sameVault && !imported) {
            try { cleanup.run(); }
            catch (Exception e) { warning = e; prefs.setSyncNotice("join_cleanup_failed"); }
        }
        try { schedule.run(); }
        catch (Exception e) { warning = e; }
        if (warning != null) {
            prefs.setSyncDirty(true);
            prefs.setSyncLastResult(Preferences.BackupResult.syncFailure(warning));
        }
    }
}
