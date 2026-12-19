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

    private VaultManager prepareManagerPull() throws Exception {
        SyncMeta b = base();
        JSONObject remote = new JSONObject(local.toString()).put("icons_optimized", false);
        target.stored = bytes(remote, next(b));
        VaultManager vaults = new VaultManager(context, null);
        org.robolectric.util.ReflectionHelpers.setField(vaults, "_sync", manager);
        vaults.loadFrom(VaultFile.fromBytes(store.current()), creds);
        return vaults;
    }
    @Test public void actualPullSavesVaultAndNotifiesList() throws Exception {
        VaultManager vaults = prepareManagerPull();
        int[] notifications = {0}; vaults.registerSyncListener(() -> notifications[0]++);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertFalse(vaults.getVault().areIconsOptimized()); assertEquals(1, notifications[0]);
        assertArrayEquals(target.stored, store.current()); assertEquals(0, target.writes);
        assertFalse(VaultRepository.readVaultFile(context).getContent(creds).getBoolean("icons_optimized"));
    }
    @Test public void actualPullPreservesEditsMadeWhileReading() throws Exception {
        VaultManager vaults = prepareManagerPull();
        VaultRepository original = vaults.getVault(); original.setIconsOptimized(false);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertSame(original, vaults.getVault()); assertFalse(Arrays.equals(target.stored, store.current()));
    }
    @Test public void actualPullDoesNotUnlockLockedVault() throws Exception {
        VaultManager vaults = prepareManagerPull(); vaults.lock(false);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertFalse(vaults.isVaultLoaded()); assertFalse(Arrays.equals(target.stored, store.current()));
    }
    @Test public void actualPullCancelledWhenTargetChanges() throws Exception {
        VaultManager vaults = prepareManagerPull(); VaultRepository original = vaults.getVault();
        prefs.setSyncUri(Uri.parse("content://sync/other"));
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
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

    private static class FakeSyncTarget implements SyncTarget {
        byte[] stored = new byte[0]; int reads, writes;
        boolean corruptWrite, changeOnSecondRead;
        IOException readException;
        public byte[] read() throws IOException {
            reads++; if (readException != null) { throw readException; }
            if (changeOnSecondRead && reads == 2) { stored = new byte[]{'{'}; }
            return stored;
        }
        public void write(byte[] bytes) { writes++; stored = corruptWrite ? new byte[]{'{'} : bytes; }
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
