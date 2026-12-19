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
    private void pull() { manager.schedulePull(local, creds, (remote, valid, accepted) -> {
        assertTrue(valid.getAsBoolean()); applied++; accepted.run();
    }); }
    private void blocked() {
        assertEquals(0, target.writes);
        assertTrue(prefs.isSyncDirty());
        assertFalse(prefs.getSyncLastResult().isSuccessful());
    }
    private RemoteState inspect() throws Exception {
        return RemoteState.inspect(target.stored, store.current(), creds, store);
    }

    @Test public void disabled() {
        prefs.setSyncUri(null); manager.schedulePush(local, creds);
        assertEquals(0, target.reads); assertFalse(prefs.isSyncDirty());
    }
    @Test public void initialPushIncludesAuthenticatedMetadata() throws Exception {
        manager.schedulePush(local, creds);
        assertEquals(1, target.writes);
        assertTrue(target.reads >= 3);
        assertFalse(prefs.isSyncDirty());
        assertNotNull(prefs.getSyncBaseId());
        assertArrayEquals(target.stored, store.current());
        assertNull(store.pending());
        assertEquals(RemoteState.Kind.UNCHANGED, inspect().kind);
    }
    @Test public void unchangedPullDoesNothing() throws Exception {
        base(); pull(); assertEquals(0, applied); assertEquals(0, target.writes);
        assertTrue(prefs.getSyncLastResult().isSuccessful());
    }
    @Test public void remoteOnlyFastForward() throws Exception {
        SyncMeta b = base(); local.put("icons_optimized", false);
        JSONObject remote = new JSONObject(local.toString()); local.put("icons_optimized", true);
        target.stored = bytes(remote, next(b));
        assertEquals(RemoteState.Kind.FAST_FORWARD, inspect().kind);
        pull(); assertEquals(1, applied); assertEquals(0, target.writes);
        assertArrayEquals(target.stored, store.current());
    }
    @Test public void localChangesPreventPull() throws Exception {
        SyncMeta b = base(); target.stored = bytes(local, next(b));
        local.put("icons_optimized", false); pull(); blocked(); assertEquals(0, applied);
    }
    @Test public void localSlotChangePreventsPull() throws Exception {
        SyncMeta b = base(); target.stored = bytes(local, next(b));
        creds.getSlots().add(credentials().getSlots().iterator().next()); pull(); blocked();
    }
    @Test public void remoteFastForwardPreventsPush() throws Exception {
        SyncMeta b = base(); target.stored = bytes(local, next(b));
        manager.schedulePush(local, creds); blocked();
    }
    @Test public void localFastForwardPush() throws Exception {
        SyncMeta b = base(); local.put("icons_optimized", false);
        manager.schedulePush(local, creds);
        SyncMeta written = RemoteState.metadata(VaultFile.fromBytes(target.stored).getContent(creds));
        assertEquals(b.getRev() + 1, written.getRev());
        assertTrue(written.getAncestors().contains(b.getId())); assertEquals(1, target.writes);
    }
    @Test public void rollbackNeverWritesOrApplies() throws Exception {
        SyncMeta b = base(); byte[] old = target.stored;
        SyncMeta newer = next(b); store.commit(bytes(local, newer), newer); target.stored = old;
        pull(); manager.schedulePush(local, creds); blocked(); assertEquals(0, applied);
        assertEquals("rollback", prefs.getSyncNotice());
    }
    @Test public void forkWithSnapshot() throws Exception {
        SyncMeta common = base(); byte[] snapshot = target.stored;
        SyncMeta b = next(common); store.commit(bytes(local, b), b);
        target.stored = bytes(local, next(common));
        RemoteState state = inspect(); assertEquals(RemoteState.Kind.FORK, state.kind);
        assertArrayEquals(snapshot, state.commonSnapshot);
        manager.schedulePush(local, creds); blocked();
    }
    @Test public void forkWithoutSnapshot() throws Exception {
        SyncMeta common = next(null), b = next(common); store.commit(bytes(local, b), b);
        target.stored = bytes(local, next(common));
        assertEquals(RemoteState.Kind.UNKNOWN, inspect().kind); assertNull(inspect().commonSnapshot);
        pull(); blocked();
    }
    @Test public void unknownNeverOverwritten() throws Exception {
        target.stored = bytes(local, next(null)); manager.schedulePush(local, creds); blocked();
    }
    @Test public void foreignKeyStopsPullAndPush() throws Exception {
        base(); VaultFileCredentials foreign = credentials();
        SyncMeta meta = SyncMeta.next(null, null, SyncCanonical.slotsHash(foreign.getSlots()), Collections.emptyList(), 1);
        target.stored = VaultRepository.encodeForSync(local, meta, foreign);
        pull(); manager.schedulePush(local, creds); blocked(); assertEquals(0, applied);
    }
    @Test public void tamperedHeaderNeverAcceptedEvenWithMatchingBaseHash() throws Exception {
        SyncMeta b = base(); JSONObject header = new JSONObject(new String(bytes(local, next(b)), java.nio.charset.StandardCharsets.UTF_8));
        header.getJSONObject("header").put("slots", credentials().getSlots().toJson());
        target.stored = header.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        store.commit(target.stored, next(b));
        pull(); manager.schedulePush(local, creds); blocked(); assertEquals(0, applied);
    }
    @Test public void newerVersionStopsBothPaths() throws Exception {
        SyncMeta b = base(); JSONObject content = new JSONObject(local.toString());
        content.put("sync", next(b).toJson().put("v", 2));
        VaultFile file = new VaultFile(); file.setContent(content, creds); target.stored = file.toBytes();
        pull(); manager.schedulePush(local, creds); blocked();
    }
    @Test public void malformedFileStopsBothPaths() throws Exception {
        base(); target.stored = new byte[] {'{'}; pull(); manager.schedulePush(local, creds); blocked();
    }
    @Test public void malformedContentStopsBothPaths() throws Exception {
        base(); VaultFile file = new VaultFile(); file.setContent(new JSONObject(), creds);
        target.stored = file.toBytes(); pull(); manager.schedulePush(local, creds); blocked();
    }
    @Test public void legacyMigrationMatchingHash() throws Exception {
        VaultFile file = new VaultFile(); file.setContent(local, creds);
        target.stored = file.toBytes(); prefs.setSyncBaseHash(VaultSyncManager.sha256Hex(target.stored));
        pull(); assertEquals(0, applied); assertArrayEquals(target.stored, store.current());
        manager.schedulePush(local, creds); assertEquals(1, target.writes);
        assertNotNull(RemoteState.metadata(VaultFile.fromBytes(target.stored).getContent(creds)));
    }
    @Test public void legacyMigrationWrongHash() throws Exception {
        VaultFile file = new VaultFile(); file.setContent(local, creds);
        target.stored = file.toBytes(); prefs.setSyncBaseHash("unmatched");
        pull(); manager.schedulePush(local, creds); blocked(); assertNull(store.current());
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
    @Test public void pendingRecoversSuccessfulWrite() throws Exception {
        SyncMeta b = base(); target.stored = bytes(local, next(b)); store.stage(target.stored);
        pull(); assertArrayEquals(target.stored, store.current()); assertNull(store.pending()); assertEquals(0, applied);
    }
    @Test public void pendingDoesNotRepairMalformedRemote() throws Exception {
        base(); store.stage(target.stored); target.stored = new byte[]{'{'};
        manager.schedulePush(local, creds); blocked(); assertNotNull(store.pending());
    }
    @Test public void readBackMismatchKeepsPendingAndBase() throws Exception {
        base(); byte[] old = store.current(); target.corruptWrite = true;
        manager.schedulePush(local, creds); assertTrue(prefs.isSyncDirty());
        assertArrayEquals(old, store.current()); assertNotNull(store.pending());
    }
    @Test public void changedBetweenReadsIsNotOverwritten() throws Exception {
        base(); target.changeOnSecondRead = true;
        manager.schedulePush(local, creds); blocked();
    }
    @Test public void permissionFailureKeepsDirty() {
        target.readException = new SyncPermissionException("permission");
        manager.schedulePush(local, creds); blocked(); assertTrue(prefs.getSyncLastResult().isPermissionError());
    }
    @Test public void emptyAfterExistingBaseIsNotOverwritten() throws Exception {
        base(); target.stored = new byte[0]; manager.schedulePush(local, creds); blocked();
    }
    @Test public void missingPasswordBlocked() {
        manager.schedulePush(local, new VaultFileCredentials()); blocked();
    }
    @Test public void pullThrottledForThirtySeconds() throws Exception {
        base(); pull(); pull(); assertEquals(1, target.reads);
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(30));
        pull(); assertEquals(2, target.reads);
    }
    @Test public void lockCancelsQueuedPush() {
        List<Runnable> queue = new ArrayList<>();
        manager = new VaultSyncManager(prefs, new DirectExecutor() {
            @Override public void execute(Runnable r) { queue.add(r); }
        }, uri -> target);
        manager.schedulePush(local, creds); manager.cancel(); queue.get(0).run();
        assertEquals(0, target.reads); assertTrue(prefs.isSyncDirty());
    }
    @Test public void targetChangeCancelsQueuedPush() {
        List<Runnable> queue = new ArrayList<>();
        manager = new VaultSyncManager(prefs, new DirectExecutor() {
            @Override public void execute(Runnable r) { queue.add(r); }
        }, uri -> target);
        manager.schedulePush(local, creds); prefs.setSyncUri(Uri.parse("content://sync/other")); queue.get(0).run();
        assertEquals(0, target.reads);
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

    @Test public void acceptedPullInvalidatesQueuedOldPush() throws Exception {
        SyncMeta b = base(); target.stored = bytes(local, next(b));
        List<Runnable> queue = new ArrayList<>();
        manager = new VaultSyncManager(prefs, new DirectExecutor() {
            @Override public void execute(Runnable r) { queue.add(r); }
        }, uri -> target);
        pull(); manager.schedulePush(local, creds);
        queue.get(0).run(); queue.get(1).run();
        assertEquals(1, applied); assertEquals(0, target.writes);
        assertFalse(prefs.isSyncDirty());
    }
    @Test public void olderPushDoesNotClearNewerDirty() {
        List<Runnable> queue = new ArrayList<>();
        manager = new VaultSyncManager(prefs, new DirectExecutor() {
            @Override public void execute(Runnable r) { queue.add(r); }
        }, uri -> target);
        manager.schedulePush(local, creds); manager.schedulePush(local, creds);
        queue.get(0).run(); assertTrue(prefs.isSyncDirty());
        queue.get(1).run(); assertFalse(prefs.isSyncDirty()); assertEquals(2, target.writes);
    }
    @Test public void failedDelayedPullCannotBeAcceptedAfterLock() throws Exception {
        SyncMeta b = base(); target.stored = bytes(local, next(b));
        List<java.util.function.BooleanSupplier> guards = new ArrayList<>();
        manager.schedulePull(local, creds, (remote, valid, accepted) -> guards.add(valid));
        manager.cancel(); assertFalse(guards.get(0).getAsBoolean());
        assertEquals(0, target.writes);
    }
    @Test public void offlinePullDelaysErrorForTwentyFourHours() {
        prefs.setSyncLastSuccess(System.currentTimeMillis());
        target.readException = new IOException("offline"); pull();
        assertTrue(prefs.isSyncDirty()); assertNull(prefs.getSyncLastResult());
        prefs.setSyncLastSuccess(System.currentTimeMillis() - 25L * 60 * 60 * 1000);
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(30));
        pull(); assertFalse(prefs.getSyncLastResult().isSuccessful());
    }
    @Test public void unencryptedRemoteNeverOverwritten() {
        VaultFile plain = new VaultFile(); plain.setContent(local); target.stored = plain.toBytes();
        pull(); manager.schedulePush(local, creds); blocked();
    }
    @Test public void nullCredentialsRecordedAsError() {
        manager.schedulePush(local, null); blocked();
    }
    @Test public void weakPasswordSlotsNeverPushed() throws Exception {
        PasswordSlot slot = (PasswordSlot) creds.getSlots().iterator().next();
        SCryptParameters params = new SCryptParameters(CryptoUtils.CRYPTO_SCRYPT_N,
                CryptoUtils.CRYPTO_SCRYPT_r, CryptoUtils.CRYPTO_SCRYPT_p, CryptoUtils.generateSalt());
        SecretKey key = slot.deriveKey("correct-horse-battery-staple".toCharArray(), params);
        slot.setKey(creds.getKey(), CryptoUtils.createEncryptCipher(key));
        manager.schedulePush(local, creds); blocked();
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

    @Test public void invalidBase64NeverOverwritten() throws Exception {
        base(); JSONObject envelope = VaultFile.fromBytes(target.stored).toJson();
        envelope.put("db", "%%%invalid%%%");
        target.stored = envelope.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        pull(); manager.schedulePush(local, creds); blocked(); assertEquals(0, applied);
    }

    @Test public void clearAndReenableSameTargetInvalidatesQueuedWork() {
        List<Runnable> queue = new ArrayList<>();
        manager = new VaultSyncManager(prefs, new DirectExecutor() {
            @Override public void execute(Runnable r) { queue.add(r); }
        }, uri -> target);
        manager.schedulePush(local, creds);
        prefs.clearSyncState(); prefs.setSyncUri(Uri.parse("content://sync/vault"));
        queue.get(0).run(); assertEquals(0, target.reads);
        assertFalse(prefs.getSyncDirectory().exists());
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
        base(); target.corruptWrite = true; cycle(() -> true);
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
        base(); target.afterWrite = () -> {
            try { local.put("icons_optimized", false); }
            catch (JSONException e) { throw new RuntimeException(e); }
        };
        cycle(() -> true);
        assertTrue(prefs.isSyncDirty()); assertFalse(local.getBoolean("icons_optimized"));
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

    private static class FakeSyncTarget implements SyncTarget {
        byte[] stored = new byte[0]; int reads, writes;
        boolean corruptWrite, changeOnSecondRead;
        IOException readException;
        Runnable onRead, afterWrite;
        public byte[] read() throws IOException {
            reads++; if (onRead != null) { onRead.run(); }
            if (readException != null) { throw readException; }
            if (changeOnSecondRead && reads == 2) { stored = new byte[]{'{'}; }
            return stored;
        }
        public void write(byte[] bytes) {
            writes++; stored = corruptWrite ? new byte[]{'{'} : bytes;
            if (afterWrite != null) { afterWrite.run(); }
        }
        public String fingerprint() { return VaultSyncManager.sha256Hex(stored); }
    }
    private static class DirectExecutor extends AbstractExecutorService {
        public void execute(Runnable r) { r.run(); }
        public void shutdown() {}
        public List<Runnable> shutdownNow() { return Collections.emptyList(); }
        public boolean isShutdown() { return false; }
        public boolean isTerminated() { return false; }
        public boolean awaitTermination(long time, TimeUnit unit) { return true; }
    }
}
