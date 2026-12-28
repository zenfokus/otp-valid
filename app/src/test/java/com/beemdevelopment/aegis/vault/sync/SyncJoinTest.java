package com.beemdevelopment.aegis.vault.sync;

import static org.junit.Assert.*;
import android.content.Context;
import android.net.Uri;
import androidx.test.core.app.ApplicationProvider;
import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.crypto.*;
import com.beemdevelopment.aegis.otp.TotpInfo;
import com.beemdevelopment.aegis.vault.*;
import com.beemdevelopment.aegis.vault.slots.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

@RunWith(RobolectricTestRunner.class)
public class SyncJoinTest {
    private static final String PASSWORD = "correct-horse-battery-staple";
    private Context context;
    private Preferences prefs;
    private VaultRepository repo;
    private VaultFileCredentials old, cloud;
    private JSONObject remote;
    private byte[] bytes;
    private final Uri uri = Uri.parse("content://join/cloud");
    private int backups, cleanups, scheduled;

    @Before public void setup() throws Exception {
        context = ApplicationProvider.getApplicationContext();
        prefs = new Preferences(context); prefs.clearSyncState(true);
        VaultRepository.deleteFile(context);
        old = credentials(); cloud = credentials();
        repo = new VaultRepository(context, new Vault(), old);
        repo.addEntry(entry("local"));
        repo.replaceAndSave(repo.snapshotForSync(), old);
        remote = new Vault().toJson();
        remote.getJSONArray("entries").put(entry("remote").toJson());
        bytes = encode(remote, cloud);
    }
    private static VaultEntry entry(String name) throws Exception {
        return new VaultEntry(new TotpInfo(new byte[]{1,2,3,4,5,6,7,8,9,10}), name, "issuer");
    }
    private static VaultFileCredentials credentials() throws Exception {
        VaultFileCredentials creds = new VaultFileCredentials();
        PasswordSlot slot = new PasswordSlot();
        slot.setKey(creds.getKey(), CryptoUtils.createEncryptCipher(slot.deriveKey(PASSWORD.toCharArray(),
                new SCryptParameters(CryptoUtils.CRYPTO_SCRYPT_N_NEW, CryptoUtils.CRYPTO_SCRYPT_r,
                        CryptoUtils.CRYPTO_SCRYPT_p, CryptoUtils.generateSalt()))));
        creds.getSlots().add(slot); return creds;
    }
    private static byte[] encode(JSONObject content, VaultFileCredentials credentials) throws Exception {
        return VaultRepository.encodeForSync(content, SyncMeta.next(null, null,
                SyncCanonical.slotsHash(credentials.syncable().getSlots()), Collections.emptyList(), 1), credentials);
    }
    private SyncJoin.Prepared prepare() throws Exception {
        return SyncJoin.prepare(bytes, repo.snapshotForSync(), repo.getCredentials(), PASSWORD.toCharArray());
    }
    private File commit(SyncJoin.Prepared prepared) throws Exception {
        return SyncJoin.commit(prepared, repo, prefs, uri, () -> backups++, () -> cleanups++, () -> scheduled++);
    }
    private void unchanged(byte[] disk, JSONObject content) throws Exception {
        assertArrayEquals(disk, Files.readAllBytes(new File(context.getFilesDir(), "aegis.json").toPath()));
        assertTrue(SyncCanonical.equal(content, repo.snapshotForSync()));
        assertEquals(0, cleanups); assertEquals(0, scheduled);
    }
    @Test public void importStoresTransientWebDavCredentialsAfterCommit() throws Exception {
        VaultRepository.deleteFile(context);
        SyncJoin.Prepared prepared = SyncJoin.importCloud(bytes, PASSWORD.toCharArray());
        Uri target = Uri.parse("https://example.org/new");
        WebDavCredentialStore.Credentials transientCredentials =
                new WebDavCredentialStore.Credentials("alice", "webdav-secret".toCharArray());
        SyncJoin.commitImport(prepared, context, prefs, target, () -> {}, transientCredentials);
        assertArrayEquals(new char[13], transientCredentials.password);
        try (WebDavCredentialStore.Credentials c = new WebDavCredentialStore(prefs).load(target, cloud.getKey())) {
            assertArrayEquals("webdav-secret".toCharArray(), c.password);
        }
    }

    @Test public void joinReencryptsWebDavCredentials() throws Exception {
        Uri target = Uri.parse("https://example.org/new");
        Uri previous = Uri.parse("https://example.org/old");
        prefs.setSyncUri(previous);
        WebDavCredentialStore store = new WebDavCredentialStore(prefs);
        store.save(previous, old.getKey(), "alice", "webdav-secret".toCharArray());
        SyncJoin.commit(prepare(), repo, prefs, target, () -> {}, () -> {}, () -> {});
        try (WebDavCredentialStore.Credentials c = store.load(target, cloud.getKey())) {
            assertArrayEquals("webdav-secret".toCharArray(), c.password);
        }
        assertThrows(Exception.class, () -> store.load(target, old.getKey()));
    }

    @Test public void joinDiscardsCredentialsForOtherOrigin() throws Exception {
        Uri previous = Uri.parse("https://example.org/old");
        prefs.setSyncUri(previous);
        WebDavCredentialStore store = new WebDavCredentialStore(prefs);
        store.save(previous, old.getKey(), "alice", "secret".toCharArray());
        SyncJoin.commit(prepare(), repo, prefs, Uri.parse("https://other.org/new"),
                () -> {}, () -> {}, () -> {});
        assertFalse(store.exists());
    }

    @Test public void originIncludesSchemeAndEffectivePort() {
        Uri origin = Uri.parse("https://example.org/old");
        assertTrue(SyncJoin.sameOrigin(origin, Uri.parse("https://EXAMPLE.org:443/new")));
        assertFalse(SyncJoin.sameOrigin(origin, Uri.parse("https://example.org:8443/new")));
        assertFalse(SyncJoin.sameOrigin(origin, Uri.parse("http://example.org:443/new")));
    }

    @Test public void joinsWithEmptyBaseAndVerifiableOldCredentialsRecovery() throws Exception {
        JSONObject original = repo.snapshotForSync();
        File recovery = commit(prepare());
        assertTrue(recovery.getName().startsWith("pre-join-"));
        VaultFile recovered = VaultFile.fromBytes(Files.readAllBytes(recovery.toPath()));
        assertTrue(SyncCanonical.equal(original, recovered.getContent(old)));
        assertEquals(2, repo.getEntries().size()); assertEquals(uri, prefs.getSyncUri());
        assertTrue(prefs.isSyncDirty()); assertNull(new SyncBaseStore(prefs).current());
        assertEquals(1, cleanups); assertEquals(1, scheduled);
        assertEquals(SyncCanonical.slotsHash(cloud.getSlots()), SyncCanonical.slotsHash(repo.getCredentials().getSlots()));
        assertEquals(2, VaultRepository.readVaultFile(context).getContent(cloud).getJSONArray("entries").length());
    }
    @Test public void duplicateIdentityPreservesBothNotes() throws Exception {
        JSONObject duplicate = entry("local").toJson(); duplicate.put("note", "cloud note");
        remote.getJSONArray("entries").put(duplicate); bytes = encode(remote, cloud);
        JSONObject local = repo.snapshotForSync();
        local.getJSONArray("entries").getJSONObject(0).put("note", "local note")
                .put("recovery_codes", new JSONArray().put(new JSONObject().put("code", "keep-me").put("used", false)));
        repo.replaceAndSave(local, old);
        SyncJoin.Prepared prepared = prepare();
        assertEquals(1, prepared.getConflictCount());
        commit(prepared); assertEquals(3, repo.getEntries().size());
        assertEquals("local note", repo.getEntryByUUID(UUID.fromString(duplicate.getString("uuid"))).getNote());
        assertTrue(repo.snapshotForSync().toString().contains("keep-me"));
        assertTrue(repo.snapshotForSync().toString().contains("cloud note"));
    }
    @Test public void clearPreservesRecoveryExceptPanic() throws Exception {
        File recovery = commit(prepare());
        prefs.clearSyncState(); assertTrue(recovery.isFile());
        prefs.clearSyncState(true); assertFalse(recovery.exists());
    }
    @Test public void activeSameVaultJoinRejected() throws Exception {
        bytes = encode(remote, old); prefs.setSyncUri(uri);
        assertThrows(IllegalStateException.class, () -> commit(prepare()));
        assertEquals(uri, prefs.getSyncUri());
    }
    @Test public void trackingClearedBeforeFailedReplacement() throws Exception {
        SyncJoin.Prepared prepared = prepare();
        prefs.setSyncUri(Uri.parse("content://join/previous")); prefs.setSyncBaseId(UUID.randomUUID().toString());
        File blocked = File.createTempFile("blocked", ".tmp", context.getCacheDir());
        Context failing = new android.content.ContextWrapper(context) {
            @Override public File getFilesDir() { return blocked; }
        };
        repo = new VaultRepository(failing, Vault.fromJson(repo.snapshotForSync()), old);
        assertThrows(IOException.class, () -> commit(prepared));
        assertNull(prefs.getSyncUri()); assertNull(prefs.getSyncBaseId());
    }
    @Test public void excessivePasswordSlotsRejected() throws Exception {
        SlotList slots = new SlotList();
        for (int i = 0; i < 17; i++) { slots.add(new PasswordSlot()); }
        assertEquals(SyncPolicy.Status.TOO_MANY_PASSWORD_SLOTS, new SyncPolicy().checkSlots(slots));
    }
    @Test public void recoveryInputNormalizedOnSecondAttempt() throws Exception {
        PasswordSlot slot = new PasswordSlot(); slot.setIsRecovery(true);
        slot.setKey(cloud.getKey(), CryptoUtils.createEncryptCipher(slot.deriveKey(PASSWORD.toCharArray(),
                new SCryptParameters(CryptoUtils.CRYPTO_SCRYPT_N_NEW, CryptoUtils.CRYPTO_SCRYPT_r,
                        CryptoUtils.CRYPTO_SCRYPT_p, CryptoUtils.generateSalt()))));
        SlotList slots = new SlotList(); slots.add(slot);
        cloud = new VaultFileCredentials(cloud.getKey(), slots); bytes = encode(remote, cloud);
        char[] input = "  CORRECT horse__BATTERY staple  ".toCharArray();
        assertNotNull(SyncJoin.prepare(bytes, repo.snapshotForSync(), old, input));
        assertArrayEquals(new char[input.length], input);
    }
    @Test public void differingIssuerIsNotDuplicate() throws Exception {
        JSONObject other = entry("local").toJson().put("issuer", "other");
        remote.getJSONArray("entries").put(other); bytes = encode(remote, cloud);
        commit(prepare()); assertEquals(3, repo.getEntries().size());
    }
    @Test public void sameUuidUsesNormalMergeRatherThanDeduplication() throws Exception {
        JSONObject shared = repo.snapshotForSync().getJSONArray("entries").getJSONObject(0);
        remote.getJSONArray("entries").put(new JSONObject(shared.toString()).put("note", "remote note"));
        bytes = encode(remote, cloud); commit(prepare());
        assertTrue(repo.getEntries().size() >= 2);
        assertTrue(repo.hasEntryByUUID(UUID.fromString(shared.getString("uuid"))));
    }
    @Test public void groupsCoalesceByName() throws Exception {
        VaultGroup localGroup = new VaultGroup("group"), remoteGroup = new VaultGroup("group");
        repo.addGroup(localGroup);
        remote.getJSONArray("groups").put(remoteGroup.toJson());
        remote.getJSONArray("entries").getJSONObject(0).put("groups", new JSONArray().put(remoteGroup.getUUID().toString()));
        bytes = encode(remote, cloud); commit(prepare());
        assertEquals(1, repo.getGroups().size());
        assertTrue(repo.getEntries().stream().filter(e -> e.getName().equals("remote")).findFirst().get()
                .getGroups().contains(localGroup.getUUID()));
    }
    @Test public void sameVaultRecognizedWithoutPasswordOrKeystoreCleanup() throws Exception {
        bytes = encode(remote, old);
        SyncJoin.Prepared prepared = SyncJoin.prepare(bytes, repo.snapshotForSync(), old, null);
        assertTrue(prepared.isSameVault()); commit(prepared); assertEquals(0, cleanups);
    }
    @Test public void sameVaultWithDifferentSlotsBlockedAsUnknown() throws Exception {
        VaultFileCredentials changed = new VaultFileCredentials(old.getKey(), cloud.getSlots());
        bytes = encode(remote, changed);
        assertThrows(IllegalStateException.class, this::prepare);
    }
    @Test public void wrongPasswordLeavesLocalUnchangedAndWipesPassword() throws Exception {
        byte[] disk = Files.readAllBytes(new File(context.getFilesDir(), "aegis.json").toPath());
        JSONObject original = repo.snapshotForSync(); char[] password = "wrong".toCharArray();
        assertThrows(IllegalArgumentException.class, () -> SyncJoin.prepare(bytes, original, old, password));
        assertArrayEquals(new char[5], password); unchanged(disk, original);
    }
    @Test public void successfulPrepareAlsoWipesPassword() throws Exception {
        char[] password = PASSWORD.toCharArray(); SyncJoin.prepare(bytes, repo.snapshotForSync(), old, password);
        assertArrayEquals(new char[password.length], password);
    }
    @Test public void tamperedHeaderRejectedBeforeLocalChanges() throws Exception {
        VaultFile tampered = VaultFile.fromBytes(bytes);
        tampered.getHeader().getSlots().add(old.getSlots().iterator().next()); bytes = tampered.toBytes();
        assertThrows(IllegalStateException.class, this::prepare); assertEquals(1, repo.getEntries().size());
    }
    @Test public void missingAuthenticatedHashRejectedForForeignVault() throws Exception {
        VaultFile file = new VaultFile(); file.setContent(remote, cloud); bytes = file.toBytes();
        assertThrows(IllegalStateException.class, this::prepare);
    }
    @Test public void weakSlotsRejectedEvenIfAnotherSlotUnlocks() throws Exception {
        JSONObject outer = new JSONObject(new String(bytes, java.nio.charset.StandardCharsets.UTF_8));
        outer.getJSONObject("header").getJSONArray("slots").getJSONObject(0).put("n", 1 << 15);
        bytes = outer.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        assertThrows(IllegalStateException.class, this::prepare);
    }
    @Test public void localBiometricsRemovedAndAllRemotePasswordsRetained() throws Exception {
        BiometricSlot biometric = new BiometricSlot();
        biometric.setKey(old.getKey(), CryptoUtils.createEncryptCipher(
                new javax.crypto.spec.SecretKeySpec(new byte[32], "AES")));
        old.getSlots().add(biometric); repo.setCredentials(old);
        PasswordSlot backup = (PasswordSlot) credentials().getSlots().iterator().next();
        backup.setKey(cloud.getKey(), CryptoUtils.createEncryptCipher(backup.deriveKey(PASSWORD.toCharArray())));
        backup.setIsBackup(true); cloud.getSlots().add(backup);
        bytes = encode(remote, cloud); commit(prepare());
        assertFalse(repo.getCredentials().getSlots().has(BiometricSlot.class));
        assertEquals(2, repo.getCredentials().getSlots().findAll(PasswordSlot.class).size());
    }
    @Test public void editsDuringPrepareRejectCommit() throws Exception {
        SyncJoin.Prepared prepared = prepare(); repo.addEntry(entry("new edit"));
        assertThrows(IllegalStateException.class, () -> commit(prepared)); assertEquals(0, scheduled);
    }
    @Test public void recoveryWriteFailureAbortsBeforeReplacement() throws Exception {
        SyncJoin.Prepared prepared = prepare();
        Files.write(prefs.getSyncDirectory().toPath(), new byte[]{1});
        JSONObject original = repo.snapshotForSync();
        assertThrows(IOException.class, () -> commit(prepared));
        assertTrue(SyncCanonical.equal(original, repo.snapshotForSync())); assertEquals(0, cleanups);
    }
    @Test public void localWriteFailurePreservesMemoryAndCredentials() throws Exception {
        SyncJoin.Prepared prepared = prepare();
        JSONObject original = repo.snapshotForSync();
        byte[] disk = Files.readAllBytes(new File(context.getFilesDir(), "aegis.json").toPath());
        File blockedDirectory = File.createTempFile("blocked-vault-dir", ".tmp", context.getCacheDir());
        Context failingContext = new android.content.ContextWrapper(context) {
            @Override public File getFilesDir() { return blockedDirectory; }
        };
        repo = new VaultRepository(failingContext, Vault.fromJson(original), old);
        assertThrows(IOException.class, () -> commit(prepared));
        unchanged(disk, original);
        assertEquals(SyncCanonical.slotsHash(old.getSlots()), SyncCanonical.slotsHash(repo.getCredentials().getSlots()));
    }

    @Test public void cleanupFailureIsWarningAndStillSchedulesSync() throws Exception {
        SyncJoin.commit(prepare(), repo, prefs, uri, () -> {}, () -> { throw new IOException("secret"); }, () -> scheduled++);
        assertEquals(2, repo.getEntries().size()); assertEquals(1, scheduled);
        assertEquals("join_cleanup_failed", prefs.getSyncNotice()); assertTrue(prefs.isSyncDirty());
        assertFalse(prefs.getSyncLastResult().isSuccessful());
    }
    @Test public void cloudScheduleFailureDoesNotRollBackLocalCommit() throws Exception {
        SyncJoin.commit(prepare(), repo, prefs, uri, () -> {}, () -> {}, () -> { throw new IllegalStateException("offline"); });
        assertEquals(2, VaultRepository.readVaultFile(context).getContent(cloud).getJSONArray("entries").length());
        assertTrue(prefs.isSyncDirty()); assertFalse(prefs.getSyncLastResult().isSuccessful());
    }
    @Test public void importRecordsExactBytesAndUri() throws Exception {
        VaultRepository.deleteFile(context);
        SyncJoin.Prepared prepared = SyncJoin.importCloud(bytes, PASSWORD.toCharArray());
        VaultRepository imported = SyncJoin.commitImport(prepared, context, prefs, uri, () -> scheduled++);
        assertEquals(1, imported.getEntries().size()); assertArrayEquals(bytes, new SyncBaseStore(prefs).current());
        assertEquals(uri, prefs.getSyncUri()); assertEquals(1, scheduled);
    }
    @Test public void importCannotOverwriteExistingDevice() throws Exception {
        SyncJoin.Prepared prepared = SyncJoin.importCloud(bytes, PASSWORD.toCharArray());
        assertThrows(IllegalStateException.class, () -> SyncJoin.commitImport(prepared, context, prefs, uri, () -> {}));
        assertEquals(1, repo.getEntries().size());
    }
    @Test public void backupRunsBeforeLocalReplacementAndFailureAborts() throws Exception {
        prefs.setIsBackupsEnabled(true);
        SyncJoin.Prepared prepared = prepare(); JSONObject original = repo.snapshotForSync();
        assertThrows(IOException.class, () -> SyncJoin.commit(prepared, repo, prefs, uri,
                () -> {
                    assertTrue(SyncCanonical.equal(original, repo.snapshotForSync()));
                    throw new IOException("backup failed");
                }, () -> cleanups++, () -> scheduled++));
        assertTrue(SyncCanonical.equal(original, repo.snapshotForSync()));
        assertEquals(0, cleanups); assertEquals(0, scheduled);
    }
    @Test public void enabledBackupIsScheduledBeforeCredentialChange() throws Exception {
        prefs.setIsBackupsEnabled(true);
        SyncJoin.commit(prepare(), repo, prefs, uri, () -> {
            assertEquals(SyncCanonical.slotsHash(old.getSlots()),
                    SyncCanonical.slotsHash(repo.getCredentials().getSlots())); backups++;
        }, () -> cleanups++, () -> scheduled++);
        assertEquals(1, backups); assertEquals(1, cleanups);
    }
    @Test public void realCycleFailureKeepsJoinAndRetryCommitsWrittenBase() throws Exception {
        commit(prepare());
        class Target implements SyncTarget {
            byte[] stored = bytes; boolean fail = true;
            public Remote read() { return new Remote(stored.clone(), VaultSyncManager.sha256Hex(stored)); }

            public void write(byte[] value, String expectedTag) throws IOException {
                if (fail) { throw new IOException("offline"); } stored = value.clone();
            }
        }
        Target target = new Target();
        ExecutorService executor = new AbstractExecutorService() {
            public void shutdown() {} public List<Runnable> shutdownNow() { return Collections.emptyList(); }
            public boolean isShutdown() { return false; } public boolean isTerminated() { return false; }
            public boolean awaitTermination(long time, TimeUnit unit) { return true; }
            public void execute(Runnable action) { action.run(); }
        };
        VaultSyncManager manager = new VaultSyncManager(prefs, executor, u -> target);
        VaultSyncManager.CycleHandler handler = new VaultSyncManager.CycleHandler() {
            public CompletableFuture<VaultSyncManager.Snapshot> snapshot(BooleanSupplier valid) {
                return CompletableFuture.completedFuture(new VaultSyncManager.Snapshot(
                        repo.snapshotForSync(), repo.getCredentials(), 0));
            }
            public CompletableFuture<Boolean> apply(VaultSyncManager.Snapshot original,
                    JSONObject content, VaultFileCredentials credentials, BooleanSupplier valid) {
                try { repo.replaceAndSave(content, credentials); return CompletableFuture.completedFuture(true); }
                catch (Exception e) { throw new RuntimeException(e); }
            }
        };
        manager.scheduleSync(handler);
        assertTrue(prefs.isSyncDirty()); assertFalse(prefs.getSyncLastResult().isSuccessful());
        assertEquals(2, repo.getEntries().size()); assertNull(new SyncBaseStore(prefs).current());
        target.fail = false; manager.scheduleSync(handler);
        assertFalse(prefs.isSyncDirty()); assertTrue(prefs.getSyncLastResult().isSuccessful());
        assertArrayEquals(target.stored, new SyncBaseStore(prefs).current());
        assertEquals(2, VaultFile.fromBytes(target.stored).getContent(cloud).getJSONArray("entries").length());
    }

}
