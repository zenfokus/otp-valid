package com.beemdevelopment.aegis.vault.sync;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.Assert.*;

public class SyncMetaTest {
    private static final String HASH = String.join("", Collections.nCopies(64, "a"));
    private SyncMeta meta(long rev) {
        return new SyncMeta(rev, UUID.randomUUID(), Collections.emptyList(), HASH, Collections.emptyList());
    }
    @Test public void jsonRoundTrip() throws Exception {
        SyncMeta original = new SyncMeta(42, UUID.randomUUID(), Arrays.asList(UUID.randomUUID()), HASH,
                Arrays.asList(new SyncMeta.Tombstone(UUID.randomUUID(), "entry", HASH, 123)));
        assertEquals(SyncCanonical.canonicalize(original.toJson()),
                SyncCanonical.canonicalize(SyncMeta.fromJson(original.toJson()).toJson()));
    }
    @Test(expected = SyncMeta.UnsupportedVersionException.class) public void futureVersionRejected() throws Exception {
        SyncMeta.fromJson(meta(1).toJson().put("v", 2));
    }
    @Test(expected = SyncMeta.UnsupportedVersionException.class) public void invalidVersionRejected() throws Exception {
        SyncMeta.fromJson(meta(1).toJson().put("v", 0));
    }
    @Test(expected = IllegalArgumentException.class) public void negativeRevisionRejected() { meta(-1); }
    @Test(expected = IllegalArgumentException.class) public void malformedHashRejected() {
        new SyncMeta(1, UUID.randomUUID(), Collections.emptyList(), "invalid", Collections.emptyList());
    }
    @Test(expected = IllegalArgumentException.class) public void malformedTombstoneRejected() {
        new SyncMeta.Tombstone(UUID.randomUUID(), "slot", HASH, 1);
    }
    @Test public void ancestorsBoundedUniqueAndNoSelf() {
        UUID self = UUID.randomUUID(), parent = UUID.randomUUID();
        List<UUID> ancestors = new ArrayList<>(Arrays.asList(self, parent, parent));
        for (int i = 0; i < 50; i++) { ancestors.add(UUID.randomUUID()); }
        SyncMeta meta = new SyncMeta(1, self, ancestors, HASH, Collections.emptyList());
        assertEquals(32, meta.getAncestors().size());
        assertEquals(parent, meta.getAncestors().get(0));
        assertFalse(meta.getAncestors().contains(self));
    }
    @Test public void nextRevisionAndBothParents() {
        SyncMeta base = meta(5), remote = meta(9);
        SyncMeta next = SyncMeta.next(base, remote, HASH, Collections.emptyList(), 100);
        assertEquals(10, next.getRev());
        assertEquals(Arrays.asList(base.getId(), remote.getId()), next.getAncestors());
        assertNotEquals(base.getId(), next.getId());
        assertNotEquals(next.getId(), SyncMeta.next(base, remote, HASH, Collections.emptyList(), 100).getId());
    }
    @Test public void nextWithoutParents() {
        assertEquals(1, SyncMeta.next(null, null, HASH, Collections.emptyList(), 100).getRev());
    }
    @Test(expected = ArithmeticException.class) public void revisionOverflowRejected() {
        SyncMeta.next(meta(Long.MAX_VALUE), null, HASH, Collections.emptyList(), 100);
    }
    @Test public void expiresAfter180Days() {
        long now = SyncMeta.RETENTION_SECONDS + 100;
        SyncMeta.Tombstone old = new SyncMeta.Tombstone(UUID.randomUUID(), "entry", HASH, 99);
        SyncMeta.Tombstone boundary = new SyncMeta.Tombstone(UUID.randomUUID(), "group", HASH, 100);
        assertEquals(Collections.singletonList(boundary), SyncMeta.prune(Arrays.asList(old, boundary), now));
    }
    @Test public void oldestDiscardedAtLimit() {
        List<SyncMeta.Tombstone> tombs = new ArrayList<>();
        for (int i = 0; i < 2002; i++) {
            tombs.add(new SyncMeta.Tombstone(UUID.randomUUID(), "entry", HASH, i));
        }
        List<SyncMeta.Tombstone> pruned = SyncMeta.prune(tombs, 3000);
        assertEquals(2000, pruned.size());
        assertEquals(2001, pruned.get(0).at);
        assertEquals(2, pruned.get(1999).at);
    }
    @Test public void pruningDeduplicatesAndKeepsLatest() {
        UUID id = UUID.randomUUID();
        List<SyncMeta.Tombstone> result = SyncMeta.prune(Arrays.asList(
                new SyncMeta.Tombstone(id, "entry", HASH, 1),
                new SyncMeta.Tombstone(id, "entry", HASH, 2)), 100);
        assertEquals(1, result.size());
        assertEquals(2, result.get(0).at);
    }
    @Test public void ancestryIncludesBothBranchesAtLimit() {
        List<UUID> a = new ArrayList<>(), b = new ArrayList<>();
        for (int i = 0; i < 32; i++) { a.add(UUID.randomUUID()); b.add(UUID.randomUUID()); }
        SyncMeta first = new SyncMeta(1, UUID.randomUUID(), a, HASH, Collections.emptyList());
        SyncMeta second = new SyncMeta(2, UUID.randomUUID(), b, HASH, Collections.emptyList());
        SyncMeta merged = SyncMeta.next(first, second, HASH, Collections.emptyList(), 0);
        assertEquals(32, merged.getAncestors().size());
        assertTrue(merged.getAncestors().contains(a.get(0)));
        assertTrue(merged.getAncestors().contains(b.get(0)));
    }
    @Test public void metadataDoesNotShareMutableLists() {
        List<UUID> parents = new ArrayList<>();
        SyncMeta meta = new SyncMeta(1, UUID.randomUUID(), parents, HASH, Collections.emptyList());
        parents.add(UUID.randomUUID());
        assertTrue(meta.getAncestors().isEmpty());
    }
}
