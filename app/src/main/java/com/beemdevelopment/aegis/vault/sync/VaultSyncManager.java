package com.beemdevelopment.aegis.vault.sync;

import android.content.Context;
import android.net.Uri;
import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.encoding.Hex;
import com.beemdevelopment.aegis.vault.*;
import org.json.JSONObject;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

/** Serialized remote IO. Pull application is delegated to the main thread. */
public class VaultSyncManager {
    public interface TargetFactory {
        SyncTarget create(Uri uri);
        // Copy any required password before returning; the caller immediately wipes it.
        default SyncTarget create(Uri uri, WebDavCredentialStore.Credentials credentials) {
            if ("https".equals(uri.getScheme())) {
                return new WebDavSyncTarget(uri, credentials.user, credentials.password);
            }
            return create(uri);
        }
    }
    private volatile long generation;
    private long pushSequence;
    private volatile long authPausedRevision = -1;
    private volatile Uri authPausedUri;
    private volatile String sessionId;
    private final Preferences prefs;
    private final ExecutorService executor;
    private final TargetFactory factory;
    private final SyncBaseStore store;

    public VaultSyncManager(Context context) {
        this(new Preferences(context), Executors.newSingleThreadExecutor(), uri -> createTarget(context, uri));
    }

    static SyncTarget createTarget(Context context, Uri uri) {
        if ("content".equals(uri.getScheme())) { return new SafSyncTarget(context, uri); }
        if ("https".equals(uri.getScheme())) {
            // HTTPS requires the credential-aware factory overload.
            throw new UnsupportedOperationException("WebDAV credentials required");
        }
        throw new UnsupportedOperationException("Unsupported sync URI scheme");
    }

    VaultSyncManager(Preferences prefs, ExecutorService executor, TargetFactory factory) {
        this.prefs = Objects.requireNonNull(prefs);
        this.executor = executor;
        this.factory = factory;
        store = new SyncBaseStore(prefs);
        sessionId = prefs.getSyncSessionId();
    }

    public synchronized void cancel() { generation++; authPausedRevision = -1; }

    /** Main-thread bridge: each retry captures a fresh local version. */
    public interface CycleHandler {
        default void finished() {}
        java.util.concurrent.Future<Snapshot> snapshot(BooleanSupplier valid);
        java.util.concurrent.Future<Boolean> apply(Snapshot original,
                JSONObject merged, VaultFileCredentials credentials, BooleanSupplier valid);
    }

    public static final class Snapshot {
        public final JSONObject content;
        public final VaultFileCredentials credentials;
        public final long version;
        public Snapshot(JSONObject content, VaultFileCredentials credentials, long version) {
            this.content = content;
            this.credentials = credentials.clone();
            this.version = version;
        }
    }

    public static final class MissingCloudFileException extends SyncTransportException {
        public MissingCloudFileException() { super("Cloud file missing; explicit recreation required"); }
    }

    public static final class IncompleteRemoteException extends IOException {
        public IncompleteRemoteException() { super("Incomplete cloud file; explicit overwrite required"); }
    }

    public void scheduleSync(CycleHandler handler) { scheduleSync(handler, false); }

    public synchronized void scheduleSync(CycleHandler handler, boolean allowRepair) {
        refreshSession();
        Uri uri = prefs.getSyncUri();
        if (uri == null || (authPausedRevision == WebDavCredentialStore.revision() && Objects.equals(authPausedUri, uri))) { return; }
        prefs.setSyncDirty(true);
        long token = generation;
        long request = ++pushSequence;
        try {
            executor.execute(() -> {
                try { cycle(uri, token, request, handler, allowRepair); }
                catch (Throwable e) { fail(uri, token, e); }
                finally { handler.finished(); }
            });
        } catch (Throwable e) { fail(uri, token, e); handler.finished(); }
    }

    private void cycle(Uri uri, long token, long request, CycleHandler handler, boolean allowRepair) {
        if ((authPausedRevision == WebDavCredentialStore.revision() && Objects.equals(authPausedUri, uri))) { return; }
        Throwable failure = new IOException("Sync retry limit reached");
        boolean readFailed = false;
        boolean rollbackWritten = false;
        boolean rollbackObserved = false;
        for (int attempt = 0; attempt < 3 && active(uri, token); attempt++) {
            if (rollbackWritten) { break; }
            try {
                Snapshot local = handler.snapshot(() -> active(uri, token)).get();
                if (local == null || !active(uri, token)) { return; }
                VaultFileCredentials creds = local.credentials;
                SyncTarget target;
                // Load credentials only after obtaining an unlocked snapshot.
                if ("https".equals(uri.getScheme())) {
                    try (WebDavCredentialStore.Credentials webDav =
                            new WebDavCredentialStore(prefs).load(uri, creds.getKey())) {
                        target = factory.create(uri, webDav);
                    } catch (Exception e) {
                        throw new SyncCredentialException();
                    }
                } else { target = factory.create(uri); }
                byte[] remote;
                readFailed = true;
                SyncTarget.Remote observed = target.read();
                remote = observed.bytes; // Never write after a failed read.
                readFailed = false;
                byte[] base = store.current();
                if (target instanceof WebDavSyncTarget && observed.bytes.length == 0
                        && base != null && !allowRepair) {
                    throw new MissingCloudFileException();
                }
                RemoteState state;
                boolean repair = false;
                try {
                    state = RemoteState.inspect(remote, base, creds, store);
                } catch (VaultFileException | org.json.JSONException e) {
                    // Only malformed outer JSON/Base64 can be our interrupted write.
                    // Authentication, metadata and header failures must never be repaired.
                    if (!incompleteRemote(remote)) { throw e; }
                    byte[] pending = store.pending();
                    if (pending == null && !allowRepair) { throw new IncompleteRemoteException(); }
                    if (pending != null) { RemoteState.inspect(pending, null, creds, store); }
                    state = RemoteState.inspect(base == null ? new byte[0] : base,
                            base, creds, store);
                    repair = true;
                }

                synchronized (SyncBaseStore.class) {
                    if (!active(uri, token)) { return; }
                    if (!repair && store.migrate(remote, state.meta)) {
                        base = remote;
                        state = RemoteState.inspect(remote, base, creds, store);
                    }
                    byte[] pending = store.pending();
                    if (!repair && pending != null && state.kind != RemoteState.Kind.ROLLBACK
                            && sha256Hex(pending).equals(sha256Hex(remote))) {
                        store.commit(remote, state.meta);
                        base = remote;
                        state = RemoteState.inspect(remote, base, creds, store);
                    }
                }
                boolean rollback = state.kind == RemoteState.Kind.ROLLBACK;
                if (rollback && rollbackWritten) { throw new IOException("Provider returns obsolete file"); }
                byte[] mergeBase = state.kind == RemoteState.Kind.FORK ? state.commonSnapshot
                        : state.kind == RemoteState.Kind.UNKNOWN ? null : base;
                JSONObject baseJson = mergeBase == null ? null : VaultFile.fromBytes(mergeBase).getContent(creds);
                JSONObject remoteJson = rollback || repair || state.content == null
                        ? baseJson : state.content;
                if (remoteJson == null) { remoteJson = local.content; }
                JSONObject localJson = new JSONObject(local.content.toString());
                if (base != null) {
                    JSONObject lastBase = VaultFile.fromBytes(base).getContent(creds);
                    MergeResult deletions = new VaultMerger().merge(lastBase, local.content, lastBase,
                            System.currentTimeMillis() / 1000);
                    SyncMeta markers = SyncMeta.next(null, null,
                            SyncCanonical.slotsHash(creds.syncable().getSlots()),
                            deletions.getTombstones(), System.currentTimeMillis() / 1000);
                    localJson.put("sync", markers.toJson());
                }
                MergeResult merged = new VaultMerger().merge(baseJson, localJson, remoteJson,
                        System.currentTimeMillis() / 1000);
                VaultFileCredentials mergedCreds = creds;
                SlotMerger.Notice notice = SlotMerger.Notice.NONE;
                if (state.kind == RemoteState.Kind.FAST_FORWARD || state.kind == RemoteState.Kind.FORK) {
                    SlotMerger.Result slots = new SlotMerger().merge(
                            VaultFile.fromBytes(mergeBase).getHeader().getSlots(), creds.getSlots(),
                            state.file.getHeader().getSlots(), true, state.meta.getSlotsHash());
                    mergedCreds = new VaultFileCredentials(creds.getKey(), slots.getSlots());
                    notice = slots.getNotice();
                }
                if (notice == SlotMerger.Notice.REMOTE_REJECTED
                        || (state.kind == RemoteState.Kind.UNKNOWN && state.file != null
                        && !SyncCanonical.slotsHash(creds.syncable().getSlots()).equals(
                                SyncCanonical.slotsHash(state.file.getHeader().getSlots())))) {
                    prefs.setSyncNotice("slots_rejected");
                    throw new IllegalStateException("Unresolved remote password changes");
                }
                if (!new SyncPolicy().checkSlots(mergedCreds.syncable().getSlots()).isAllowed()) {
                    throw new IllegalStateException("Cloud sync blocked by slot policy");
                }
                if (!handler.apply(local, merged.isLocalChanged() ? merged.getVaultJson() : local.content, mergedCreds,
                        () -> active(uri, token)).get()) { continue; }
                if (!active(uri, token)) { return; }
                synchronized (SyncBaseStore.class) {
                    if (!active(uri, token)) { return; }
                    prefs.setSyncConflicts(merged.getConflictCount());
                    if (rollback) {
                        int count = prefs.getSyncRollbacks() + (rollbackObserved ? 0 : 1);
                        rollbackObserved = true;
                        prefs.setSyncRollbacks(count);
                        prefs.setSyncNotice(count >= 3 ? "provider_old" : "rollback");
                    } else { prefs.setSyncRollbacks(0); }
                    if (!rollback && notice == SlotMerger.Notice.PASSWORD_CHANGED_ON_BOTH_DEVICES) {
                        prefs.setSyncNotice("password_both");
                    } else if (notice == SlotMerger.Notice.REMOTE_REJECTED) {
                        prefs.setSyncNotice("slots_rejected");
                    }
                }
                boolean slotsChanged = state.file == null || !SyncCanonical.slotsHash(
                        mergedCreds.syncable().getSlots()).equals(
                        SyncCanonical.slotsHash(state.file.getHeader().getSlots()));
                boolean tombstonesChanged = state.meta == null || !SyncCanonical.equal(
                        SyncMeta.next(null, null, SyncCanonical.slotsHash(mergedCreds.syncable().getSlots()), merged.getTombstones(), System.currentTimeMillis() / 1000).toJson().getJSONArray("tombstones"),
                        state.meta.toJson().getJSONArray("tombstones"));
                if (!repair && state.kind == RemoteState.Kind.UNCHANGED
                        && !merged.isRemoteChanged() && !slotsChanged && !tombstonesChanged) {
                    if (!Objects.equals(observed.tag, target.read().tag)) { continue; }
                    Snapshot latest = handler.snapshot(() -> active(uri, token)).get();
                    if (latest == null || latest.version != local.version
                            || !SyncCanonical.hash(latest.content).equals(SyncCanonical.hash(local.content))
                            || !SyncCanonical.slotsHash(latest.credentials.syncable().getSlots()).equals(
                                    SyncCanonical.slotsHash(mergedCreds.syncable().getSlots()))) { continue; }
                    synchronized (this) {
                        if (!active(uri, token)) { return; }
                        if (request == pushSequence) { prefs.setSyncDirty(false); }
                        success(uri, token);
                    }
                    return;
                }
                SyncMeta parent = base == null ? null : RemoteState.metadata(VaultFile.fromBytes(base).getContent(creds));
                SyncMeta next = SyncMeta.next(parent, rollback ? null : state.meta,
                        SyncCanonical.slotsHash(mergedCreds.syncable().getSlots()),
                        merged.getTombstones(), System.currentTimeMillis() / 1000);
                byte[] bytes = VaultRepository.encodeForSync(merged.getVaultJson(), next, mergedCreds);
                synchronized (SyncBaseStore.class) {
                    if (!active(uri, token)) { return; }
                    store.stage(bytes);
                }
                if (!active(uri, token)) { return; }
                if (rollback) { rollbackWritten = true; }
                target.write(bytes, observed.tag);
                if (!sha256Hex(bytes).equals(sha256Hex(target.read().bytes))) {
                    throw new IOException("Read-back mismatch");
                }
                Snapshot latest = handler.snapshot(() -> active(uri, token)).get();
                boolean unchanged = latest != null
                        && SyncCanonical.hash(latest.content).equals(SyncCanonical.hash(merged.getVaultJson()))
                        && SyncCanonical.slotsHash(latest.credentials.syncable().getSlots()).equals(
                                SyncCanonical.slotsHash(mergedCreds.syncable().getSlots()));
                synchronized (this) {
                    synchronized (SyncBaseStore.class) {
                        if (!active(uri, token)) { return; }
                        store.commit(bytes, next);
                        if (request == pushSequence && unchanged) { prefs.setSyncDirty(false); }
                        success(uri, token);
                    }
                }
                return;
            } catch (SyncAuthException | SyncTransportException e) { fail(uri, token, e); return;
            } catch (SyncConflictException e) { rollbackWritten = false; failure = e; continue;
            } catch (Throwable e) { failure = e; if (e instanceof Error) { break; } }
        }
        if (readFailed && failure instanceof IOException && !(failure instanceof SyncPermissionException)
                && System.currentTimeMillis() - prefs.getSyncLastSuccess() < 24L * 60 * 60 * 1000) { return; }
        fail(uri, token, failure);
    }

    private static boolean incompleteRemote(byte[] bytes) {
        try {
            JSONObject outer = new JSONObject(new String(bytes, java.nio.charset.StandardCharsets.UTF_8));
            // Validate outer format separately; decrypted JSON errors are not repairable.
            if (outer.opt("db") instanceof String) {
                try { com.beemdevelopment.aegis.encoding.Base64.decode(outer.getString("db")); }
                catch (com.beemdevelopment.aegis.encoding.EncodingException e) { return true; }
            }
            return false;
        } catch (org.json.JSONException e) { return true; }
    }

    private void refreshSession() {
        if (!Objects.equals(sessionId, prefs.getSyncSessionId())) {
            generation++;
            sessionId = prefs.getSyncSessionId();
        }
    }

    private boolean active(Uri uri, long token) {
        return token == generation && uri.equals(prefs.getSyncUri())
                && Objects.equals(sessionId, prefs.getSyncSessionId());
    }

    private void success(Uri uri, long token) {
        synchronized (SyncBaseStore.class) {
            if (!active(uri, token)) { return; }
            prefs.setSyncLastSuccess(System.currentTimeMillis());
            prefs.setSyncLastResult(new Preferences.BackupResult(null));
        }
    }

    private synchronized void fail(Uri uri, long token, Throwable e) {
        synchronized (SyncBaseStore.class) {
            if (active(uri, token)) {
                if (e instanceof SyncAuthException) { authPausedUri = uri; authPausedRevision = WebDavCredentialStore.revision(); }
                prefs.setSyncDirty(true);
                prefs.setSyncLastResult(Preferences.BackupResult.syncFailure(e));
            }
        }
    }

    public static String sha256Hex(byte[] data) {
        try { return Hex.encode(MessageDigest.getInstance("SHA-256").digest(data)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
