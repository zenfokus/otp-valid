package com.beemdevelopment.aegis.vault.sync;

import static org.junit.Assert.*;
import android.content.Context;
import android.net.Uri;
import androidx.test.core.app.ApplicationProvider;
import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.crypto.*;
import com.beemdevelopment.aegis.vault.*;
import com.beemdevelopment.aegis.vault.slots.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.LooperMode(org.robolectric.annotation.LooperMode.Mode.PAUSED)
public class VaultSyncManagerTest {
    private Preferences prefs;
    private SyncBaseStore store;
    private FakeSyncTarget target;
    private VaultSyncManager manager;
    private VaultFileCredentials creds;
    private JSONObject local;
    private int applied;
    private Context context;

    @Before public void setup() throws Exception {
        context = ApplicationProvider.getApplicationContext();
        prefs = new Preferences(context);
        prefs.clearSyncState();
        prefs.setSyncUri(Uri.parse("content://sync/vault"));
        store = new SyncBaseStore(prefs);
        target = new FakeSyncTarget();
        manager = new VaultSyncManager(prefs, new DirectExecutor(), uri -> target);
        creds = credentials();
        local = new Vault().toJson();
    }

    private static VaultFileCredentials credentials() throws Exception {
        VaultFileCredentials creds = new VaultFileCredentials();
        PasswordSlot slot = new PasswordSlot();
        SCryptParameters params = new SCryptParameters(CryptoUtils.CRYPTO_SCRYPT_N_NEW,
                CryptoUtils.CRYPTO_SCRYPT_r, CryptoUtils.CRYPTO_SCRYPT_p, CryptoUtils.generateSalt());
        SecretKey key = slot.deriveKey("correct-horse-battery-staple".toCharArray(), params);
        Cipher cipher = CryptoUtils.createEncryptCipher(key);
        slot.setKey(creds.getKey(), cipher);
        creds.getSlots().add(slot);
        return creds;
    }

    private SyncMeta next(SyncMeta parent) throws Exception {
        return SyncMeta.next(parent, null, SyncCanonical.slotsHash(creds.syncable().getSlots()),
                Collections.emptyList(), 1);
    }
    private byte[] bytes(JSONObject content, SyncMeta meta) throws Exception {
        return VaultRepository.encodeForSync(content, meta, creds);
    }
    private SyncMeta base() throws Exception {
        SyncMeta meta = next(null);
        target.stored = bytes(local, meta);
        store.commit(target.stored, meta);
        return meta;
    }
    private void blocked() {
        assertEquals(0, target.writes);
        assertTrue(prefs.isSyncDirty());
        assertFalse(prefs.getSyncLastResult().isSuccessful());
    }
    private RemoteState inspect() throws Exception {
        return RemoteState.inspect(target.stored, store.current(), creds, store);
    }

    @Test public void ringKeepsThreeAndPendingIsEncrypted() throws Exception {
        SyncMeta meta = base();
        for (int i = 0; i < 5; i++) { meta = next(meta); store.commit(bytes(local, meta), meta); }
        assertEquals(3, prefs.getSyncDirectory().listFiles((dir, name) -> name.endsWith(".json")).length);
        store.stage(target.stored); assertArrayEquals(target.stored, store.pending());
    }

    @Test public void clearSyncStateRemovesAllFilesAndPrefs() throws Exception {
        base(); store.stage(target.stored); prefs.setSyncNotice("rollback"); prefs.setSyncConflicts(2); prefs.setSyncLastSuccess(42);
        prefs.clearSyncState(); assertFalse(prefs.getSyncDirectory().exists()); assertNull(prefs.getSyncBaseId());
        assertNull(prefs.getSyncBaseHash()); assertNull(prefs.getSyncNotice()); assertEquals(0, prefs.getSyncLastSuccess());
        assertEquals(0, prefs.getSyncConflicts()); assertNull(prefs.getSyncUri());
    }

    @Test public void syncableKeepsAllPasswordsBackupStillFilters() throws Exception {
        PasswordSlot regular = (PasswordSlot) creds.getSlots().iterator().next();
        PasswordSlot backup = new PasswordSlot(); backup.setIsBackup(true);
        PasswordSlot recovery = new PasswordSlot(); recovery.setIsRecovery(true);
        creds.getSlots().add(backup); creds.getSlots().add(recovery);
        assertNotNull(creds.syncable().getSlots().getByUUID(regular.getUUID()));
        assertFalse(creds.exportable().getSlots().has(regular.getUUID()));
        assertEquals(3, creds.syncable().getSlots().findAll(PasswordSlot.class).size());
    }
    @Test public void repositoryExportContainsSyncAndAllPasswordSlots() throws Exception {
        PasswordSlot backup = (PasswordSlot) credentials().getSlots().iterator().next(); backup.setIsBackup(true);
        PasswordSlot recovery = (PasswordSlot) credentials().getSlots().iterator().next(); recovery.setIsRecovery(true);
        creds.getSlots().add(backup); creds.getSlots().add(recovery);
        VaultRepository repository = new VaultRepository(context, new Vault(), creds);
        SyncMeta meta = next(null);
        VaultFile exported = VaultFile.fromBytes(repository.exportForSync(meta, creds));
        assertEquals(3, exported.getHeader().getSlots().findAll(PasswordSlot.class).size());
        assertEquals(meta.getId(), RemoteState.metadata(exported.getContent(creds)).getId());
        java.io.ByteArrayOutputStream normal = new java.io.ByteArrayOutputStream(); repository.export(normal);
        assertEquals(2, VaultFile.fromBytes(normal.toByteArray()).getHeader().getSlots().findAll(PasswordSlot.class).size());
    }

    private final List<Runnable> cycles = new ArrayList<>();
    private void drainCycle() throws Exception {
        Thread worker = new Thread(cycles.remove(0));
        worker.start();
        long deadline = System.currentTimeMillis() + 10000;
        while (worker.isAlive() && System.currentTimeMillis() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            worker.join(10);
        }
        assertFalse("Cycle hung", worker.isAlive());
    }

    private VaultManager prepareManagerPull() throws Exception {
        SyncMeta b = base();
        JSONObject remote = new JSONObject(local.toString()).put("icons_optimized", false);
        target.stored = bytes(remote, next(b));
        manager = new VaultSyncManager(prefs, new DirectExecutor() {
            @Override public void execute(Runnable r) { cycles.add(r); }
        }, uri -> target);
        VaultManager vaults = new VaultManager(context, null);
        org.robolectric.util.ReflectionHelpers.setField(vaults, "_sync", manager);
        vaults.loadFrom(VaultFile.fromBytes(store.current()), creds);
        return vaults;
    }
    @Test public void actualPullSavesVaultAndNotifiesList() throws Exception {
        VaultManager vaults = prepareManagerPull();
        int[] notifications = {0}; vaults.registerSyncListener(() -> notifications[0]++);
        drainCycle();
        assertFalse(vaults.getVault().areIconsOptimized()); assertTrue(notifications[0] >= 1);
        assertArrayEquals(target.stored, store.current()); assertEquals(1, target.writes);
        assertFalse(VaultRepository.readVaultFile(context).getContent(creds).getBoolean("icons_optimized"));
    }
    @Test public void actualPullPreservesEditsMadeWhileReading() throws Exception {
        VaultManager vaults = prepareManagerPull();
        VaultRepository original = vaults.getVault(); original.setIconsOptimized(false);
        drainCycle();
        assertSame(original, vaults.getVault()); assertFalse(vaults.getVault().areIconsOptimized());
    }
    @Test public void actualPullDoesNotUnlockLockedVault() throws Exception {
        VaultManager vaults = prepareManagerPull(); vaults.lock(false);
        drainCycle();
        assertFalse(vaults.isVaultLoaded()); assertFalse(Arrays.equals(target.stored, store.current()));
    }
    @Test public void actualPullCancelledWhenTargetChanges() throws Exception {
        VaultManager vaults = prepareManagerPull(); VaultRepository original = vaults.getVault();
        prefs.setSyncUri(Uri.parse("content://sync/other"));
        drainCycle();
        assertSame(original, vaults.getVault());
    }

    private void cycle(java.util.function.BooleanSupplier accept) {
        manager.scheduleSync(new VaultSyncManager.CycleHandler() {
            public CompletableFuture<VaultSyncManager.Snapshot> snapshot(java.util.function.BooleanSupplier valid) {
                return CompletableFuture.completedFuture(valid.getAsBoolean()
                        ? new VaultSyncManager.Snapshot(local, creds, 0) : null);
            }
            public CompletableFuture<Boolean> apply(VaultSyncManager.Snapshot original, JSONObject merged,
                    VaultFileCredentials credentials, java.util.function.BooleanSupplier valid) {
                applied++;
                boolean ok = valid.getAsBoolean() && accept.getAsBoolean();
                if (ok) { local = merged; creds = credentials; }
                return CompletableFuture.completedFuture(ok);
            }
        });
    }
    @Test public void cycleInitialWriteReadsAndCommits() throws Exception {
        cycle(() -> true);
        assertEquals(1, target.writes); assertTrue(target.reads >= 3);
        assertArrayEquals(target.stored, store.current()); assertFalse(prefs.isSyncDirty());
    }
    @Test public void cycleThreeLocalRacesLeaveDirty() {
        cycle(() -> false);
        assertEquals(3, applied); assertEquals(0, target.writes); assertTrue(prefs.isSyncDirty());
    }
    @Test public void cycleLockDuringApplyNeverWrites() {
        cycle(() -> { manager.cancel(); return true; });
        assertEquals(0, target.writes); assertTrue(prefs.isSyncDirty());
    }
    @Test public void cycleRollbackRewritesOnce() throws Exception {
        SyncMeta b = base(); byte[] old = target.stored;
        SyncMeta newer = next(b); store.commit(bytes(local, newer), newer); target.stored = old;
        cycle(() -> true);
        assertEquals(1, target.writes); assertEquals("rollback", prefs.getSyncNotice());
        assertArrayEquals(target.stored, store.current());
    }
    @Test public void cycleInterruptedWriteRepairsPending() throws Exception {
        base(); local.put("icons_optimized", false); target.corruptWrite = true; cycle(() -> true);
        assertTrue(prefs.isSyncDirty()); assertNotNull(store.pending());
        target.corruptWrite = false; cycle(() -> true);
        assertFalse(prefs.isSyncDirty()); assertNull(store.pending());
        assertArrayEquals(target.stored, store.current());
    }
    @Test public void cycleRemoteRaceRetriesWithoutBlindWrite() throws Exception {
        base(); target.changeOnSecondRead = true; cycle(() -> true);
        assertEquals(0, target.writes); assertTrue(prefs.isSyncDirty());
    }

    @Test public void cycleForeignKeyNeverWrites() throws Exception {
        VaultFileCredentials foreign = credentials();
        SyncMeta meta = SyncMeta.next(null, null, SyncCanonical.slotsHash(foreign.syncable().getSlots()),
                Collections.emptyList(), 1);
        target.stored = VaultRepository.encodeForSync(local, meta, foreign);
        cycle(() -> true); blocked(); assertEquals(0, applied);
    }
    @Test public void cycleTamperedHeaderNeverWritesEvenWithPending() throws Exception {
        base(); store.stage(target.stored);
        JSONObject envelope = VaultFile.fromBytes(target.stored).toJson();
        envelope.getJSONObject("header").put("slots", credentials().getSlots().toJson());
        target.stored = envelope.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        cycle(() -> true); blocked(); assertEquals(0, applied);
    }
    @Test public void cycleIncompleteWithoutPendingRequiresExplicitAction() {
        target.stored = new byte[]{'{'}; cycle(() -> true);
        blocked(); assertEquals(3, target.reads);
        assertTrue(prefs.getSyncLastResult().getError().contains("IncompleteRemoteException"));
    }
    @Test public void cycleReadFailureNeverWritesAndDefersOfflineNotice() {
        prefs.setSyncLastSuccess(System.currentTimeMillis());
        target.readException = new IOException("offline"); cycle(() -> true);
        assertEquals(0, target.writes); assertTrue(prefs.isSyncDirty());
        assertNull(prefs.getSyncLastResult()); assertEquals(3, target.reads);
    }
    @Test public void cycleLocalRaceRecapturesAndSucceeds() {
        cycle(() -> applied > 1);
        assertEquals(2, applied); assertEquals(1, target.writes); assertFalse(prefs.isSyncDirty());
    }
    @Test public void cycleRollbackReadbackFailureWritesOnlyOnce() throws Exception {
        SyncMeta b = base(); byte[] old = target.stored;
        SyncMeta newer = next(b); store.commit(bytes(local, newer), newer); target.stored = old;
        target.afterWrite = () -> target.stored = old;
        cycle(() -> true);
        assertEquals(1, target.writes); assertTrue(prefs.isSyncDirty());
        assertEquals(1, prefs.getSyncRollbacks());
    }
    @Test public void cycleValidRemoteRaceRestartsMerge() throws Exception {
        SyncMeta b = base();
        byte[] changed = bytes(new JSONObject(local.toString()).put("icons_optimized", false), next(b));
        target.onRead = () -> { if (target.reads == 2) { target.stored = changed; } };
        cycle(() -> true);
        assertEquals(1, target.writes); assertEquals(2, applied);
        assertFalse(local.getBoolean("icons_optimized"));
        assertArrayEquals(target.stored, store.current());
    }
    @Test public void cycleEditAfterApplyRemainsDirty() throws Exception {
        base(); local.put("icons_optimized", false); target.afterWrite = () -> {
            try { local.put("icons_optimized", true); }
            catch (JSONException e) { throw new RuntimeException(e); }
        };
        cycle(() -> true);
        assertTrue(prefs.isSyncDirty()); assertTrue(local.getBoolean("icons_optimized"));
        assertArrayEquals(target.stored, store.current());
    }

    @Test public void actualCycleRejectsLocalVersionChangedDuringRead() throws Exception {
        VaultManager vaults = prepareManagerPull();
        target.onRead = () -> {
            if (target.reads != 1) { return; }
            CountDownLatch changed = new CountDownLatch(1);
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                try { vaults.getVault().setIconsOptimized(false); vaults.save(); }
                catch (Exception e) { throw new RuntimeException(e); }
                finally { changed.countDown(); }
            });
            try { assertTrue(changed.await(5, TimeUnit.SECONDS)); }
            catch (InterruptedException e) { throw new RuntimeException(e); }
        };
        drainCycle();
        assertFalse(vaults.getVault().areIconsOptimized());
        assertTrue(target.reads >= 4); assertEquals(1, target.writes);
    }
    @Test public void cycleDeletionProducesAuthenticatedTombstone() throws Exception {
        local = VaultMergerTest.vault(VaultMergerTest.entry(1)); base();
        local = new Vault().toJson(); cycle(() -> true);
        JSONObject written = VaultFile.fromBytes(target.stored).getContent(creds);
        assertEquals(0, written.getJSONArray("entries").length());
        assertEquals(VaultMergerTest.id(1), RemoteState.metadata(written).getTombstones().get(0).uuid.toString());
    }
    @Test public void cycleConflictUpdatesCardCount() throws Exception {
        local = VaultMergerTest.vault(VaultMergerTest.entry(1)); SyncMeta b = base();
        JSONObject remote = new JSONObject(local.toString());
        remote.getJSONArray("entries").getJSONObject(0).put("note", "remote");
        target.stored = bytes(remote, next(b));
        local.getJSONArray("entries").getJSONObject(0).put("note", "local");
        cycle(() -> true);
        assertEquals(1, prefs.getSyncConflicts()); assertEquals(2, local.getJSONArray("entries").length());
    }
    @Test public void cycleBothPasswordChangesKeepBothAndNotify() throws Exception {
        SyncMeta b = base(); VaultFileCredentials original = creds;
        SlotList remoteSlots = new SlotList(); remoteSlots.add(credentials().getSlots().iterator().next());
        VaultFileCredentials remoteCreds = new VaultFileCredentials(original.getKey(), remoteSlots);
        SyncMeta remoteMeta = SyncMeta.next(b, null, SyncCanonical.slotsHash(remoteSlots), Collections.emptyList(), 1);
        target.stored = VaultRepository.encodeForSync(local, remoteMeta, remoteCreds);
        SlotList localSlots = new SlotList(); localSlots.add(credentials().getSlots().iterator().next());
        creds = new VaultFileCredentials(original.getKey(), localSlots);
        cycle(() -> true);
        assertEquals(2, creds.getSlots().findAll(PasswordSlot.class).size());
        assertEquals("password_both", prefs.getSyncNotice()); assertFalse(prefs.isSyncDirty());
    }

    @Test public void cycleOlderCompletionCannotClearNewRequestDirty() {
        List<Runnable> queued = new ArrayList<>();
        manager = new VaultSyncManager(prefs, new DirectExecutor() {
            public void execute(Runnable r) { queued.add(r); }
        }, uri -> target);
        cycle(() -> true);
        target.afterWrite = () -> cycle(() -> true);
        queued.remove(0).run();
        assertEquals(1, queued.size()); assertTrue(prefs.isSyncDirty());
        assertEquals(1, target.writes);
    }

    @Test public void idleCycleKeepsBytesRevisionAndLocalVault() throws Exception {
        SyncMeta before = base(); byte[] original = target.stored;
        cycle(() -> true);
        assertEquals(0, target.writes); assertArrayEquals(original, target.stored);
        assertEquals(before.getRev(), inspect().meta.getRev()); assertFalse(prefs.isSyncDirty());
    }
    @Test public void restoredBackupEntrySurvivesNextCycle() throws Exception {
        JSONObject backup = VaultMergerTest.vault(VaultMergerTest.entry(1));
        local = backup; base(); local = new Vault().toJson(); cycle(() -> true);
        local = backup; cycle(() -> true);
        assertEquals(1, local.getJSONArray("entries").length());
        assertTrue(inspect().meta.getTombstones().isEmpty());
    }
    @Test public void missingRemoteMetadataIsRollback() throws Exception {
        base(); VaultFile file = new VaultFile(); file.setContent(local, creds); target.stored = file.toBytes();
        assertEquals(RemoteState.Kind.ROLLBACK, inspect().kind);
    }
    @Test public void unrelatedEqualRevisionIsRollback() throws Exception {
        base(); target.stored = bytes(local, next(null));
        assertEquals(RemoteState.Kind.ROLLBACK, inspect().kind);
    }
    @Test public void workerErrorsBecomeSafeResultAndSyncCanBeDisabled() {
        target.onRead = () -> { throw new StackOverflowError("SECRET"); };
        cycle(() -> true); blocked();
        assertFalse(prefs.getSyncLastResult().getError().contains("SECRET"));
        prefs.clearSyncState(); assertNull(prefs.getSyncUri());
    }

    @Test public void forkUsesCommonPasswordSlots() throws Exception {
        SyncMeta common = base();
        SlotList replacement = new SlotList(); replacement.add(credentials().getSlots().iterator().next());
        VaultFileCredentials remoteCreds = new VaultFileCredentials(creds.getKey(), replacement);
        SyncMeta branch = next(common); store.commit(bytes(local, branch), branch);
        SyncMeta remote = SyncMeta.next(common, null, SyncCanonical.slotsHash(replacement), Collections.emptyList(), 1);
        target.stored = VaultRepository.encodeForSync(local, remote, remoteCreds);
        assertEquals(RemoteState.Kind.FORK, inspect().kind);
        cycle(() -> true);
        assertEquals(SyncCanonical.slotsHash(replacement), SyncCanonical.slotsHash(creds.getSlots()));
        assertFalse(prefs.isSyncDirty());
    }
    @Test public void unknownPasswordChangeBlocksWithoutAcknowledgingRemote() throws Exception {
        SyncMeta b = base();
        SlotList replacement = new SlotList(); replacement.add(credentials().getSlots().iterator().next());
        VaultFileCredentials remoteCreds = new VaultFileCredentials(creds.getKey(), replacement);
        SyncMeta unrelated = SyncMeta.next(null, null, SyncCanonical.slotsHash(replacement), Collections.emptyList(), 1);
        SyncMeta remote = SyncMeta.next(unrelated, null, SyncCanonical.slotsHash(replacement), Collections.emptyList(), 1);
        target.stored = VaultRepository.encodeForSync(local, remote, remoteCreds);
        assertEquals(RemoteState.Kind.UNKNOWN, inspect().kind);
        cycle(() -> true); blocked();
        assertEquals(b.getId().toString(), prefs.getSyncBaseId());
        assertEquals("slots_rejected", prefs.getSyncNotice());
    }
    @Test public void syncResultsNeverPersistExceptionText() {
        prefs.setSyncLastResult(new Preferences.BackupResult(new IOException("SECRET")));
        assertFalse(prefs.getSyncLastResult().getError().contains("SECRET"));
    }

    @Test public void actualIdleCycleDoesNotSaveOrBackup() throws Exception {
        base();
        manager = new VaultSyncManager(prefs, new DirectExecutor() {
            public void execute(Runnable r) { cycles.add(r); }
        }, uri -> target);
        int[] calls = {0, 0};
        VaultManager vaults = new VaultManager(context, null) {
            @Override public void save() { calls[0]++; }
            @Override public void scheduleBackup() { calls[1]++; }
        };
        org.robolectric.util.ReflectionHelpers.setField(vaults, "_sync", manager);
        prefs.setIsBackupsEnabled(true);
        try {
            vaults.loadFrom(VaultFile.fromBytes(store.current()), creds);
            VaultRepository original = vaults.getVault();
            drainCycle();
            assertSame(original, vaults.getVault());
            assertEquals(0, calls[0]); assertEquals(0, calls[1]);
            assertEquals(0, target.writes); assertFalse(prefs.isSyncDirty());
        } finally { prefs.setIsBackupsEnabled(false); }
    }
    @Test public void outOfMemoryBecomesErrorCard() {
        target.onRead = () -> { throw new OutOfMemoryError("SECRET"); };
        cycle(() -> true); blocked();
        assertTrue(prefs.getSyncLastResult().getError().contains("OutOfMemoryError"));
        assertFalse(prefs.getSyncLastResult().getError().contains("SECRET"));
    }

    @Test public void rejectedSlotsNeverBecomeAcknowledgedAncestor() throws Exception {
        SyncMeta b = base();
        SlotList empty = new SlotList();
        VaultFileCredentials remoteCreds = new VaultFileCredentials(creds.getKey(), empty);
        SyncMeta remote = SyncMeta.next(b, null, SyncCanonical.slotsHash(empty), Collections.emptyList(), 1);
        VaultFile file = new VaultFile();
        file.setContent(new JSONObject(local.toString()).put("sync", remote.toJson()), remoteCreds);
        target.stored = file.toBytes();
        cycle(() -> true); blocked();
        assertEquals(b.getId().toString(), prefs.getSyncBaseId());
        assertEquals("slots_rejected", prefs.getSyncNotice());
    }

    @Test public void authReadFailsImmediatelyEvenAfterRecentSuccess() {
        prefs.setSyncLastSuccess(System.currentTimeMillis());
        target.readException = new SyncAuthException("unauthorized");
        cycle(() -> true);
        assertEquals(1, target.reads); assertEquals(0, target.writes);
        assertTrue(prefs.isSyncDirty()); assertNotNull(prefs.getSyncLastResult());
    }
    @Test public void authWriteFailsWithoutRetry() throws Exception {
        target.writeException = new SyncAuthException("unauthorized");
        cycle(() -> true);
        assertEquals(1, target.writeAttempts); assertEquals(1, applied);
        assertNotNull(prefs.getSyncLastResult()); assertNull(store.current());
    }
    @Test public void conflictWriteMergesFreshRemote() throws Exception {
        SyncMeta b = base(); local.put("icons_optimized", false);
        byte[] changed = bytes(new JSONObject(local.toString()), next(b));
        target.beforeWrite = () -> { target.stored = changed; target.beforeWrite = null; };
        cycle(() -> true);
        assertEquals(2, applied); assertEquals(2, target.writeAttempts);
        assertEquals(1, target.writes); assertFalse(prefs.isSyncDirty());
        assertArrayEquals(target.stored, store.current());
    }
    @Test public void webDavConcurrentWriterMergesWithoutLoss() throws Exception {
        local = VaultMergerTest.vault(VaultMergerTest.entry(1));
        SyncMeta b = base();
        JSONObject remoteEdit = new JSONObject(local.toString());
        remoteEdit.getJSONArray("entries").getJSONObject(0).put("note", "remote");
        local.getJSONArray("entries").getJSONObject(0).put("note", "local");
        byte[] initial = target.stored;
        byte[] concurrent = bytes(remoteEdit, next(b));
        okhttp3.tls.HeldCertificate cert = new okhttp3.tls.HeldCertificate.Builder()
                .addSubjectAlternativeName("localhost").build();
        javax.net.ssl.SSLSocketFactory trust = new okhttp3.tls.HandshakeCertificates.Builder()
                .addTrustedCertificate(cert.certificate()).build().sslSocketFactory();
        try (okhttp3.mockwebserver.MockWebServer server = new okhttp3.mockwebserver.MockWebServer()) {
            server.useHttps(new okhttp3.tls.HandshakeCertificates.Builder().heldCertificate(cert).build().sslSocketFactory(), false);
            java.util.concurrent.atomic.AtomicReference<byte[]> stored = new java.util.concurrent.atomic.AtomicReference<>(initial);
            java.util.concurrent.atomic.AtomicInteger puts = new java.util.concurrent.atomic.AtomicInteger();
            server.setDispatcher(new okhttp3.mockwebserver.Dispatcher() {
                public okhttp3.mockwebserver.MockResponse dispatch(okhttp3.mockwebserver.RecordedRequest request) {
                    if ("PUT".equals(request.getMethod())) {
                        if (puts.incrementAndGet() == 1) {
                            stored.set(concurrent);
                            return new okhttp3.mockwebserver.MockResponse().setResponseCode(412);
                        }
                        assertEquals("\"v2\"", request.getHeader("If-Match"));
                        stored.set(request.getBody().readByteArray());
                        return new okhttp3.mockwebserver.MockResponse().setResponseCode(204);
                    }
                    return new okhttp3.mockwebserver.MockResponse().setBody(new okio.Buffer().write(stored.get()))
                            .setHeader("ETag", puts.get() == 0 ? "\"v1\"" : "\"v2\"");
                }
            });
            server.start();
            Uri endpoint = Uri.parse(server.url("/vault").toString());
            manager = new VaultSyncManager(prefs, new DirectExecutor(),
                    uri -> new WebDavSyncTarget(endpoint, "alice", "secret".toCharArray(), trust));
            cycle(() -> true);
            assertEquals(2, puts.get()); assertEquals(2, applied);
            assertFalse(prefs.isSyncDirty()); assertArrayEquals(stored.get(), store.current());
            JSONObject written = VaultFile.fromBytes(stored.get()).getContent(creds);
            assertEquals(2, written.getJSONArray("entries").length());
            java.util.Set<String> notes = new java.util.HashSet<>();
            for (int i = 0; i < 2; i++) { notes.add(written.getJSONArray("entries").getJSONObject(i).getString("note")); }
            assertEquals(new java.util.HashSet<>(Arrays.asList("local", "remote")), notes);
        }
    }
    @Test public void webDavMissingWithBaseNeverRecreatesSilently() throws Exception {
        base();
        okhttp3.tls.HeldCertificate cert = new okhttp3.tls.HeldCertificate.Builder()
                .addSubjectAlternativeName("localhost").build();
        try (okhttp3.mockwebserver.MockWebServer server = new okhttp3.mockwebserver.MockWebServer()) {
            server.useHttps(new okhttp3.tls.HandshakeCertificates.Builder().heldCertificate(cert).build().sslSocketFactory(), false);
            server.enqueue(new okhttp3.mockwebserver.MockResponse().setResponseCode(404)); server.start();
            javax.net.ssl.SSLSocketFactory trust = new okhttp3.tls.HandshakeCertificates.Builder()
                    .addTrustedCertificate(cert.certificate()).build().sslSocketFactory();
            Uri endpoint = Uri.parse(server.url("/vault").toString());
            manager = new VaultSyncManager(prefs, new DirectExecutor(),
                    uri -> new WebDavSyncTarget(endpoint, "alice", "secret".toCharArray(), trust));
            cycle(() -> true);
            assertEquals(1, server.getRequestCount()); assertTrue(prefs.isSyncDirty());
            assertEquals(0, applied); assertFalse(prefs.getSyncLastResult().isSuccessful());
        }
    }
    @Test public void targetFactoryRoutesByScheme() {
        assertTrue(VaultSyncManager.createTarget(context, Uri.parse("content://sync/file")) instanceof SafSyncTarget);
        assertThrows(UnsupportedOperationException.class,
                () -> VaultSyncManager.createTarget(context, Uri.parse("https://example.org/vault")));
        assertThrows(UnsupportedOperationException.class,
                () -> VaultSyncManager.createTarget(context, Uri.parse("http://example.org/vault")));
    }

    @Test public void authPauseDoesNotFollowTargetChange() throws Exception {
        target.readException = new SyncAuthException("HTTP 401 localhost");
        cycle(() -> true);
        int reads = target.reads;
        cycle(() -> true);
        assertEquals(reads, target.reads);
        prefs.setSyncUri(Uri.parse("content://sync/new-target"));
        cycle(() -> true);
        assertEquals(reads + 1, target.reads);
    }

    private static class FakeSyncTarget implements SyncTarget {
        byte[] stored = new byte[0]; int reads, writes;
        boolean corruptWrite, changeOnSecondRead;
        IOException readException;
        Runnable onRead, afterWrite, beforeWrite;
        IOException writeException; int writeAttempts;
        public Remote read() throws IOException {
            reads++; if (onRead != null) { onRead.run(); }
            if (readException != null) { throw readException; }
            if (changeOnSecondRead && reads == 2) { stored = new byte[]{'{'}; }
            return new Remote(stored, stored.length == 0 ? null : VaultSyncManager.sha256Hex(stored));
        }
        public void write(byte[] bytes, String expectedTag) throws IOException {
            writeAttempts++;
            if (writeException != null) { throw writeException; }
            if (beforeWrite != null) { beforeWrite.run(); }
            if (!java.util.Objects.equals(expectedTag, read().tag)) {
                throw new SyncConflictException("changed");
            }
            writes++; stored = corruptWrite ? new byte[]{'{'} : bytes;
            if (afterWrite != null) { afterWrite.run(); }
        }
    }
    private void webDavCycle(boolean save, boolean wrongTarget, boolean unauthorized) throws Exception {
        webDavCycle(save, wrongTarget, unauthorized, false);
    }
    @Test public void emptyWebDav200WithBaseCannotRecreate() throws Exception {
        webDavCycle(true, false, false, true);
    }
    private void webDavCycle(boolean save, boolean wrongTarget, boolean unauthorized, boolean empty) throws Exception {
        okhttp3.tls.HeldCertificate cert = new okhttp3.tls.HeldCertificate.Builder()
                .addSubjectAlternativeName("localhost").build();
        okhttp3.tls.HandshakeCertificates trust = new okhttp3.tls.HandshakeCertificates.Builder()
                .addTrustedCertificate(cert.certificate()).build();
        try (okhttp3.mockwebserver.MockWebServer server = new okhttp3.mockwebserver.MockWebServer()) {
            server.useHttps(new okhttp3.tls.HandshakeCertificates.Builder().heldCertificate(cert)
                    .build().sslSocketFactory(), false);
            server.start();
            Uri uri = Uri.parse(server.url("/vault").toString());
            prefs.setSyncUri(uri);
            if (save) {
                new WebDavCredentialStore(prefs).save(wrongTarget
                        ? Uri.parse(server.url("/other").toString()) : uri,
                        creds.getKey(), "alice", "private-password".toCharArray());
            }
            if (save && !wrongTarget) {
                try (WebDavCredentialStore.Credentials loaded = new WebDavCredentialStore(prefs).load(uri, creds.getKey())) {
                    VaultSyncManager.TargetFactory production = target -> { throw new AssertionError(); };
                    assertTrue(production.create(uri, loaded) instanceof WebDavSyncTarget);
                }
            }
            manager = new VaultSyncManager(prefs, new DirectExecutor(), new VaultSyncManager.TargetFactory() {
                public SyncTarget create(Uri target) { throw new AssertionError("Credentials required"); }
                public SyncTarget create(Uri target, WebDavCredentialStore.Credentials credentials) {
                    return new WebDavSyncTarget(target, credentials.user, credentials.password,
                            trust.sslSocketFactory());
                }
            });
            if (empty) {
                base();
                server.enqueue(new okhttp3.mockwebserver.MockResponse().setHeader("ETag", "\"v1\"").setBody(""));
            } else if (unauthorized) {
                server.enqueue(new okhttp3.mockwebserver.MockResponse().setResponseCode(401)
                        .setBody("private-password"));
            } else if (save && !wrongTarget) {
                server.setDispatcher(new okhttp3.mockwebserver.Dispatcher() {
                    private byte[] remote = new byte[0];
                    public okhttp3.mockwebserver.MockResponse dispatch(okhttp3.mockwebserver.RecordedRequest request) {
                        assertEquals(okhttp3.Credentials.basic("alice", "private-password"),
                                request.getHeader("Authorization"));
                        if ("PUT".equals(request.getMethod())) {
                            remote = request.getBody().readByteArray();
                            return new okhttp3.mockwebserver.MockResponse().setResponseCode(204);
                        }
                        return remote.length == 0 ? new okhttp3.mockwebserver.MockResponse().setResponseCode(404)
                                : new okhttp3.mockwebserver.MockResponse().setHeader("ETag", "\"v1\"")
                                        .setBody(new okio.Buffer().write(remote));
                    }
                });
            }
            cycle(() -> true);
            if (unauthorized) {
                cycle(() -> true);
                assertEquals(1, server.getRequestCount());
                server.enqueue(new okhttp3.mockwebserver.MockResponse().setResponseCode(401));
                new WebDavCredentialStore(prefs).save(uri, creds.getKey(), "alice", "new".toCharArray());
                cycle(() -> true);
                assertEquals(2, server.getRequestCount());
                manager.cancel();
                server.enqueue(new okhttp3.mockwebserver.MockResponse().setResponseCode(401));
                cycle(() -> true);
                assertEquals(3, server.getRequestCount());
                Uri changed = Uri.parse(server.url("/changed").toString());
                prefs.setSyncUri(changed);
                new WebDavCredentialStore(prefs).save(changed, creds.getKey(), "alice", "new".toCharArray());
                server.enqueue(new okhttp3.mockwebserver.MockResponse().setResponseCode(401));
                cycle(() -> true);
                assertEquals(4, server.getRequestCount());
            }
            if (empty) {
                assertFalse(prefs.getSyncLastResult().isSuccessful());
                assertTrue(prefs.getSyncLastResult().getError().contains("Cloud file missing"));
                assertEquals(1, server.getRequestCount());
            } else if (save && !wrongTarget && !unauthorized) {
                assertTrue(prefs.getSyncLastResult().isSuccessful());
                assertNotNull(store.current());
                assertTrue(server.getRequestCount() >= 3);
            } else {
                assertFalse(prefs.getSyncLastResult().isSuccessful());
                assertTrue(prefs.isSyncDirty());
                assertEquals(unauthorized ? 4 : 0, server.getRequestCount());
                assertFalse(prefs.getSyncLastResult().getError().contains("private-password"));
                if (!unauthorized) {
                    assertTrue(prefs.getSyncLastResult().getError().contains("save credentials again"));
                }
            }
        }
    }
    @Test public void webDavStoredCredentialsSync() throws Exception { webDavCycle(true, false, false); }
    @Test public void webDavMissingCredentialsPause() throws Exception { webDavCycle(false, false, false); }
    @Test public void webDavWrongAadPauses() throws Exception { webDavCycle(true, true, false); }
    @Test public void webDavUnauthorizedDoesNotRetry() throws Exception { webDavCycle(true, false, true); }

    private static class DirectExecutor extends AbstractExecutorService {
        public void execute(Runnable r) { r.run(); }
        public void shutdown() {}
        public List<Runnable> shutdownNow() { return Collections.emptyList(); }
        public boolean isShutdown() { return false; }
        public boolean isTerminated() { return false; }
        public boolean awaitTermination(long time, TimeUnit unit) { return true; }
    }
}
