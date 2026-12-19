package com.beemdevelopment.aegis.vault.sync;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.*;

public class SyncCanonicalTest {
    @Test public void keysSortedRecursively() throws Exception {
        assertEquals("{\"a\":{\"b\":null,\"c\":true},\"z\":1}",
                SyncCanonical.canonicalize(new JSONObject("{z:1,a:{c:true,b:null}}")));
    }
    @Test public void keyOrderDoesNotChangeHash() throws Exception {
        assertEquals(SyncCanonical.hash(new JSONObject("{a:1,b:[{c:2,d:3}]}")),
                SyncCanonical.hash(new JSONObject("{b:[{d:3,c:2}],a:1}")));
    }
    @Test public void parseSerializeHashStable() throws Exception {
        JSONObject obj = new JSONObject("{s:'a\\nb',num:1.0,nil:null,arr:[true,2]}");
        assertEquals(SyncCanonical.hash(obj), SyncCanonical.hash(new JSONObject(obj.toString())));
    }
    @Test public void arraysKeepOrder() throws Exception {
        assertNotEquals(SyncCanonical.hash(new JSONArray("[1,2]")),
                SyncCanonical.hash(new JSONArray("[2,1]")));
    }
    @Test public void stringsEscaped() throws Exception {
        assertEquals(JSONObject.quote("a\n\"\\"), SyncCanonical.canonicalize("a\n\"\\"));
    }
    @Test public void sha256KnownVector() throws Exception {
        assertEquals("74234e98afe7498fb5daf1f36ac2d78acc339464f950703b8c019892f982b90b",
                SyncCanonical.hash(JSONObject.NULL));
    }
    @Test public void slotOrderDoesNotChangeHash() throws Exception {
        JSONObject a = new JSONObject().put("uuid", VaultMergerTest.id(1)).put("n", 65536);
        JSONObject b = new JSONObject().put("uuid", VaultMergerTest.id(2)).put("n", 65536);
        assertEquals(SyncCanonical.slotsHash(new JSONArray().put(a).put(b)),
                SyncCanonical.slotsHash(new JSONArray().put(b).put(a)));
    }
    @Test public void slotContentsChangeHash() throws Exception {
        JSONArray slots = new JSONArray().put(new JSONObject().put("uuid", VaultMergerTest.id(1)).put("n", 65536));
        String hash = SyncCanonical.slotsHash(slots);
        slots.getJSONObject(0).put("n", 16384);
        assertNotEquals(hash, SyncCanonical.slotsHash(slots));
    }
    @Test public void entryHashStableAndSensitive() throws Exception {
        JSONObject entry = VaultMergerTest.entry(1);
        assertEquals(SyncCanonical.entryHash(entry), SyncCanonical.entryHash(new JSONObject(entry.toString())));
        String hash = SyncCanonical.entryHash(entry);
        entry.put("note", "edited");
        assertNotEquals(hash, SyncCanonical.entryHash(entry));
    }
    @Test(expected = IllegalArgumentException.class) public void invalidSlotIdRejected() throws Exception {
        SyncCanonical.slotsHash(new JSONArray().put(new JSONObject().put("uuid", "invalid")));
    }
}
