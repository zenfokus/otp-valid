package com.beemdevelopment.aegis.vault.sync;

import com.beemdevelopment.aegis.vault.Vault;
import com.beemdevelopment.aegis.vault.VaultException;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.beemdevelopment.aegis.vault.VaultEntryException;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Stateless three-way merge. Inputs and outputs contain plaintext vault JSON only. */
public final class VaultMerger {
    public static final UUID CONFLICT_GROUP_ID = UUID.nameUUIDFromBytes(
            "otp-valid:sync-conflicts".getBytes(StandardCharsets.UTF_8));

    public MergeResult merge(JSONObject base, JSONObject local, JSONObject remote, long now)
            throws JSONException, VaultException {
        List<SyncMeta.Tombstone> bt = SyncMeta.prune(tombstones(base), now);
        List<SyncMeta.Tombstone> lt = new ArrayList<>(bt);
        lt.addAll(SyncMeta.prune(tombstones(local), now));
        List<SyncMeta.Tombstone> rt = new ArrayList<>(bt);
        rt.addAll(SyncMeta.prune(tombstones(remote), now));
        List<SyncMeta.Tombstone> tombstones = new ArrayList<>(bt);
        tombstones.addAll(lt);
        tombstones.addAll(rt);
        JSONObject b = normalize(base);
        JSONObject l = normalize(local);
        JSONObject r = normalize(remote);
        Map<String, JSONObject> bg = index(b.getJSONArray("groups"));
        Map<String, JSONObject> lg = index(l.getJSONArray("groups"));
        Map<String, JSONObject> rg = index(r.getJSONArray("groups"));
        // Coalesce independently created groups, preferring the local identity.
        for (String rid : new ArrayList<>(rg.keySet())) {
            if (bg.containsKey(rid) || lg.containsKey(rid)) { continue; }
            for (String lid : lg.keySet()) {
                if (!bg.containsKey(lid) && lg.get(lid).getString("name")
                        .equals(rg.get(rid).getString("name"))) {
                    rewriteGroup(r.getJSONArray("entries"), rid, lid);
                    rg.remove(rid);
                    break;
                }
            }
        }
        Map<String, JSONObject> groups = mergeObjects(bg, lg, rg, false, lt, rt, tombstones, now);
        Map<String, JSONObject> be = index(b.getJSONArray("entries"));
        Map<String, JSONObject> le = index(l.getJSONArray("entries"));
        Map<String, JSONObject> re = index(r.getJSONArray("entries"));
        Map<String, JSONObject> entries = mergeObjects(be, le, re, true, lt, rt, tombstones, now);
        boolean hasConflicts = false;
        int conflicts = 0;
        for (JSONObject entry : entries.values()) {
            if (strings(entry.optJSONArray("groups")).contains(CONFLICT_GROUP_ID.toString())) {
                hasConflicts = true;
                conflicts++;
            }
        }
        if (hasConflicts) {
            groups.put(CONFLICT_GROUP_ID.toString(), new JSONObject()
                    .put("uuid", CONFLICT_GROUP_ID.toString()).put("name", "Sync-Konflikte"));
        } else {
            groups.remove(CONFLICT_GROUP_ID.toString());
        }
        for (JSONObject entry : entries.values()) {
            List<String> refs = strings(entry.optJSONArray("groups"));
            refs.retainAll(groups.keySet());
            entry.put("groups", array(refs));
        }
        // Surviving edits invalidate deletion markers for that object.
        tombstones.removeIf(t -> ("entry".equals(t.kind) ? entries : groups)
                .containsKey(t.uuid.toString()));
        JSONObject result = new JSONObject().put("version", l.getInt("version"))
                .put("entries", ordered(be, le, re, entries))
                .put("groups", ordered(bg, lg, rg, groups))
                .put("icons_optimized", l.getBoolean("icons_optimized")
                        && r.getBoolean("icons_optimized"));
        // Validate and detach using the existing vault parser and UUIDMap model.
        result = Vault.fromJson(result).toJson();
        return new MergeResult(result, conflicts, SyncMeta.prune(tombstones, now),
                !SyncCanonical.equal(result, l), !SyncCanonical.equal(result, normalize(remote)));
    }

    private static JSONObject normalize(JSONObject vault) throws VaultException, JSONException {
        if (vault == null) {
            return new Vault().toJson();
        }
        return Vault.fromJson(SyncCanonical.copy(vault)).toJson();
    }

    private static List<SyncMeta.Tombstone> tombstones(JSONObject vault) throws JSONException {
        return vault != null && vault.has("sync")
                ? SyncMeta.fromJson(vault.getJSONObject("sync")).getTombstones()
                : Collections.emptyList();
    }

    private static Map<String, JSONObject> mergeObjects(Map<String, JSONObject> base,
            Map<String, JSONObject> local, Map<String, JSONObject> remote, boolean entries,
            List<SyncMeta.Tombstone> localTombs, List<SyncMeta.Tombstone> remoteTombs,
            List<SyncMeta.Tombstone> tombstones, long now) throws JSONException {
        Map<String, JSONObject> result = new LinkedHashMap<>();
        Map<String, JSONObject> copies = new LinkedHashMap<>();
        Set<String> ids = new LinkedHashSet<>(local.keySet());
        ids.addAll(remote.keySet());
        ids.addAll(base.keySet());
        String kind = entries ? "entry" : "group";
        for (String id : ids) {
            JSONObject b = base.get(id), l = local.get(id), r = remote.get(id);
            JSONObject merged = null;
            if (l == null || r == null) {
                JSONObject survivor = l == null ? r : l;
                if (survivor != null) {
                    if (b != null && objectEqual(survivor, b, entries)) {
                        tombstones.add(new SyncMeta.Tombstone(UUID.fromString(id), kind,
                                SyncCanonical.hash(b), now));
                    } else if (b != null || !deleted(survivor, kind,
                            l == null ? localTombs : remoteTombs)) {
                        merged = SyncCanonical.copy(survivor);
                    }
                } else if (b != null) {
                    tombstones.add(new SyncMeta.Tombstone(UUID.fromString(id), kind,
                            SyncCanonical.hash(b), now));
                }
            } else if (objectEqual(l, r, entries) || objectEqual(b, r, entries)) {
                merged = SyncCanonical.copy(l);
            } else if (objectEqual(b, l, entries)) {
                merged = SyncCanonical.copy(r);
            } else if (!entries) {
                merged = SyncCanonical.copy(l); // Concurrent group renames: local wins.
            } else {
                merged = mergeEntry(b, l, r);
                if (merged == null) {
                    merged = SyncCanonical.copy(l);
                    JSONObject copy = SyncCanonical.copy(r);
                    String copyId = conflictId(id, r).toString();
                    copy.put("uuid", copyId);
                    List<String> refs = strings(copy.optJSONArray("groups"));
                    if (!refs.contains(CONFLICT_GROUP_ID.toString())) {
                        refs.add(CONFLICT_GROUP_ID.toString());
                    }
                    copy.put("groups", array(refs));
                    // A previously received copy is reused rather than copied again.
                    if (!local.containsKey(copyId) && !remote.containsKey(copyId)) {
                        copies.put(copyId, copy);
                    }
                }
            }
            if (merged != null) { result.put(id, merged); }
        }
        copies.forEach(result::putIfAbsent);
        return result;
    }

    private static boolean objectEqual(JSONObject a, JSONObject b, boolean entries)
            throws JSONException {
        if (a == null || b == null) { return a == b; }
        if (!entries) { return SyncCanonical.equal(a, b); }
        try {
            return VaultEntry.fromJson(a).equivalates(VaultEntry.fromJson(b));
        } catch (VaultEntryException e) {
            throw new JSONException(e.getMessage());
        }
    }

    public static UUID conflictId(String originalId, JSONObject remote) throws JSONException {
        return UUID.nameUUIDFromBytes((originalId + ":" + SyncCanonical.entryHash(remote))
                .getBytes(StandardCharsets.UTF_8));
    }

    private static boolean deleted(JSONObject obj, String kind, List<SyncMeta.Tombstone> tombs)
            throws JSONException {
        for (SyncMeta.Tombstone t : tombs) {
            if (t.kind.equals(kind) && t.uuid.toString().equals(obj.getString("uuid"))
                    && t.hash.equals(SyncCanonical.hash(obj))) { return true; }
        }
        return false;
    }

    /** Null denotes a conflicting field; preserve both complete input versions then. */
    private static JSONObject mergeEntry(JSONObject base, JSONObject local, JSONObject remote)
            throws JSONException {
        JSONObject b = blocks(base), l = blocks(local), r = blocks(remote);
        JSONObject result = SyncCanonical.copy(l);
        Set<String> fields = new LinkedHashSet<>();
        l.keys().forEachRemaining(fields::add);
        r.keys().forEachRemaining(fields::add);
        for (String field : fields) {
            Object bv = b.opt(field), lv = l.opt(field), rv = r.opt(field);
            Object value;
            if (fieldEqual(field, lv, rv) || fieldEqual(field, bv, rv)) { value = lv; }
            else if (fieldEqual(field, bv, lv)) { value = rv; }
            else if (field.equals("groups")) {
                value = mergeSet((JSONArray) bv, (JSONArray) lv, (JSONArray) rv);
            } else if (field.equals("otp") && hotpCompatible(lv, rv)) {
                JSONObject otp = SyncCanonical.copy((JSONObject) lv);
                otp.getJSONObject("info").put("counter", Math.max(
                        ((JSONObject) lv).getJSONObject("info").getLong("counter"),
                        ((JSONObject) rv).getJSONObject("info").getLong("counter")));
                value = otp;
            } else if (field.equals("recovery_codes")) {
                value = mergeCodes((JSONArray) lv, (JSONArray) rv);
                if (value == null) { return null; }
            } else { return null; }
            result.put(field, value);
        }
        JSONObject otp = result.getJSONObject("otp");
        result.put("type", otp.get("type")).put("info", otp.get("info"));
        result.remove("otp");
        JSONObject icon = result.getJSONObject("icon_block");
        result.remove("icon_block");
        for (String field : Arrays.asList("icon", "icon_mime", "icon_hash")) {
            if (icon.has(field)) { result.put(field, icon.get(field)); }
            else { result.remove(field); }
        }
        return result;
    }

    private static boolean fieldEqual(String field, Object a, Object b) throws JSONException {
        if (field.equals("icon_block") && a instanceof JSONObject && b instanceof JSONObject) {
            JSONObject left = (JSONObject) a, right = (JSONObject) b;
            if (left.has("icon_hash") && right.has("icon_hash")) {
                return left.getString("icon_hash").equals(right.getString("icon_hash"));
            }
        }
        return SyncCanonical.equal(a, b);
    }

    private static JSONObject blocks(JSONObject entry) throws JSONException {
        JSONObject result = entry == null ? new JSONObject() : SyncCanonical.copy(entry);
        if (entry == null) { return result; }
        result.put("otp", new JSONObject().put("type", result.remove("type"))
                .put("info", result.remove("info")));
        JSONObject icon = new JSONObject();
        for (String field : Arrays.asList("icon", "icon_mime", "icon_hash")) {
            if (result.has(field)) { icon.put(field, result.remove(field)); }
        }
        result.put("icon_block", icon);
        return result;
    }

    private static boolean hotpCompatible(Object l, Object r) throws JSONException {
        if (!(l instanceof JSONObject) || !(r instanceof JSONObject)) { return false; }
        JSONObject left = SyncCanonical.copy((JSONObject) l), right = SyncCanonical.copy((JSONObject) r);
        if (!"hotp".equals(left.optString("type")) || !"hotp".equals(right.optString("type"))) {
            return false;
        }
        left.getJSONObject("info").remove("counter");
        right.getJSONObject("info").remove("counter");
        return SyncCanonical.equal(left, right);
    }

    private static JSONArray mergeCodes(JSONArray l, JSONArray r) throws JSONException {
        if (l == null || r == null || l.length() != r.length()) { return null; }
        Map<String, JSONObject> right = new LinkedHashMap<>();
        for (int i = 0; i < r.length(); i++) {
            JSONObject code = r.getJSONObject(i);
            if (right.put(code.getString("code"), code) != null) { return null; }
        }
        JSONArray result = new JSONArray();
        for (int i = 0; i < l.length(); i++) {
            JSONObject left = l.getJSONObject(i);
            JSONObject other = right.remove(left.getString("code"));
            if (other == null) { return null; }
            JSONObject code = SyncCanonical.copy(left);
            boolean used = left.getBoolean("used") || other.getBoolean("used");
            long at = Math.max(left.optLong("used_at", 0), other.optLong("used_at", 0));
            code.put("used", used).put("used_at", used && at > 0 ? at : JSONObject.NULL);
            result.put(code);
        }
        return result;
    }

    private static JSONArray mergeSet(JSONArray b, JSONArray l, JSONArray r) throws JSONException {
        List<String> base = strings(b), local = strings(l), remote = strings(r);
        Set<String> result = new LinkedHashSet<>(local);
        result.addAll(remote);
        for (String id : base) {
            if (!local.contains(id) || !remote.contains(id)) { result.remove(id); }
        }
        return array(new ArrayList<>(result));
    }

    private static void rewriteGroup(JSONArray entries, String from, String to) throws JSONException {
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.getJSONObject(i);
            List<String> refs = strings(entry.optJSONArray("groups"));
            Collections.replaceAll(refs, from, to);
            entry.put("groups", array(new ArrayList<>(new LinkedHashSet<>(refs))));
        }
    }

    private static JSONArray ordered(Map<String, JSONObject> b, Map<String, JSONObject> l,
            Map<String, JSONObject> r, Map<String, JSONObject> result) {
        Set<String> common = new LinkedHashSet<>(b.keySet());
        common.retainAll(l.keySet());
        common.retainAll(r.keySet());
        List<String> bo = project(b, common), lo = project(l, common), ro = project(r, common);
        Map<String, JSONObject> preferred = lo.equals(bo) && !ro.equals(bo) ? r : l;
        Set<String> order = new LinkedHashSet<>();
        for (String id : preferred.keySet()) {
            if (l.containsKey(id)) { order.add(id); }
        }
        order.addAll(l.keySet());
        order.addAll(r.keySet());
        order.addAll(result.keySet());
        JSONArray array = new JSONArray();
        for (String id : order) {
            if (result.containsKey(id)) { array.put(result.get(id)); }
        }
        return array;
    }

    private static List<String> project(Map<String, JSONObject> map, Set<String> ids) {
        List<String> result = new ArrayList<>(map.keySet());
        result.retainAll(ids);
        return result;
    }

    private static Map<String, JSONObject> index(JSONArray array) throws JSONException {
        Map<String, JSONObject> result = new LinkedHashMap<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject obj = array.getJSONObject(i);
            result.put(obj.getString("uuid"), obj);
        }
        return result;
    }

    private static List<String> strings(JSONArray array) throws JSONException {
        List<String> result = new ArrayList<>();
        if (array != null) {
            for (int i = 0; i < array.length(); i++) { result.add(array.getString(i)); }
        }
        return result;
    }

    private static JSONArray array(List<String> strings) {
        JSONArray result = new JSONArray();
        for (String s : strings) { result.put(s); }
        return result;
    }
}
