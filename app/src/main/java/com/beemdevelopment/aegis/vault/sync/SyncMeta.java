package com.beemdevelopment.aegis.vault.sync;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

/** Authenticated sync metadata; does not decide whether a remote header is trusted. */
public final class SyncMeta {
    public static final int VERSION = 1;
    public static final int MAX_ANCESTORS = 32;
    public static final int MAX_TOMBSTONES = 2000;
    public static final long RETENTION_SECONDS = 180L * 24 * 60 * 60;

    public static final class UnsupportedVersionException extends IllegalArgumentException {
        public UnsupportedVersionException(int version) {
            super("Unsupported sync version: " + version);
        }
    }

    public static final class Tombstone {
        public final UUID uuid;
        public final String kind;
        public final String hash;
        public final long at;

        public Tombstone(UUID uuid, String kind, String hash, long at) {
            if (uuid == null || !("entry".equals(kind) || "group".equals(kind))
                    || hash == null || !hash.matches("[0-9a-f]{64}") || at < 0) {
                throw new IllegalArgumentException("Invalid tombstone");
            }
            this.uuid = uuid;
            this.kind = kind;
            this.hash = hash;
            this.at = at;
        }

        public JSONObject toJson() throws JSONException {
            return new JSONObject().put("uuid", uuid.toString()).put("kind", kind)
                    .put("h", hash).put("at", at);
        }

        public static Tombstone fromJson(JSONObject obj) throws JSONException {
            return new Tombstone(UUID.fromString(obj.getString("uuid")), obj.getString("kind"),
                    obj.getString("h"), obj.getLong("at"));
        }
    }

    private final long _rev;
    private final UUID _id;
    private final List<UUID> _ancestors;
    private final String _slotsHash;
    private final List<Tombstone> _tombstones;

    public SyncMeta(long rev, UUID id, List<UUID> ancestors, String slotsHash,
                    List<Tombstone> tombstones) {
        if (rev < 0 || id == null || slotsHash == null || !slotsHash.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Invalid sync metadata");
        }
        _rev = rev;
        _id = id;
        LinkedHashSet<UUID> unique = new LinkedHashSet<>(ancestors);
        unique.remove(id);
        if (unique.contains(null)) {
            throw new IllegalArgumentException("Null ancestor");
        }
        List<UUID> bounded = new ArrayList<>(unique);
        _ancestors = Collections.unmodifiableList(new ArrayList<>(bounded.subList(0,
                Math.min(MAX_ANCESTORS, bounded.size()))));
        _slotsHash = slotsHash;
        _tombstones = Collections.unmodifiableList(new ArrayList<>(tombstones));
    }

    public long getRev() { return _rev; }
    public UUID getId() { return _id; }
    public List<UUID> getAncestors() { return _ancestors; }
    public String getSlotsHash() { return _slotsHash; }
    public List<Tombstone> getTombstones() { return _tombstones; }

    public JSONObject toJson() throws JSONException {
        JSONArray ancestors = new JSONArray();
        for (UUID id : _ancestors) {
            ancestors.put(id.toString());
        }
        JSONArray tombstones = new JSONArray();
        for (Tombstone t : _tombstones) {
            tombstones.put(t.toJson());
        }
        return new JSONObject().put("v", VERSION).put("rev", _rev).put("id", _id.toString())
                .put("ancestors", ancestors).put("slots_hash", _slotsHash)
                .put("tombstones", tombstones);
    }

    public static SyncMeta fromJson(JSONObject obj) throws JSONException {
        int version = obj.getInt("v");
        if (version != VERSION) {
            throw new UnsupportedVersionException(version);
        }
        List<UUID> ancestors = new ArrayList<>();
        JSONArray array = obj.getJSONArray("ancestors");
        for (int i = 0; i < array.length(); i++) {
            ancestors.add(UUID.fromString(array.getString(i)));
        }
        List<Tombstone> tombstones = new ArrayList<>();
        array = obj.getJSONArray("tombstones");
        for (int i = 0; i < array.length(); i++) {
            tombstones.add(Tombstone.fromJson(array.getJSONObject(i)));
        }
        return new SyncMeta(obj.getLong("rev"), UUID.fromString(obj.getString("id")), ancestors,
                obj.getString("slots_hash"), tombstones);
    }

    /** Parents first, then alternating ancestry so neither merged branch is starved. */
    public static SyncMeta next(SyncMeta base, SyncMeta remote, String slotsHash,
                                List<Tombstone> tombstones, long now) {
        List<UUID> parents = new ArrayList<>();
        if (base != null) { parents.add(base.getId()); }
        if (remote != null) { parents.add(remote.getId()); }
        for (int i = 0; i < MAX_ANCESTORS; i++) {
            if (base != null && i < base._ancestors.size()) { parents.add(base._ancestors.get(i)); }
            if (remote != null && i < remote._ancestors.size()) { parents.add(remote._ancestors.get(i)); }
        }
        long rev = Math.addExact(Math.max(base == null ? 0 : base._rev,
                remote == null ? 0 : remote._rev), 1);
        return new SyncMeta(rev, UUID.randomUUID(), parents, slotsHash, prune(tombstones, now));
    }

    public static List<Tombstone> prune(List<Tombstone> input, long now) {
        List<Tombstone> result = new ArrayList<>();
        // Deterministic tie breaking also makes truncation independent of input order.
        List<Tombstone> sorted = new ArrayList<>(input);
        sorted.sort(Comparator.comparingLong((Tombstone t) -> t.at).reversed()
                .thenComparing(t -> t.kind).thenComparing(t -> t.uuid.toString())
                .thenComparing(t -> t.hash));
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (Tombstone t : sorted) {
            if (t.at >= now - RETENTION_SECONDS
                    && seen.add(t.kind + ":" + t.uuid + ":" + t.hash)) {
                result.add(t);
                if (result.size() == MAX_TOMBSTONES) { break; }
            }
        }
        return Collections.unmodifiableList(result);
    }
}
