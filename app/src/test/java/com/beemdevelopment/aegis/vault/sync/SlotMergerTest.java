package com.beemdevelopment.aegis.vault.sync;

import com.beemdevelopment.aegis.vault.slots.Slot;
import com.beemdevelopment.aegis.vault.slots.SlotList;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class SlotMergerTest {
    static Slot slot(int id, int type, int n, boolean recovery) throws Exception {
        return Slot.fromJson(new JSONObject().put("uuid", VaultMergerTest.id(id)).put("type", type)
                .put("key", "0001").put("key_params", new JSONObject().put("nonce", "0001").put("tag", "0001"))
                .put("n", n).put("r", 8).put("p", 1).put("salt", "0001")
                .put("is_recovery", recovery).put("is_backup", false));
    }
    static Slot password(int id) throws Exception { return slot(id, Slot.TYPE_PASSWORD, 65536, false); }
    static SlotList slots(Slot... slots) {
        SlotList result = new SlotList();
        for (Slot slot : slots) { result.add(slot); }
        return result;
    }
    private SlotMerger.Result merge(SlotList b, SlotList l, SlotList r) throws Exception {
        return new SlotMerger().merge(b, l, r, true, SyncCanonical.slotsHash(r));
    }
    private List<String> ids(SlotList slots) {
        List<String> ids = new ArrayList<>();
        for (Slot s : slots) { ids.add(s.getUUID().toString()); }
        Collections.sort(ids);
        return ids;
    }
    @Test public void identity() throws Exception {
        SlotList x = slots(password(1), slot(2, Slot.TYPE_BIOMETRIC, 65536, false));
        assertEquals(SyncCanonical.slotsHash(x), SyncCanonical.slotsHash(merge(x, x, x).getSlots()));
        assertEquals(SlotMerger.Notice.NONE, merge(x, x, x).getNotice());
    }
    @Test public void localPasswordChange() throws Exception {
        SlotList b = slots(password(1)), l = slots(password(2));
        assertEquals(ids(l), ids(merge(b, l, b).getSlots()));
    }
    @Test public void remotePasswordChange() throws Exception {
        SlotList b = slots(password(1)), r = slots(password(2));
        assertEquals(ids(r), ids(merge(b, b, r).getSlots()));
    }
    @Test public void bothPasswordChangesSurviveAndNotice() throws Exception {
        SlotList b = slots(password(1)), l = slots(password(2)), r = slots(password(3));
        SlotMerger.Result merged = merge(b, l, r);
        assertEquals(ids(slots(password(2), password(3))), ids(merged.getSlots()));
        assertEquals(SlotMerger.Notice.PASSWORD_CHANGED_ON_BOTH_DEVICES, merged.getNotice());
    }
    @Test public void equalReplacementNoDoubleChangeNotice() throws Exception {
        SlotList b = slots(password(1)), l = slots(password(2));
        assertEquals(ids(l), ids(merge(b, l, l).getSlots()));
        assertEquals(SlotMerger.Notice.NONE, merge(b, l, l).getNotice());
    }
    @Test public void recoveryReplacement() throws Exception {
        Slot primary = password(1), old = slot(2, 1, 65536, true), fresh = slot(3, 1, 65536, true);
        SlotList b = slots(primary, old), r = slots(primary, fresh);
        assertEquals(ids(r), ids(merge(b, b, r).getSlots()));
    }
    @Test public void additionsFromBothSides() throws Exception {
        SlotList b = slots(password(1));
        SlotList l = slots(password(1), password(2)), r = slots(password(1), password(3));
        assertEquals(ids(slots(password(1), password(2), password(3))),
                ids(merge(b, l, r).getSlots()));
    }
    @Test public void removalByEitherSide() throws Exception {
        SlotList b = slots(password(1), password(2), password(3));
        assertEquals(ids(slots(password(1))), ids(merge(b,
                slots(password(1), password(2)), slots(password(1), password(3))).getSlots()));
    }
    @Test public void weakRemoteSlotRejected() throws Exception {
        SlotList b = slots(password(1)), r = slots(slot(2, 1, 16384, false));
        SlotMerger.Result result = merge(b, b, r);
        assertEquals(ids(b), ids(result.getSlots()));
        assertEquals(SlotMerger.Notice.REMOTE_REJECTED, result.getNotice());
    }
    @Test public void noPasswordsRejected() throws Exception {
        SlotList b = slots(password(1));
        assertEquals(ids(b), ids(merge(b, b, slots()).getSlots()));
    }
    @Test public void localBiometricsKeptRemoteBiometricsExcluded() throws Exception {
        SlotList b = slots(password(1)), l = slots(password(1), slot(2, 2, 65536, false));
        SlotList r = slots(password(1), slot(3, 2, 65536, false));
        assertEquals(ids(l), ids(merge(b, l, r).getSlots()));
    }
    @Test public void rawSlotsExcluded() throws Exception {
        SlotList b = slots(password(1)), r = slots(password(1), slot(2, 0, 65536, false));
        assertEquals(ids(b), ids(merge(b, b, r).getSlots()));
    }
    @Test public void nonFastForwardRejectsRemote() throws Exception {
        SlotList b = slots(password(1)), r = slots(password(2));
        SlotMerger.Result result = new SlotMerger().merge(b, b, r, false, SyncCanonical.slotsHash(r));
        assertEquals(ids(b), ids(result.getSlots()));
        assertEquals(SlotMerger.Notice.REMOTE_REJECTED, result.getNotice());
    }
    @Test public void headerHashMismatchRejectsRemote() throws Exception {
        SlotList b = slots(password(1)), r = slots(password(2));
        SlotMerger.Result result = new SlotMerger().merge(b, b, r, true, SyncCanonical.slotsHash(b));
        assertEquals(ids(b), ids(result.getSlots()));
        assertEquals(SlotMerger.Notice.REMOTE_REJECTED, result.getNotice());
    }
    @Test public void sideSwapProperty() throws Exception {
        for (int i = 0; i < 12; i++) {
            SlotList b = slots(password(1)), l = slots(password(20 + i)), r = slots(password(40 + i));
            assertEquals(ids(merge(b, l, r).getSlots()), ids(merge(b, r, l).getSlots()));
        }
    }
    @Test public void detachedResultAndInputsUnchanged() throws Exception {
        SlotList b = slots(password(1)), l = slots(password(2)), r = slots(password(3));
        String before = b.toJson().toString();
        SlotMerger.Result result = merge(b, l, r);
        result.getSlots().wipe();
        assertEquals(2, result.getSlots().getValues().size());
        assertEquals(before, b.toJson().toString());
    }
    @Test public void weakPrimaryCannotHideBehindStrongBackupInMergedHeader() throws Exception {
        SlotList b = slots(password(1));
        Slot backup = password(3);
        ((com.beemdevelopment.aegis.vault.slots.PasswordSlot) backup).setIsBackup(true);
        SlotList r = slots(slot(2, 1, 16384, false), backup);
        SlotMerger.Result result = merge(b, b, r);
        assertEquals(ids(b), ids(result.getSlots()));
        assertEquals(SlotMerger.Notice.REMOTE_REJECTED, result.getNotice());
    }

}
