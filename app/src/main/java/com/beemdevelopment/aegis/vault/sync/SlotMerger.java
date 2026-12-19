package com.beemdevelopment.aegis.vault.sync;

import com.beemdevelopment.aegis.vault.slots.BiometricSlot;
import com.beemdevelopment.aegis.vault.slots.PasswordSlot;
import com.beemdevelopment.aegis.vault.slots.Slot;
import com.beemdevelopment.aegis.vault.slots.SlotList;
import com.beemdevelopment.aegis.vault.slots.SlotListException;

import org.json.JSONException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Pure header merge. The caller supplies the authenticated hash and ancestry verdict. */
public final class SlotMerger {
    public enum Notice { NONE, PASSWORD_CHANGED_ON_BOTH_DEVICES, REMOTE_REJECTED }

    public static final class Result {
        private final SlotList _slots;
        private final Notice _notice;
        private Result(SlotList slots, Notice notice) { _slots = slots; _notice = notice; }
        public SlotList getSlots() throws JSONException, SlotListException { return copy(_slots); }
        public Notice getNotice() { return _notice; }
    }

    public Result merge(SlotList base, SlotList local, SlotList remote,
                        boolean fastForward, String authenticatedSlotsHash)
            throws JSONException, SlotListException {
        if (!fastForward || !SyncCanonical.slotsHash(remote).equals(authenticatedSlotsHash)) {
            return new Result(copy(local), Notice.REMOTE_REJECTED);
        }
        Map<UUID, PasswordSlot> b = passwords(base);
        Map<UUID, PasswordSlot> l = passwords(local);
        Map<UUID, PasswordSlot> r = passwords(remote);
        Map<UUID, PasswordSlot> merged = new LinkedHashMap<>(l);
        for (Map.Entry<UUID, PasswordSlot> e : r.entrySet()) {
            UUID id = e.getKey();
            // Removal by either side wins over an existing base slot.
            if (!b.containsKey(id) || l.containsKey(id)) {
                PasswordSlot previous = l.get(id);
                if (previous == null || (b.containsKey(id)
                        && SyncCanonical.equal(previous.toJson(), b.get(id).toJson()))) {
                    merged.put(id, e.getValue());
                }
            }
        }
        for (UUID id : b.keySet()) {
            if (!l.containsKey(id) || !r.containsKey(id)) { merged.remove(id); }
        }
        SlotList slots = new SlotList();
        for (PasswordSlot slot : merged.values()) { slots.add(slot); }
        for (Slot slot : local) {
            if (slot instanceof BiometricSlot) { slots.add(slot); }
        }
        if (!new SyncPolicy().checkSlots(slots).isAllowed()) {
            return new Result(copy(local), Notice.REMOTE_REJECTED);
        }
        boolean localReplacement = replaced(b, l);
        boolean remoteReplacement = replaced(b, r);
        Notice notice = localReplacement && remoteReplacement && !l.keySet().equals(r.keySet())
                ? Notice.PASSWORD_CHANGED_ON_BOTH_DEVICES : Notice.NONE;
        return new Result(copy(slots), notice);
    }

    private static boolean replaced(Map<UUID, PasswordSlot> base, Map<UUID, PasswordSlot> side) {
        return base.keySet().stream().anyMatch(id -> !side.containsKey(id))
                && side.keySet().stream().anyMatch(id -> !base.containsKey(id));
    }

    private static Map<UUID, PasswordSlot> passwords(SlotList slots) {
        Map<UUID, PasswordSlot> result = new LinkedHashMap<>();
        for (PasswordSlot slot : slots.findAll(PasswordSlot.class)) {
            result.put(slot.getUUID(), slot);
        }
        return result;
    }

    private static SlotList copy(SlotList slots) throws JSONException, SlotListException {
        return SlotList.fromJson(slots.toJson());
    }
}
