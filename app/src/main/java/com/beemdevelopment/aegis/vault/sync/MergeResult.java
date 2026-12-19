package com.beemdevelopment.aegis.vault.sync;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A detached result. Changed flags describe differences from each respective input. */
public final class MergeResult {
    private final String _vaultJson;
    private final int _conflicts;
    private final List<SyncMeta.Tombstone> _tombstones;
    private final boolean _localChanged;
    private final boolean _remoteChanged;

    MergeResult(JSONObject vault, int conflicts, List<SyncMeta.Tombstone> tombstones,
                boolean localChanged, boolean remoteChanged) {
        _vaultJson = vault.toString();
        _conflicts = conflicts;
        _tombstones = Collections.unmodifiableList(new ArrayList<>(tombstones));
        _localChanged = localChanged;
        _remoteChanged = remoteChanged;
    }

    public JSONObject getVaultJson() throws JSONException { return new JSONObject(_vaultJson); }
    public int getConflictCount() { return _conflicts; }
    public List<SyncMeta.Tombstone> getTombstones() { return _tombstones; }
    public boolean isLocalChanged() { return _localChanged; }
    public boolean isRemoteChanged() { return _remoteChanged; }
}
