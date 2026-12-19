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
