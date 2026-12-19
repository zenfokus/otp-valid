package com.beemdevelopment.aegis.vault.sync;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;

import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.crypto.CryptoUtils;
import com.beemdevelopment.aegis.crypto.MasterKey;
import com.beemdevelopment.aegis.crypto.SCryptParameters;
import com.beemdevelopment.aegis.vault.Vault;
import com.beemdevelopment.aegis.vault.VaultFile;
import com.beemdevelopment.aegis.vault.VaultFileCredentials;
import com.beemdevelopment.aegis.vault.VaultFileException;
import com.beemdevelopment.aegis.vault.slots.PasswordSlot;
import com.beemdevelopment.aegis.vault.slots.SlotException;
import com.beemdevelopment.aegis.vault.slots.SlotList;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;

@RunWith(RobolectricTestRunner.class)
public class VaultSyncManagerTest {
    private Preferences _prefs;
    private FakeSyncTarget _fakeTarget;
    private VaultSyncManager _syncManager;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        _prefs = new Preferences(context);
        _prefs.clearSyncState();
        _fakeTarget = new FakeSyncTarget();
        _syncManager = new VaultSyncManager(_prefs, new DirectExecutorService(), uri -> _fakeTarget);
    }

    @Test
    public void testPushSkippedWhenSyncDisabled() throws VaultFileException {
        byte[] encryptedBytes = createEncryptedVaultBytes();
        _syncManager.schedulePush(encryptedBytes);

        assertEquals(0, _fakeTarget.writeCount);
        assertFalse(_prefs.isSyncDirty());
        assertNull(_prefs.getSyncLastResult());
    }

    @Test
    public void testPushRefusesUnencryptedVault() {
        _prefs.setSyncUri(Uri.parse("content://sync/aegis.json"));
        VaultFile plain = new VaultFile();
        plain.setContent(new Vault().toJson());

        _syncManager.schedulePush(plain.toBytes());

        assertEquals(0, _fakeTarget.writeCount);
        assertTrue(_prefs.isSyncDirty());
        Preferences.BackupResult result = _prefs.getSyncLastResult();
        assertNotNull(result);
        assertFalse(result.isSuccessful());
    }

    @Test
    public void testPushSuccessUpdatesHashAndClearsDirty() throws VaultFileException {
        _prefs.setSyncUri(Uri.parse("content://sync/aegis.json"));
        byte[] encryptedBytes = createEncryptedVaultBytes();

        _syncManager.schedulePush(encryptedBytes);

        assertEquals(1, _fakeTarget.writeCount);
        assertArrayEquals(encryptedBytes, _fakeTarget.stored);
        assertEquals(VaultSyncManager.sha256Hex(encryptedBytes), _prefs.getSyncBaseHash());
        assertFalse(_prefs.isSyncDirty());
        Preferences.BackupResult result = _prefs.getSyncLastResult();
        assertNotNull(result);
        assertTrue(result.isSuccessful());
    }

    @Test
    public void testPushReadBackMismatchErrorKeepsDirty() throws VaultFileException {
        _prefs.setSyncUri(Uri.parse("content://sync/aegis.json"));
        _prefs.setSyncBaseHash("previous-hash");
        _fakeTarget.nextWriteException = new IOException("Sync write verification failed: read-back hash mismatch");
        byte[] encryptedBytes = createEncryptedVaultBytes();

        _syncManager.schedulePush(encryptedBytes);

        assertEquals(2, _fakeTarget.writeCount);
        assertEquals("previous-hash", _prefs.getSyncBaseHash());
        assertTrue(_prefs.isSyncDirty());
        Preferences.BackupResult result = _prefs.getSyncLastResult();
        assertNotNull(result);
        assertFalse(result.isSuccessful());
        assertFalse(result.isPermissionError());
    }

    @Test
    public void testPushPermissionErrorFlagged() throws VaultFileException {
        _prefs.setSyncUri(Uri.parse("content://sync/aegis.json"));
        _fakeTarget.nextWriteException = new SyncPermissionException("No persisted URI permissions");
        byte[] encryptedBytes = createEncryptedVaultBytes();

        _syncManager.schedulePush(encryptedBytes);

        Preferences.BackupResult result = _prefs.getSyncLastResult();
        assertNotNull(result);
        assertFalse(result.isSuccessful());
        assertTrue(result.isPermissionError());
    }

    @Test
    public void testQueuedPushDiscardsOldTarget() throws VaultFileException {
        java.util.ArrayList<Runnable> queue = new java.util.ArrayList<>();
        _syncManager = new VaultSyncManager(_prefs, new DirectExecutorService() {
            @Override
            public void execute(Runnable command) { queue.add(command); }
        }, uri -> _fakeTarget);
        _prefs.setSyncUri(Uri.parse("content://sync/old"));
        _syncManager.schedulePush(createEncryptedVaultBytes());
        _prefs.setSyncUri(Uri.parse("content://sync/new"));
        queue.get(0).run();
        assertEquals(0, _fakeTarget.writeCount);
        assertTrue(_prefs.isSyncDirty());
    }

    @Test
    public void testOlderPushDoesNotClearNewerDirty() throws VaultFileException {
        java.util.ArrayList<Runnable> queue = new java.util.ArrayList<>();
        _syncManager = new VaultSyncManager(_prefs, new DirectExecutorService() {
            @Override
            public void execute(Runnable command) { queue.add(command); }
        }, uri -> _fakeTarget);
        _prefs.setSyncUri(Uri.parse("content://sync/aegis.json"));
        byte[] bytes = createEncryptedVaultBytes();
        _syncManager.schedulePush(bytes);
        _syncManager.schedulePush(bytes);
        queue.get(0).run();
        assertTrue(_prefs.isSyncDirty());
        queue.get(1).run();
        assertFalse(_prefs.isSyncDirty());
    }

    @Test
    public void testTransientWriteFailureRetriesImmediately() throws VaultFileException {
        _prefs.setSyncUri(Uri.parse("content://sync/aegis.json"));
        _syncManager = new VaultSyncManager(_prefs, new DirectExecutorService(), uri -> new FakeSyncTarget() {
            @Override
            public void write(byte[] bytes) throws IOException {
                _fakeTarget.writeCount++;
                if (_fakeTarget.writeCount == 1) { throw new IOException("Partial write"); }
                _fakeTarget.stored = bytes;
            }
        });
        _syncManager.schedulePush(createEncryptedVaultBytes());
        assertEquals(2, _fakeTarget.writeCount);
        assertFalse(_prefs.isSyncDirty());
        assertTrue(_prefs.getSyncLastResult().isSuccessful());
    }

    @Test
    public void testPushRefusesMissingPasswordSlot() throws VaultFileException {
        _prefs.setSyncUri(Uri.parse("content://sync/aegis.json"));
        VaultFile file = new VaultFile();
        file.setContent(new Vault().toJson(),
                new VaultFileCredentials(MasterKey.generate(), new SlotList()));
        _syncManager.schedulePush(file.toBytes());
        assertEquals(0, _fakeTarget.writeCount);
        assertTrue(_prefs.isSyncDirty());
        assertFalse(_prefs.getSyncLastResult().isSuccessful());
    }

    @Test
    public void testPushRefusesWeakKdf() throws VaultFileException {
        _prefs.setSyncUri(Uri.parse("content://sync/aegis.json"));
        _syncManager.schedulePush(createEncryptedVaultBytes(CryptoUtils.CRYPTO_SCRYPT_N));
        assertEquals(0, _fakeTarget.writeCount);
        assertTrue(_prefs.isSyncDirty());
        assertFalse(_prefs.getSyncLastResult().isSuccessful());
    }

    private static byte[] createEncryptedVaultBytes() throws VaultFileException {
        return createEncryptedVaultBytes(CryptoUtils.CRYPTO_SCRYPT_N_NEW);
    }

    private static byte[] createEncryptedVaultBytes(int n) throws VaultFileException {
        try {
            VaultFileCredentials creds = new VaultFileCredentials(MasterKey.generate(), new SlotList());
            PasswordSlot slot = new PasswordSlot();
            SCryptParameters params = new SCryptParameters(
                    n,
                    CryptoUtils.CRYPTO_SCRYPT_r,
                    CryptoUtils.CRYPTO_SCRYPT_p,
                    CryptoUtils.generateSalt()
            );
            SecretKey key = slot.deriveKey("correct-horse-battery-staple".toCharArray(), params);
            Cipher cipher = CryptoUtils.createEncryptCipher(key);
            slot.setKey(creds.getKey(), cipher);
            creds.getSlots().add(slot);

            VaultFile file = new VaultFile();
            file.setContent(new Vault().toJson(), creds.exportable());
            return file.toBytes();
        } catch (SlotException | java.security.GeneralSecurityException e) {
            throw new RuntimeException(e);
        }
    }

    private static class FakeSyncTarget implements SyncTarget {
        byte[] stored;
        int writeCount;
        IOException nextWriteException;

        @Override
        public byte[] read() {
            return stored != null ? stored : new byte[0];
        }

        @Override
        public void write(byte[] data) throws IOException {
            writeCount++;
            if (nextWriteException != null) {
                throw nextWriteException;
            }
            stored = data;
        }

        @Override
        public String fingerprint() {
            return stored != null ? VaultSyncManager.sha256Hex(stored) : null;
        }
    }

    private static class DirectExecutorService extends AbstractExecutorService {
        private boolean _shutdown;

        @Override
        public void shutdown() {
            _shutdown = true;
        }

        @Override
        public List<Runnable> shutdownNow() {
            _shutdown = true;
            return Collections.emptyList();
        }

        @Override
        public boolean isShutdown() {
            return _shutdown;
        }

        @Override
        public boolean isTerminated() {
            return _shutdown;
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) {
            return true;
        }

        @Override
        public void execute(Runnable command) {
            command.run();
        }
    }
}
