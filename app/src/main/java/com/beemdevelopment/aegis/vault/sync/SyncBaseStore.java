package com.beemdevelopment.aegis.vault.sync;

import androidx.core.util.AtomicFile;
import com.beemdevelopment.aegis.Preferences;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;

/** Encrypted snapshots only. Preferences select the committed current snapshot. */
public final class SyncBaseStore {
    private final Preferences prefs;
    private final File directory;

    public SyncBaseStore(Preferences prefs) {
        this.prefs = prefs;
        directory = prefs.getSyncDirectory();
    }

    public byte[] current() throws IOException {
        String id = prefs.getSyncBaseId();
        if (id == null) { return null; }
        byte[] bytes = read("base-" + safe(id) + ".json");
        if (bytes != null && !VaultSyncManager.sha256Hex(bytes).equals(prefs.getSyncBaseHash())) {
            throw new IOException("Base hash mismatch");
        }
        return bytes;
    }

    public byte[] snapshot(java.util.UUID id) throws IOException {
        return read("base-" + id + ".json");
    }

    public byte[] pending() throws IOException { return read("pending.json"); }
    public void stage(byte[] bytes) throws IOException { write("pending.json", bytes); }

    public void commit(byte[] bytes, SyncMeta meta) throws IOException {
        String id = meta == null ? VaultSyncManager.sha256Hex(bytes) : meta.getId().toString();
        File current = new File(directory, "base-" + id + ".json");
        write(current.getName(), bytes);
        long newest = System.currentTimeMillis();
        File[] previous = directory.listFiles((dir, name) -> name.startsWith("base-") && name.endsWith(".json"));
        if (previous != null) {
            for (File file : previous) {
                if (!file.equals(current)) { newest = Math.max(newest, file.lastModified() + 1); }
            }
        }
        if (!current.setLastModified(newest)) { throw new IOException("Cannot timestamp sync base"); }
        prefs.setSyncBaseHash(VaultSyncManager.sha256Hex(bytes));
        prefs.setSyncBaseId(id);
        new AtomicFile(new File(directory, "pending.json")).delete();
        File[] files = directory.listFiles((dir, name) -> name.startsWith("base-") && name.endsWith(".json"));
        if (files != null) {
            Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
            int kept = 1;
            for (File file : files) {
                if (!file.equals(current) && ++kept > 3) { new AtomicFile(file).delete(); }
            }
        }
    }

    /** Migration is permitted only after the caller has decrypted and validated Remote. */
    public boolean migrate(byte[] remote, SyncMeta meta) throws IOException {
        if (prefs.getSyncBaseId() == null
                && VaultSyncManager.sha256Hex(remote).equals(prefs.getSyncBaseHash())) {
            commit(remote, meta);
            return true;
        }
        return false;
    }

    private byte[] read(String name) throws IOException {
        AtomicFile file = new AtomicFile(new File(directory, name));
        if (!file.getBaseFile().exists() && !new File(directory, name + ".bak").exists()) { return null; }
        return file.readFully();
    }

    private void write(String name, byte[] bytes) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs()) { throw new IOException("Cannot create sync directory"); }
        AtomicFile file = new AtomicFile(new File(directory, name));
        FileOutputStream stream = null;
        try {
            stream = file.startWrite();
            stream.write(bytes);
            file.finishWrite(stream);
        } catch (IOException e) {
            if (stream != null) { file.failWrite(stream); }
            throw e;
        }
    }

    private static String safe(String id) {
        if (!id.matches("[0-9a-f-]{36}|[0-9a-f]{64}")) { throw new IllegalArgumentException("Invalid base id"); }
        return id;
    }

    /** Target changes invalidate ancestry, but must preserve pre-join recovery files. */
    public void resetTracking() {
        File[] files = directory.listFiles((dir, name) -> name.startsWith("base-")
                || name.startsWith("pending.json"));
        if (files != null) {
            for (File file : files) { new AtomicFile(file).delete(); }
        }
        prefs.setSyncBaseId(null);
        prefs.setSyncBaseHash(null);
    }

    public static void clear(File directory) {
        File[] files = directory.listFiles();
        if (files != null) { for (File file : files) { clear(file); } }
        if (directory.exists() && !directory.delete()) { throw new IllegalStateException("Cannot delete sync state"); }
    }
}
