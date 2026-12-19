package com.beemdevelopment.aegis.vault.sync;

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;
import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.encoding.Hex;
import com.beemdevelopment.aegis.vault.*;
import org.json.JSONObject;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

/** Serialized remote IO. Pull application is delegated to the main thread. */
public class VaultSyncManager {
    public interface TargetFactory { SyncTarget create(Uri uri); }
    public interface PullHandler { void apply(RemoteState remote, BooleanSupplier valid, Runnable accepted); }
    private volatile long generation;
    private long pushSequence;
    private volatile String sessionId;
    private long lastPull = -30000;
    private final Preferences prefs;
    private final ExecutorService executor;
    private final TargetFactory factory;
    private final SyncBaseStore store;

    public VaultSyncManager(Context context) {
        this(new Preferences(context), Executors.newSingleThreadExecutor(), uri -> new SafSyncTarget(context, uri));
    }

    VaultSyncManager(Preferences prefs, ExecutorService executor, TargetFactory factory) {
        this.prefs = Objects.requireNonNull(prefs);
        this.executor = executor;
        this.factory = factory;
        store = new SyncBaseStore(prefs);
        sessionId = prefs.getSyncSessionId();
    }

    public synchronized void cancel() { generation++; }

    public void schedulePush(JSONObject snapshot, VaultFileCredentials creds) {
        schedule(snapshot, creds, null, true);
    }

    public synchronized void schedulePull(JSONObject snapshot, VaultFileCredentials creds, PullHandler handler) {
        refreshSession();
        long now = SystemClock.elapsedRealtime();
        if (now - lastPull < 30000 || prefs.getSyncUri() == null) { return; }
        lastPull = now;
        schedule(snapshot, creds, handler, false);
    }

    private synchronized void schedule(JSONObject snapshot, VaultFileCredentials creds, PullHandler handler, boolean push) {
        refreshSession();
        Uri uri = prefs.getSyncUri();
        if (uri == null) { return; }
        if (push) { prefs.setSyncDirty(true); }
        long token = generation;
        long request = push ? ++pushSequence : pushSequence;
        try {
            VaultFileCredentials copy = Objects.requireNonNull(creds, "Encrypted credentials required").clone();
            JSONObject local = new JSONObject(snapshot.toString());
            executor.execute(() -> run(uri, token, request, local, copy, handler, push));
        } catch (Exception e) { fail(uri, token, e); }
    }

    /** Main-thread bridge: each retry captures a fresh local version. */
    public interface CycleHandler {
        default void finished() {}
        java.util.concurrent.CompletableFuture<Snapshot> snapshot(BooleanSupplier valid);
        java.util.concurrent.CompletableFuture<Boolean> apply(Snapshot original,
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

    public static final class IncompleteRemoteException extends IOException {
        public IncompleteRemoteException() { super("Incomplete cloud file; explicit overwrite required"); }
    }

    public void scheduleSync(CycleHandler handler) { scheduleSync(handler, false); }

    public synchronized void scheduleSync(CycleHandler handler, boolean allowRepair) {
        refreshSession();
        Uri uri = prefs.getSyncUri();
        if (uri == null) { return; }
        prefs.setSyncDirty(true);
        long token = generation;
        long request = ++pushSequence;
        executor.execute(() -> {
            try { cycle(uri, token, request, handler, allowRepair); }
            finally { handler.finished(); }
        });
    }

    private void cycle(Uri uri, long token, long request, CycleHandler handler, boolean allowRepair) {
        Exception failure = new IOException("Sync retry limit reached");
        boolean readFailed = false;
        boolean rollbackWritten = false;
        boolean rollbackObserved = false;
        for (int attempt = 0; attempt < 3 && active(uri, token); attempt++) {
            if (rollbackWritten) { break; }
            try {
                Snapshot local = handler.snapshot(() -> active(uri, token)).get();
                if (local == null || !active(uri, token)) { return; }
                VaultFileCredentials creds = local.credentials;
                SyncTarget target = factory.create(uri);
                byte[] remote;
                readFailed = true;
                remote = target.read(); // Never write after a failed read.
                readFailed = false;
                byte[] base = store.current();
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
                if (state.kind == RemoteState.Kind.FAST_FORWARD) {
                    SlotMerger.Result slots = new SlotMerger().merge(
                            VaultFile.fromBytes(base).getHeader().getSlots(), creds.getSlots(),
                            state.file.getHeader().getSlots(), true, state.meta.getSlotsHash());
                    mergedCreds = new VaultFileCredentials(creds.getKey(), slots.getSlots());
                    notice = slots.getNotice();
                }
                if (!new SyncPolicy().checkSlots(mergedCreds.syncable().getSlots()).isAllowed()) {
                    throw new IllegalStateException("Cloud sync blocked by slot policy");
                }
                if (!handler.apply(local, merged.getVaultJson(), mergedCreds,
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
                if (!sha256Hex(remote).equals(sha256Hex(target.read()))) { continue; }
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
                target.write(bytes);
                if (!sha256Hex(bytes).equals(sha256Hex(target.read()))) {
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
            } catch (Exception e) { failure = e; }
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
            lastPull = -30000;
        }
    }

    private boolean active(Uri uri, long token) {
        return token == generation && uri.equals(prefs.getSyncUri())
                && Objects.equals(sessionId, prefs.getSyncSessionId());
    }

    private void run(Uri uri, long token, long request, JSONObject local, VaultFileCredentials creds,
                     PullHandler handler, boolean push) {
        try {
            if (!active(uri, token)) { return; }
            SyncTarget target = factory.create(uri);
            byte[] remote;
            try { remote = target.read(); }
            catch (IOException e) {
                synchronized (SyncBaseStore.class) {
                    if (active(uri, token)) {
                        prefs.setSyncDirty(true);
                        if (push || e instanceof SyncPermissionException
                                || System.currentTimeMillis() - prefs.getSyncLastSuccess() >= 24L * 60 * 60 * 1000) {
                            prefs.setSyncLastResult(new Preferences.BackupResult(e));
                        }
                    }
                }
                return;
            }
            byte[] base = store.current();
            RemoteState state = RemoteState.inspect(remote, base, creds, store);
            if (!active(uri, token)) { return; }
            synchronized (SyncBaseStore.class) {
                if (!active(uri, token)) { return; }
                if (store.migrate(remote, state.meta)) {
                    base = remote;
                    state = RemoteState.inspect(remote, base, creds, store);
                }
                byte[] pending = store.pending();
                if (pending != null && state.kind != RemoteState.Kind.ROLLBACK
                        && sha256Hex(pending).equals(sha256Hex(remote))) {
                    store.commit(remote, state.meta);
                    base = remote;
                    state = RemoteState.inspect(remote, base, creds, store);
                }
            }
            if (state.kind == RemoteState.Kind.ROLLBACK) {
                synchronized (SyncBaseStore.class) {
                    if (active(uri, token)) { prefs.setSyncNotice("rollback"); }
                }
                throw new IllegalStateException("Remote rollback: merge cycle required");
            }
            if (state.kind == RemoteState.Kind.FORK || state.kind == RemoteState.Kind.UNKNOWN) {
                throw new IllegalStateException("Remote divergence: merge cycle required");
            }
            if (!push) {
                if (state.kind == RemoteState.Kind.FAST_FORWARD) {
                    if (!RemoteState.sameLocal(local, creds, base)) {
                        throw new IllegalStateException("Local changes: merge cycle required");
                    }
                    if (!new SyncPolicy().checkSlots(state.file.getHeader().getSlots()).isAllowed()) {
                        throw new IllegalStateException("Remote slots rejected by policy");
                    }
                    final RemoteState acceptedState = state;
                    handler.apply(state, () -> active(uri, token), () -> {
                        synchronized (this) {
                            if (!active(uri, token)) { return; }
                            try {
                                synchronized (SyncBaseStore.class) {
                                    if (!active(uri, token)) { return; }
                                    store.commit(remote, acceptedState.meta);
                                    prefs.setSyncDirty(false);
                                    success(uri, token);
                                    generation++; // Invalidate snapshots captured before this pull.
                                }
                            }
                            catch (IOException e) { fail(uri, token, e); }
                        }
                    });
                } else { success(uri, token); }
                return;
            }
            // A changed remote always needs a pull/merge, even if its ancestry is valid.
            if (state.kind == RemoteState.Kind.FAST_FORWARD) {
                throw new IllegalStateException("Pull required before push");
            }
            if (state.kind == RemoteState.Kind.EMPTY && (base != null || prefs.getSyncBaseHash() != null)) {
                throw new IllegalStateException("Remote unexpectedly empty");
            }
            if (!new SyncPolicy().checkSlots(creds.syncable().getSlots()).isAllowed()) {
                throw new IllegalStateException("Cloud sync blocked by slot policy");
            }
            SyncMeta parent = base == null ? null : RemoteState.metadata(VaultFile.fromBytes(base).getContent(creds));
            SyncMeta next = SyncMeta.next(parent, state.meta,
                    SyncCanonical.slotsHash(creds.syncable().getSlots()),
                    parent == null ? Collections.emptyList() : parent.getTombstones(), System.currentTimeMillis() / 1000);
            byte[] bytes = VaultRepository.encodeForSync(local, next, creds);
            synchronized (SyncBaseStore.class) {
                if (!active(uri, token)) { return; }
                store.stage(bytes);
            }
            // No SAF compare-and-swap exists; narrow the race with a final read.
            if (!sha256Hex(remote).equals(sha256Hex(target.read()))) {
                throw new IOException("Remote changed before write");
            }
            if (!active(uri, token)) { return; }
            target.write(bytes);
            if (!sha256Hex(bytes).equals(sha256Hex(target.read()))) {
                throw new IOException("Read-back mismatch");
            }
            synchronized (this) {
                if (!active(uri, token)) { return; }
                synchronized (SyncBaseStore.class) {
                    if (!active(uri, token)) { return; }
                    store.commit(bytes, next);
                    if (request == pushSequence) { prefs.setSyncDirty(false); }
                    success(uri, token);
                }
            }
        } catch (Exception e) { fail(uri, token, e); }
    }

    private void success(Uri uri, long token) {
        synchronized (SyncBaseStore.class) {
            if (!active(uri, token)) { return; }
            prefs.setSyncLastSuccess(System.currentTimeMillis());
            prefs.setSyncLastResult(new Preferences.BackupResult(null));
        }
    }

    private synchronized void fail(Uri uri, long token, Exception e) {
        synchronized (SyncBaseStore.class) {
            if (active(uri, token)) {
                prefs.setSyncDirty(true);
                prefs.setSyncLastResult(new Preferences.BackupResult(e));
            }
        }
    }

    public static String sha256Hex(byte[] data) {
        try { return Hex.encode(MessageDigest.getInstance("SHA-256").digest(data)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
