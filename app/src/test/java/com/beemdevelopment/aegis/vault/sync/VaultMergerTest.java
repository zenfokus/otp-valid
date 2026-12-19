package com.beemdevelopment.aegis.vault.sync;

import com.beemdevelopment.aegis.vault.Vault;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Collections;
import java.util.UUID;

import static org.junit.Assert.*;

public class VaultMergerTest {
    static String id(int n) { return new UUID(0, n).toString(); }
    static JSONObject entry(int n) throws Exception {
        return new JSONObject().put("uuid", id(n)).put("type", "totp")
                .put("name", "name").put("issuer", "issuer").put("note", "")
                .put("favorite", false).put("icon", JSONObject.NULL).put("groups", new JSONArray())
                .put("info", new JSONObject().put("secret", "JBSWY3DPEHPK3PXP")
                        .put("algo", "SHA1").put("digits", 6).put("period", 30));
    }
    static JSONObject group(int n, String name) throws Exception {
        return new JSONObject().put("uuid", id(n)).put("name", name);
    }
    static JSONObject vault(JSONObject... entries) throws Exception {
        JSONArray array = new JSONArray();
        for (JSONObject entry : entries) { array.put(entry); }
        return new JSONObject().put("version", 3).put("entries", array)
                .put("groups", new JSONArray()).put("icons_optimized", true);
    }
    static JSONObject copy(JSONObject obj) throws Exception { return new JSONObject(obj.toString()); }
    static JSONObject first(JSONObject vault) throws Exception { return vault.getJSONArray("entries").getJSONObject(0); }
    private MergeResult result(JSONObject b, JSONObject l, JSONObject r) throws Exception {
        return new VaultMerger().merge(b, l, r, 1000);
    }
    private JSONObject merge(JSONObject b, JSONObject l, JSONObject r) throws Exception {
        return result(b, l, r).getVaultJson();
    }
    private void same(JSONObject a, JSONObject b) throws Exception {
        assertEquals(SyncCanonical.canonicalize(Vault.fromJson(a).toJson()),
                SyncCanonical.canonicalize(Vault.fromJson(b).toJson()));
    }
    private void fields(String field, Object left, Object right) throws Exception {
        JSONObject b = vault(entry(1)), l = copy(b), r = copy(b);
        first(l).put(field, left);
        first(r).put(field, right);
        MergeResult result = result(b, l, r);
        assertEquals(1, result.getConflictCount());
        JSONObject merged = result.getVaultJson();
        assertEquals(2, merged.getJSONArray("entries").length());
        same(l, vault(first(merged)));
        assertEquals(right, merged.getJSONArray("entries").getJSONObject(1).get(field));
    }
    @Test public void identityProperty() throws Exception {
        for (int i = 1; i < 20; i++) {
            JSONObject x = vault(entry(i), entry(i + 100));
            x.getJSONArray("groups").put(group(500, "group"));
            first(x).getJSONArray("groups").put(id(500));
            same(x, merge(x, x, x));
            assertFalse(result(x, x, x).isLocalChanged());
            assertFalse(result(x, x, x).isRemoteChanged());
        }
    }
    @Test public void onlyLocalEdit() throws Exception {
        JSONObject b = vault(entry(1)), l = copy(b);
        first(l).put("name", "local");
        same(l, merge(b, l, b));
        assertFalse(result(b, l, b).isLocalChanged());
        assertTrue(result(b, l, b).isRemoteChanged());
    }
    @Test public void onlyRemoteEdit() throws Exception {
        JSONObject b = vault(entry(1)), r = copy(b);
        first(r).put("issuer", "remote");
        same(r, merge(b, b, r));
        assertTrue(result(b, b, r).isLocalChanged());
        assertFalse(result(b, b, r).isRemoteChanged());
    }
    @Test public void sameChangeOnlyOnce() throws Exception {
        JSONObject b = vault(entry(1)), l = copy(b);
        first(l).put("note", "same");
        same(l, merge(b, l, copy(l)));
    }
    @Test public void distinctFieldsCombined() throws Exception {
        JSONObject b = vault(entry(1)), l = copy(b), r = copy(b);
        first(l).put("name", "local");
        first(r).put("issuer", "remote");
        JSONObject m = merge(b, l, r);
        assertEquals("local", first(m).getString("name"));
        assertEquals("remote", first(m).getString("issuer"));
        assertEquals(0, result(b, l, r).getConflictCount());
    }
    @Test public void nameConflict() throws Exception { fields("name", "left", "right"); }
    @Test public void issuerConflict() throws Exception { fields("issuer", "left", "right"); }
    @Test public void noteConflict() throws Exception { fields("note", "left", "right"); }
    @Test public void favoriteAndNoteMerge() throws Exception {
        JSONObject b = vault(entry(1)), l = copy(b), r = copy(b);
        first(l).put("favorite", true);
        first(r).put("note", "remote");
        assertTrue(first(merge(b, l, r)).getBoolean("favorite"));
        assertEquals("remote", first(merge(b, l, r)).getString("note"));
    }
    @Test public void deterministicConflictIdAndGroup() throws Exception {
        JSONObject b = vault(entry(1)), l = copy(b), r = copy(b);
        first(l).put("name", "local"); first(r).put("name", "remote");
        JSONObject m = merge(b, l, r);
        JSONObject conflict = m.getJSONArray("entries").getJSONObject(1);
        assertEquals(VaultMerger.conflictId(id(1), first(r)).toString(), conflict.getString("uuid"));
        assertEquals(VaultMerger.CONFLICT_GROUP_ID.toString(), conflict.getJSONArray("groups").getString(0));
        assertEquals("Sync-Konflikte", m.getJSONArray("groups").getJSONObject(0).getString("name"));
        same(m, merge(b, l, r));
    }
    @Test public void repeatedConflictDoesNotCopyCopies() throws Exception {
        JSONObject b = vault(entry(1)), l = copy(b), r = copy(b);
        first(l).put("name", "local"); first(r).put("name", "remote");
        JSONObject once = merge(b, l, r);
        assertEquals(2, merge(b, once, r).getJSONArray("entries").length());
        same(once, merge(once, once, copy(once)));
    }
    @Test public void emptyConflictGroupRemoved() throws Exception {
        JSONObject x = vault(entry(1));
        x.getJSONArray("groups").put(new JSONObject().put("uuid", VaultMerger.CONFLICT_GROUP_ID.toString())
                .put("name", "Sync-Konflikte"));
        assertEquals(0, merge(x, x, x).getJSONArray("groups").length());
    }
    @Test public void deletedVersusUnchangedCreatesTombstone() throws Exception {
        JSONObject b = vault(entry(1));
        MergeResult m = result(b, vault(), b);
        assertEquals(0, m.getVaultJson().getJSONArray("entries").length());
        assertEquals(1, m.getTombstones().size());
        assertEquals(SyncCanonical.entryHash(first(b)), m.getTombstones().get(0).hash);
        assertEquals(1000, m.getTombstones().get(0).at);
    }
    @Test public void deletedVersusEditedKeepsEdit() throws Exception {
        JSONObject b = vault(entry(1)), r = copy(b);
        first(r).put("note", "edited");
        same(r, merge(b, vault(), r));
        assertTrue(result(b, vault(), r).getTombstones().isEmpty());
    }
    @Test public void bothDeleted() throws Exception {
        MergeResult m = result(vault(entry(1)), vault(), vault());
        assertEquals(0, m.getVaultJson().getJSONArray("entries").length());
        assertEquals(1, m.getTombstones().size());
    }
    private JSONObject withTombstone(JSONObject v, JSONObject deleted, String kind) throws Exception {
        SyncMeta meta = new SyncMeta(1, UUID.randomUUID(), Collections.emptyList(),
                SyncCanonical.hash(new JSONArray()), Collections.singletonList(new SyncMeta.Tombstone(
                UUID.fromString(deleted.getString("uuid")), kind, SyncCanonical.hash(deleted), 100)));
        return v.put("sync", meta.toJson());
    }
    @Test public void unknownBaseMatchingRemoteTombstoneDeletes() throws Exception {
        JSONObject e = entry(1), r = withTombstone(vault(), e, "entry");
        assertEquals(0, merge(null, vault(e), r).getJSONArray("entries").length());
    }
    @Test public void unknownBaseMatchingLocalTombstoneDeletes() throws Exception {
        JSONObject e = entry(1), l = withTombstone(vault(), e, "entry");
        assertEquals(0, merge(null, l, vault(e)).getJSONArray("entries").length());
    }
    @Test public void unknownBaseDifferentHashKeepsAndDropsTombstone() throws Exception {
        JSONObject e = entry(1), r = withTombstone(vault(), e, "entry");
        e.put("name", "edited");
        MergeResult m = result(null, vault(e), r);
        assertEquals(1, m.getVaultJson().getJSONArray("entries").length());
        assertTrue(m.getTombstones().isEmpty());
    }
    @Test public void unknownBaseWithoutTombstonePreservesBothSides() throws Exception {
        assertEquals(2, merge(null, vault(entry(1)), vault(entry(2))).getJSONArray("entries").length());
    }
    @Test public void expiredTombstoneMustNotDelete() throws Exception {
        JSONObject e = entry(1), r = withTombstone(vault(), e, "entry");
        MergeResult m = new VaultMerger().merge(null, vault(e), r, SyncMeta.RETENTION_SECONDS + 101);
        assertEquals(1, m.getVaultJson().getJSONArray("entries").length());
    }
    @Test public void sameUuidNewEqualOnlyOnce() throws Exception {
        JSONObject v = vault(entry(1));
        same(v, merge(null, v, copy(v)));
    }
    @Test public void sameUuidNewConflictingFieldsCopies() throws Exception {
        JSONObject l = vault(entry(1)), r = copy(l);
        first(l).put("name", "local"); first(r).put("name", "remote");
        assertEquals(2, merge(null, l, r).getJSONArray("entries").length());
    }
    @Test public void sameUuidNewDifferentGroupsUnion() throws Exception {
        JSONObject l = vault(entry(1)), r = copy(l);
        l.getJSONArray("groups").put(group(10, "a")); r.getJSONArray("groups").put(group(11, "b"));
        first(l).getJSONArray("groups").put(id(10)); first(r).getJSONArray("groups").put(id(11));
        assertEquals(2, first(merge(null, l, r)).getJSONArray("groups").length());
        assertEquals(1, merge(null, l, r).getJSONArray("entries").length());
    }
    private JSONObject grouped() throws Exception {
        JSONObject b = vault(entry(1));
        b.getJSONArray("groups").put(group(10, "a")).put(group(11, "b")).put(group(12, "c"));
        first(b).getJSONArray("groups").put(id(10));
        return b;
    }
    @Test public void groupMembershipAdditionsUnion() throws Exception {
        JSONObject b = grouped(), l = copy(b), r = copy(b);
        first(l).getJSONArray("groups").put(id(11)); first(r).getJSONArray("groups").put(id(12));
        assertEquals(3, first(merge(b, l, r)).getJSONArray("groups").length());
    }
    @Test public void groupMembershipRemovalsUnion() throws Exception {
        JSONObject b = grouped(); first(b).getJSONArray("groups").put(id(11)).put(id(12));
        JSONObject l = copy(b), r = copy(b);
        first(l).put("groups", new JSONArray().put(id(10)).put(id(11)));
        first(r).put("groups", new JSONArray().put(id(10)).put(id(12)));
        assertEquals(1, first(merge(b, l, r)).getJSONArray("groups").length());
    }
    @Test public void groupOneSidedRename() throws Exception {
        JSONObject b = grouped(), r = copy(b);
        r.getJSONArray("groups").getJSONObject(0).put("name", "renamed");
        assertEquals("renamed", merge(b, b, r).getJSONArray("groups").getJSONObject(0).getString("name"));
    }
    @Test public void groupConcurrentRenameLocalWins() throws Exception {
        JSONObject b = grouped(), l = copy(b), r = copy(b);
        l.getJSONArray("groups").getJSONObject(0).put("name", "local");
        r.getJSONArray("groups").getJSONObject(0).put("name", "remote");
        assertEquals("local", merge(b, l, r).getJSONArray("groups").getJSONObject(0).getString("name"));
    }
    @Test public void groupDeletedVersusRenamedKept() throws Exception {
        JSONObject b = grouped(), l = copy(b), r = copy(b);
        l.getJSONArray("groups").remove(0);
        r.getJSONArray("groups").getJSONObject(0).put("name", "renamed");
        assertEquals(3, merge(b, l, r).getJSONArray("groups").length());
    }
    @Test public void deletedGroupReferencesRemoved() throws Exception {
        JSONObject b = grouped(), l = copy(b);
        l.getJSONArray("groups").remove(0);
        assertEquals(0, first(merge(b, l, b)).getJSONArray("groups").length());
    }
    @Test public void newSameNameGroupsCoalescedAndReferencesRewritten() throws Exception {
        JSONObject l = vault(entry(1)), r = vault(entry(2));
        l.getJSONArray("groups").put(group(10, "same")); r.getJSONArray("groups").put(group(11, "same"));
        first(l).getJSONArray("groups").put(id(10)); first(r).getJSONArray("groups").put(id(11));
        JSONObject m = merge(null, l, r);
        assertEquals(1, m.getJSONArray("groups").length());
        assertEquals(id(10), m.getJSONArray("entries").getJSONObject(1).getJSONArray("groups").getString(0));
    }
    @Test public void unknownBaseGroupTombstone() throws Exception {
        JSONObject l = grouped(), r = withTombstone(vault(), group(10, "a"), "group");
        JSONObject m = merge(null, l, r);
        assertEquals(2, m.getJSONArray("groups").length());
        assertEquals(0, first(m).getJSONArray("groups").length());
    }
    @Test public void remoteReorderSelectedWhenLocalUnchanged() throws Exception {
        JSONObject b = vault(entry(1), entry(2)), r = vault(entry(2), entry(1));
        assertEquals(id(2), first(merge(b, b, r)).getString("uuid"));
    }
    @Test public void localReorderSelected() throws Exception {
        JSONObject b = vault(entry(1), entry(2)), l = vault(entry(2), entry(1));
        assertEquals(id(2), first(merge(b, l, b)).getString("uuid"));
    }
    @Test public void concurrentReorderLocalWins() throws Exception {
        JSONObject b = vault(entry(1), entry(2), entry(3));
        JSONObject l = vault(entry(2), entry(1), entry(3)), r = vault(entry(3), entry(2), entry(1));
        same(l, merge(b, l, r));
    }
    @Test public void newRemoteEntriesAppendedInRemoteOrder() throws Exception {
        JSONObject b = vault(entry(1)), r = vault(entry(3), entry(1), entry(2));
        JSONObject m = merge(b, b, r);
        assertEquals(id(1), first(m).getString("uuid"));
        assertEquals(id(3), m.getJSONArray("entries").getJSONObject(1).getString("uuid"));
        assertEquals(id(2), m.getJSONArray("entries").getJSONObject(2).getString("uuid"));
    }
    @Test public void iconsOptimizedAnd() throws Exception {
        JSONObject b = vault(entry(1)), r = copy(b).put("icons_optimized", false);
        assertFalse(merge(b, b, r).getBoolean("icons_optimized"));
        assertFalse(merge(b, r, b).getBoolean("icons_optimized"));
    }
    private JSONObject hotp() throws Exception {
        JSONObject b = vault(entry(1));
        first(b).put("type", "hotp");
        first(b).getJSONObject("info").remove("period");
        first(b).getJSONObject("info").put("counter", 1);
        return b;
    }
    @Test public void hotpCounterMaximum() throws Exception {
        JSONObject b = hotp(), l = copy(b), r = copy(b);
        first(l).getJSONObject("info").put("counter", 5);
        first(r).getJSONObject("info").put("counter", 9);
        assertEquals(9, first(merge(b, l, r)).getJSONObject("info").getLong("counter"));
        assertEquals(0, result(b, l, r).getConflictCount());
    }
    @Test public void hotpDifferentSecretsConflict() throws Exception {
        JSONObject b = hotp(), l = copy(b), r = copy(b);
        first(l).getJSONObject("info").put("counter", 5);
        first(r).getJSONObject("info").put("counter", 9).put("secret", "JBSWY3DP");
        assertEquals(1, result(b, l, r).getConflictCount());
    }
    @Test public void otpParametersNeverCombined() throws Exception {
        JSONObject b = vault(entry(1)), l = copy(b), r = copy(b);
        first(l).getJSONObject("info").put("digits", 8);
        first(r).getJSONObject("info").put("period", 60);
        assertEquals(1, result(b, l, r).getConflictCount());
        assertEquals(30, first(merge(b, l, r)).getJSONObject("info").getInt("period"));
    }
    @Test public void typeAndParametersAtomic() throws Exception {
        JSONObject b = vault(entry(1)), l = copy(b), r = copy(b);
        first(l).put("type", "hotp");
        first(l).getJSONObject("info").remove("period");
        first(l).getJSONObject("info").put("counter", 7);
        first(r).getJSONObject("info").put("digits", 8);
        assertEquals(1, result(b, l, r).getConflictCount());
        assertEquals("hotp", first(merge(b, l, r)).getString("type"));
        assertEquals(6, first(merge(b, l, r)).getJSONObject("info").getInt("digits"));
    }
    private JSONObject codes() throws Exception {
        JSONObject b = vault(entry(1));
        first(b).put("recovery_codes", new JSONArray()
                .put(new JSONObject().put("code", "a").put("used", false).put("used_at", JSONObject.NULL))
                .put(new JSONObject().put("code", "b").put("used", false).put("used_at", JSONObject.NULL)));
        return b;
    }
    @Test public void recoveryUsedOr() throws Exception {
        JSONObject b = codes(), l = copy(b), r = copy(b);
        first(l).getJSONArray("recovery_codes").getJSONObject(0).put("used", true).put("used_at", 100);
        first(r).getJSONArray("recovery_codes").getJSONObject(1).put("used", true).put("used_at", 200);
        JSONArray codes = first(merge(b, l, r)).getJSONArray("recovery_codes");
        assertTrue(codes.getJSONObject(0).getBoolean("used"));
        assertTrue(codes.getJSONObject(1).getBoolean("used"));
        assertEquals(100, codes.getJSONObject(0).getLong("used_at"));
        assertEquals(200, codes.getJSONObject(1).getLong("used_at"));
    }
    @Test public void recoveryTimestampsMaximum() throws Exception {
        JSONObject b = codes(), l = copy(b), r = copy(b);
        first(l).getJSONArray("recovery_codes").getJSONObject(0).put("used", true).put("used_at", 100);
        first(r).getJSONArray("recovery_codes").getJSONObject(0).put("used", true).put("used_at", 200);
        assertEquals(200, first(merge(b, l, r)).getJSONArray("recovery_codes").getJSONObject(0).getLong("used_at"));
    }
    @Test public void recoveryDifferentCodesConflict() throws Exception {
        JSONObject b = codes(), l = copy(b), r = copy(b);
        first(l).getJSONArray("recovery_codes").getJSONObject(0).put("code", "local");
        first(r).getJSONArray("recovery_codes").getJSONObject(0).put("code", "remote");
        assertEquals(1, result(b, l, r).getConflictCount());
    }
    @Test public void sideSwapPropertyForNonconflictingEdits() throws Exception {
        for (int i = 1; i < 20; i++) {
            JSONObject b = vault(entry(i)), l = copy(b), r = copy(b);
            first(l).put("name", "local" + i); first(r).put("note", "remote" + i);
            same(merge(b, l, r), merge(b, r, l));
        }
    }
    @Test public void sideSwapDeletionProperty() throws Exception {
        JSONObject b = vault(entry(1));
        same(merge(b, vault(), b), merge(b, b, vault()));
    }
    @Test public void sideSwapHotpProperty() throws Exception {
        JSONObject b = hotp(), l = copy(b), r = copy(b);
        first(l).getJSONObject("info").put("counter", 5); first(r).getJSONObject("info").put("counter", 9);
        same(merge(b, l, r), merge(b, r, l));
    }
    @Test public void detachedResultAndInputsUnchanged() throws Exception {
        JSONObject b = vault(entry(1)), l = copy(b), r = copy(b);
        first(l).put("name", "local"); first(r).put("note", "remote");
        String before = l.toString(); MergeResult result = result(b, l, r);
        first(result.getVaultJson()).put("name", "mutated");
        assertEquals("local", first(result.getVaultJson()).getString("name"));
        assertEquals(before, l.toString());
    }
    private void icon(JSONObject entry, String bytes, String hash) throws Exception {
        entry.put("icon", bytes).put("icon_mime", "image/png").put("icon_hash", hash);
    }
    @Test public void iconAndNameMerge() throws Exception {
        JSONObject b = vault(entry(1)), l = copy(b), r = copy(b);
        first(l).put("name", "local");
        icon(first(r), "AQI=", String.join("", Collections.nCopies(64, "a")));
        JSONObject m = first(merge(b, l, r));
        assertEquals("local", m.getString("name"));
        assertEquals("AQI=", m.getString("icon"));
        assertEquals("image/png", m.getString("icon_mime"));
    }
    @Test public void concurrentIconsConflictAsWholeField() throws Exception {
        JSONObject b = vault(entry(1)), l = copy(b), r = copy(b);
        icon(first(l), "AQI=", String.join("", Collections.nCopies(64, "a")));
        icon(first(r), "AwQ=", String.join("", Collections.nCopies(64, "b")));
        MergeResult m = result(b, l, r);
        assertEquals(1, m.getConflictCount());
        assertEquals("AQI=", first(m.getVaultJson()).getString("icon"));
        assertEquals("AwQ=", m.getVaultJson().getJSONArray("entries").getJSONObject(1).getString("icon"));
    }
    @Test public void iconEqualityUsesHash() throws Exception {
        JSONObject b = vault(entry(1)), l = copy(b), r = copy(b);
        String hash = String.join("", Collections.nCopies(64, "a"));
        icon(first(l), "AQI=", hash); icon(first(r), "AwQ=", hash);
        assertEquals(0, result(b, l, r).getConflictCount());
    }
    @Test public void sideSwapRecoveryProperty() throws Exception {
        JSONObject b = codes(), l = copy(b), r = copy(b);
        first(l).getJSONArray("recovery_codes").getJSONObject(0).put("used", true).put("used_at", 100);
        first(r).getJSONArray("recovery_codes").getJSONObject(1).put("used", true).put("used_at", 200);
        same(merge(b, l, r), merge(b, r, l));
    }
    @Test public void sideSwapMembershipProperty() throws Exception {
        JSONObject b = grouped(), l = copy(b), r = copy(b);
        first(l).getJSONArray("groups").put(id(11)); first(r).getJSONArray("groups").put(id(12));
        same(merge(b, l, r), merge(b, r, l));
    }
    @Test public void sideSwapConflictPreservesBothPayloads() throws Exception {
        JSONObject b = vault(entry(1)), l = copy(b), r = copy(b);
        first(l).put("name", "local"); first(r).put("name", "remote");
        JSONObject forward = merge(b, l, r), reverse = merge(b, r, l);
        assertEquals(first(forward).getString("name"), reverse.getJSONArray("entries").getJSONObject(1).getString("name"));
        assertEquals(first(reverse).getString("name"), forward.getJSONArray("entries").getJSONObject(1).getString("name"));
    }

    @Test public void deletionUsesEntryEquivalenceForIcon() throws Exception {
        JSONObject b = vault(entry(1));
        String hash = String.join("", Collections.nCopies(64, "a"));
        icon(first(b), "AQI=", hash);
        JSONObject r = copy(b);
        icon(first(r), "AwQ=", hash);
        assertEquals(0, merge(b, vault(), r).getJSONArray("entries").length());
    }
    @Test public void remoteNewEntriesAppendEvenWhenRemoteReordersCommonEntries() throws Exception {
        JSONObject b = vault(entry(1), entry(2)), r = vault(entry(3), entry(2), entry(1));
        JSONObject m = merge(b, b, r);
        assertEquals(id(2), first(m).getString("uuid"));
        assertEquals(id(1), m.getJSONArray("entries").getJSONObject(1).getString("uuid"));
        assertEquals(id(3), m.getJSONArray("entries").getJSONObject(2).getString("uuid"));
    }

    @Test public void baseTombstoneWorksWithoutLocalSyncObject() throws Exception {
        JSONObject e = entry(1), b = withTombstone(vault(), e, "entry");
        MergeResult m = result(b, vault(), vault(e));
        assertEquals(0, m.getVaultJson().getJSONArray("entries").length());
        assertEquals(1, m.getTombstones().size());
    }
    @Test public void baseTombstoneDoesNotDiscardRemoteEdit() throws Exception {
        JSONObject e = entry(1), b = withTombstone(vault(), e, "entry");
        e.put("name", "edited");
        MergeResult m = result(b, vault(), vault(e));
        assertEquals(1, m.getVaultJson().getJSONArray("entries").length());
        assertTrue(m.getTombstones().isEmpty());
    }

}
