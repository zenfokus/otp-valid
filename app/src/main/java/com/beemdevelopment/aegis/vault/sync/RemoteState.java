package com.beemdevelopment.aegis.vault.sync;

import com.beemdevelopment.aegis.vault.*;
import org.json.JSONObject;
import org.json.JSONException;
import java.io.IOException;
import java.util.UUID;

/** Decrypt before trusting ancestry or header slots. No remote writes. */
public final class RemoteState {
    public enum Kind { EMPTY, UNCHANGED, FAST_FORWARD, ROLLBACK, FORK, UNKNOWN }
    public final Kind kind;
    public final JSONObject content;
    public final SyncMeta meta;
    public final VaultFile file;
    public final byte[] commonSnapshot;

    private RemoteState(Kind kind, JSONObject content, SyncMeta meta, VaultFile file, byte[] common) {
        this.kind = kind; this.content = content; this.meta = meta; this.file = file; commonSnapshot = common;
    }

    public static RemoteState inspect(byte[] remote, byte[] base, VaultFileCredentials creds,
                                      SyncBaseStore store) throws VaultFileException, JSONException, IOException, VaultException {
        if (remote.length == 0) { return new RemoteState(Kind.EMPTY, null, null, null, null); }
        VaultFile file = VaultFile.fromBytes(remote);
        if (!file.isEncrypted()) { throw new IllegalStateException("Unencrypted remote vault"); }
        JSONObject content;
        try { content = file.getContent(creds); }
        catch (VaultFileException e) {
            for (Throwable cause = e; cause != null; cause = cause.getCause()) {
                if (cause instanceof javax.crypto.BadPaddingException) {
                    throw new IllegalStateException("Cloud file belongs to another vault (GCM authentication failed)", e);
                }
            }
            throw e;
        }
        Vault.fromJson(content); // Validate the entire vault, even when its byte hash is unchanged.
        SyncMeta meta = metadata(content);
        if (meta != null && !meta.getSlotsHash().equals(SyncCanonical.slotsHash(file.getHeader().getSlots()))) {
            throw new IllegalStateException("Remote header authentication failed");
        }
        Kind kind = Kind.UNKNOWN;
        byte[] common = null;
        if (base != null) {
            if (VaultSyncManager.sha256Hex(remote).equals(VaultSyncManager.sha256Hex(base))) {
                kind = Kind.UNCHANGED;
            } else {
                SyncMeta b = metadata(VaultFile.fromBytes(base).getContent(creds));
                if (b != null && meta != null) {
                    if (meta.getAncestors().contains(b.getId())) { kind = Kind.FAST_FORWARD; }
                    else if (b.getAncestors().contains(meta.getId()) || b.getId().equals(meta.getId())) {
                        kind = Kind.ROLLBACK;
                    } else {
                        for (UUID id : b.getAncestors()) {
                            if (meta.getAncestors().contains(id)) {
                                if (store != null && (common = store.snapshot(id)) != null) {
                                    RemoteState snapshot = inspect(common, null, creds, null);
                                    if (snapshot.meta == null || !id.equals(snapshot.meta.getId())) {
                                        throw new IOException("Common snapshot identity mismatch");
                                    }
                                    kind = Kind.FORK;
                                    break;
                                }
                            }
                        }
                    }
                }
            }
        }
        return new RemoteState(kind, content, meta, file, common);
    }

    public static SyncMeta metadata(JSONObject content) throws JSONException {
        return content.has("sync") ? SyncMeta.fromJson(content.getJSONObject("sync")) : null;
    }

    public static boolean sameLocal(JSONObject local, VaultFileCredentials creds, byte[] base) throws Exception {
        if (base == null) { return false; }
        VaultFile file = VaultFile.fromBytes(base);
        JSONObject content = file.getContent(creds);
        content.remove("sync");
        return SyncCanonical.hash(local).equals(SyncCanonical.hash(content))
                && SyncCanonical.slotsHash(creds.syncable().getSlots())
                .equals(SyncCanonical.slotsHash(file.getHeader().getSlots()));
    }
}
